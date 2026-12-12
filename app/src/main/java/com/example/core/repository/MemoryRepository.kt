package com.example.core.repository

import com.example.core.data.db.MemoryDao
import com.example.core.data.db.MemoryEntryEntity
import com.example.core.model.MemoryCategory
import com.example.core.model.MemoryPrivacyTier
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class MemoryRepository(private val memoryDao: MemoryDao) {

    private val json = Json { prettyPrint = true }

    val memories: Flow<List<MemoryEntryEntity>> = memoryDao.observeAll()

    suspend fun saveOrConsolidateMemory(
        category: MemoryCategory,
        title: String,
        content: String,
        provenance: String,
        isApproved: Boolean,
        privacyTier: MemoryPrivacyTier = MemoryPrivacyTier.STANDARD,
        tags: String = "personal",
        isPinned: Boolean = false,
        expiresAt: Long? = null
    ): MemoryEntryEntity {
        val cleanTitle = title.trim().take(120)
        val cleanContent = content.trim()
        val existing = memoryDao.getAllSnapshot()

        val duplicate = existing.firstOrNull { entry ->
            normalize(entry.content) == normalize(cleanContent) ||
                (normalize(entry.title) == normalize(cleanTitle) && entry.category == category.name)
        }

        val target = if (duplicate != null) {
            duplicate.copy(
                title = cleanTitle.ifEmpty { duplicate.title },
                content = cleanContent,
                provenance = provenance,
                isApproved = duplicate.isApproved || isApproved,
                privacyTier = privacyTier.name,
                tags = tags.ifBlank { duplicate.tags },
                isPinned = duplicate.isPinned || isPinned,
                expiresAt = expiresAt ?: duplicate.expiresAt,
                updatedAt = System.currentTimeMillis()
            )
        } else {
            MemoryEntryEntity(
                id = UUID.randomUUID().toString(),
                category = category.name,
                title = cleanTitle.ifEmpty { category.label },
                content = cleanContent,
                provenance = provenance,
                isApproved = isApproved,
                isPinned = isPinned,
                expiresAt = expiresAt,
                privacyTier = privacyTier.name,
                tags = tags.ifBlank { "personal" }
            )
        }

        memoryDao.upsert(target)
        return target
    }

    suspend fun retrieveRelevantMemories(query: String, limit: Int = 5): List<MemoryEntryEntity> {
        memoryDao.deleteExpired(System.currentTimeMillis())
        val approved = memoryDao.getApprovedStandardMemories()
        if (approved.isEmpty()) return emptyList()

        val tokens = tokenize(query)
        if (tokens.isEmpty()) return approved.take(limit)

        val scored = approved.map { entry ->
            val hay = tokenize("${entry.title} ${entry.content} ${entry.category} ${entry.tags}")
            val overlap = tokens.count { it in hay }
            val prefBoost = if (entry.category == MemoryCategory.PREFERENCE.name) 1 else 0
            val pinBoost = if (entry.isPinned) 2 else 0
            entry to (overlap * 3 + prefBoost + pinBoost)
        }

        return scored
            .sortedWith(compareByDescending<Pair<MemoryEntryEntity, Int>> { it.second }.thenByDescending { it.first.updatedAt })
            .filter { it.second > 0 || it.first.isPinned || it.first.category == MemoryCategory.PREFERENCE.name }
            .take(limit)
            .map { it.first }
    }

    suspend fun searchAllNotesAndMemories(query: String, includeVault: Boolean): List<MemoryEntryEntity> {
        val tokens = tokenize(query)
        return memoryDao.getAllSnapshot()
            .filter { it.isApproved }
            .filter { includeVault || it.privacyTier != MemoryPrivacyTier.VAULT.name }
            .filter { entry ->
                if (tokens.isEmpty()) true else {
                    val hay = "${entry.title} ${entry.content} ${entry.tags}".lowercase()
                    tokens.any { it in hay }
                }
            }
            .take(8)
    }

    suspend fun setPinned(id: String, pinned: Boolean) = memoryDao.setPinned(id, pinned)

    suspend fun approveMemory(id: String) = memoryDao.approve(id)

    suspend fun forgetLastHour(): Int {
        val oneHourAgo = System.currentTimeMillis() - 3_600_000L
        return memoryDao.deleteUnpinnedSince(oneHourAgo)
    }

    suspend fun pruneExpired(): Int = memoryDao.deleteExpired(System.currentTimeMillis())

    suspend fun deleteMemory(id: String) = memoryDao.deleteById(id)

    suspend fun clearAll() = memoryDao.deleteAll()

    suspend fun exportMemoriesJson(): String {
        val all = memoryDao.getAllSnapshot()
        return json.encodeToString(all)
    }

    private fun normalize(text: String): String =
        text.lowercase().replace(Regex("\\s+"), " ").trim()

    private fun tokenize(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }
            .toSet()

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
