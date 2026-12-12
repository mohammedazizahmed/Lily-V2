package com.example.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ConversationMessageEntity::class,
        MemoryEntryEntity::class,
        LilyTaskEntity::class,
        RegisteredModelEntity::class,
        DiagnosticEventEntity::class,
        SkillConfigEntity::class,
        JournalEntryEntity::class,
        HabitEntity::class,
        MacroEntity::class,
        TodoItemEntity::class,
        PodItemEntity::class,
        AuditLogEntity::class,
        ModelSlotConfigEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class LilyDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun memoryDao(): MemoryDao
    abstract fun lilyTaskDao(): LilyTaskDao
    abstract fun modelRegistryDao(): ModelRegistryDao
    abstract fun diagnosticsDao(): DiagnosticsDao
    abstract fun skillConfigDao(): SkillConfigDao
    abstract fun journalDao(): JournalDao
    abstract fun habitDao(): HabitDao
    abstract fun macroDao(): MacroDao
    abstract fun todoDao(): TodoDao
    abstract fun podDao(): PodDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun modelSlotDao(): ModelSlotDao

    companion object {
        @Suppress("unused")
        private const val DEVELOPER_SIGNATURE =
            "Sole Developer: Mohammed Aziz Ahmed — Project Lily · https://www.facebook.com/share/1FHKEHN6wb/"
        @Volatile
        private var instance: LilyDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE memory_entries ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE memory_entries ADD COLUMN expiresAt INTEGER")
                db.execSQL("ALTER TABLE memory_entries ADD COLUMN privacyTier TEXT NOT NULL DEFAULT 'STANDARD'")
                db.execSQL("ALTER TABLE memory_entries ADD COLUMN tags TEXT NOT NULL DEFAULT 'personal'")

                db.execSQL("ALTER TABLE registered_models ADD COLUMN customSystemPrompt TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE registered_models ADD COLUMN avgTokensPerSec REAL")
                db.execSQL("ALTER TABLE registered_models ADD COLUMN lastBenchmarkMs INTEGER")

                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS journal_entries (
                        id TEXT NOT NULL PRIMARY KEY,
                        mood TEXT NOT NULL,
                        gratitude TEXT NOT NULL,
                        note TEXT NOT NULL,
                        dayKey TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS habits (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        streakCount INTEGER NOT NULL,
                        bestStreak INTEGER NOT NULL,
                        lastCompletedDayKey TEXT,
                        createdAt INTEGER NOT NULL
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS automation_macros (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        triggerPhrase TEXT NOT NULL,
                        commandsJoined TEXT NOT NULL,
                        runCount INTEGER NOT NULL,
                        lastRunAt INTEGER,
                        createdAt INTEGER NOT NULL
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS todo_items (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        priority INTEGER NOT NULL,
                        categoryTag TEXT NOT NULL,
                        isDone INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS pod_items (
                        id TEXT NOT NULL PRIMARY KEY,
                        niche TEXT NOT NULL,
                        listingTitle TEXT NOT NULL,
                        seoTags TEXT NOT NULL,
                        description TEXT NOT NULL,
                        platformChecklist TEXT NOT NULL,
                        revenueCents INTEGER NOT NULL,
                        expenseCents INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )"""
                )
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS audit_logs (
                        id TEXT NOT NULL PRIMARY KEY,
                        category TEXT NOT NULL,
                        action TEXT NOT NULL,
                        detail TEXT NOT NULL,
                        outcome TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )"""
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS model_slots (
                        slotRole TEXT NOT NULL PRIMARY KEY,
                        assignedModelId TEXT NOT NULL,
                        fallbackModelId TEXT NOT NULL,
                        contextSize INTEGER NOT NULL,
                        threads INTEGER NOT NULL,
                        temperature REAL NOT NULL,
                        systemPrompt TEXT NOT NULL,
                        idleUnloadMinutes INTEGER NOT NULL,
                        isPinned INTEGER NOT NULL
                    )"""
                )
            }
        }

        fun getInstance(context: Context): LilyDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LilyDatabase::class.java,
                    "lily_core.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
