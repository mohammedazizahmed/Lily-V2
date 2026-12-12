package com.example.core.orchestrator

import com.example.core.model.AutonomyLevel
import com.example.core.security.AutonomyPolicyGuard
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PlanStep(
    val id: Int,
    val title: String,
    val tool: String = "local_check",
    val dependsOn: Int? = null,
    val reversible: Boolean = true,
    val status: String = "PENDING",
    val observation: String = ""
)

@Serializable
data class TaskExecutionPlan(
    val templateName: String = "General Goal",
    val priorityScore: Int = 5,
    val maxStepsBudget: Int = 7,
    val maxRetriesBudget: Int = 2,
    val timeBudgetSec: Int = 120,
    val completedSteps: Int = 0,
    val retriesUsed: Int = 0,
    val allowedSummary: String = "",
    val steps: List<PlanStep> = emptyList()
)

/**
 * Deterministic goal decomposer, editable plan manager, sequential loop verifier,
 * and structured final report builder.
 */
object GoalPlanEngine {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun decompose(
        rawGoal: String,
        autonomyLevel: AutonomyLevel,
        offlineLockdown: Boolean
    ): TaskExecutionPlan {
        val clean = rawGoal.trim()
        val lower = clean.lowercase()
        val allowed = AutonomyPolicyGuard.buildTaskPermissionsSummary(autonomyLevel, offlineLockdown)

        val (template, steps) = when {
            lower.contains("pod") || lower.contains("shirt") || lower.contains("merch") || lower.contains("redbubble") || lower.contains("etsy") -> {
                "POD Listing Workflow" to listOf(
                    PlanStep(1, "Extract niche keywords & zero-budget constraints for: $clean", "memory_search", null, true),
                    PlanStep(2, "Check POD Studio notes & avoid trademarked terms", "policy_check", 1, true),
                    PlanStep(3, "Draft SEO listing title, tags, and description locally", "pod_draft", 2, true),
                    PlanStep(4, "Verify Redbubble / Merch / Etsy checklist readiness", "verifier", 3, true)
                )
            }
            lower.contains("research") || lower.contains("study") || lower.contains("learn") -> {
                "Research & Synthesis" to listOf(
                    PlanStep(1, "Search existing offline notes & memories for: $clean", "memory_search", null, true),
                    PlanStep(2, "Scope sub-questions within mobile time & RAM budget", "planner", 1, true),
                    PlanStep(3, "Synthesize structured key takeaways & citations", "notes_synth", 2, true),
                    PlanStep(4, "Verify completeness & detect duplicate/stuck gaps", "verifier", 3, true)
                )
            }
            lower.contains("clean") || lower.contains("organize") || lower.contains("file") || lower.contains("duplicate") -> {
                "Cleanup & Organization" to listOf(
                    PlanStep(1, "Audit recent notes, macros, and duplicate memory tags", "memory_search", null, true),
                    PlanStep(2, "Flag stale or expired temporary entries safely", "cleanup_scan", 1, true),
                    PlanStep(3, "Prepare reversible cleanup summary for approval", "verifier", 2, true)
                )
            }
            else -> {
                "Structured Routine Plan" to listOf(
                    PlanStep(1, "Clarify objective & constraints: $clean", "planner", null, true),
                    PlanStep(2, "Check local permissions, blocklist, and available tools", "policy_check", 1, true),
                    PlanStep(3, "Execute reversible local step and record checkpoint", "local_check", 2, true),
                    PlanStep(4, "Verify expected output and assemble final summary", "verifier", 3, true)
                )
            }
        }

        val priority = when {
            lower.contains("urgent") || lower.contains("today") || lower.contains("now") -> 9
            lower.contains("weekly") || lower.contains("later") -> 3
            else -> 6
        }

        return TaskExecutionPlan(
            templateName = template,
            priorityScore = priority,
            maxStepsBudget = 7,
            maxRetriesBudget = 2,
            timeBudgetSec = 120,
            allowedSummary = allowed,
            steps = steps.take(7)
        )
    }

