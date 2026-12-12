package com.example.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversation_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeMessages(sessionId: String): Flow<List<ConversationMessageEntity>>

    @Query("SELECT * FROM conversation_messages WHERE sessionId = :sessionId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessages(sessionId: String, limit: Int): List<ConversationMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ConversationMessageEntity)

    @Query("DELETE FROM conversation_messages WHERE sessionId = :sessionId AND timestamp >= :sinceTimestamp")
    suspend fun deleteSince(sessionId: String, sinceTimestamp: Long): Int

    @Query("DELETE FROM conversation_messages WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: String)

    @Query("DELETE FROM conversation_messages")
    suspend fun deleteAll()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_entries ORDER BY isPinned DESC, isApproved ASC, updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntryEntity>>

    @Query("SELECT * FROM memory_entries WHERE isApproved = 1 AND privacyTier != 'VAULT' ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getApprovedStandardMemories(): List<MemoryEntryEntity>

    @Query("SELECT * FROM memory_entries")
    suspend fun getAllSnapshot(): List<MemoryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: MemoryEntryEntity)

    @Query("UPDATE memory_entries SET isApproved = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun approve(id: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE memory_entries SET isPinned = :pinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM memory_entries WHERE expiresAt IS NOT NULL AND expiresAt <= :now AND isPinned = 0")
    suspend fun deleteExpired(now: Long): Int

    @Query("DELETE FROM memory_entries WHERE createdAt >= :sinceTimestamp AND isPinned = 0")
    suspend fun deleteUnpinnedSince(sinceTimestamp: Long): Int

    @Query("DELETE FROM memory_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM memory_entries")
    suspend fun deleteAll()
}

@Dao
interface LilyTaskDao {
    @Query("SELECT * FROM lily_tasks ORDER BY createdAt DESC")
    fun observeAllTasks(): Flow<List<LilyTaskEntity>>

    @Query("SELECT * FROM lily_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LilyTaskEntity?

    @Query("SELECT * FROM lily_tasks WHERE state IN ('QUEUED', 'PLANNING', 'RUNNING', 'WAITING_PERMISSION')")
    suspend fun getActiveTasks(): List<LilyTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: LilyTaskEntity)

    @Update
    suspend fun update(task: LilyTaskEntity)

    @Query("DELETE FROM lily_tasks WHERE state IN ('COMPLETED', 'FAILED', 'CANCELLED', 'TIMED_OUT')")
    suspend fun clearFinished()

    @Query("DELETE FROM lily_tasks")
    suspend fun deleteAll()
}

@Dao
interface ModelRegistryDao {
    @Query("SELECT * FROM registered_models ORDER BY isPrimary DESC, addedAt ASC")
    fun observeModels(): Flow<List<RegisteredModelEntity>>

    @Query("SELECT * FROM registered_models WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RegisteredModelEntity?

    @Query("SELECT * FROM registered_models WHERE isPrimary = 1 LIMIT 1")
    suspend fun getPrimaryModel(): RegisteredModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: RegisteredModelEntity)

    @Query("UPDATE registered_models SET isPrimary = CASE WHEN id = :id THEN 1 ELSE 0 END")
    suspend fun setPrimary(id: String)

    @Query("UPDATE registered_models SET isLoaded = :loaded WHERE id = :id")
    suspend fun setLoaded(id: String, loaded: Boolean)

    @Query("UPDATE registered_models SET isLoaded = 0")
    suspend fun clearAllLoaded()

    @Query("UPDATE registered_models SET customSystemPrompt = :prompt WHERE id = :id")
    suspend fun updateCustomPrompt(id: String, prompt: String)

    @Query("UPDATE registered_models SET avgTokensPerSec = :tps, lastBenchmarkMs = :latencyMs WHERE id = :id")
    suspend fun updateSpeedStats(id: String, tps: Float, latencyMs: Long)

    @Query("DELETE FROM registered_models WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DiagnosticsDao {
    @Query("SELECT * FROM diagnostic_events ORDER BY timestamp DESC LIMIT 120")
    fun observeEvents(): Flow<List<DiagnosticEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: DiagnosticEventEntity)

    @Query("DELETE FROM diagnostic_events")
    suspend fun clearAll()
}

@Dao
interface SkillConfigDao {
    @Query("SELECT * FROM skill_configs ORDER BY isBuiltIn DESC, name ASC")
    fun observeSkills(): Flow<List<SkillConfigEntity>>

    @Query("SELECT * FROM skill_configs")
    suspend fun getAllSnapshot(): List<SkillConfigEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(skill: SkillConfigEntity)

    @Query("UPDATE skill_configs SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries ORDER BY createdAt DESC")
    suspend fun getAllSnapshot(): List<JournalEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: JournalEntryEntity)

    @Query("DELETE FROM journal_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM journal_entries")
    suspend fun deleteAll()
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): HabitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(habit: HabitEntity)

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM habits")
    suspend fun deleteAll()
}

@Dao
interface MacroDao {
    @Query("SELECT * FROM automation_macros ORDER BY runCount DESC, createdAt DESC")
    fun observeAll(): Flow<List<MacroEntity>>

    @Query("SELECT * FROM automation_macros")
    suspend fun getAllSnapshot(): List<MacroEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(macro: MacroEntity)

    @Query("DELETE FROM automation_macros WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM automation_macros")
    suspend fun deleteAll()
}

@Dao
interface TodoDao {
    @Query("SELECT * FROM todo_items ORDER BY isDone ASC, priority ASC, createdAt DESC")
    fun observeAll(): Flow<List<TodoItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: TodoItemEntity)

    @Query("UPDATE todo_items SET isDone = :done WHERE id = :id")
    suspend fun setDone(id: String, done: Boolean)

    @Query("DELETE FROM todo_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM todo_items")
    suspend fun deleteAll()
}

@Dao
interface PodDao {
    @Query("SELECT * FROM pod_items ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<PodItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PodItemEntity)

    @Query("DELETE FROM pod_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM pod_items")
    suspend fun deleteAll()
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeAll(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC")
    suspend fun getAllSnapshot(): List<AuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: AuditLogEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()
}

@Dao
interface ModelSlotDao {
    @Query("SELECT * FROM model_slots ORDER BY slotRole ASC")
    fun observeAll(): Flow<List<ModelSlotConfigEntity>>

    @Query("SELECT * FROM model_slots")
    suspend fun getAllSnapshot(): List<ModelSlotConfigEntity>

    @Query("SELECT * FROM model_slots WHERE slotRole = :role LIMIT 1")
    suspend fun getByRole(role: String): ModelSlotConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(slot: ModelSlotConfigEntity)
}
