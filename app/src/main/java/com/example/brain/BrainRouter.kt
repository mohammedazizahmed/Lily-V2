package com.example.brain

import com.example.core.data.db.RegisteredModelEntity
import com.example.core.data.prefs.LilyPreferencesRepository
import com.example.core.model.CompatibilityStatus
import com.example.core.model.HealthState
import com.example.core.model.LilyPreferences
import com.example.core.model.ModelFormat
import com.example.core.model.ModelSlotRole
import com.example.core.model.SamplingSettings
import com.example.core.repository.DiagnosticsRepository
import com.example.core.repository.ModelRegistryRepository
import com.example.core.repository.ModelSlotRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import java.io.File

data class AbCompareResult(
    val prompt: String,
    val modelAName: String,
    val replyA: String,
    val latencyAMs: Long,
    val tpsA: Float?,
    val modelBName: String,
    val replyB: String,
    val latencyBMs: Long,
    val tpsB: Float?
)

/**
 * Coordinates interchangeable Brain providers, role-based auto-routing across slots,
 * load/unload lifecycle, sequential A/B comparisons, benchmarks, and Built-in fallback.
 */
class BrainRouter(
    val builtInBrain: BuiltInDeterministicBrain,
    val liteRtAdapter: LiteRtLmBrainAdapter,
    private val modelRegistry: ModelRegistryRepository,
    private val modelSlotRepo: ModelSlotRepository,
    private val prefsRepo: LilyPreferencesRepository,
    private val diagnostics: DiagnosticsRepository
) {
    @Suppress("unused")
    private val soleDeveloperProvenance = com.example.core.model.DeveloperProvenance.SOLE_DEVELOPER_SIGNATURE

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }

    suspend fun initializePrimaryBrainOnStartup() {
        modelRegistry.ensureBuiltInBrainRegistered()
        modelSlotRepo.seedDefaultsIfEmpty()
        modelRegistry.clearAllLoadedExceptBuiltIn()

        val prefs = prefsRepo.preferences.first()
        val targetId = prefs.activeBrainId
        if (targetId == LilyPreferences.BUILTIN_BRAIN_ID) {
            modelRegistry.activatePrimary(LilyPreferences.BUILTIN_BRAIN_ID)
            diagnostics.log("BRAIN_ENGINE", HealthState.HEALTHY, "Built-in Hybrid Brain active offline.")
            return
        }

        val model = modelRegistry.getById(targetId)
        if (model == null || model.format != ModelFormat.LITERT_LM.name || !File(model.localPath).exists()) {
            recoverToBuiltIn("Saved primary brain ($targetId) missing or incompatible; restored Built-in Brain.")
            return
        }

        val loadResult = loadModel(model.id, preferGpu = false)
        if (loadResult.isFailure) {
            recoverToBuiltIn("Failed to reload primary brain on startup: ${loadResult.exceptionOrNull()?.message}")
        } else {
            modelSlotRepo.syncPrimaryBrainToUnpinnedSlots(model.id)
        }
    }

    suspend fun selectBrainForPrompt(
        prompt: String,
        isVoiceMode: Boolean,
        prefs: LilyPreferences,
        manualOverrideId: String? = null
    ): Pair<String, ModelSlotRole> {
        if (!manualOverrideId.isNullOrBlank()) {
            if (manualOverrideId != LilyPreferences.BUILTIN_BRAIN_ID &&
                (!liteRtAdapter.isReady() || liteRtAdapter.id != manualOverrideId)
            ) {
                loadModel(manualOverrideId, preferGpu = false)
            }
            return manualOverrideId to ModelSlotRole.CHAT
        }
        val lower = prompt.lowercase()
        val role = when {
            isVoiceMode -> ModelSlotRole.CHAT
            lower.contains("plan") || lower.contains("analyze") || lower.contains("reason") || lower.contains("strategy") ->
                ModelSlotRole.REASONING
            lower.contains("kotlin") || lower.contains("python") || lower.contains("code") || lower.contains("bug") || lower.contains("regex") ->
                ModelSlotRole.CODING
            lower.contains("translate") || lower.contains("bengali") || lower.contains("bangla") ->
                ModelSlotRole.TRANSLATION
            else -> ModelSlotRole.CHAT
        }

        val slot = modelSlotRepo.getSlot(role)
        val slotAssigned = slot?.assignedModelId?.takeIf { it.isNotBlank() }
        val rawCandidateId = when {
            !prefs.autoModelRoutingEnabled -> prefs.activeBrainId
            slot == null -> prefs.activeBrainId
            !slot.isPinned && slotAssigned == LilyPreferences.BUILTIN_BRAIN_ID &&
                prefs.activeBrainId != LilyPreferences.BUILTIN_BRAIN_ID -> prefs.activeBrainId
            slotAssigned != null -> slotAssigned
            else -> prefs.activeBrainId
        }
        val candidateId = if (
            rawCandidateId == LilyPreferences.BUILTIN_BRAIN_ID &&
            liteRtAdapter.isReady() &&
            !(slot?.isPinned == true && slot.assignedModelId == LilyPreferences.BUILTIN_BRAIN_ID)
        ) {
            prefs.activeBrainId.takeIf { it != LilyPreferences.BUILTIN_BRAIN_ID } ?: liteRtAdapter.id
        } else {
            rawCandidateId
        }
        if (candidateId == LilyPreferences.BUILTIN_BRAIN_ID) {
            return LilyPreferences.BUILTIN_BRAIN_ID to role
        }
        val candidateModel = modelRegistry.getById(candidateId)
        if (candidateModel != null && candidateModel.compatibilityStatus == CompatibilityStatus.COMPATIBLE.name) {
            if (!liteRtAdapter.isReady() || liteRtAdapter.id != candidateModel.id) {
                loadModel(candidateModel.id, preferGpu = false, activateAsPrimary = false)
            }
            if (liteRtAdapter.isReady() && liteRtAdapter.id == candidateModel.id) {
                return candidateModel.id to role
            }
            return candidateModel.id to role
        }
        val fallbackId = slot?.fallbackModelId?.takeIf { it.isNotBlank() } ?: LilyPreferences.BUILTIN_BRAIN_ID
        return fallbackId to role
    }

    suspend fun loadModel(
        modelId: String,
        preferGpu: Boolean = false,
        activateAsPrimary: Boolean = true
    ): Result<String> {
        if (modelId == LilyPreferences.BUILTIN_BRAIN_ID) {
            return Result.success("Built-in Brain is always loaded.")
        }
        val model = modelRegistry.getById(modelId)
            ?: return Result.failure(IllegalArgumentException("Model not found in registry."))

        if (model.compatibilityStatus != CompatibilityStatus.COMPATIBLE.name || model.format != ModelFormat.LITERT_LM.name) {
            val reason = "Model format ${model.format} (${model.compatibilityStatus}) cannot execute on LiteRT-LM runtime."
            diagnostics.log("BRAIN_ENGINE", HealthState.DEGRADED, reason)
            return Result.failure(IllegalStateException(reason))
        }

        val startMs = System.currentTimeMillis()
        val result = liteRtAdapter.loadModel(
            modelId = model.id,
            modelDisplayName = model.displayName,
            modelPath = model.localPath,
            preferGpu = preferGpu && model.supportsGpu
        )

        return if (result.isSuccess) {
            modelRegistry.clearAllLoadedExceptBuiltIn()
            modelRegistry.setLoaded(model.id, true)
            if (activateAsPrimary) {
                modelRegistry.activatePrimary(model.id)
                prefsRepo.setActiveBrainId(model.id)
                modelSlotRepo.syncPrimaryBrainToUnpinnedSlots(model.id)
            }
            val elapsed = System.currentTimeMillis() - startMs
            diagnostics.log(
                "BRAIN_ENGINE",
                HealthState.HEALTHY,
                "Loaded ${model.displayName} (${result.getOrNull()}).",
                latencyMs = elapsed
            )
            result
        } else {
            modelRegistry.setLoaded(model.id, false)
            val msg = result.exceptionOrNull()?.message ?: "Unknown load error"
            diagnostics.log("BRAIN_ENGINE", HealthState.FAILED, "Failed loading ${model.displayName}: $msg")
            result
        }
    }

    suspend fun unloadModel(modelId: String) {
        if (modelId == LilyPreferences.BUILTIN_BRAIN_ID) return
        if (liteRtAdapter.id == modelId) {
            liteRtAdapter.unloadModel()
        }
        modelRegistry.setLoaded(modelId, false)
        val primary = modelRegistry.getPrimary()
        if (primary?.id == modelId) {
            recoverToBuiltIn("Active primary model was unloaded; switched safely to Built-in Brain.")
        } else {
            diagnostics.log("BRAIN_ENGINE", HealthState.HEALTHY, "Unloaded model $modelId.")
        }
    }

    suspend fun activatePrimaryBrain(modelId: String): Result<Unit> {
        if (modelId == LilyPreferences.BUILTIN_BRAIN_ID) {
            liteRtAdapter.unloadModel()
            modelRegistry.clearAllLoadedExceptBuiltIn()
            modelRegistry.activatePrimary(LilyPreferences.BUILTIN_BRAIN_ID)
            prefsRepo.setActiveBrainId(LilyPreferences.BUILTIN_BRAIN_ID)
            modelSlotRepo.syncPrimaryBrainToUnpinnedSlots(LilyPreferences.BUILTIN_BRAIN_ID)
            diagnostics.log("BRAIN_ENGINE", HealthState.HEALTHY, "Primary brain set to Built-in Hybrid Brain.")
            return Result.success(Unit)
        }

        val model = modelRegistry.getById(modelId)
            ?: return Result.failure(IllegalArgumentException("Model not found."))

        if (!model.isLoaded || !liteRtAdapter.isReady() || liteRtAdapter.id != model.id) {
            val loaded = loadModel(model.id, preferGpu = false, activateAsPrimary = true)
            if (loaded.isFailure) {
                return Result.failure(loaded.exceptionOrNull() ?: IllegalStateException("Load failed"))
            }
        } else {
            modelRegistry.activatePrimary(model.id)
            prefsRepo.setActiveBrainId(model.id)
            modelSlotRepo.syncPrimaryBrainToUnpinnedSlots(model.id)
        }

        diagnostics.log("BRAIN_ENGINE", HealthState.HEALTHY, "Activated ${model.displayName} as primary brain.")
        return Result.success(Unit)
    }

    suspend fun runModelBenchmark(modelId: String): Result<Pair<Float, Long>> {
        val model = modelRegistry.getById(modelId) ?: return Result.failure(IllegalArgumentException("Model not found."))
        if (modelId != LilyPreferences.BUILTIN_BRAIN_ID && (!liteRtAdapter.isReady() || liteRtAdapter.id != modelId)) {
            val load = loadModel(modelId, preferGpu = false, activateAsPrimary = false)
            if (load.isFailure) return Result.failure(load.exceptionOrNull() ?: IllegalStateException("Load failed"))
        }

        val req = BrainRequest(
            userInput = "Summarize three benefits of offline privacy-first AI on mobile in 3 short bullet points.",
            recentHistory = emptyList(),
            relevantMemories = emptyList(),
            systemInstruction = "Be concise.",
            sampling = SamplingSettings(temperature = 0.2f, maxTokens = 96)
        )
        var latency = 0L
        var tps = 0f
        var error: String? = null
        streamWithFallback(req, modelId).collect { ev ->
            when (ev) {
                is BrainStreamEvent.Completed -> {
                    latency = ev.latencyMs.coerceAtLeast(1L)
                    tps = ev.tokensPerSec ?: (ev.finalText.length / 4f) / (latency / 1000f).coerceAtLeast(0.05f)
                }
                is BrainStreamEvent.Failed -> error = ev.errorMessage
                is BrainStreamEvent.TokenChunk -> Unit
            }
        }
        if (error != null) return Result.failure(IllegalStateException(error))
        modelRegistry.updateSpeedStats(modelId, tps, latency)
        diagnostics.log("BENCHMARK", HealthState.HEALTHY, "Benchmark ${model.displayName}: ${"%.1f".format(tps)} tok/s (${latency}ms)")
        return Result.success(tps to latency)
    }

    suspend fun runAbCompare(prompt: String, modelIdA: String, modelIdB: String, prefs: LilyPreferences): AbCompareResult {
        suspend fun runSingle(id: String): Triple<String, Long, Float?> {
            if (id != LilyPreferences.BUILTIN_BRAIN_ID && (!liteRtAdapter.isReady() || liteRtAdapter.id != id)) {
                loadModel(id, preferGpu = false, activateAsPrimary = false)
            }
            val req = BrainRequest(
                userInput = prompt,
                recentHistory = emptyList(),
                relevantMemories = emptyList(),
                systemInstruction = "Answer concisely and accurately.",
                sampling = prefs.sampling
            )
            var reply = ""
            var latency = 0L
            var tps: Float? = null
            streamWithFallback(req, id).collect { ev ->
                when (ev) {
                    is BrainStreamEvent.Completed -> {
                        reply = ev.finalText
                        latency = ev.latencyMs
                        tps = ev.tokensPerSec
                    }
                    is BrainStreamEvent.Failed -> reply = ev.errorMessage
                    is BrainStreamEvent.TokenChunk -> Unit
                }
            }
            return Triple(reply, latency, tps)
        }

        val nameA = modelRegistry.getById(modelIdA)?.displayName ?: modelIdA
        val (ansA, latA, tpsA) = runSingle(modelIdA)
        val nameB = modelRegistry.getById(modelIdB)?.displayName ?: modelIdB
        val (ansB, latB, tpsB) = runSingle(modelIdB)
        return AbCompareResult(prompt, nameA, ansA, latA, tpsA, nameB, ansB, latB, tpsB)
    }

    suspend fun removeModel(model: RegisteredModelEntity) {
        if (model.id == LilyPreferences.BUILTIN_BRAIN_ID) return
        if (liteRtAdapter.id == model.id) liteRtAdapter.unloadModel()
        if (!model.localPath.startsWith("content://")) {
            runCatching { File(model.localPath).delete() }
        }
        val wasPrimary = model.isPrimary
        modelSlotRepo.clearRemovedModelFromSlots(model.id)
        modelRegistry.removeModel(model.id)
        if (wasPrimary) {
            prefsRepo.setActiveBrainId(LilyPreferences.BUILTIN_BRAIN_ID)
            diagnostics.log("BRAIN_ENGINE", HealthState.RECOVERING, "Removed primary model ${model.displayName}; fell back to Built-in Brain.")
        }
    }

    fun streamWithFallback(request: BrainRequest, preferredBrainId: String): Flow<BrainStreamEvent> = flow {
        if (preferredBrainId == LilyPreferences.BUILTIN_BRAIN_ID) {
            builtInBrain.streamResponse(request).collect { ev -> emit(ev) }
            return@flow
        }

        val useLiteRt = liteRtAdapter.isReady() && liteRtAdapter.id == preferredBrainId
        if (!useLiteRt) {
            val modelName = modelRegistry.getById(preferredBrainId)?.displayName ?: preferredBrainId
            val reason = "Model \"$modelName\" is not currently loaded in LiteRT-LM memory."
            diagnostics.log("BRAIN_ENGINE", HealthState.DEGRADED, reason)
            emit(BrainStreamEvent.Failed("$reason Open System > Brains to load it or activate Built-in Brain."))
            return@flow
        }

        var failedMessage: String? = null
        liteRtAdapter.streamResponse(request).collect { ev ->
            when (ev) {
                is BrainStreamEvent.TokenChunk -> emit(ev)
                is BrainStreamEvent.Completed -> {
                    diagnostics.log(
                        "BRAIN_ENGINE",
                        HealthState.HEALTHY,
                        "Inference completed on ${ev.brainDisplayName}.",
                        latencyMs = ev.latencyMs,
                        tokensPerSec = ev.tokensPerSec
                    )
                    emit(ev)
                }
                is BrainStreamEvent.Failed -> failedMessage = ev.errorMessage
            }
        }

        if (failedMessage != null) {
            val failedName = liteRtAdapter.displayName
            diagnostics.log("BRAIN_ENGINE", HealthState.FAILED, "$failedName inference failed: $failedMessage")
            emit(BrainStreamEvent.Failed("$failedName failed: $failedMessage"))
        }
    }

    suspend fun cancelActiveGeneration() {
        builtInBrain.cancelActiveGeneration()
        liteRtAdapter.cancelActiveGeneration()
    }

    suspend fun resetActiveConversation() {
        liteRtAdapter.resetConversation()
    }

    private suspend fun recoverToBuiltIn(reason: String) {
        modelRegistry.clearAllLoadedExceptBuiltIn()
        modelRegistry.activatePrimary(LilyPreferences.BUILTIN_BRAIN_ID)
        prefsRepo.setActiveBrainId(LilyPreferences.BUILTIN_BRAIN_ID)
        diagnostics.log("BRAIN_ENGINE", HealthState.RECOVERING, reason)
    }
}
