package com.example.core.repository

import com.example.core.data.db.ConversationDao
import com.example.core.data.db.ConversationMessageEntity
import com.example.core.data.db.DiagnosticEventEntity
import com.example.core.data.db.DiagnosticsDao
import com.example.core.data.db.ModelRegistryDao
import com.example.core.data.db.RegisteredModelEntity
import com.example.core.data.db.SkillConfigDao
import com.example.core.data.db.SkillConfigEntity
import com.example.core.model.CompatibilityStatus
import com.example.core.model.HealthState
import com.example.core.model.LilyPreferences
import com.example.core.model.MessageRole
import com.example.core.model.ModelFormat
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class ConversationRepository(private val dao: ConversationDao) {
    fun observeSession(sessionId: String = DEFAULT_SESSION): Flow<List<ConversationMessageEntity>> =
        dao.observeMessages(sessionId)

    suspend fun getRecentHistory(sessionId: String = DEFAULT_SESSION, limit: Int = 12): List<ConversationMessageEntity> =
        dao.getRecentMessages(sessionId, limit).reversed()

    suspend fun appendMessage(
        role: MessageRole,
        content: String,
        brainIdUsed: String,
        sessionId: String = DEFAULT_SESSION,
        taskId: String? = null,
        agentRole: String? = null,
        latencyMs: Long? = null
    ): ConversationMessageEntity {
        val entity = ConversationMessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = role.name,
            content = content,
            brainIdUsed = brainIdUsed,
            taskId = taskId,
            agentRole = agentRole,
            latencyMs = latencyMs
        )
        dao.insert(entity)
        return entity
    }

    suspend fun forgetLastHour(sessionId: String = DEFAULT_SESSION): Int {
        val oneHourAgo = System.currentTimeMillis() - 3_600_000L
        return dao.deleteSince(sessionId, oneHourAgo)
    }

    suspend fun clearSession(sessionId: String = DEFAULT_SESSION) = dao.clearSession(sessionId)

    companion object {
        const val DEFAULT_SESSION = "primary-session"
    }
}

class ModelRegistryRepository(private val dao: ModelRegistryDao) {
    val models: Flow<List<RegisteredModelEntity>> = dao.observeModels()

    suspend fun ensureBuiltInBrainRegistered() {
        val existing = dao.getById(LilyPreferences.BUILTIN_BRAIN_ID)
        if (existing == null) {
            dao.upsert(
                RegisteredModelEntity(
                    id = LilyPreferences.BUILTIN_BRAIN_ID,
                    displayName = "Lily Built-in Hybrid Brain",
                    format = ModelFormat.BUILTIN.name,
                    localPath = "internal://builtin",
                    sizeBytes = 0L,
                    architecture = "deterministic-hybrid-v1",
                    quantization = "Native Kotlin",
                    contextLength = 8192,
                    chatTemplate = "lily-structured",
                    isLoaded = true,
                    isPrimary = dao.getPrimaryModel() == null,
                    compatibilityStatus = CompatibilityStatus.COMPATIBLE.name,
                    compatibilityNotes = "Always available offline. Handles commands, memory, and fallback responses.",
                    supportsGpu = false
                )
            )
        }
    }

    suspend fun getById(id: String): RegisteredModelEntity? = dao.getById(id)

    suspend fun getPrimary(): RegisteredModelEntity? = dao.getPrimaryModel()

    suspend fun upsert(model: RegisteredModelEntity) = dao.upsert(model)

    suspend fun setLoaded(id: String, loaded: Boolean) = dao.setLoaded(id, loaded)

    suspend fun clearAllLoadedExceptBuiltIn() {
        dao.clearAllLoaded()
        dao.setLoaded(LilyPreferences.BUILTIN_BRAIN_ID, true)
    }

    suspend fun activatePrimary(id: String) = dao.setPrimary(id)

    suspend fun updateCustomPrompt(id: String, prompt: String) = dao.updateCustomPrompt(id, prompt)

