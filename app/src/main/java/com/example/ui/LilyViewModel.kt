package com.example.ui

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.LilyApplication
import com.example.brain.AbCompareResult
import com.example.brain.DownloadProgress
import com.example.brain.RecommendedModelCatalogItem
import com.example.capability.accessibility.LilyAccessibilityService
import com.example.capability.action.ClipboardHelper
import com.example.capability.voice.VoiceUiState
import com.example.capability.voice.WakeWordEventBus
import com.example.capability.voice.WakeWordForegroundService
import com.example.core.data.db.AuditLogEntity
import com.example.core.data.db.ConversationMessageEntity
import com.example.core.data.db.DiagnosticEventEntity
import com.example.core.data.db.HabitEntity
import com.example.core.data.db.JournalEntryEntity
import com.example.core.data.db.LilyTaskEntity
import com.example.core.data.db.MacroEntity
import com.example.core.data.db.MemoryEntryEntity
import com.example.core.data.db.ModelSlotConfigEntity
import com.example.core.data.db.PodItemEntity
import com.example.core.data.db.RegisteredModelEntity
import com.example.core.data.db.SkillConfigEntity
import com.example.core.data.db.TodoItemEntity
import com.example.core.model.AutonomyLevel
import com.example.core.model.CompatibilityStatus
import com.example.core.model.HealthState
import com.example.core.model.LilyPreferences
import com.example.core.model.MemoryCategory
import com.example.core.model.MemoryPrivacyTier
import com.example.core.model.MessageRole
import com.example.core.model.ModelFormat
import com.example.core.model.ModelProfilePreset
import com.example.core.model.PersonaPreset
import com.example.core.model.SamplingSettings
import com.example.core.model.VoiceCallMode
import com.example.core.orchestrator.GovernorRecommendation
import com.example.core.orchestrator.OrchestratorLiveState
import com.example.core.rl.RlPolicySnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class DeviceResourceSnapshot(
    val totalRamMb: Long = 0,
    val availableRamMb: Long = 0,
    val thermalStatusLabel: String = "Nominal",
    val freeStorageGb: Long = 0,
    val governor: GovernorRecommendation = GovernorRecommendation(false, 100, false, "Nominal")
)

data class ModelDownloadUiState(
    val modelId: String? = null,
    val percent: Int = 0,
    val statusText: String = "",
    val isDownloading: Boolean = false
)

class LilyViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as LilyApplication).container
    private val prefsRepo = container.preferencesRepository
    private val orchestrator = container.orchestrator
    private val brainRouter = container.brainRouter
    private val voiceCoordinator = container.voiceCoordinator

    val preferences: StateFlow<LilyPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LilyPreferences())

    val messages: StateFlow<List<ConversationMessageEntity>> =
        container.conversationRepository.observeSession()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val liveState: StateFlow<OrchestratorLiveState> = orchestrator.liveState

    val tasks: StateFlow<List<LilyTaskEntity>> = container.taskRepository.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryEntryEntity>> = container.memoryRepository.memories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val models: StateFlow<List<RegisteredModelEntity>> = container.modelRegistryRepository.models
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val modelSlots: StateFlow<List<ModelSlotConfigEntity>> = container.modelSlotRepository.slots
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val diagnostics: StateFlow<List<DiagnosticEventEntity>> = container.diagnosticsRepository.events
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val skills: StateFlow<List<SkillConfigEntity>> = container.skillRepository.skills
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val journalEntries: StateFlow<List<JournalEntryEntity>> = container.journalRepository.entries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val habits: StateFlow<List<HabitEntity>> = container.habitRepository.habits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val macros: StateFlow<List<MacroEntity>> = container.macroRepository.macros
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todos: StateFlow<List<TodoItemEntity>> = container.todoRepository.todos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val podItems: StateFlow<List<PodItemEntity>> = container.podRepository.items
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = container.auditRepository.logs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceState: StateFlow<VoiceUiState> = voiceCoordinator.state
    val wakeWordRunning: StateFlow<Boolean> = WakeWordEventBus.isRunning
    val wakeWordStatusNote: StateFlow<String> = WakeWordEventBus.lastTriggerNote
    val accessibilityConnected: StateFlow<Boolean> = LilyAccessibilityService.isConnected
    val rlPolicy: StateFlow<RlPolicySnapshot> = container.rlEngine.snapshot

    private val _downloadState = MutableStateFlow(ModelDownloadUiState())
    val downloadState: StateFlow<ModelDownloadUiState> = _downloadState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _deviceResources = MutableStateFlow(readDeviceResources())
    val deviceResources: StateFlow<DeviceResourceSnapshot> = _deviceResources.asStateFlow()

    private val _exportedMemoryJson = MutableStateFlow<String?>(null)
    val exportedMemoryJson: StateFlow<String?> = _exportedMemoryJson.asStateFlow()

    private val _exportedAuditJson = MutableStateFlow<String?>(null)
    val exportedAuditJson: StateFlow<String?> = _exportedAuditJson.asStateFlow()

    private val _exportedProfileJson = MutableStateFlow<String?>(null)
    val exportedProfileJson: StateFlow<String?> = _exportedProfileJson.asStateFlow()

    private val _abCompareResult = MutableStateFlow<AbCompareResult?>(null)
    val abCompareResult: StateFlow<AbCompareResult?> = _abCompareResult.asStateFlow()

    private val _isComparing = MutableStateFlow(false)
    val isComparing: StateFlow<Boolean> = _isComparing.asStateFlow()

    private val _manualBrainOverrideId = MutableStateFlow<String?>(null)
    val manualBrainOverrideId: StateFlow<String?> = _manualBrainOverrideId.asStateFlow()

    private val _isAppUnlocked = MutableStateFlow(false)
    val isAppUnlocked: StateFlow<Boolean> = _isAppUnlocked.asStateFlow()

    private val _isVaultUnlocked = MutableStateFlow(false)
    val isVaultUnlocked: StateFlow<Boolean> = _isVaultUnlocked.asStateFlow()

    private val _pendingSharedText = MutableStateFlow<String?>(null)
    val pendingSharedText: StateFlow<String?> = _pendingSharedText.asStateFlow()

    private val _autoLoadOnDeviceImport = MutableStateFlow(true)
    val autoLoadOnDeviceImport: StateFlow<Boolean> = _autoLoadOnDeviceImport.asStateFlow()

    val recommendedModels: List<RecommendedModelCatalogItem> = container.modelFileManager.recommendedCatalog
    val personas: List<PersonaPreset> = PersonaPreset.defaults

    private var downloadJob: Job? = null

    init {
        viewModelScope.launch {
            runCatching {
                val initialPrefs = prefsRepo.preferences.first()
                _isAppUnlocked.value = !initialPrefs.biometricLockEnabled
                _isVaultUnlocked.value = !initialPrefs.vaultLockEnabled
                voiceCoordinator.initialize(initialPrefs) { spokenText ->
                    sendVoiceTranscript(spokenText)
                }
                preferences.collect { updated ->
                    voiceCoordinator.updatePreferences(updated)
                }
            }.onFailure {
                _isAppUnlocked.value = true
                _isVaultUnlocked.value = true
            }
        }
        viewModelScope.launch {
            WakeWordEventBus.wakeTriggered.collect { event ->
                if (event.trailingCommand.isNotBlank()) {
                    voiceCoordinator.openVoiceSession(startListeningNow = false)
                    sendVoiceTranscript(event.trailingCommand)
                } else {
                    voiceCoordinator.openVoiceSession(startListeningNow = true)
                }
            }
        }
    }

    fun sendMessage(text: String) = orchestrator.submitUserMessage(
        rawText = text,
        manualBrainOverride = _manualBrainOverrideId.value
    )

    fun setManualBrainOverride(id: String?) {
        if (id == null) {
            _manualBrainOverrideId.value = null
            return
        }
        val selected = models.value.firstOrNull { it.id == id }
        if (selected != null && selected.format != ModelFormat.LITERT_LM.name && selected.id != LilyPreferences.BUILTIN_BRAIN_ID) {
            _statusBanner.value = "${selected.displayName} (${selected.format}) is metadata-inspected only; select a .litertlm model to run on-device."
            return
        }
        _manualBrainOverrideId.value = id
        if (id != LilyPreferences.BUILTIN_BRAIN_ID && selected != null) {
            if (selected.compatibilityStatus == CompatibilityStatus.COMPATIBLE.name && !selected.isLoaded) {
                loadModel(selected.id, preferGpu = false)
            }
        }
    }

    fun onIncomingSharedText(sharedText: String) {
        if (sharedText.isNotBlank()) {
            _pendingSharedText.value = sharedText.trim()
        }
    }

    fun processSharedText(actionPrompt: String) {
        val shared = _pendingSharedText.value ?: return
        _pendingSharedText.value = null
        orchestrator.submitUserMessage(
            rawText = "$actionPrompt:\n$shared",
            fromExternalShareOrClipboard = "AndroidShare"
        )
    }

    fun dismissSharedText() {
        _pendingSharedText.value = null
    }

    fun analyzeClipboardText() {
        val cleaned = ClipboardHelper.readCleanedClipboardText(getApplication())
        if (cleaned == null) {
            _statusBanner.value = "Clipboard is empty or restricted by Android background focus."
        } else {
            orchestrator.submitUserMessage(
                rawText = "Clean & summarize clipboard:\n$cleaned",
                fromExternalShareOrClipboard = "Clipboard"
            )
        }
    }

    private fun sendVoiceTranscript(spokenText: String) {
        voiceCoordinator.onResponseStreamingStarted()
        orchestrator.submitUserMessage(
            rawText = spokenText,
            fromVoice = true,
            manualBrainOverride = _manualBrainOverrideId.value,
            onStreamChunk = { chunk ->
                val shouldSpeak = preferences.value.ttsAutoSpeakInVoiceMode
                voiceCoordinator.onResponseTextChunk(chunk, shouldSpeak = shouldSpeak)
            },
            onCompleted = { finalText ->
                val shouldSpeak = preferences.value.ttsAutoSpeakInVoiceMode
                voiceCoordinator.onResponseCompleted(finalText, shouldSpeak = shouldSpeak)
            }
        )
    }

    fun setActivePersona(preset: PersonaPreset) {
        viewModelScope.launch {
            prefsRepo.setActivePersonaId(preset.id)
            val cur = preferences.value
            prefsRepo.updateVoiceSettings(
                ttsEnabled = cur.ttsEnabled,
                autoSpeak = cur.ttsAutoSpeakInVoiceMode,
                speechRate = preset.speechRate,
                pitch = preset.speechPitch,
                continuousVoice = cur.continuousVoiceMode,
                bargeIn = cur.bargeInEnabled,
                languageTag = cur.recognitionLanguageTag
            )
            container.auditRepository.record("PERSONA", "SwitchPersona", "Switched to ${preset.name}")
        }
    }

    fun toggleFocusTimer(minutes: Int = 25) = orchestrator.startOrToggleFocusTimer(minutes)

    fun openVoiceSession() = voiceCoordinator.openVoiceSession()
    fun closeVoiceSession() = voiceCoordinator.closeVoiceSession()
    fun resumeVoiceListening() = voiceCoordinator.startListening()
    fun interruptVoiceAndListen() = voiceCoordinator.interruptAndListen()
    fun toggleVoiceMute() = voiceCoordinator.toggleMute()
    fun togglePauseVoiceCall() = voiceCoordinator.togglePauseCall()
    fun cancelGeneration() = orchestrator.cancelCurrentOperation()
    fun confirmPendingAction(approve: Boolean) = orchestrator.confirmPendingAction(approve)
    fun clearFallbackBanner() = orchestrator.clearFallbackBanner()
    fun clearStatusBanner() { _statusBanner.value = null }

    fun clearConversation() {
        viewModelScope.launch {
            brainRouter.resetActiveConversation()
            container.conversationRepository.clearSession()
        }
    }

    fun submitMessageFeedback(messageId: String, positive: Boolean) {
        orchestrator.submitExplicitFeedback(messageId, positive)
    }

    fun speakMessage(text: String) {
        voiceCoordinator.speakMessageAloud(text)
    }

    fun regenerateReply(assistantMessageId: String) {
        val history = messages.value
        val targetIdx = history.indexOfFirst { it.id == assistantMessageId }
        val priorUserMsg = if (targetIdx > 0) {
            history.subList(0, targetIdx).lastOrNull { it.role == MessageRole.USER.name }
        } else {
            history.lastOrNull { it.role == MessageRole.USER.name }
        } ?: return
        sendMessage(priorUserMsg.content)
    }

    // Autonomy & Task Actions
    fun setAutonomyLevel(level: AutonomyLevel) {
        viewModelScope.launch { prefsRepo.setAutonomyLevel(level) }
    }

    fun setPrioritizeConversation(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPrioritizeConversation(enabled) }
    }

    fun setAutonomyKillSwitch(enabled: Boolean) {
        orchestrator.setAutonomyKillSwitch(enabled)
        _statusBanner.value = if (enabled) "Global Kill Switch activated: all autonomous tasks stopped." else "Kill Switch cleared."
    }

    fun setRequireChargingForHeavyTasks(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setRequireChargingForHeavyTasks(enabled) }
    }

    fun updateTaskPlanSteps(taskId: String, stepTitles: List<String>) {
        orchestrator.updateTaskPlanSteps(taskId, stepTitles)
        _statusBanner.value = "Updated plan steps."
    }

    fun startPlannedTask(taskId: String) {
        orchestrator.startPlannedTask(taskId)
    }

    fun saveTaskAsMacro(task: LilyTaskEntity) {
        val plan = com.example.core.orchestrator.GoalPlanEngine.decodeOrRepair(
            task.checkpointJson,
            task.goal,
            preferences.value.autonomyLevel,
            preferences.value.offlineLockdownMode
        )
        val commands = plan.steps.joinToString("\n") { it.title }.ifBlank { task.goal }
        viewModelScope.launch {
            container.macroRepository.saveMacro(
                name = task.title.removePrefix("Plan: ").take(32),
                triggerPhrase = task.goal.lowercase().take(36),
                commandsJoined = commands
            )
            _statusBanner.value = "Saved \"${task.title}\" as a reusable macro."
        }
    }

    fun pauseOrCancelTask(taskId: String, cancel: Boolean) = orchestrator.pauseOrCancelTask(taskId, cancel)
    fun resumeTask(taskId: String) = orchestrator.resumePausedTask(taskId)
    fun clearFinishedTasks() {
        viewModelScope.launch { container.taskRepository.clearFinished() }
    }

    // Macros
    fun saveMacro(name: String, trigger: String, commandsJoined: String) {
        if (name.isBlank() || trigger.isBlank() || commandsJoined.isBlank()) return
        viewModelScope.launch {
            container.macroRepository.saveMacro(name, trigger, commandsJoined)
        }
    }

    fun runMacro(macro: MacroEntity) = orchestrator.submitUserMessage(macro.triggerPhrase)

    fun deleteMacro(id: String) {
        viewModelScope.launch { container.macroRepository.delete(id) }
    }

    // Life Hub: Journal, Habits, To-Dos, POD Studio
    fun addJournalCheckIn(mood: String, gratitude: String, note: String) {
        if (note.isBlank() && gratitude.isBlank()) return
        viewModelScope.launch { container.journalRepository.addCheckIn(mood, gratitude, note) }
    }

    fun deleteJournalEntry(id: String) {
        viewModelScope.launch { container.journalRepository.delete(id) }
    }

    fun addHabit(name: String) {
        viewModelScope.launch { container.habitRepository.addHabit(name) }
    }

    fun completeHabitToday(id: String) {
        viewModelScope.launch { container.habitRepository.markCompletedToday(id) }
    }

    fun deleteHabit(id: String) {
        viewModelScope.launch { container.habitRepository.delete(id) }
    }

    fun addTodo(title: String, priority: Int, tag: String) {
        viewModelScope.launch { container.todoRepository.addTodo(title, priority, tag) }
    }

    fun toggleTodoDone(id: String, done: Boolean) {
        viewModelScope.launch { container.todoRepository.setDone(id, done) }
    }

    fun deleteTodo(id: String) {
        viewModelScope.launch { container.todoRepository.delete(id) }
    }

    fun generatePodDraft(niche: String, revenueDollars: Double, expenseDollars: Double) {
        viewModelScope.launch { container.podRepository.generateAndSaveDraft(niche, revenueDollars, expenseDollars) }
    }

    fun togglePodPlatform(item: PodItemEntity, platform: String) {
        viewModelScope.launch { container.podRepository.togglePlatformUploaded(item, platform) }
    }

    fun deletePodItem(id: String) {
        viewModelScope.launch { container.podRepository.delete(id) }
    }

    // Memory Actions
    fun approveMemory(id: String) {
        viewModelScope.launch { container.memoryRepository.approveMemory(id) }
    }

    fun togglePinMemory(id: String, pinned: Boolean) {
        viewModelScope.launch { container.memoryRepository.setPinned(id, pinned) }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch { container.memoryRepository.deleteMemory(id) }
    }

    fun forgetLastHour() {
        orchestrator.submitUserMessage("Forget last hour")
    }

    fun addManualMemory(
        category: MemoryCategory,
        title: String,
        content: String,
        tier: MemoryPrivacyTier,
        tags: String,
        pinned: Boolean,
        expireHours: Int?
    ) {
        if (content.isBlank()) return
        viewModelScope.launch {
            val expiresAt = expireHours?.let { System.currentTimeMillis() + it * 3_600_000L }
            container.memoryRepository.saveOrConsolidateMemory(
                category = category,
                title = title.ifBlank { category.label },
                content = content,
                provenance = "Manual user entry",
                isApproved = true,
                privacyTier = tier,
                tags = tags.ifBlank { "personal" },
                isPinned = pinned,
                expiresAt = expiresAt
            )
            container.auditRepository.record("MEMORY", "ManualAdd", "Added ${tier.name} memory tagged [$tags]")
        }
    }

    fun exportMemories() {
        viewModelScope.launch { _exportedMemoryJson.value = container.memoryRepository.exportMemoriesJson() }
    }

    fun dismissExportedMemory() { _exportedMemoryJson.value = null }

    // Brain Management Actions
    fun downloadRecommendedModel(item: RecommendedModelCatalogItem) {
        if (_downloadState.value.isDownloading) return
        downloadJob = viewModelScope.launch {
            _downloadState.value = ModelDownloadUiState(
                modelId = item.id,
                percent = 0,
                statusText = "Starting download for ${item.displayName}...",
                isDownloading = true
            )
            container.modelFileManager.downloadRecommendedModel(
                item = item,
                offlineLockdown = preferences.value.offlineLockdownMode
            ).collect { progress ->
                when (progress) {
                    is DownloadProgress.InProgress -> {
                        val mb = progress.downloadedBytes / (1024 * 1024)
                        _downloadState.value = ModelDownloadUiState(
                            modelId = item.id,
                            percent = progress.percent,
                            statusText = "Downloading ${item.displayName}: ${progress.percent}% ($mb MB)",
                            isDownloading = true
                        )
                    }
                    is DownloadProgress.Completed -> {
                        val entity = RegisteredModelEntity(
                            id = item.id,
                            displayName = item.displayName,
                            format = ModelFormat.LITERT_LM.name,
                            localPath = progress.file.absolutePath,
                            sizeBytes = progress.bytesWritten,
                            architecture = item.architecture,
                            quantization = item.quantization,
                            contextLength = item.contextLength,
                            chatTemplate = "embedded-litertlm",
                            isLoaded = false,
                            isPrimary = false,
                            compatibilityStatus = CompatibilityStatus.COMPATIBLE.name,
                            compatibilityNotes = item.notes,
                            supportsGpu = true
                        )
                        container.modelRegistryRepository.upsert(entity)
                        _downloadState.value = ModelDownloadUiState(isDownloading = false)
                        _statusBanner.value = "${item.displayName} downloaded. Tap Load CPU or Load GPU to start chatting."
                    }
                    is DownloadProgress.Failed -> {
                        _downloadState.value = ModelDownloadUiState(isDownloading = false)
                        _statusBanner.value = progress.reason
                    }
                }
            }
        }
    }

    fun cancelModelDownload() {
        downloadJob?.cancel()
        _downloadState.value = ModelDownloadUiState(isDownloading = false)
        _statusBanner.value = "Model download cancelled."
    }

    fun setAutoLoadOnDeviceImport(enabled: Boolean) {
        _autoLoadOnDeviceImport.value = enabled
    }

    fun importModelUri(uri: Uri) {
        viewModelScope.launch {
            _statusBanner.value = "Reading selected model file from device..."
            _downloadState.value = ModelDownloadUiState(
                modelId = "device-import",
                percent = 0,
                statusText = "Preparing model file from device storage...",
                isDownloading = true
            )
            runCatching {
                val res = container.modelFileManager.importFromUri(uri) { copied, total ->
                    val copiedMb = copied / (1024 * 1024)
                    val pct = if (total > 0) ((copied * 100) / total).toInt().coerceIn(0, 100) else 0
                    val text = if (total > 0) {
                        val totalMb = total / (1024 * 1024)
                        "Loading model from device: $pct% ($copiedMb / $totalMb MB)"
                    } else {
                        "Loading model from device: $copiedMb MB copied..."
                    }
                    _downloadState.value = ModelDownloadUiState(
                        modelId = "device-import",
                        percent = pct,
                        statusText = text,
                        isDownloading = true
                    )
                }
                if (res.isSuccess) {
                    val model = res.getOrThrow()
                    container.modelRegistryRepository.upsert(model)
                    if (model.format == ModelFormat.LITERT_LM.name) {
                        if (_autoLoadOnDeviceImport.value) {
                            _downloadState.value = ModelDownloadUiState(
                                modelId = model.id,
                                percent = 100,
                                statusText = "Initializing ${model.displayName} in memory...",
                                isDownloading = true
                            )
                            val activated = brainRouter.activatePrimaryBrain(model.id)
                            _downloadState.value = ModelDownloadUiState(isDownloading = false)
                            if (activated.isSuccess) {
                                _manualBrainOverrideId.value = null
                                _statusBanner.value = "Loaded from phone storage & activated: ${model.displayName}."
                            } else {
                                _statusBanner.value = "Imported ${model.displayName}, but auto-load failed: ${activated.exceptionOrNull()?.message}. Tap Load Model (CPU) below."
                            }
                            refreshDeviceResources()
                        } else {
                            _downloadState.value = ModelDownloadUiState(isDownloading = false)
                            _statusBanner.value = "Imported ${model.displayName} from phone storage. Tap Load Model (CPU) below to run."
                        }
                    } else {
                        _downloadState.value = ModelDownloadUiState(isDownloading = false)
                        _statusBanner.value = "Inspected ${model.displayName} (${model.format} · ${model.architecture})."
                    }
                    container.diagnosticsRepository.log(
                        "BRAIN_ENGINE",
                        HealthState.HEALTHY,
                        "Imported ${model.displayName} [${model.format}] -> ${model.compatibilityStatus}."
                    )
                } else {
                    _downloadState.value = ModelDownloadUiState(isDownloading = false)
                    _statusBanner.value = res.exceptionOrNull()?.message ?: "Failed to load model from device."
                }
            }.onFailure { err ->
                _downloadState.value = ModelDownloadUiState(isDownloading = false)
                _statusBanner.value = "Device import error: ${err.message ?: err.javaClass.simpleName}"
            }
        }
    }

    fun loadModel(modelId: String, preferGpu: Boolean = false) {
        viewModelScope.launch {
            _statusBanner.value = "Loading model into memory..."
            val res = brainRouter.loadModel(modelId, preferGpu, activateAsPrimary = true)
            if (res.isSuccess) {
                _manualBrainOverrideId.value = null
                _statusBanner.value = "Loaded & activated: ${res.getOrNull()}"
            } else {
                _statusBanner.value = "Load failed: ${res.exceptionOrNull()?.message}"
            }
            refreshDeviceResources()
        }
    }

    fun unloadModel(modelId: String) {
        viewModelScope.launch {
            brainRouter.unloadModel(modelId)
            _statusBanner.value = "Unloaded model safely."
            refreshDeviceResources()
        }
    }

    fun activatePrimaryBrain(modelId: String) {
        viewModelScope.launch {
            val res = brainRouter.activatePrimaryBrain(modelId)
            if (res.isSuccess) {
                _manualBrainOverrideId.value = null
                _statusBanner.value = "Primary brain updated."
            } else {
                _statusBanner.value = "Activation failed: ${res.exceptionOrNull()?.message}."
            }
            refreshDeviceResources()
        }
    }

    fun updateModelSystemPrompt(modelId: String, prompt: String) {
        viewModelScope.launch { container.modelRegistryRepository.updateCustomPrompt(modelId, prompt) }
    }

    fun removeModel(model: RegisteredModelEntity) {
        viewModelScope.launch {
            brainRouter.removeModel(model)
            _statusBanner.value = "Removed ${model.displayName}."
            refreshDeviceResources()
        }
    }

    fun updateSampling(sampling: SamplingSettings) {
        viewModelScope.launch { prefsRepo.updateSampling(sampling) }
    }

    fun updateGovernorConfig(thermalGovernor: Boolean, idleUnloadMinutes: Int) {
        viewModelScope.launch { prefsRepo.setGovernorConfig(thermalGovernor, idleUnloadMinutes) }
    }

    fun assignModelSlot(slot: ModelSlotConfigEntity) {
        viewModelScope.launch {
            container.modelSlotRepository.upsertSlot(slot)
            _statusBanner.value = "Updated ${slot.slotRole} slot."
        }
    }

    fun applySmartCombo(comboId: String) {
        viewModelScope.launch {
            val msg = container.modelSlotRepository.applySmartCombo(comboId, models.value)
            _statusBanner.value = msg
        }
    }

    fun setModelRoutingAndProfile(autoRouting: Boolean, smartCompression: Boolean, profile: ModelProfilePreset) {
        viewModelScope.launch {
            prefsRepo.setModelRoutingAndProfile(autoRouting, smartCompression, profile)
            _statusBanner.value = "Profile set to ${profile.label}."
        }
    }

    fun updateOnlineAndRlConfig(onlineFallback: Boolean, autoRl: Boolean) {
        viewModelScope.launch {
            prefsRepo.setOnlineAndRlConfig(onlineFallback, autoRl)
            _statusBanner.value = "Updated Online Fallback ($onlineFallback) & Self-Learning RL ($autoRl)."
        }
    }

    fun resetRlPolicy() {
        container.rlEngine.resetPolicy()
        _statusBanner.value = "Self-learning RL policy and learned fact cache reset."
    }

    fun runBenchmark(modelId: String) {
        viewModelScope.launch {
            _statusBanner.value = "Running local speed benchmark..."
            val res = brainRouter.runModelBenchmark(modelId)
            _statusBanner.value = if (res.isSuccess) {
                val (tps, ms) = res.getOrThrow()
                "Benchmark complete: ${"%.1f".format(tps)} tok/s (${ms}ms)"
            } else {
                "Benchmark failed: ${res.exceptionOrNull()?.message}"
            }
            refreshDeviceResources()
        }
    }

    fun runAbCompare(prompt: String, modelIdA: String, modelIdB: String) {
        if (prompt.isBlank() || _isComparing.value) return
        viewModelScope.launch {
            _isComparing.value = true
            _abCompareResult.value = brainRouter.runAbCompare(prompt.trim(), modelIdA, modelIdB, preferences.value)
            _isComparing.value = false
            refreshDeviceResources()
        }
    }

    fun clearAbCompare() { _abCompareResult.value = null }

    fun exportProfileBundle() {
        viewModelScope.launch {
            _exportedProfileJson.value = container.modelSlotRepository.exportProfileBundle(preferences.value)
        }
    }

    fun dismissProfileExport() { _exportedProfileJson.value = null }

    // Security & Audit
    fun setSecurityFlags(offlineLockdown: Boolean, biometricLock: Boolean, vaultLock: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSecurityFlags(offlineLockdown, biometricLock, vaultLock)
            if (!biometricLock) _isAppUnlocked.value = true
            if (!vaultLock) _isVaultUnlocked.value = true
            container.auditRepository.record(
                "SECURITY",
                "SecurityPolicyUpdated",
                "offline=$offlineLockdown, appLock=$biometricLock, vaultLock=$vaultLock"
            )
        }
    }

    fun markAppUnlocked() { _isAppUnlocked.value = true }
    fun markVaultUnlocked() { _isVaultUnlocked.value = true }
    fun lockVault() { _isVaultUnlocked.value = false }

    fun exportAuditLogs() {
        viewModelScope.launch { _exportedAuditJson.value = container.auditRepository.exportJson() }
    }

    fun dismissAuditExport() { _exportedAuditJson.value = null }

    fun triggerPanicWipe() {
        viewModelScope.launch {
            container.panicWipeAllUserData()
            _statusBanner.value = "Panic wipe completed. Local chats, memories, tasks, and models erased."
        }
    }

    // Voice, Wake-Word, Theme & Skills
    fun updateVoiceSettings(
        ttsEnabled: Boolean,
        autoSpeak: Boolean,
        speechRate: Float,
        pitch: Float,
        continuousVoice: Boolean,
        bargeIn: Boolean,
        languageTag: String
    ) {
        viewModelScope.launch {
            prefsRepo.updateVoiceSettings(ttsEnabled, autoSpeak, speechRate, pitch, continuousVoice, bargeIn, languageTag)
        }
    }

    fun updateAdvancedVoiceOptions(
        ptt: Boolean,
        shortReply: Boolean,
        filler: Boolean,
        sleepMins: Int,
        callMode: VoiceCallMode,
        ttsVoiceName: String
    ) {
        viewModelScope.launch {
            prefsRepo.setAdvancedVoiceOptions(ptt, shortReply, filler, sleepMins, callMode, ttsVoiceName)
        }
    }

    fun toggleWakeWordService(enable: Boolean, phrase: String, sensitivity: Float) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            if (enable) {
                val started = WakeWordForegroundService.start(app, phrase, sensitivity)
                prefsRepo.setWakeWordConfig(started, phrase, sensitivity)
                if (!started) {
                    _statusBanner.value = WakeWordEventBus.lastTriggerNote.value
                }
            } else {
                prefsRepo.setWakeWordConfig(false, phrase, sensitivity)
                WakeWordForegroundService.stop(app)
            }
        }
    }

    fun setSkillEnabled(skillId: String, enabled: Boolean) {
        viewModelScope.launch { container.skillRepository.setSkillEnabled(skillId, enabled) }
    }

    fun setProactiveConfig(enabled: Boolean, quietStart: Int, quietEnd: Int) {
        viewModelScope.launch { prefsRepo.setProactiveConfig(enabled, quietStart, quietEnd) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDarkTheme(enabled) }
    }

    fun refreshDeviceResources() {
        _deviceResources.value = readDeviceResources()
    }

    fun clearDiagnostics() {
        viewModelScope.launch { container.diagnosticsRepository.clearAll() }
    }

    private fun readDeviceResources(): DeviceResourceSnapshot {
        return runCatching {
            val ctx = getApplication<Application>()
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)

            val gov = container.thermalGovernor.evaluate()
            val freeGb = File(ctx.filesDir.absolutePath).usableSpace / (1024L * 1024L * 1024L)
            DeviceResourceSnapshot(
                totalRamMb = memInfo.totalMem / (1024L * 1024L),
                availableRamMb = memInfo.availMem / (1024L * 1024L),
                thermalStatusLabel = gov.thermalStatusLabel,
                freeStorageGb = freeGb,
                governor = gov
            )
        }.getOrDefault(DeviceResourceSnapshot())
    }

    override fun onCleared() {
        voiceCoordinator.release()
        super.onCleared()
    }

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
