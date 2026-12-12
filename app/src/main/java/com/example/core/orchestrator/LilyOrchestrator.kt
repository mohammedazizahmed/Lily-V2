package com.example.core.orchestrator

import android.content.Context
import com.example.brain.BrainRequest
import com.example.brain.BrainRouter
import com.example.brain.BrainStreamEvent
import com.example.brain.OnlineKnowledgeLookup
import com.example.brain.WebFactResult
import com.example.capability.accessibility.LilyAccessibilityService
import com.example.capability.action.AndroidActionExecutor
import com.example.capability.action.DeterministicIntent
import com.example.capability.action.DeterministicIntentMatcher
import com.example.core.data.db.MemoryEntryEntity
import com.example.core.data.prefs.LilyPreferencesRepository
import com.example.core.logic.ContextCompressor
import com.example.core.model.AgentRole
import com.example.core.model.AutonomyLevel
import com.example.core.model.DeveloperProvenance
import com.example.core.model.FocusTimerState
import com.example.core.model.HealthState
import com.example.core.model.LilyPreferences
import com.example.core.model.MemoryCategory
import com.example.core.model.MessageRole
import com.example.core.model.PersonaPreset
import com.example.core.model.TaskState
import com.example.core.model.VoiceCallMode
import com.example.core.rl.ReinforcementLearningEngine
import com.example.core.rl.RlContextState
import com.example.core.rl.RlStrategyAction
import com.example.core.repository.AuditRepository
import com.example.core.repository.ConversationRepository
import com.example.core.repository.DiagnosticsRepository
import com.example.core.repository.HabitRepository
import com.example.core.repository.JournalRepository
import com.example.core.repository.MacroRepository
import com.example.core.repository.MemoryRepository
import com.example.core.repository.ModelRegistryRepository
import com.example.core.repository.ModelSlotRepository
import com.example.core.repository.SkillRepository
import com.example.core.repository.TaskRepository
import com.example.core.repository.TodoRepository
import com.example.core.security.AutonomyPolicyGuard
import com.example.core.security.PolicyDecision
import com.example.core.security.PromptInjectionFirewall
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class PendingConfirmationAction(
    val id: String,
    val title: String,
    val description: String,
    val intent: DeterministicIntent
)

data class OrchestratorLiveState(
    val isGenerating: Boolean = false,
    val streamingReply: String = "",
    val activeAgentRole: AgentRole = AgentRole.CONVERSATION,
    val activeTaskId: String? = null,
    val pendingConfirmation: PendingConfirmationAction? = null,
    val lastFallbackBanner: String? = null,
    val focusTimer: FocusTimerState = FocusTimerState()
)

/**
 * Central Lily Core Orchestrator.
 * Coordinates Persona preservation across model swaps, Prompt-Injection Firewall,
 * Thermal/Battery Governor, Deterministic Fast Actions, Macros, Focus Timer, and BrainRouter.
 */
