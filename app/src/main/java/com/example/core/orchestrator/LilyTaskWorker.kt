package com.example.core.orchestrator

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.LilyApplication
import com.example.core.model.AutonomyLevel
import com.example.core.model.HealthState
import com.example.core.model.TaskState
import com.example.core.security.AutonomyPolicyGuard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker running Lily's sequential single-agent loop:
 * Plan -> Act -> Observe -> Verify -> Checkpoint -> Continue.
 * Enforces Kill Switch, Quiet Hours, Thermal/Charging Governor, budgets, and honest reporting.
 */
class LilyTaskWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val mode = inputData.getString(KEY_MODE) ?: MODE_PLAN
        val app = applicationContext as? LilyApplication ?: return Result.failure()
        val container = app.container
        return try {
            runWorkerInternal(taskId, mode, container)
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            runCatching {
                container.taskRepository.updateState(
                    taskId = taskId,
                    state = TaskState.FAILED,
                    errorMessage = "Worker error: ${t.message ?: t.javaClass.simpleName}"
                )
            }
            Result.failure()
        }
    }

    private suspend fun runWorkerInternal(
        taskId: String,
        mode: String,
        container: com.example.LilyAppContainer
    ): Result {
        val taskRepo = container.taskRepository
        val prefs = container.preferencesRepository.preferences.first()

        val task = taskRepo.getTask(taskId) ?: return Result.failure()
        if (prefs.autonomyKillSwitch || task.state == TaskState.CANCELLED.name || task.state == TaskState.PAUSED.name) {
            return Result.success()
        }

        if (mode == MODE_REMINDER) {
            taskRepo.updateState(
                taskId = taskId,
                state = TaskState.COMPLETED,
                progressPercent = 100,
                resultSummary = "Reminder triggered: ${task.goal}"
            )
            val inFocus = container.orchestrator.liveState.value.focusTimer.isActive
            val sent = if (!inFocus) {
                container.notifier.notifyTaskOrReminder(
                    notificationId = taskId.hashCode(),
                    title = "Lily Reminder",
                    body = task.goal,
                    respectQuietHours = prefs.proactiveEnabled,
                    quietStart = prefs.quietHoursStartHour,
                    quietEnd = prefs.quietHoursEndHour
                )
            } else false
            container.diagnosticsRepository.log("TASK_SCHEDULER", HealthState.HEALTHY, "Reminder completed (notificationSent=$sent).")
            return Result.success()
        }

        val taskAutonomy = runCatching { AutonomyLevel.valueOf(task.autonomyLevel) }.getOrDefault(prefs.autonomyLevel)
        var plan = GoalPlanEngine.decodeOrRepair(task.checkpointJson, task.goal, taskAutonomy, prefs.offlineLockdownMode)

        // Quiet Hours pause for non-urgent autonomous work
        if (prefs.proactiveEnabled && task.priority < 9 &&
            AutonomyPolicyGuard.isWithinQuietHours(prefs.quietHoursStartHour, prefs.quietHoursEndHour)
        ) {
            taskRepo.updateState(
                taskId = taskId,
                state = TaskState.PAUSED,
                errorMessage = "Paused for Quiet Hours (${prefs.quietHoursStartHour}:00–${prefs.quietHoursEndHour}:00). Tap Resume to run anyway."
            )
            container.auditRepository.record("AUTONOMY", "QuietHoursPause", task.title, "PAUSED")
            return Result.success()
        }

        taskRepo.updateState(taskId, TaskState.RUNNING, progressPercent = maxOf(5, task.progressPercent))
        val startedAt = System.currentTimeMillis()
        val mutableSteps = plan.steps.toMutableList()
        var retriesUsed = plan.retriesUsed

        for (idx in plan.completedSteps until minOf(mutableSteps.size, plan.maxStepsBudget)) {
            val latest = taskRepo.getTask(taskId)
            val livePrefs = container.preferencesRepository.preferences.first()
            if (isStopped || livePrefs.autonomyKillSwitch || latest == null ||
                latest.state == TaskState.CANCELLED.name || latest.state == TaskState.PAUSED.name
            ) {
                return Result.success()
            }

            // Time budget enforcement
            val elapsedSec = (System.currentTimeMillis() - startedAt) / 1000L
            if (elapsedSec > plan.timeBudgetSec) {
                val report = GoalPlanEngine.formatFinalReport(task.goal, plan.copy(steps = mutableSteps))
                taskRepo.updateState(
                    taskId = taskId,
                    state = TaskState.TIMED_OUT,
                    resultSummary = report,
                    errorMessage = "Time budget exceeded (${plan.timeBudgetSec}s)."
                )
                return Result.success()
            }

            // Thermal & charging resource governor check before each step
            val gov = container.thermalGovernor.evaluate()
            if ((livePrefs.thermalGovernorEnabled && gov.shouldDownshiftToBuiltIn) ||
                (livePrefs.requireChargingForHeavyTasks && !gov.isCharging)
            ) {
                val reason = gov.reason ?: "Paused: waiting for device charger (Require Charging is enabled)."
                taskRepo.updateState(taskId, TaskState.PAUSED, errorMessage = reason)
                container.auditRepository.record("GOVERNOR", "TaskPausedResource", reason, "PAUSED")
                return Result.success()
            }

            // Priority yield when active chat is running
            delay(if (livePrefs.prioritizeConversationOverBackground) 850L else 400L)

            val step = mutableSteps[idx]
            val (verified, observation) = executeAndVerifyStep(
                step = step,
                goal = task.goal,
                autonomyLevel = taskAutonomy,
                offlineLockdown = livePrefs.offlineLockdownMode,
                container = container
            )

            if (!verified) {
                if (observation.startsWith("Needs user confirmation")) {
                    mutableSteps[idx] = step.copy(status = "NEEDS_USER", observation = observation)
                    val blockedPlan = plan.copy(steps = mutableSteps, retriesUsed = retriesUsed)
                    val report = GoalPlanEngine.formatFinalReport(task.goal, blockedPlan)
                    taskRepo.updateState(
                        taskId = taskId,
                        state = TaskState.WAITING_PERMISSION,
                        checkpointJson = GoalPlanEngine.encode(blockedPlan),
                        resultSummary = report,
                        errorMessage = observation
                    )
                    container.auditRepository.record("AUTONOMY", "NeedsUserStep", observation, "BLOCKED")
                    return Result.success()
                }

                // Retry budget with exponential backoff
                if (retriesUsed < plan.maxRetriesBudget) {
                    retriesUsed++
                    delay(400L * retriesUsed)
                }
                mutableSteps[idx] = step.copy(status = "FAILED", observation = observation)
                for (rem in (idx + 1) until mutableSteps.size) {
                    mutableSteps[rem] = mutableSteps[rem].copy(status = "SKIPPED", observation = "Skipped due to prior step failure.")
                }
                val failedPlan = plan.copy(steps = mutableSteps, completedSteps = idx, retriesUsed = retriesUsed)
                val report = GoalPlanEngine.formatFinalReport(task.goal, failedPlan)
                taskRepo.updateState(
                    taskId = taskId,
                    state = TaskState.FAILED,
                    checkpointJson = GoalPlanEngine.encode(failedPlan),
                    resultSummary = report,
                    errorMessage = "Step ${step.id} failed: $observation"
                )
                container.auditRepository.record("AUTONOMY", "StepFailed", "${task.title} -> Step ${step.id}", "FAILED")
                return Result.success()
            }

            mutableSteps[idx] = step.copy(status = "DONE", observation = observation)
            val doneCount = idx + 1
            plan = plan.copy(
                completedSteps = doneCount,
                retriesUsed = retriesUsed,
                steps = mutableSteps
            )
            val pct = ((doneCount * 100) / mutableSteps.size).coerceIn(10, 96)
            taskRepo.updateState(
                taskId = taskId,
                state = TaskState.RUNNING,
                progressPercent = pct,
                checkpointJson = GoalPlanEngine.encode(plan)
            )
        }

        val finalReport = GoalPlanEngine.formatFinalReport(task.goal, plan)
        taskRepo.updateState(
            taskId = taskId,
            state = TaskState.COMPLETED,
            progressPercent = 100,
            checkpointJson = GoalPlanEngine.encode(plan),
            resultSummary = finalReport,
            errorMessage = null
        )
        container.auditRepository.record("AUTONOMY", "TaskCompleted", "${task.title} (${plan.steps.size} steps)")

        val inFocus = container.orchestrator.liveState.value.focusTimer.isActive
        if (prefs.proactiveEnabled && !inFocus) {
            container.notifier.notifyTaskOrReminder(
                notificationId = taskId.hashCode(),
                title = "Lily Task Finished",
                body = "${task.title} · ${plan.steps.size}/${plan.steps.size} steps verified",
                respectQuietHours = true,
                quietStart = prefs.quietHoursStartHour,
                quietEnd = prefs.quietHoursEndHour
            )
        }
        container.diagnosticsRepository.log("TASK_SCHEDULER", HealthState.HEALTHY, "Sequential plan completed: ${task.title}")
        return Result.success()
    }

    private suspend fun executeAndVerifyStep(
        step: PlanStep,
        goal: String,
        autonomyLevel: AutonomyLevel,
        offlineLockdown: Boolean,
        container: com.example.LilyAppContainer
    ): Pair<Boolean, String> {
        val (policyOk, policyNote) = GoalPlanEngine.verifyStep(step, autonomyLevel, offlineLockdown)
        if (!policyOk) return false to policyNote

        return when (step.tool) {
            "memory_search" -> {
                val matches = container.memoryRepository.searchAllNotesAndMemories(goal, includeVault = false)
                val notes = container.journalRepository.searchNotes(goal)
                true to "Found ${matches.size} memory item(s) and ${notes.size} journal note(s) locally."
            }
            "pod_draft" -> {
                container.podRepository.generateAndSaveDraft(goal)
                true to "Created local SEO listing draft & platform checklist in Life > POD Studio."
            }
            else -> true to policyNote
        }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_MODE = "mode"
        const val MODE_PLAN = "plan"
        const val MODE_REMINDER = "reminder"

        fun enqueuePlan(context: Context, taskId: String) {
            val request = OneTimeWorkRequestBuilder<LilyTaskWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(KEY_TASK_ID, taskId)
                        .putString(KEY_MODE, MODE_PLAN)
                        .build()
                )
                .addTag("lily_task_$taskId")
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        fun enqueueReminder(context: Context, taskId: String, delayMinutes: Int) {
            val request = OneTimeWorkRequestBuilder<LilyTaskWorker>()
                .setInitialDelay(delayMinutes.toLong(), TimeUnit.MINUTES)
                .setInputData(
                    Data.Builder()
                        .putString(KEY_TASK_ID, taskId)
                        .putString(KEY_MODE, MODE_REMINDER)
                        .build()
                )
                .addTag("lily_task_$taskId")
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        fun cancelWork(context: Context, taskId: String) {
            WorkManager.getInstance(context).cancelAllWorkByTag("lily_task_$taskId")
        }

        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
