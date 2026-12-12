package com.example.brain

import android.content.Context
import com.example.core.model.SamplingSettings
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LiteRT-LM Kotlin Brain Adapter.
 * Owns Engine and Conversation strictly on a single background executor to guarantee
 * thread safety, clean UTF-8 streaming, cancellation, and zero main-thread blocking.
 */
class LiteRtLmBrainAdapter(
    private val context: Context
) : BrainProvider {

    override val id: String
        get() = activeModelId ?: "litert-lm-unloaded"

    override val displayName: String
        get() = activeDisplayName ?: "LiteRT-LM Local Engine"

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Lily-LiteRT-LM").apply { isDaemon = true }
    }
    private val engineDispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()
    private val engineScope = CoroutineScope(SupervisorJob() + engineDispatcher)
    private val mutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var activeModelPath: String? = null
    private var activeModelId: String? = null
    private var activeDisplayName: String? = null
    private var activeBackendLabel: String = "CPU"
    private var lastSampling: SamplingSettings? = null
    private var lastSystemInstruction: String = ""

    private val isBusy = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)

    override fun isReady(): Boolean = engine != null && activeModelPath != null

    fun currentBackendLabel(): String = activeBackendLabel

    suspend fun loadModel(
        modelId: String,
        modelDisplayName: String,
        modelPath: String,
        preferGpu: Boolean = false
    ): Result<String> = withContext(engineDispatcher) {
        mutex.withLock {
            val file = File(modelPath)
            val validationError = validateLiteRtLmFile(file)
            if (validationError != null) {
                return@withContext Result.failure(IllegalStateException(validationError))
            }
            if (engine != null && activeModelPath == modelPath && (!preferGpu || activeBackendLabel == "GPU")) {
                return@withContext Result.success("Already loaded ($activeBackendLabel)")
            }

            releaseInternal()

            // Default to CPU; only attempt GPU when explicitly requested by user action.
            val backendsToTry = if (preferGpu) {
                listOf("GPU" to Backend.GPU(), "CPU" to Backend.CPU())
            } else {
                listOf("CPU" to Backend.CPU())
            }

            var lastError: Throwable? = null
            for ((label, backend) in backendsToTry) {
                var candidateEngine: Engine? = null
                try {
                    val config = EngineConfig(
                        modelPath = modelPath,
                        backend = backend,
                        cacheDir = context.cacheDir.absolutePath
                    )
                    candidateEngine = Engine(config)
                    candidateEngine.initialize()

                    engine = candidateEngine
                    activeModelId = modelId
                    activeDisplayName = modelDisplayName
                    activeModelPath = modelPath
                    activeBackendLabel = label
                    lastSampling = null
                    lastSystemInstruction = ""
                    return@withContext Result.success("Loaded on $label")
                } catch (e: Throwable) {
                    lastError = e
                    // Never call close() on an engine whose initialize() threw
                    candidateEngine = null
                }
            }
            Result.failure(lastError ?: IllegalStateException("Failed to initialize LiteRT-LM engine"))
        }
    }

    suspend fun unloadModel() = withContext(engineDispatcher) {
        mutex.withLock {
            releaseInternal()
        }
    }

    override fun streamResponse(request: BrainRequest): Flow<BrainStreamEvent> = callbackFlow {
        val job = engineScope.launch {
            if (!isReady()) {
                trySend(BrainStreamEvent.Failed("LiteRT-LM model is not loaded."))
                close()
                return@launch
            }
            if (!isBusy.compareAndSet(false, true)) {
                trySend(BrainStreamEvent.Failed("Inference engine is busy with an active request."))
                close()
                return@launch
            }

            cancelRequested.set(false)
            val startMs = System.currentTimeMillis()
            val repetitionGuard = RepetitionGuard()
            val accumulated = StringBuilder()
            var chunkCount = 0

            try {
                val activeEngine = checkNotNull(engine)
                val promptContext = buildContextPrompt(request)

                val needsNewConversation = conversation == null ||
                    lastSampling != request.sampling ||
                    lastSystemInstruction != request.systemInstruction

                if (needsNewConversation) {
                    conversation?.close()
                    conversation = null
                    conversation = activeEngine.createConversation(
                        ConversationConfig(
                            systemInstruction = Contents.of(request.systemInstruction),
                            samplerConfig = SamplerConfig(
                                topK = request.sampling.topK,
                                topP = request.sampling.topP.toDouble(),
                                temperature = request.sampling.temperature.toDouble()
                            )
                        )
                    )
                    lastSampling = request.sampling
                    lastSystemInstruction = request.systemInstruction
                }

                val activeConv = checkNotNull(conversation)
                withTimeout(120_000L) {
                    activeConv.sendMessageAsync(promptContext).collect { chunk ->
                        if (cancelRequested.get()) {
                            activeConv.cancelProcess()
                            throw CancellationException("Generation cancelled")
                        }
                        val piece = chunk.toString()
                        accumulated.append(piece)
                        chunkCount++

                        val rawSoFar = accumulated.toString()
                        val displaySoFar = stripThinkingTags(rawSoFar)
                        if (repetitionGuard.detectLoop(rawSoFar)) {
                            activeConv.cancelProcess()
                            val clean = stripThinkingTags(repetitionGuard.trimTrailingLoop(rawSoFar))
                            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                            trySend(
                                BrainStreamEvent.Completed(
                                    finalText = clean.ifEmpty { "Stopped repetitive output safely." },
                                    brainId = id,
                                    brainDisplayName = "$displayName ($activeBackendLabel)",
                                    latencyMs = elapsed,
                                    tokensPerSec = chunkCount * 1000f / elapsed
                                )
                            )
                            throw CancellationException("Repetition loop stopped")
                        }

                        if (accumulated.length > request.sampling.maxTokens * 5) {
                            activeConv.cancelProcess()
                        } else if (displaySoFar.isNotEmpty()) {
                            trySend(BrainStreamEvent.TokenChunk(displaySoFar))
                        } else if (rawSoFar.contains("<think>", ignoreCase = true)) {
                            trySend(BrainStreamEvent.TokenChunk("Thinking locally..."))
                        }
                    }
                }

                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val finalOutput = stripThinkingTags(accumulated.toString()).ifEmpty {
                    accumulated.toString()
                        .replace(Regex("</?think>", RegexOption.IGNORE_CASE), "")
                        .trim()
                }
                if (finalOutput.isEmpty()) {
                    trySend(BrainStreamEvent.Failed("Model produced empty output."))
                } else {
                    trySend(
                        BrainStreamEvent.Completed(
                            finalText = finalOutput,
                            brainId = id,
                            brainDisplayName = "$displayName ($activeBackendLabel)",
                            latencyMs = elapsed,
                            tokensPerSec = chunkCount * 1000f / elapsed
                        )
                    )
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                runCatching { conversation?.cancelProcess() }
                val partial = stripThinkingTags(accumulated.toString()).ifEmpty {
                    accumulated.toString()
                        .replace(Regex("</?think>", RegexOption.IGNORE_CASE), "")
                        .trim()
                }
                if (partial.isNotEmpty()) {
                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    trySend(
                        BrainStreamEvent.Completed(
                            finalText = partial,
                            brainId = id,
                            brainDisplayName = "$displayName ($activeBackendLabel)",
                            latencyMs = elapsed,
                            tokensPerSec = chunkCount * 1000f / elapsed
                        )
                    )
                } else {
                    trySend(BrainStreamEvent.Failed("LiteRT-LM timed out after 120s before generating output."))
                }
            } catch (e: CancellationException) {
                if (cancelRequested.get()) {
                    trySend(BrainStreamEvent.Failed("Generation cancelled by user."))
                }
            } catch (e: Throwable) {
                trySend(BrainStreamEvent.Failed("LiteRT-LM error: ${e.message ?: "Unknown failure"}"))
            } finally {
                isBusy.set(false)
                close()
            }
        }

        awaitClose {
            cancelRequested.set(true)
            job.cancel()
        }
    }

    suspend fun resetConversation() = withContext(engineDispatcher) {
        mutex.withLock {
            runCatching { conversation?.cancelProcess() }
            runCatching { conversation?.close() }
            conversation = null
            lastSystemInstruction = ""
            lastSampling = null
        }
    }

    override suspend fun cancelActiveGeneration() {
        cancelRequested.set(true)
        withContext(engineDispatcher) {
            runCatching { conversation?.cancelProcess() }
        }
    }

    private suspend fun releaseInternal() {
        cancelRequested.set(true)
        var waitTicks = 0
        while (isBusy.get() && waitTicks < 30) {
            runCatching { conversation?.cancelProcess() }
            delay(50)
            waitTicks++
        }
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
        activeModelPath = null
        activeModelId = null
        activeDisplayName = null
        lastSampling = null
    }

    private fun buildContextPrompt(request: BrainRequest): String {
        if (request.relevantMemories.isEmpty()) return request.userInput
        val memorySummary = request.relevantMemories.joinToString("\n") {
            "- [${it.category}] ${it.title}: ${it.content}"
        }
        return "Known user context:\n$memorySummary\n\nUser message:\n${request.userInput}"
    }

    fun shutdown() {
        engineScope.launch {
            mutex.withLock { releaseInternal() }
            executor.shutdown()
        }.invokeOnCompletion { engineScope.cancel() }
    }

    companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"

        private fun validateLiteRtLmFile(file: File): String? {
            if (!file.exists() || !file.isFile) {
                return "Model file not found on device storage."
            }
            val len = file.length()
            if (len < 16_384L) {
                return "Model file is incomplete or too small (${len} bytes). Re-download or select a valid .litertlm bundle."
            }
            val header = ByteArray(64)
            val read = runCatching {
                file.inputStream().use { it.read(header) }
            }.getOrDefault(0)
            if (read < 16) {
                return "Could not read model header bytes."
            }
            return validateLiteRtLmHeader(header.copyOf(read))
        }

        internal fun stripThinkingTags(raw: String): String {
            val withoutClosed = raw.replace(
                Regex("<think>.*?</think>\\s*", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)),
                ""
            )
            val openIdx = withoutClosed.indexOf("<think>", ignoreCase = true)
            val result = if (openIdx >= 0) withoutClosed.substring(0, openIdx) else withoutClosed
            return result.trim()
        }

        internal fun validateLiteRtLmHeader(header: ByteArray): String? {
            if (header.size < 16) {
                return "Model header is too short."
            }
            if (header.all { it == 0.toByte() }) {
                return "Model file header is empty/corrupt (all zero bytes)."
            }
            if (header.size >= 4 &&
                header[0] == 'G'.code.toByte() &&
                header[1] == 'G'.code.toByte() &&
                header[2] == 'U'.code.toByte() &&
                header[3] == 'F'.code.toByte()
            ) {
                return "This file is a .gguf model. GGUF files are inspected for architecture/quantization, while on-device chat runs .litertlm bundles."
            }
            val asciiPrefix = String(header, Charsets.UTF_8).trimStart().lowercase()
            if (asciiPrefix.startsWith("<!doctype") ||
                asciiPrefix.startsWith("<html") ||
                asciiPrefix.startsWith("{\"error") ||
                asciiPrefix.startsWith("not found") ||
                asciiPrefix.startsWith("entry not found")
            ) {
                return "Selected file looks like an HTML/text error page rather than a valid .litertlm model bundle."
            }
            return null
        }
    }
}
