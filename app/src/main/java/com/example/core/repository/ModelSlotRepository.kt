package com.example.core.repository

import com.example.core.data.db.ModelSlotConfigEntity
import com.example.core.data.db.ModelSlotDao
import com.example.core.data.db.RegisteredModelEntity
import com.example.core.model.CompatibilityStatus
import com.example.core.model.LilyPreferences
import com.example.core.model.ModelSlotRole
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class LilyProfileBundle(
    val version: String = "1.2.0",
    val preferences: LilyPreferences,
    val slots: List<ModelSlotConfigEntity>
)

class ModelSlotRepository(private val dao: ModelSlotDao) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    val slots: Flow<List<ModelSlotConfigEntity>> = dao.observeAll()

    suspend fun seedDefaultsIfEmpty() {
        val current = dao.getAllSnapshot().associateBy { it.slotRole }
        for (role in ModelSlotRole.entries) {
            if (!current.containsKey(role.name)) {
                dao.upsert(
                    ModelSlotConfigEntity(
                        slotRole = role.name,
                        assignedModelId = LilyPreferences.BUILTIN_BRAIN_ID,
                        fallbackModelId = LilyPreferences.BUILTIN_BRAIN_ID,
                        contextSize = role.defaultContext,
                        threads = 4,
                        temperature = role.defaultTemp
                    )
                )
            }
        }
    }

    suspend fun upsertSlot(slot: ModelSlotConfigEntity) = dao.upsert(slot)

    suspend fun getSlot(role: ModelSlotRole): ModelSlotConfigEntity? = dao.getByRole(role.name)

    suspend fun getAllSnapshot(): List<ModelSlotConfigEntity> = dao.getAllSnapshot()

    suspend fun syncPrimaryBrainToUnpinnedSlots(primaryModelId: String) {
        seedDefaultsIfEmpty()
        val inferenceRoles = setOf(
            ModelSlotRole.CHAT.name,
            ModelSlotRole.REASONING.name,
            ModelSlotRole.CODING.name,
            ModelSlotRole.TRANSLATION.name
        )
        val current = dao.getAllSnapshot()
        for (slot in current) {
            if (!slot.isPinned && slot.slotRole in inferenceRoles) {
                dao.upsert(slot.copy(assignedModelId = primaryModelId))
            }
        }
    }

    suspend fun clearRemovedModelFromSlots(removedModelId: String) {
        val current = dao.getAllSnapshot()
        for (slot in current) {
            val newAssigned = if (slot.assignedModelId == removedModelId) LilyPreferences.BUILTIN_BRAIN_ID else slot.assignedModelId
            val newFallback = if (slot.fallbackModelId == removedModelId) LilyPreferences.BUILTIN_BRAIN_ID else slot.fallbackModelId
            if (newAssigned != slot.assignedModelId || newFallback != slot.fallbackModelId) {
                dao.upsert(slot.copy(assignedModelId = newAssigned, fallbackModelId = newFallback))
            }
        }
    }

    suspend fun applySmartCombo(comboId: String, registeredModels: List<RegisteredModelEntity>): String {
        val compatibleLocal = registeredModels
            .filter { it.id != LilyPreferences.BUILTIN_BRAIN_ID && it.compatibilityStatus == CompatibilityStatus.COMPATIBLE.name }
            .sortedBy { it.sizeBytes }

        val smallModel = compatibleLocal.firstOrNull()?.id ?: LilyPreferences.BUILTIN_BRAIN_ID
        val largeModel = compatibleLocal.lastOrNull()?.id ?: LilyPreferences.BUILTIN_BRAIN_ID

        return when (comboId) {
            "voice_call" -> {
                dao.upsert(
                    ModelSlotConfigEntity(
                        slotRole = ModelSlotRole.CHAT.name,
                        assignedModelId = smallModel,
                        fallbackModelId = LilyPreferences.BUILTIN_BRAIN_ID,
                        contextSize = 2048,
                        threads = 4,
                        temperature = 0.5f,
                        isPinned = true
                    )
                )
                "Applied \"Voice Call Mode\" combo (fast model pinned to Chat slot with 2048 ctx)."
            }
            "planning_coding" -> {
                dao.upsert(
                    ModelSlotConfigEntity(
                        slotRole = ModelSlotRole.REASONING.name,
                        assignedModelId = largeModel,
                        fallbackModelId = LilyPreferences.BUILTIN_BRAIN_ID,
                        contextSize = 8192,
                        threads = 4,
                        temperature = 0.35f
                    )
                )
                dao.upsert(
                    ModelSlotConfigEntity(
                        slotRole = ModelSlotRole.CODING.name,
                        assignedModelId = largeModel,
                        fallbackModelId = LilyPreferences.BUILTIN_BRAIN_ID,
                        contextSize = 4096,
                        threads = 4,
                        temperature = 0.25f
                    )
                )
                "Applied \"Planning & Coding\" combo (best available model in Reasoning & Coding slots)."
            }
            else -> {
                seedDefaultsIfEmpty()
                "8 GB RAM Wizard configured safe defaults for Snapdragon 685 (~2.5 GB model ceiling + Built-in fallback)."
            }
        }
    }

    suspend fun exportProfileBundle(prefs: LilyPreferences): String {
        val bundle = LilyProfileBundle(
            preferences = prefs,
            slots = dao.getAllSnapshot()
        )
        return json.encodeToString(bundle)
    }

    companion object {
        fun estimateRuntimeRamMb(sizeBytes: Long): Long {
            if (sizeBytes <= 0L) return 48L
            val fileMb = sizeBytes / (1024L * 1024L)
            return ((fileMb * 1.25).toLong() + 180L).coerceAtLeast(160L)
        }
    }
}