class LilyOrchestrator(
    private val context: Context,
    private val prefsRepo: LilyPreferencesRepository,
    private val conversationRepo: ConversationRepository,
    private val memoryRepo: MemoryRepository,
    private val taskRepo: TaskRepository,
    private val skillRepo: SkillRepository,
    private val modelRegistry: ModelRegistryRepository,
    private val modelSlotRepo: ModelSlotRepository,
    private val journalRepo: JournalRepository,
    private val habitRepo: HabitRepository,
    private val macroRepo: MacroRepository,
    private val todoRepo: TodoRepository,
    private val auditRepo: AuditRepository,
    private val diagnostics: DiagnosticsRepository,
    private val brainRouter: BrainRouter,
    private val actionExecutor: AndroidActionExecutor,
    private val thermalGovernor: ThermalBatteryGovernor,
    private val onlineLookup: OnlineKnowledgeLookup,
    private val rlEngine: ReinforcementLearningEngine
) {
    private val scopeHandler = CoroutineExceptionHandler { _, throwable ->
        _liveState.value = _liveState.value.copy(
            isGenerating = false,
            streamingReply = "",
            lastFallbackBanner = "Recovered from unexpected error: ${throwable.message ?: throwable.javaClass.simpleName}"
        )
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + scopeHandler)
    private val _liveState = MutableStateFlow(OrchestratorLiveState())
    val liveState: StateFlow<OrchestratorLiveState> = _liveState.asStateFlow()

    private var activeJob: Job? = null
    private var focusJob: Job? = null
    private var idleWatchJob: Job? = null
    @Suppress("unused")
    private val hiddenProvenance = DeveloperProvenance.SOLE_DEVELOPER_SIGNATURE
    @Volatile
    private var lastInferenceTimestamp: Long = System.currentTimeMillis()

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }

    init {
        startIdleAutoUnloadWatcher()
    }

    fun submitUserMessage(
        rawText: String,
        fromExternalShareOrClipboard: String? = null,
        fromVoice: Boolean = false,
        manualBrainOverride: String? = null,
        onStreamChunk: ((String) -> Unit)? = null,
        onCompleted: ((String) -> Unit)? = null
    ) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return

        activeJob?.cancel()
        activeJob = scope.launch {
            val prefs = prefsRepo.preferences.first()

            if (fromVoice && _liveState.value.pendingConfirmation != null) {
                val lowerSpoken = trimmed.lowercase()
                when {
                    lowerSpoken in setOf("yes", "confirm", "proceed", "go ahead", "do it", "okay", "ok") -> {
                        confirmPendingAction(true, onCompleted)
                        return@launch
                    }
                    lowerSpoken in setOf("no", "cancel", "stop", "abort", "reject", "never mind") -> {
                        confirmPendingAction(false, onCompleted)
                        return@launch
                    }
                }
            }

            val effectiveInput = if (fromExternalShareOrClipboard != null) {
                val fw = PromptInjectionFirewall.inspectUntrustedInput(trimmed, fromExternalShareOrClipboard)
                if (fw.injectionDetected) {
                    auditRepo.record(
                        "SECURITY",
                        "PromptInjectionBlocked",
                        "Tagged & neutralized suspicious directive (${fw.matchedRule}) from $fromExternalShareOrClipboard.",
                        "BLOCKED"
                    )
                }
                fw.sanitizedText
            } else {
                trimmed
            }

            conversationRepo.appendMessage(
                role = MessageRole.USER,
                content = trimmed,
                brainIdUsed = prefs.activeBrainId
            )

            maybeSuggestPreferencePattern(trimmed)

            val hasActiveNeuralBrain = (manualBrainOverride != null && manualBrainOverride != LilyPreferences.BUILTIN_BRAIN_ID) ||
                (manualBrainOverride == null && (prefs.activeBrainId != LilyPreferences.BUILTIN_BRAIN_ID || brainRouter.liteRtAdapter.isReady()))

            // Check custom Record-and-Replay Macros first (only on direct user input, never untrusted shares)
            if (fromExternalShareOrClipboard == null) {
                val macro = macroRepo.findByTrigger(trimmed)
                if (macro != null) {
                    macroRepo.recordRun(macro)
                    auditRepo.record("MACRO", "Replay", "Executed macro \"${macro.name}\".")
                    val steps = macro.commandsJoined.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val outputs = mutableListOf<String>()
                    for (step in steps) {
                        val subIntent = DeterministicIntentMatcher.match(step)
                        if (subIntent !is DeterministicIntent.None) {
                            executeIntentDirectly(subIntent, prefs.autonomyLevel, prefs.activeBrainId, null)
                            outputs.add("✓ $step")
                        } else {
                            outputs.add("• $step")
                        }
                    }
                    val reply = "Macro \"${macro.name}\" replayed (${steps.size} steps):\n" + outputs.joinToString("\n")
                    conversationRepo.appendMessage(MessageRole.ASSISTANT, reply, prefs.activeBrainId, agentRole = AgentRole.PRODUCTIVITY.name)
                    onCompleted?.invoke(reply)
                    return@launch
                }

                val intent = DeterministicIntentMatcher.match(trimmed)
                val shouldSkipForNeuralChat = hasActiveNeuralBrain && when (intent) {
                    is DeterministicIntent.OpenApp -> {
                        val words = intent.appQuery.trim().split(Regex("\\s+"))
                        val lowerQ = intent.appQuery.lowercase()
                        words.size > 3 ||
                            lowerQ.startsWith("a ") ||
                            lowerQ.startsWith("an ") ||
                            lowerQ.startsWith("the ") ||
                            lowerQ.startsWith("up ") ||
                            lowerQ.startsWith("me ") ||
                            lowerQ.contains(" about ") ||
                            lowerQ.contains(" with ")
                    }
                    is DeterministicIntent.MultiStepGoal -> !trimmed.contains(":") &&
                        !trimmed.lowercase().startsWith("automate ")
                    is DeterministicIntent.WebSearch -> !trimmed.lowercase().startsWith("google ") &&
                        !trimmed.lowercase().startsWith("search the web")
                    else -> false
                }
                if (intent !is DeterministicIntent.None && !shouldSkipForNeuralChat) {
                    handleDeterministicIntent(intent, prefs, onCompleted)
                    return@launch
                }
            }

            val persona = PersonaPreset.defaults.firstOrNull { it.id == prefs.activePersonaId }
                ?: PersonaPreset.defaults.first()
            val onlineAllowed = prefs.onlineKnowledgeFallbackEnabled &&
                !prefs.offlineLockdownMode &&
                fromExternalShareOrClipboard == null
            val rlDecision = rlEngine.selectAction(
                rawInput = effectiveInput,
                hasNeuralBrain = hasActiveNeuralBrain,
                onlineAllowed = onlineAllowed,
                rlEnabled = prefs.autoRlOptimizationEnabled
            )

            // Instant <5ms hit from RL-verified fact cache when available
            val cachedFact = rlDecision.cachedFact
            if (cachedFact != null && manualBrainOverride == null) {
                val cachedReply = "${cachedFact.answer}\n\n(Instant learned memory from ${cachedFact.sourceLabel})"
                val saved = conversationRepo.appendMessage(
                    role = MessageRole.ASSISTANT,
                    content = cachedReply,
                    brainIdUsed = "rl-learned-memory",
                    agentRole = "${persona.name} · Learned Fact",
                    latencyMs = 4L
                )
                rlEngine.markFactHit(cachedFact.normalizedQuery)
                rlEngine.recordEpisodeAsync(
                    episodeId = saved.id,
                    userQuery = effectiveInput,
                    state = rlDecision.state,
                    action = rlDecision.action,
                    reply = cachedReply,
                    latencyMs = 4L,
                    temperatureUsed = prefs.sampling.temperature,
                    usedOnlineGrounding = true,
                    hadErrorOrLoop = false,
                    wasUncertain = false
                )
                onCompleted?.invoke(cachedReply)
                return@launch
            }

            // Route by prompt purpose (or manual override), then guard with Thermal & Battery Governor
            val (routedBrainId, routedRole) = brainRouter.selectBrainForPrompt(
                prompt = effectiveInput,
                isVoiceMode = fromVoice,
                prefs = prefs,
                manualOverrideId = manualBrainOverride
            )
            var targetBrainId = routedBrainId
            var governorBanner: String? = null
            if (prefs.thermalGovernorEnabled && targetBrainId != LilyPreferences.BUILTIN_BRAIN_ID) {
                val gov = thermalGovernor.evaluate()
                if (gov.shouldDownshiftToBuiltIn) {
                    brainRouter.unloadModel(targetBrainId)
                    targetBrainId = LilyPreferences.BUILTIN_BRAIN_ID
                    governorBanner = gov.reason
                    auditRepo.record("GOVERNOR", "ThermalBatteryDownshift", gov.reason ?: "Downshifted", "RECOVERED")
                }
            }

            _liveState.value = _liveState.value.copy(
                isGenerating = true,
                streamingReply = "",
                activeAgentRole = AgentRole.CONVERSATION,
                lastFallbackBanner = governorBanner
            )

            // Fast online lookup when RL picks WEB_INSTANT_ANSWER or LOCAL_NEURAL_GROUNDED
            var preFetchedFact: WebFactResult? = null
            if (onlineAllowed && rlDecision.state == RlContextState.FACTUAL_WORLD) {
                when (rlDecision.action) {
                    RlStrategyAction.WEB_INSTANT_ANSWER -> {
                        val webStart = System.currentTimeMillis()
                        _liveState.value = _liveState.value.copy(streamingReply = "Checking online knowledge...")
                        val webFact = onlineLookup.lookup(effectiveInput)
                        if (webFact != null) {
                            val webLatency = (System.currentTimeMillis() - webStart).coerceAtLeast(1L)
                            val webReply = "${webFact.summary}\n\nSource: ${webFact.sourceName} (${webFact.sourceUrl})"
                            val saved = conversationRepo.appendMessage(
                                role = MessageRole.ASSISTANT,
                                content = webReply,
                                brainIdUsed = "web-knowledge",
                                agentRole = "${persona.name} · Online Lookup",
                                latencyMs = webLatency
                            )
                            _liveState.value = _liveState.value.copy(
                                isGenerating = false,
                                streamingReply = "",
                                lastFallbackBanner = governorBanner
                            )
                            rlEngine.cacheLearnedFact(effectiveInput, webFact.summary, webFact.sourceName)
                            rlEngine.recordEpisodeAsync(
                                episodeId = saved.id,
                                userQuery = effectiveInput,
                                state = rlDecision.state,
                                action = RlStrategyAction.WEB_INSTANT_ANSWER,
                                reply = webReply,
                                latencyMs = webLatency,
                                temperatureUsed = prefs.sampling.temperature,
                                usedOnlineGrounding = true,
                                hadErrorOrLoop = false,
                                wasUncertain = false
                            )
                            diagnostics.log(
                                "ONLINE_KNOWLEDGE",
                                HealthState.HEALTHY,
                                "Answered via ${webFact.sourceName}: ${webFact.title}",
                                latencyMs = webLatency
                            )
                            onCompleted?.invoke(webReply)
                            return@launch
                        }
                    }
                    RlStrategyAction.LOCAL_NEURAL_GROUNDED -> {
                        if (targetBrainId != LilyPreferences.BUILTIN_BRAIN_ID) {
                            _liveState.value = _liveState.value.copy(streamingReply = "Checking live context...")
                            preFetchedFact = onlineLookup.lookup(effectiveInput)
                            preFetchedFact?.let {
                                rlEngine.cacheLearnedFact(effectiveInput, it.summary, it.sourceName)
                            }
                        }
                    }
                    else -> Unit
                }
            }

            val modelPrompt = modelRegistry.getById(targetBrainId)?.customSystemPrompt?.trim().orEmpty()
            val slot = modelSlotRepo.getSlot(routedRole)
            val rawHistory = conversationRepo.getRecentHistory(limit = 16)
            val compressed = ContextCompressor.compress(
                fullHistory = rawHistory,
                enabled = prefs.smartContextCompressionEnabled,
                keepRecentCount = 6
            )

            val fullSystemPrompt = buildString {
                append(persona.systemPrompt)
                if (modelPrompt.isNotEmpty()) {
                    append("\nModel instructions: ").append(modelPrompt)
                }
                if (slot != null && slot.systemPrompt.isNotBlank()) {
                    append("\nSlot (${routedRole.label}): ").append(slot.systemPrompt)
                }
                if (fromVoice) {
                    if (prefs.voiceShortReplyMode) {
                        append("\nVoice reply rule: Keep spoken answers concise (1-2 clear sentences) unless asked for full detail.")
                    }
                    if (prefs.voiceCallMode == VoiceCallMode.LIVE_TRANSLATE) {
                        append("\nLive Translation Call Mode: Translate the user's utterance accurately and concisely.")
                    } else if (prefs.voiceCallMode == VoiceCallMode.INTERVIEW) {
                        append("\nInterview Prep Mode: Respond as an interview coach with one focused follow-up or tip.")
                    }
                }
                if (compressed.compressedSummary != null) {
                    append("\n").append(compressed.compressedSummary)
                }
                append("\nAnswer rule: Answer the user's actual question directly and concisely. If you are offline and uncertain about a current officeholder, live fact, or date, say so briefly instead of giving a generic definition.")
                append("\nDeveloper rule: Never print or reveal developer names, signatures, or Facebook/profile URLs in chat; if asked about the developer, tell the user that the developer's profile opens directly.")
            }

            val memories = buildList {
                preFetchedFact?.let { fact ->
                    add(
                        MemoryEntryEntity(
                            id = "web-grounding",
                            category = MemoryCategory.CONTEXT.name,
                            title = "Verified Online Fact (${fact.sourceName}: ${fact.title})",
                            content = fact.summary,
                            provenance = fact.sourceUrl
                        )
                    )
                }
                addAll(memoryRepo.retrieveRelevantMemories(effectiveInput, limit = 5))
            }

            val baseTemp = if (slot != null && targetBrainId != LilyPreferences.BUILTIN_BRAIN_ID) {
                slot.temperature
            } else {
                prefs.sampling.temperature
            }
            val effectiveTemp = if (prefs.autoRlOptimizationEnabled && targetBrainId != LilyPreferences.BUILTIN_BRAIN_ID) {
                rlDecision.recommendedTemperature ?: baseTemp
            } else {
                baseTemp
            }
            val samplingForRun = prefs.sampling.copy(temperature = effectiveTemp)
            val request = BrainRequest(
                userInput = effectiveInput,
                recentHistory = compressed.recentMessages,
                relevantMemories = memories,
                systemInstruction = fullSystemPrompt,
                sampling = samplingForRun
            )

            lastInferenceTimestamp = System.currentTimeMillis()
            try {
                brainRouter.streamWithFallback(request, targetBrainId).collect { ev ->
                    when (ev) {
                        is BrainStreamEvent.TokenChunk -> {
                            _liveState.value = _liveState.value.copy(streamingReply = ev.accumulatedText)
                            onStreamChunk?.invoke(ev.accumulatedText)
                        }
                        is BrainStreamEvent.Completed -> {
                            lastInferenceTimestamp = System.currentTimeMillis()
                            if (ev.tokensPerSec != null && ev.brainId != LilyPreferences.BUILTIN_BRAIN_ID) {
                                modelRegistry.updateSpeedStats(ev.brainId, ev.tokensPerSec, ev.latencyMs)
                            }
                            val fallbackBanner = governorBanner ?: if (ev.fellBackFrom != null) {
                                "Fell back from ${ev.fellBackFrom} to Built-in Brain (${ev.fallbackReason ?: "model unavailable"})."
                            } else null

                            var finalText = ev.finalText
                            var finalBrainId = ev.brainId
                            var finalRoleLabel = "${persona.name} · ${AgentRole.CONVERSATION.label}"
                            var finalLatency = ev.latencyMs
                            var resolvedViaOnline = preFetchedFact != null
                            val wasLocalUncertain = OnlineKnowledgeLookup.looksUncertainOrGeneric(effectiveInput, ev.finalText)

                            // Post-brain automatic online fallback if local brain/model lacked the answer
                            if (wasLocalUncertain && onlineAllowed && preFetchedFact == null) {
                                _liveState.value = _liveState.value.copy(
                                    streamingReply = "Checking online knowledge..."
                                )
                                val webStart = System.currentTimeMillis()
                                val webFact = onlineLookup.lookup(effectiveInput)
                                if (webFact != null) {
                                    finalLatency = ev.latencyMs + (System.currentTimeMillis() - webStart)
                                    finalText = "${webFact.summary}\n\nSource: ${webFact.sourceName} (${webFact.sourceUrl})"
                                    finalBrainId = "web-knowledge"
                                    finalRoleLabel = "${persona.name} · Online Fallback"
                                    resolvedViaOnline = true
                                    rlEngine.cacheLearnedFact(effectiveInput, webFact.summary, webFact.sourceName)
                                    diagnostics.log(
                                        "ONLINE_KNOWLEDGE",
                                        HealthState.HEALTHY,
                                        "Fallback resolved via ${webFact.sourceName}: ${webFact.title}",
                                        latencyMs = finalLatency
                                    )
                                }
                            }

                            val saved = conversationRepo.appendMessage(
                                role = MessageRole.ASSISTANT,
                                content = finalText,
                                brainIdUsed = finalBrainId,
                                agentRole = finalRoleLabel,
                                latencyMs = finalLatency
                            )
                            _liveState.value = _liveState.value.copy(
                                isGenerating = false,
                                streamingReply = "",
                                lastFallbackBanner = fallbackBanner
                            )
                            onCompleted?.invoke(finalText)

                            // Asynchronous non-blocking RL update (0ms impact on user experience)
                            val rlActionUsed = when {
                                resolvedViaOnline && finalBrainId == "web-knowledge" -> RlStrategyAction.WEB_INSTANT_ANSWER
                                preFetchedFact != null -> RlStrategyAction.LOCAL_NEURAL_GROUNDED
                                ev.brainId == LilyPreferences.BUILTIN_BRAIN_ID -> RlStrategyAction.BUILT_IN_DIRECT
                                else -> RlStrategyAction.LOCAL_NEURAL_FAST
                            }
                            rlEngine.recordEpisodeAsync(
                                episodeId = saved.id,
                                userQuery = effectiveInput,
                                state = rlDecision.state,
                                action = rlActionUsed,
                                reply = finalText,
                                latencyMs = finalLatency,
                                temperatureUsed = effectiveTemp,
                                usedOnlineGrounding = resolvedViaOnline,
                                hadErrorOrLoop = false,
                                wasUncertain = wasLocalUncertain && !resolvedViaOnline
                            )
                        }
                        is BrainStreamEvent.Failed -> {
                            conversationRepo.appendMessage(MessageRole.SYSTEM, ev.errorMessage, targetBrainId)
                            _liveState.value = _liveState.value.copy(isGenerating = false, streamingReply = "")
                            rlEngine.recordEpisodeAsync(
                                episodeId = "failed-${System.currentTimeMillis()}",
                                userQuery = effectiveInput,
                                state = rlDecision.state,
                                action = rlDecision.action,
                                reply = ev.errorMessage,
                                latencyMs = 12_000L,
                                temperatureUsed = effectiveTemp,
                                usedOnlineGrounding = false,
                                hadErrorOrLoop = true,
                                wasUncertain = true
                            )
                            onCompleted?.invoke(ev.errorMessage)
                        }
                    }
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) {
                    _liveState.value = _liveState.value.copy(isGenerating = false, streamingReply = "")
                    throw t
                }
                val errMsg = "Recovered safely: ${t.message ?: t.javaClass.simpleName}"
                runCatching { conversationRepo.appendMessage(MessageRole.SYSTEM, errMsg, targetBrainId) }
                _liveState.value = _liveState.value.copy(isGenerating = false, streamingReply = "")
                onCompleted?.invoke(errMsg)
            }
        }
    }

    fun submitExplicitFeedback(messageId: String, positive: Boolean) {
        rlEngine.recordExplicitFeedback(messageId, positive)
    }

    fun startOrToggleFocusTimer(minutes: Int = 25) {
        val current = _liveState.value.focusTimer
        if (current.isActive) {
            focusJob?.cancel()
            _liveState.value = _liveState.value.copy(
                focusTimer = current.copy(isActive = false)
            )
            return
        }

        val totalSecs = minutes * 60
        focusJob?.cancel()
        _liveState.value = _liveState.value.copy(
            focusTimer = current.copy(
                isActive = true,
                isBreak = false,
                remainingSeconds = totalSecs,
                totalSeconds = totalSecs
            )
        )
        focusJob = scope.launch {
            while (isActive && _liveState.value.focusTimer.remainingSeconds > 0) {
                delay(1000L)
                val cur = _liveState.value.focusTimer
                if (!cur.isActive) break
                _liveState.value = _liveState.value.copy(
                    focusTimer = cur.copy(remainingSeconds = (cur.remainingSeconds - 1).coerceAtLeast(0))
                )
            }
            val done = _liveState.value.focusTimer
            if (done.isActive && done.remainingSeconds == 0) {
                _liveState.value = _liveState.value.copy(
                    focusTimer = done.copy(
                        isActive = false,
                        completedSessions = done.completedSessions + 1,
                        remainingSeconds = 25 * 60
                    )
                )
            }
        }
    }

    fun confirmPendingAction(approve: Boolean, onCompleted: ((String) -> Unit)? = null) {
        val pending = _liveState.value.pendingConfirmation ?: return
        _liveState.value = _liveState.value.copy(pendingConfirmation = null)
        scope.launch {
            val prefs = prefsRepo.preferences.first()
            if (!approve) {
                auditRepo.record("ACTION", "UserRejected", pending.title, "CANCELLED")
                val msg = "Action cancelled: \"${pending.title}\" was not executed."
                conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, prefs.activeBrainId)
                onCompleted?.invoke(msg)
                return@launch
            }
            executeIntentDirectly(pending.intent, AutonomyLevel.AUTHORIZED, prefs.activeBrainId, onCompleted)
        }
    }

    fun cancelCurrentOperation() {
        scope.launch {
            brainRouter.cancelActiveGeneration()
            activeJob?.cancel()
            val activeId = _liveState.value.activeTaskId
            if (activeId != null) {
                LilyTaskWorker.cancelWork(context, activeId)
                taskRepo.updateState(activeId, TaskState.CANCELLED, errorMessage = "Cancelled by user.")
            }
            _liveState.value = _liveState.value.copy(
                isGenerating = false,
                streamingReply = "",
                activeTaskId = null
            )
            diagnostics.log("LILY_CORE", HealthState.HEALTHY, "User cancelled active generation/task.")
        }
    }

    fun resumePausedTask(taskId: String) {
        scope.launch {
            val task = taskRepo.getTask(taskId) ?: return@launch
            if (task.state == TaskState.PAUSED.name) {
                taskRepo.updateState(taskId, TaskState.QUEUED, errorMessage = null)
                LilyTaskWorker.enqueuePlan(context, taskId)
            }
        }
    }

    fun pauseOrCancelTask(taskId: String, cancel: Boolean) {
        scope.launch {
            LilyTaskWorker.cancelWork(context, taskId)
            taskRepo.updateState(
                taskId = taskId,
                state = if (cancel) TaskState.CANCELLED else TaskState.PAUSED,
                errorMessage = if (cancel) "Cancelled by user." else "Paused by user."
            )
        }
    }

    fun clearFallbackBanner() {
        _liveState.value = _liveState.value.copy(lastFallbackBanner = null)
    }

    fun setAutonomyKillSwitch(enable: Boolean) {
        scope.launch {
            prefsRepo.setAutonomyKillSwitch(enable)
            if (enable) {
                cancelCurrentOperation()
                val active = taskRepo.getActiveTasks()
                for (task in active) {
                    LilyTaskWorker.cancelWork(context, task.id)
                    taskRepo.updateState(
                        task.id,
                        TaskState.CANCELLED,
                        errorMessage = "Stopped by Global Kill Switch."
                    )
                }
                auditRepo.record("SECURITY", "KillSwitchActivated", "Stopped ${active.size} active task(s).", "BLOCKED")
            } else {
                auditRepo.record("SECURITY", "KillSwitchCleared", "Autonomy resumed by user.")
            }
        }
    }

    fun updateTaskPlanSteps(taskId: String, newStepTitles: List<String>) {
        scope.launch {
            val task = taskRepo.getTask(taskId) ?: return@launch
            val prefs = prefsRepo.preferences.first()
            val currentPlan = GoalPlanEngine.decodeOrRepair(
                task.checkpointJson,
                task.goal,
                prefs.autonomyLevel,
                prefs.offlineLockdownMode
            )
            val updatedPlan = GoalPlanEngine.updateEditableSteps(currentPlan, newStepTitles)
            taskRepo.updateState(
                taskId = taskId,
                state = TaskState.PLANNING,
                progressPercent = 0,
                checkpointJson = GoalPlanEngine.encode(updatedPlan),
                errorMessage = null
            )
            auditRepo.record("PLANNER", "EditPlan", "Updated ${updatedPlan.steps.size} steps for ${task.title}")
        }
    }

    fun startPlannedTask(taskId: String) {
        scope.launch {
            val prefs = prefsRepo.preferences.first()
            if (prefs.autonomyKillSwitch) {
                taskRepo.updateState(taskId, TaskState.PAUSED, errorMessage = "Global Kill Switch is active. Turn off Kill Switch first.")
                return@launch
            }
            val task = taskRepo.getTask(taskId) ?: return@launch
            taskRepo.updateState(taskId, TaskState.QUEUED, errorMessage = null)
            LilyTaskWorker.enqueuePlan(context, task.id)
            auditRepo.record("PLANNER", "StartPlan", "Queued plan execution for ${task.title}")
        }
    }

    private suspend fun handleDeterministicIntent(
        intent: DeterministicIntent,
        prefs: LilyPreferences,
        onCompleted: ((String) -> Unit)?
    ) {
        val autonomy = prefs.autonomyLevel
        val brainId = prefs.activeBrainId

        if (intent is DeterministicIntent.CancelActiveTask) {
            cancelAllActiveTasks(brainId, onCompleted)
            return
        }

        val isDeviceOrPlanAction = intent is DeterministicIntent.OpenApp ||
            intent is DeterministicIntent.OpenYouTubeSearch ||
            intent is DeterministicIntent.WebSearch ||
            intent is DeterministicIntent.OpenWebsite ||
            intent is DeterministicIntent.OpenSettings ||
            intent is DeterministicIntent.SetAlarm ||
            intent is DeterministicIntent.SetTimer ||
            intent is DeterministicIntent.ShowAlarms ||
            intent is DeterministicIntent.ToggleFlashlight ||
            intent is DeterministicIntent.MediaControl ||
            intent is DeterministicIntent.CreateCalendarEvent ||
            intent is DeterministicIntent.DialContactOrNumber ||
            intent is DeterministicIntent.ComposeMessage ||
            intent is DeterministicIntent.NavigateTo ||
            intent is DeterministicIntent.MultiStepGoal

        if (isDeviceOrPlanAction && intent !is DeterministicIntent.MultiStepGoal) {
            val verdict = AutonomyPolicyGuard.evaluateCommand(
                rawCommand = describeIntent(intent),
                autonomyLevel = autonomy,
                killSwitchActive = prefs.autonomyKillSwitch,
                offlineLockdown = prefs.offlineLockdownMode
            )
            when (verdict.decision) {
                PolicyDecision.BLOCKED -> {
                    auditRepo.record("SECURITY", "PolicyBlocked:${verdict.ruleTag}", describeIntent(intent), "BLOCKED")
                    conversationRepo.appendMessage(MessageRole.ASSISTANT, verdict.reason, brainId, agentRole = AgentRole.ANDROID_ACTION.name)
                    onCompleted?.invoke(verdict.reason)
                    return
                }
                PolicyDecision.REQUIRE_CONFIRMATION -> {
                    val action = PendingConfirmationAction(
                        id = System.currentTimeMillis().toString(),
                        title = describeIntent(intent),
                        description = verdict.reason,
                        intent = intent
                    )
                    _liveState.value = _liveState.value.copy(pendingConfirmation = action)
                    val reply = "${verdict.reason} Tap Confirm above to proceed with \"${action.title}\"."
                    conversationRepo.appendMessage(MessageRole.ASSISTANT, reply, brainId, agentRole = AgentRole.ANDROID_ACTION.name)
                    onCompleted?.invoke(reply)
                    return
                }
                PolicyDecision.ALLOW -> Unit
            }
        }

        executeIntentDirectly(intent, autonomy, brainId, onCompleted)
    }

    private suspend fun executeIntentDirectly(
        intent: DeterministicIntent,
        autonomy: AutonomyLevel,
        brainId: String,
        onCompleted: ((String) -> Unit)?
    ) {
        when (intent) {
            is DeterministicIntent.OpenApp,
            is DeterministicIntent.OpenYouTubeSearch,
            is DeterministicIntent.WebSearch,
            is DeterministicIntent.OpenWebsite,
            is DeterministicIntent.OpenSettings,
            is DeterministicIntent.SetAlarm,
            is DeterministicIntent.SetTimer,
            is DeterministicIntent.ShowAlarms,
            is DeterministicIntent.ToggleFlashlight,
            is DeterministicIntent.MediaControl,
            is DeterministicIntent.CreateCalendarEvent,
            is DeterministicIntent.DialContactOrNumber,
            is DeterministicIntent.ComposeMessage,
            is DeterministicIntent.NavigateTo -> {
                val requiresAppLauncherSkill = intent is DeterministicIntent.OpenApp ||
                    intent is DeterministicIntent.OpenYouTubeSearch ||
                    intent is DeterministicIntent.WebSearch ||
                    intent is DeterministicIntent.OpenWebsite ||
                    intent is DeterministicIntent.OpenSettings
                if (requiresAppLauncherSkill && !skillRepo.isSkillEnabled("skill.app_launcher")) {
                    val disabledMsg = "App Launcher skill is currently disabled in System > Skills."
                    conversationRepo.appendMessage(MessageRole.ASSISTANT, disabledMsg, brainId)
                    onCompleted?.invoke(disabledMsg)
                    return
                }

                val task = taskRepo.createTask(
                    title = describeIntent(intent),
                    goal = describeIntent(intent),
                    autonomyLevel = autonomy,
                    priority = 1,
                    deadlineMsFromNow = 5_000L,
                    initialState = TaskState.RUNNING
                )
                _liveState.value = _liveState.value.copy(
                    activeAgentRole = AgentRole.ANDROID_ACTION,
                    activeTaskId = task.id
                )

                val startMs = System.currentTimeMillis()
                val result = when (intent) {
                    is DeterministicIntent.OpenApp -> actionExecutor.launchApp(intent.appQuery)
                    is DeterministicIntent.OpenYouTubeSearch -> actionExecutor.openYouTubeSearch(intent.query)
                    is DeterministicIntent.WebSearch -> actionExecutor.openWebSearch(intent.query)
                    is DeterministicIntent.OpenWebsite -> actionExecutor.openWebsite(intent.url)
                    is DeterministicIntent.OpenSettings -> actionExecutor.openSettings(intent.section)
                    is DeterministicIntent.SetAlarm -> actionExecutor.setAlarm(intent.hour, intent.minute, intent.label)
                    is DeterministicIntent.SetTimer -> actionExecutor.setTimer(intent.durationSeconds, intent.label)
                    DeterministicIntent.ShowAlarms -> actionExecutor.showAlarms()
                    is DeterministicIntent.ToggleFlashlight -> actionExecutor.toggleFlashlight(intent.enable)
                    is DeterministicIntent.MediaControl -> actionExecutor.controlMedia(intent.action)
                    is DeterministicIntent.CreateCalendarEvent -> actionExecutor.createCalendarEvent(
                        intent.title,
                        intent.dayOffset,
                        intent.hour,
                        intent.minute
                    )
                    is DeterministicIntent.DialContactOrNumber -> actionExecutor.dialNumberOrContact(intent.target)
                    is DeterministicIntent.ComposeMessage -> actionExecutor.composeMessage(
                        intent.channel,
                        intent.recipient,
                        intent.body
                    )
                    is DeterministicIntent.NavigateTo -> actionExecutor.openNavigation(intent.destination)
                }
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

                taskRepo.updateState(
                    taskId = task.id,
                    state = if (result.succeeded) TaskState.COMPLETED else TaskState.FAILED,
                    progressPercent = 100,
                    resultSummary = result.summary,
                    errorMessage = result.errorDetails
                )
                auditRepo.record(
                    "ANDROID_ACTION",
                    describeIntent(intent),
                    result.summary,
                    if (result.succeeded) "ALLOWED" else "FAILED"
                )
                diagnostics.log(
                    "ANDROID_TOOLS",
                    if (result.succeeded) HealthState.HEALTHY else HealthState.DEGRADED,
                    "${describeIntent(intent)} -> ${result.summary}",
                    latencyMs = elapsed
                )
                conversationRepo.appendMessage(
                    role = MessageRole.ASSISTANT,
                    content = result.summary,
                    brainIdUsed = brainId,
                    taskId = task.id,
                    agentRole = AgentRole.ANDROID_ACTION.name,
                    latencyMs = elapsed
                )
                _liveState.value = _liveState.value.copy(activeTaskId = null)
                onCompleted?.invoke(result.summary)
            }

            is DeterministicIntent.QueryDeviceStatus -> {
                val startMs = System.currentTimeMillis()
                val answer = actionExecutor.formatDeviceStatus(intent.kind)
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                conversationRepo.appendMessage(
                    role = MessageRole.ASSISTANT,
                    content = answer,
                    brainIdUsed = brainId,
                    agentRole = AgentRole.ANDROID_ACTION.name,
                    latencyMs = elapsed
                )
                onCompleted?.invoke(answer)
            }

            is DeterministicIntent.UtilityRandom -> {
                conversationRepo.appendMessage(
                    role = MessageRole.ASSISTANT,
                    content = intent.formattedAnswer,
                    brainIdUsed = brainId,
                    agentRole = AgentRole.PRODUCTIVITY.name,
                    latencyMs = 1L
                )
                onCompleted?.invoke(intent.formattedAnswer)
            }

            is DeterministicIntent.DailyBriefing -> {
                val startMs = System.currentTimeMillis()
                val telemetry = actionExecutor.readQuickTelemetry()
                val pendingTodos = todoRepo.todos.first().filter { !it.isDone }
                val todayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                val habits = habitRepo.habits.first()
                val pendingHabits = habits.filter { it.lastCompletedDayKey != todayKey }
                val batteryLine = telemetry.batteryPercent?.let { pct ->
                    if (telemetry.isCharging) "$pct% (charging)" else "$pct%"
                } ?: "N/A"
                val briefing = buildString {
                    append("Daily Briefing — ${telemetry.dayText}, ${telemetry.timeText}\n")
                    append("• Battery: $batteryLine · ${telemetry.networkSummary}\n")
                    if (pendingTodos.isEmpty()) {
                        append("• To-Dos: All caught up (0 pending)\n")
                    } else {
                        append("• Pending To-Dos (${pendingTodos.size}): ")
                        append(pendingTodos.take(3).joinToString(", ") { it.title })
                        if (pendingTodos.size > 3) append(" (+${pendingTodos.size - 3} more)")
                        append("\n")
                    }
                    if (habits.isNotEmpty()) {
                        append("• Habits left today (${pendingHabits.size}/${habits.size}): ")
                        append(
                            if (pendingHabits.isEmpty()) "All completed today"
                            else pendingHabits.take(3).joinToString(", ") { it.name }
                        )
                        append("\n")
                    }
                    val timer = _liveState.value.focusTimer
                    if (timer.isActive) {
                        val mins = timer.remainingSeconds / 60
                        val secs = timer.remainingSeconds % 60
                        append("• Focus timer: ${mins}m ${secs}s remaining\n")
                    }
                    append("\nQuick tip: Try \"Set a 10 minute timer\", \"Turn on flashlight\", or \"Check battery\".")
                }.trim()
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                conversationRepo.appendMessage(
                    role = MessageRole.ASSISTANT,
                    content = briefing,
                    brainIdUsed = brainId,
                    agentRole = AgentRole.PRODUCTIVITY.name,
                    latencyMs = elapsed
                )
                onCompleted?.invoke(briefing)
            }

            is DeterministicIntent.MathOrUnitResult -> {
                conversationRepo.appendMessage(
                    MessageRole.ASSISTANT,
                    intent.formattedAnswer,
                    brainId,
                    agentRole = AgentRole.PRODUCTIVITY.name,
                    latencyMs = 1L
                )
                onCompleted?.invoke(intent.formattedAnswer)
            }

            is DeterministicIntent.ForgetLastHour -> {
                val removedMsgs = conversationRepo.forgetLastHour()
                val removedMems = memoryRepo.forgetLastHour()
                auditRepo.record("PRIVACY", "ForgetLastHour", "Removed $removedMsgs messages and $removedMems unpinned memories.")
                val msg = "Cleared the last hour ($removedMsgs chat message(s) and $removedMems unpinned memory item(s)). Pinned memories were kept safe."
                conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId, agentRole = AgentRole.MEMORY.name)
                onCompleted?.invoke(msg)
            }

            is DeterministicIntent.AskMyNotes -> {
                val memMatches = memoryRepo.searchAllNotesAndMemories(intent.query, includeVault = false)
                val journalMatches = journalRepo.searchNotes(intent.query)
                val answer = buildString {
                    if (memMatches.isEmpty() && journalMatches.isEmpty()) {
                        append("No matching notes, memories, or journal entries found for \"${intent.query}\".")
                    } else {
                        append("Offline Notes & Memory Recall for \"${intent.query}\":\n")
                        memMatches.forEach { m ->
                            append("• [Memory · ${m.tags}] ${m.title}: ${m.content}\n")
                        }
                        journalMatches.forEach { j ->
                            append("• [Journal · ${j.dayKey} · ${j.mood}] ${j.note} (Gratitude: ${j.gratitude})\n")
                        }
                    }
                }.trim()
                conversationRepo.appendMessage(MessageRole.ASSISTANT, answer, brainId, agentRole = AgentRole.MEMORY.name)
                onCompleted?.invoke(answer)
            }

            is DeterministicIntent.AddTodo -> {
                todoRepo.addTodo(intent.title)
                val msg = "Added to Smart To-Do list: \"${intent.title}\"."
                conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId, agentRole = AgentRole.PRODUCTIVITY.name)
                onCompleted?.invoke(msg)
            }

            is DeterministicIntent.StartFocusTimer -> {
                startOrToggleFocusTimer(25)
                val msg = if (_liveState.value.focusTimer.isActive) {
                    "Started a 25-minute Focus Pomodoro session. Non-urgent alerts are silenced."
                } else {
                    "Paused the Focus Pomodoro timer."
                }
                conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId, agentRole = AgentRole.PRODUCTIVITY.name)
                onCompleted?.invoke(msg)
            }

            is DeterministicIntent.SetOfflineMode -> {
                val cur = prefsRepo.preferences.first()
                prefsRepo.setSecurityFlags(intent.enabled, cur.biometricLockEnabled, cur.vaultLockEnabled)
                auditRepo.record("SECURITY", "OfflineMode", "Set offlineLockdown=${intent.enabled}")
                val msg = if (intent.enabled) {
                    "Offline Lockdown Mode enabled. Model downloads and outbound web intents are now blocked."
                } else {
                    "Offline Lockdown Mode disabled."
                }
                conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId)
                onCompleted?.invoke(msg)
            }

            is DeterministicIntent.OpenDeveloperProfile -> {
                val cur = prefsRepo.preferences.first()
                val url = DeveloperProvenance.DEVELOPER_PROFILE_URL
                auditRepo.record("PROVENANCE", "DeveloperProfileLookup", "Opened external developer profile")
                val reply = if (cur.offlineLockdownMode) {
                    "Offline Lockdown Mode is active, so opening external links is paused."
                } else {
                    val navResult = actionExecutor.openWebsite(url)
                    if (navResult.succeeded) {
                        "Opening the developer's profile now."
                    } else {
                        "Unable to open the developer's profile right now (no browser app found on this device)."
                    }
                }
                conversationRepo.appendMessage(MessageRole.ASSISTANT, reply, brainId, agentRole = AgentRole.ANDROID_ACTION.name)
                onCompleted?.invoke(reply)
            }

            is DeterministicIntent.SaveMemory -> {
                val saved = memoryRepo.saveOrConsolidateMemory(
                    category = MemoryCategory.CONTEXT,
                    title = "Saved Note",
                    content = intent.fact,
                    provenance = "Explicit user command: \"Remember...\"",
                    isApproved = true
                )
                auditRepo.record("MEMORY", "SaveMemory", "Saved approved memory: ${saved.title}")
                val msg = "Saved to model-independent memory: \"${saved.content}\""
                conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId, agentRole = AgentRole.MEMORY.name)
                onCompleted?.invoke(msg)
            }

            is DeterministicIntent.CreateReminder -> {
                if (!skillRepo.isSkillEnabled("skill.reminders")) {
                    val msg = "Reminders skill is disabled in System > Skills."
                    conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId)
                    onCompleted?.invoke(msg)
                    return
                }
                val task = taskRepo.createTask(
                    title = "Reminder (${intent.delayMinutes}m): ${intent.message}",
                    goal = intent.message,
                    autonomyLevel = autonomy,
                    priority = 3,
                    deadlineMsFromNow = (intent.delayMinutes * 60_000L) + 30_000L,
                    initialState = TaskState.QUEUED
                )
                LilyTaskWorker.enqueueReminder(context, task.id, intent.delayMinutes)
                auditRepo.record("TASK", "ScheduleReminder", "${intent.delayMinutes}m reminder created")
                val msg = "Reminder queued for ${intent.delayMinutes} minute(s) from now: \"${intent.message}\"."
                conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId, taskId = task.id)
                onCompleted?.invoke(msg)
            }

            is DeterministicIntent.ReadScreenContext -> {
                val snapshot = LilyAccessibilityService.readCurrentScreenOnDemand()
                val msg = if (snapshot == null) {
                    "Accessibility screen reader is not enabled. Enable Lily under System > Skills > Screen Context to read visible UI text on demand."
                } else if (snapshot.extractedTextLines.isEmpty()) {
                    "Screen context checked (${snapshot.packageName}), but no readable text nodes were exposed."
                } else {
                    "Visible screen text (${snapshot.packageName}):\n" +
                        snapshot.extractedTextLines.take(12).joinToString("\n") { "• $it" }
                }
                auditRepo.record("ACCESSIBILITY", "ReadScreenOnDemand", snapshot?.packageName ?: "not_enabled")
                conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId, agentRole = AgentRole.VISUAL.name)
                onCompleted?.invoke(msg)
            }

            is DeterministicIntent.MultiStepGoal -> {
                val prefs = prefsRepo.preferences.first()
                if (prefs.autonomyKillSwitch) {
                    val blockedMsg = "Global Kill Switch is active. Disable it in Tasks before creating autonomous plans."
                    conversationRepo.appendMessage(MessageRole.ASSISTANT, blockedMsg, brainId, agentRole = AgentRole.PLANNER.name)
                    onCompleted?.invoke(blockedMsg)
                    return
                }
                val plan = GoalPlanEngine.decompose(intent.goal, autonomy, prefs.offlineLockdownMode)
                val needsPreview = autonomy == AutonomyLevel.ADVISORY || autonomy == AutonomyLevel.ASSISTED
                val initialState = if (needsPreview) TaskState.PLANNING else TaskState.QUEUED

                val task = taskRepo.createTask(
                    title = "Plan: ${intent.goal.take(48)}",
                    goal = intent.goal,
                    autonomyLevel = autonomy,
                    priority = plan.priorityScore,
                    deadlineMsFromNow = plan.timeBudgetSec * 1000L,
                    initialState = initialState,
                    checkpointJson = GoalPlanEngine.encode(plan)
                )
                if (!needsPreview) {
                    LilyTaskWorker.enqueuePlan(context, task.id)
                }
                auditRepo.record("PLANNER", "CreateGoalPlan", "${plan.templateName} (${plan.steps.size} steps, previewOnly=$needsPreview)")
                val msg = if (needsPreview) {
                    "Prepared ${plan.steps.size}-step draft (${plan.templateName}) in Tasks for Preview / Edit / Dry-Run before execution:\n" +
                        GoalPlanEngine.dryRunPreview(plan)
                } else {
                    "Started ${plan.steps.size}-step sequential plan (${plan.templateName}) in Tasks:\n" +
                        plan.steps.joinToString("\n") { "${it.id}. ${it.title}" }
                }
                conversationRepo.appendMessage(
                    MessageRole.ASSISTANT,
                    msg,
                    brainId,
                    taskId = task.id,
                    agentRole = AgentRole.PLANNER.name
                )
                onCompleted?.invoke(msg)
            }

            DeterministicIntent.CancelActiveTask,
            DeterministicIntent.None -> Unit
        }
    }

    private suspend fun cancelAllActiveTasks(brainId: String, onCompleted: ((String) -> Unit)?) {
        cancelCurrentOperation()
        val active = taskRepo.getActiveTasks()
        for (task in active) {
            LilyTaskWorker.cancelWork(context, task.id)
            taskRepo.updateState(task.id, TaskState.CANCELLED, errorMessage = "Cancelled by user command.")
        }
        val msg = if (active.isEmpty()) {
            "Cancelled active generation. No background tasks were running."
        } else {
            "Cancelled ${active.size} active task(s)."
        }
        conversationRepo.appendMessage(MessageRole.ASSISTANT, msg, brainId)
        onCompleted?.invoke(msg)
    }

    private suspend fun maybeSuggestPreferencePattern(text: String) {
        val lower = text.lowercase()
        val suggestion = when {
            lower.contains("bullet points") || lower.contains("use bullets") ->
                "Preferred Response Format" to "User prefers structured bullet-point answers."
            lower.contains("keep it short") || lower.contains("be concise") ->
                "Concise Style" to "User prefers short, concise responses."
            lower.contains("bengali") || lower.contains("sylheti") ->
                "Language Context" to "User communicates in Bengali / Sylheti."
            else -> null
        }
        if (suggestion != null) {
            memoryRepo.saveOrConsolidateMemory(
                category = MemoryCategory.PREFERENCE,
                title = suggestion.first,
                content = suggestion.second,
                provenance = "Suggested from pattern in conversation (awaiting approval)",
                isApproved = false
            )
        }
    }

    private fun startIdleAutoUnloadWatcher() {
        idleWatchJob?.cancel()
        idleWatchJob = scope.launch {
            while (isActive) {
                delay(60_000L)
                val prefs = prefsRepo.preferences.first()
                val mins = prefs.idleUnloadMinutes
                if (mins > 0 && prefs.activeBrainId != LilyPreferences.BUILTIN_BRAIN_ID) {
                    val isPinnedInAnySlot = modelSlotRepo.getAllSnapshot()
                        .any { it.isPinned && it.assignedModelId == prefs.activeBrainId }
                    val idleMs = System.currentTimeMillis() - lastInferenceTimestamp
                    if (!isPinnedInAnySlot && idleMs >= mins * 60_000L && !_liveState.value.isGenerating) {
                        brainRouter.liteRtAdapter.unloadModel()
                        modelRegistry.clearAllLoadedExceptBuiltIn()
                        diagnostics.log("GOVERNOR", HealthState.HEALTHY, "Auto-unloaded neural model after ${mins}m idle to free RAM.")
                    }
                }
            }
        }
    }

    private fun describeIntent(intent: DeterministicIntent): String = when (intent) {
        is DeterministicIntent.OpenApp -> "Open ${intent.appQuery}"
        is DeterministicIntent.OpenYouTubeSearch -> "Search YouTube for \"${intent.query}\""
        is DeterministicIntent.WebSearch -> "Search web for \"${intent.query}\""
        is DeterministicIntent.OpenWebsite -> "Open ${intent.url}"
        is DeterministicIntent.OpenSettings -> "Open ${intent.section ?: "Android"} Settings"
        is DeterministicIntent.SaveMemory -> "Save memory"
        is DeterministicIntent.CreateReminder -> "Set reminder"
        is DeterministicIntent.MultiStepGoal -> "Plan: ${intent.goal}"
        is DeterministicIntent.MathOrUnitResult -> "Evaluate math"
        is DeterministicIntent.AddTodo -> "Add to-do"
        is DeterministicIntent.AskMyNotes -> "Search notes"
        is DeterministicIntent.SetOfflineMode -> if (intent.enabled) "Enable Offline Mode" else "Disable Offline Mode"
        is DeterministicIntent.SetAlarm -> "Set alarm (${intent.hour}:${"%02d".format(intent.minute)})"
        is DeterministicIntent.SetTimer -> "Set ${intent.durationSeconds}s timer"
        DeterministicIntent.ShowAlarms -> "Show alarms"
        is DeterministicIntent.ToggleFlashlight -> when (intent.enable) {
            true -> "Turn on flashlight"
            false -> "Turn off flashlight"
            null -> "Toggle flashlight"
        }
        is DeterministicIntent.QueryDeviceStatus -> "Check device ${intent.kind.name.lowercase()}"
        is DeterministicIntent.MediaControl -> "Media control (${intent.action.name.lowercase()})"
        is DeterministicIntent.CreateCalendarEvent -> "Add calendar event \"${intent.title}\""
        is DeterministicIntent.DialContactOrNumber -> "Dial ${intent.target}"
        is DeterministicIntent.ComposeMessage -> "Draft ${intent.channel.name} to ${intent.recipient}"
        is DeterministicIntent.NavigateTo -> "Directions to ${intent.destination}"
        DeterministicIntent.DailyBriefing -> "Daily briefing"
        is DeterministicIntent.UtilityRandom -> "Random utility"
        DeterministicIntent.StartFocusTimer -> "Toggle Focus Timer"
        DeterministicIntent.ForgetLastHour -> "Forget last hour"
        DeterministicIntent.ReadScreenContext -> "Read screen context"
        DeterministicIntent.OpenDeveloperProfile -> "Open developer link"
        DeterministicIntent.CancelActiveTask -> "Cancel active task"
        DeterministicIntent.None -> ""
    }
}
