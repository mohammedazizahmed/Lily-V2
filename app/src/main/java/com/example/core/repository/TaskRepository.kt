package com.example.core.repository

import com.example.core.data.db.LilyTaskDao
import com.example.core.data.db.LilyTaskEntity
import com.example.core.model.AutonomyLevel
import com.example.core.model.TaskState
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class TaskRepository(private val taskDao: LilyTaskDao) {

    val tasks: Flow<List<LilyTaskEntity>> = taskDao.observeAllTasks()

    suspend fun createTask(
        title: String,
        goal: String,
        autonomyLevel: AutonomyLevel,
        priority: Int = 5,
        deadlineMsFromNow: Long? = 15_000L,
        initialState: TaskState = TaskState.QUEUED,
        checkpointJson: String = "{}"
    ): LilyTaskEntity {
        val now = System.currentTimeMillis()
        val entity = LilyTaskEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            goal = goal,
            autonomyLevel = autonomyLevel.name,
            state = initialState.name,
            priority = priority,
            progressPercent = 0,
            checkpointJson = checkpointJson,
            deadlineAt = deadlineMsFromNow?.let { now + it },
            createdAt = now,
            updatedAt = now
        )
        taskDao.upsert(entity)
        return entity
    }

    suspend fun updateState(
        taskId: String,
        state: TaskState,
        progressPercent: Int? = null,
        checkpointJson: String? = null,
        resultSummary: String? = null,
        errorMessage: String? = null
    ): LilyTaskEntity? {
        val current = taskDao.getById(taskId) ?: return null
        val updated = current.copy(
            state = state.name,
            progressPercent = progressPercent ?: current.progressPercent,
            checkpointJson = checkpointJson ?: current.checkpointJson,
            resultSummary = resultSummary ?: current.resultSummary,
            errorMessage = errorMessage ?: current.errorMessage,
            updatedAt = System.currentTimeMillis()
        )
        taskDao.update(updated)
        return updated
    }

    suspend fun getTask(taskId: String): LilyTaskEntity? = taskDao.getById(taskId)

    suspend fun getActiveTasks(): List<LilyTaskEntity> = taskDao.getActiveTasks()

    suspend fun recoverInterruptedTasksOnStartup(): Int {
        val active = taskDao.getActiveTasks()
        var recovered = 0
        for (task in active) {
            if (task.state == TaskState.RUNNING.name || task.state == TaskState.PLANNING.name) {
                taskDao.update(
                    task.copy(
                        state = TaskState.PAUSED.name,
                        errorMessage = "Paused after app or process restart. Tap Resume to continue.",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                recovered++
            }
        }
        return recovered
    }

    suspend fun clearFinished() = taskDao.clearFinished()
}
