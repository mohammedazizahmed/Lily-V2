package com.example.core.repository

import com.example.core.data.db.AuditLogDao
import com.example.core.data.db.AuditLogEntity
import com.example.core.data.db.HabitDao
import com.example.core.data.db.HabitEntity
import com.example.core.data.db.JournalDao
import com.example.core.data.db.JournalEntryEntity
import com.example.core.data.db.MacroDao
import com.example.core.data.db.MacroEntity
import com.example.core.data.db.PodDao
import com.example.core.data.db.PodItemEntity
import com.example.core.data.db.TodoDao
import com.example.core.data.db.TodoItemEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

class JournalRepository(private val dao: JournalDao) {
    val entries: Flow<List<JournalEntryEntity>> = dao.observeAll()

    suspend fun addCheckIn(mood: String, gratitude: String, note: String) {
        val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        dao.upsert(
            JournalEntryEntity(
                id = UUID.randomUUID().toString(),
                mood = mood.trim().ifEmpty { "Calm" },
                gratitude = gratitude.trim(),
                note = note.trim(),
                dayKey = dayKey
            )
        )
    }

    suspend fun searchNotes(query: String): List<JournalEntryEntity> {
        val all = dao.getAllSnapshot()
        val tokens = query.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return all.take(5)
        return all.filter { entry ->
            val hay = "${entry.mood} ${entry.gratitude} ${entry.note} ${entry.dayKey}".lowercase()
            tokens.any { it in hay }
        }.take(6)
    }

    suspend fun delete(id: String) = dao.deleteById(id)
}

class HabitRepository(private val dao: HabitDao) {
    val habits: Flow<List<HabitEntity>> = dao.observeAll()

    suspend fun addHabit(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        dao.upsert(HabitEntity(id = UUID.randomUUID().toString(), name = clean))
    }

    suspend fun markCompletedToday(id: String) {
        val habit = dao.getById(id) ?: return
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayKey = fmt.format(Date())
        if (habit.lastCompletedDayKey == todayKey) return

        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayKey = fmt.format(cal.time)
        val nextStreak = if (habit.lastCompletedDayKey == yesterdayKey) habit.streakCount + 1 else 1
        dao.upsert(
            habit.copy(
                streakCount = nextStreak,
                bestStreak = maxOf(habit.bestStreak, nextStreak),
                lastCompletedDayKey = todayKey
            )
        )
    }

    suspend fun delete(id: String) = dao.deleteById(id)
}

class MacroRepository(private val dao: MacroDao) {
    val macros: Flow<List<MacroEntity>> = dao.observeAll()

    suspend fun seedDefaultsIfEmpty() {
        if (dao.getAllSnapshot().isNotEmpty()) return
        dao.upsert(
            MacroEntity(
                id = "macro_morning",
                name = "Morning Brief",
                triggerPhrase = "morning brief",
                commandsJoined = "What is the time\nRemember that morning focus starts now"
            )
        )
        dao.upsert(
            MacroEntity(
                id = "macro_yt_ai",
                name = "YouTube AI Research",
                triggerPhrase = "open ai research",
                commandsJoined = "Open YouTube and search for local AI on Android"
            )
        )
    }

    suspend fun saveMacro(name: String, triggerPhrase: String, commandsJoined: String) {
        dao.upsert(
            MacroEntity(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                triggerPhrase = triggerPhrase.trim().lowercase(),
                commandsJoined = commandsJoined.trim()
            )
        )
    }

    suspend fun findByTrigger(input: String): MacroEntity? {
        val lower = input.trim().lowercase()
        return dao.getAllSnapshot().firstOrNull {
            lower == it.triggerPhrase || lower == "run macro ${it.name.lowercase()}" || lower == "run ${it.triggerPhrase}"
        }
    }

    suspend fun recordRun(macro: MacroEntity) {
        dao.upsert(macro.copy(runCount = macro.runCount + 1, lastRunAt = System.currentTimeMillis()))
    }

    suspend fun delete(id: String) = dao.deleteById(id)
}

class TodoRepository(private val dao: TodoDao) {
    val todos: Flow<List<TodoItemEntity>> = dao.observeAll()

    suspend fun addTodo(title: String, priority: Int = 2, tag: String = "personal") {
        val clean = title.trim()
        if (clean.isEmpty()) return
        dao.upsert(
            TodoItemEntity(
                id = UUID.randomUUID().toString(),
                title = clean,
                priority = priority.coerceIn(1, 3),
                categoryTag = tag.trim().ifEmpty { "personal" }
            )
        )
    }

    suspend fun setDone(id: String, done: Boolean) = dao.setDone(id, done)
    suspend fun delete(id: String) = dao.deleteById(id)
}

class PodRepository(private val dao: PodDao) {
    val items: Flow<List<PodItemEntity>> = dao.observeAll()

    suspend fun generateAndSaveDraft(niche: String, revenueDollars: Double = 0.0, expenseDollars: Double = 0.0) {
        val cleanNiche = niche.trim().ifEmpty { "Minimalist Developer Apparel" }
        val title = "$cleanNiche — Retro Botanical Graphic Tee & Hoodie"
        val tags = listOf(
            cleanNiche.lowercase(),
            "${cleanNiche.lowercase()} gift",
            "aesthetic graphic",
            "print on demand",
            "minimalist apparel",
            "everyday style"
        ).joinToString(", ")
        val desc = "Clean vector-friendly artwork tailored for $cleanNiche enthusiasts. " +
            "Designed for high contrast on dark and neutral garments with zero paid tool dependencies."
        dao.upsert(
            PodItemEntity(
                id = UUID.randomUUID().toString(),
                niche = cleanNiche,
                listingTitle = title,
                seoTags = tags,
                description = desc,
                platformChecklist = "Redbubble:Pending | Merch:Pending | Etsy:Pending",
                revenueCents = (revenueDollars * 100).toLong(),
                expenseCents = (expenseDollars * 100).toLong()
            )
        )
    }

    suspend fun togglePlatformUploaded(item: PodItemEntity, platform: String) {
        val parts = item.platformChecklist.split("|").map { it.trim() }.map { entry ->
            if (entry.startsWith("$platform:", ignoreCase = true)) {
                val next = if (entry.endsWith("Done")) "Pending" else "Done"
                "$platform:$next"
            } else entry
        }
        dao.upsert(item.copy(platformChecklist = parts.joinToString(" | "), updatedAt = System.currentTimeMillis()))
    }

    suspend fun updateFinancials(item: PodItemEntity, revenueDollars: Double, expenseDollars: Double) {
        dao.upsert(
            item.copy(
                revenueCents = (revenueDollars * 100).toLong().coerceAtLeast(0L),
                expenseCents = (expenseDollars * 100).toLong().coerceAtLeast(0L),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun delete(id: String) = dao.deleteById(id)
}

class AuditRepository(private val dao: AuditLogDao) {
    private val json = Json { prettyPrint = true }
    val logs: Flow<List<AuditLogEntity>> = dao.observeAll()

    suspend fun record(category: String, action: String, detail: String, outcome: String = "ALLOWED") {
        dao.insert(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                category = category,
                action = action,
                detail = detail.take(240),
                outcome = outcome
            )
        )
    }

    suspend fun exportJson(): String = json.encodeToString(dao.getAllSnapshot())
    suspend fun clearAll() = dao.clearAll()
}