    suspend fun updateSpeedStats(id: String, tps: Float, latencyMs: Long) =
        dao.updateSpeedStats(id, tps, latencyMs)

    suspend fun removeModel(id: String) {
        if (id == LilyPreferences.BUILTIN_BRAIN_ID) return
        val wasPrimary = dao.getById(id)?.isPrimary == true
        dao.deleteById(id)
        if (wasPrimary) {
            dao.setPrimary(LilyPreferences.BUILTIN_BRAIN_ID)
        }
    }
}

class DiagnosticsRepository(private val dao: DiagnosticsDao) {
    val events: Flow<List<DiagnosticEventEntity>> = dao.observeEvents()

    suspend fun log(
        component: String,
        healthState: HealthState,
        summary: String,
        latencyMs: Long? = null,
        tokensPerSec: Float? = null,
        memoryMb: Int? = null
    ) {
        dao.insert(
            DiagnosticEventEntity(
                id = UUID.randomUUID().toString(),
                component = component,
                healthState = healthState.name,
                latencyMs = latencyMs,
                tokensPerSec = tokensPerSec,
                memoryMb = memoryMb,
                summary = summary
            )
        )
    }

    suspend fun clearAll() = dao.clearAll()
}

class SkillRepository(private val dao: SkillConfigDao) {
    val skills: Flow<List<SkillConfigEntity>> = dao.observeSkills()

    suspend fun seedBuiltInSkills() {
        val current = dao.getAllSnapshot().associateBy { it.id }
        val defaults = listOf(
            SkillConfigEntity(
                id = "skill.app_launcher",
                name = "App Launcher & Deep Links",
                description = "Launches installed Android apps and opens YouTube/web search intents quickly without Accessibility.",
                requiredPermissions = "Package Queries (no special permission)"
            ),
            SkillConfigEntity(
                id = "skill.reminders",
                name = "Reminders & Notifications",
                description = "Schedules local reminders and completion alerts respecting Quiet Hours.",
                requiredPermissions = "POST_NOTIFICATIONS"
            ),
            SkillConfigEntity(
                id = "skill.voice_chat",
                name = "Voice Conversation (STT & TTS)",
                description = "On-device priority speech recognition and offline-first sentence-chunked TTS.",
                requiredPermissions = "RECORD_AUDIO"
            ),
            SkillConfigEntity(
                id = "skill.wake_word",
                name = "Hey Lily Wake-Word Listener",
                description = "User-toggled foreground microphone listener with visible notification and instant stop.",
                requiredPermissions = "RECORD_AUDIO, FOREGROUND_SERVICE_MICROPHONE"
            ),
            SkillConfigEntity(
                id = "skill.memory_learning",
                name = "Contextual Memory & Learning",
                description = "Stores model-independent user-approved preferences, projects, and recurring workflows.",
                requiredPermissions = "Local Private Storage"
            ),
            SkillConfigEntity(
                id = "skill.screen_context",
                name = "Screen Context (Accessibility)",
                description = "Optional UI tree reading when explicitly enabled by the user in Android Accessibility Settings.",
                requiredPermissions = "BIND_ACCESSIBILITY_SERVICE (Optional)"
            ),
            SkillConfigEntity(
                id = "skill.background_planner",
                name = "Autonomous Goal Planner",
                description = "Decomposes multi-step goals into checkpointed WorkManager tasks with pause/cancel control.",
                requiredPermissions = "WorkManager Background Queue"
            )
        )
        for (skill in defaults) {
            if (!current.containsKey(skill.id)) {
                dao.upsert(skill)
            }
        }
    }

    suspend fun setSkillEnabled(id: String, enabled: Boolean) = dao.setEnabled(id, enabled)

    suspend fun isSkillEnabled(id: String): Boolean {
        return dao.getAllSnapshot().firstOrNull { it.id == id }?.isEnabled ?: true
    }
}
