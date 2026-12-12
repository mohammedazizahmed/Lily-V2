package com.example.core.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "conversation_messages")
data class ConversationMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val brainIdUsed: String,
    val taskId: String? = null,
    val agentRole: String? = null,
    val latencyMs: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "memory_entries")
data class MemoryEntryEntity(
    @PrimaryKey val id: String,
    val category: String,
    val title: String,
    val content: String,
    val provenance: String,
    val isApproved: Boolean = true,
    val confidence: Float = 1.0f,
    val isPinned: Boolean = false,
    val expiresAt: Long? = null,
    val privacyTier: String = "STANDARD",
    val tags: String = "personal",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "lily_tasks")
data class LilyTaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val goal: String,
    val autonomyLevel: String,
    val state: String,
    val priority: Int = 5,
    val progressPercent: Int = 0,
    val checkpointJson: String = "{}",
    val resultSummary: String? = null,
    val errorMessage: String? = null,
    val deadlineAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "registered_models")
data class RegisteredModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val format: String,
    val localPath: String,
    val sizeBytes: Long,
    val architecture: String,
    val quantization: String,
    val contextLength: Int,
    val chatTemplate: String,
    val isLoaded: Boolean = false,
    val isPrimary: Boolean = false,
    val compatibilityStatus: String,
    val compatibilityNotes: String,
    val supportsGpu: Boolean = false,
    val customSystemPrompt: String = "",
    val avgTokensPerSec: Float? = null,
    val lastBenchmarkMs: Long? = null,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "diagnostic_events")
data class DiagnosticEventEntity(
    @PrimaryKey val id: String,
    val component: String,
    val healthState: String,
    val latencyMs: Long? = null,
    val tokensPerSec: Float? = null,
    val memoryMb: Int? = null,
    val summary: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "skill_configs")
data class SkillConfigEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val requiredPermissions: String,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = true,
    val version: String = "1.0.0"
)

@Entity(tableName = "journal_entries")
data class JournalEntryEntity(
    @PrimaryKey val id: String,
    val mood: String,
    val gratitude: String,
    val note: String,
    val dayKey: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String,
    val name: String,
    val streakCount: Int = 0,
    val bestStreak: Int = 0,
    val lastCompletedDayKey: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "automation_macros")
data class MacroEntity(
    @PrimaryKey val id: String,
    val name: String,
    val triggerPhrase: String,
    val commandsJoined: String,
    val runCount: Int = 0,
    val lastRunAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "todo_items")
data class TodoItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    val priority: Int = 2,
    val categoryTag: String = "personal",
    val isDone: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "pod_items")
data class PodItemEntity(
    @PrimaryKey val id: String,
    val niche: String,
    val listingTitle: String,
    val seoTags: String,
    val description: String,
    val platformChecklist: String,
    val revenueCents: Long = 0L,
    val expenseCents: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val category: String,
    val action: String,
    val detail: String,
    val outcome: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "model_slots")
data class ModelSlotConfigEntity(
    @PrimaryKey val slotRole: String,
    val assignedModelId: String,
    val fallbackModelId: String,
    val contextSize: Int = 4096,
    val threads: Int = 4,
    val temperature: Float = 0.7f,
    val systemPrompt: String = "",
    val idleUnloadMinutes: Int = 10,
    val isPinned: Boolean = false
)

@Suppress("unused")
private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