    fun dryRunPreview(plan: TaskExecutionPlan): String = buildString {
        appendLine("Dry-Run Preview · ${plan.templateName} (Priority ${plan.priorityScore}/10)")
        appendLine("Budgets: max ${plan.maxStepsBudget} steps · max ${plan.maxRetriesBudget} retries · ${plan.timeBudgetSec}s limit")
        appendLine(plan.allowedSummary)
        plan.steps.forEach { s ->
            val dep = s.dependsOn?.let { " (after #$it)" } ?: ""
            appendLine("${s.id}. [${s.tool}]$dep ${s.title}")
        }
    }.trim()

    fun updateEditableSteps(plan: TaskExecutionPlan, editedTitles: List<String>): TaskExecutionPlan {
        val cleaned = editedTitles.map { it.trim() }.filter { it.isNotEmpty() }.take(plan.maxStepsBudget)
        val rebuilt = cleaned.mapIndexed { idx, title ->
            val existing = plan.steps.getOrNull(idx)
            PlanStep(
                id = idx + 1,
                title = title,
                tool = existing?.tool ?: "local_check",
                dependsOn = if (idx == 0) null else idx,
                reversible = existing?.reversible ?: true
            )
        }
        return plan.copy(steps = rebuilt, completedSteps = 0)
    }

    fun verifyStep(step: PlanStep, autonomyLevel: AutonomyLevel, offlineLockdown: Boolean): Pair<Boolean, String> {
        val verdict = AutonomyPolicyGuard.evaluateCommand(
            rawCommand = step.title,
            autonomyLevel = autonomyLevel,
            killSwitchActive = false,
            offlineLockdown = offlineLockdown
        )
        return when (verdict.decision) {
            com.example.core.security.PolicyDecision.BLOCKED ->
                false to "Blocked by policy (${verdict.ruleTag}): ${verdict.reason}"
            com.example.core.security.PolicyDecision.REQUIRE_CONFIRMATION ->
                false to "Needs user confirmation before step \"${step.title}\"."
            com.example.core.security.PolicyDecision.ALLOW ->
                true to "Verified OK via [${step.tool}] (reversible=${step.reversible})."
        }
    }

    fun formatFinalReport(goal: String, plan: TaskExecutionPlan): String {
        val done = plan.steps.count { it.status == "DONE" }
        val failed = plan.steps.count { it.status == "FAILED" }
        val skipped = plan.steps.count { it.status == "SKIPPED" }
        val needsYou = plan.steps.count { it.status == "NEEDS_USER" }

        return buildString {
            appendLine("Run Report for \"$goal\" (${plan.templateName})")
            appendLine("Done: $done · Failed: $failed · Skipped: $skipped · Needs You: $needsYou")
            plan.steps.forEach { s ->
                val icon = when (s.status) {
                    "DONE" -> "✓"
                    "FAILED" -> "✗"
                    "NEEDS_USER" -> "?"
                    "SKIPPED" -> "–"
                    else -> "•"
                }
                appendLine("$icon Step ${s.id}: ${s.title}" + if (s.observation.isNotBlank()) " — ${s.observation}" else "")
            }
        }.trim()
    }

    fun encode(plan: TaskExecutionPlan): String = json.encodeToString(plan)

    fun decodeOrRepair(rawJson: String, fallbackGoal: String, autonomyLevel: AutonomyLevel, offlineLockdown: Boolean): TaskExecutionPlan {
        return runCatching {
            val parsed = json.decodeFromString<TaskExecutionPlan>(rawJson)
            if (parsed.steps.isEmpty()) decompose(fallbackGoal, autonomyLevel, offlineLockdown) else parsed
        }.getOrElse {
            decompose(fallbackGoal, autonomyLevel, offlineLockdown)
        }
    }
}
