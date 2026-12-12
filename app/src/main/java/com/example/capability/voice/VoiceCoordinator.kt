package com.example.capability.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.example.core.model.HealthState
import com.example.core.model.LilyPreferences
import com.example.core.model.VoicePhase
import com.example.core.model.VoiceTtsOption
import com.example.core.orchestrator.ThermalBatteryGovernor
import com.example.core.repository.DiagnosticsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class VoiceUiState(
    val isVoiceModeOpen: Boolean = false,
    val phase: VoicePhase = VoicePhase.IDLE,
    val partialTranscript: String = "",
    val finalTranscript: String = "",
    val currentResponsePreview: String = "",
    val isMuted: Boolean = false,
    val isPausedByUser: Boolean = false,
    val ttsReady: Boolean = false,
    val isOnDeviceSttAvailable: Boolean = false,
    val sttBackendNote: String = "Checking speech recognition backend...",
    val statusNote: String = "Tap orb to start speaking",
    val audioRouteLabel: String = "Phone Speaker",
    val isBluetoothRouted: Boolean = false,
    val echoCancelerAvailable: Boolean = false,
    val batteryAwarePttForced: Boolean = false,
    val sleepTimerRemainingSec: Int = 0,
    val availableTtsVoices: List<VoiceTtsOption> = emptyList()
)

/**
 * Coordinates SpeechRecognizer (STT), TextToSpeech (TTS), Bluetooth/AEC audio routing,
 * sentence-chunked playback, latency filler cues, sleep timer, and instant barge-in.
 */
class VoiceCoordinator(
    private val context: Context,
    private val diagnostics: DiagnosticsRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager: AudioManager? = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val governor = ThermalBatteryGovernor(context)

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(block)
        } else {
            mainHandler.post { runCatching(block) }
        }
    }

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private var currentPrefs: LilyPreferences = LilyPreferences()
    private var onFinalTranscriptCallback: ((String) -> Unit)? = null

    private var spokenLengthCursor = 0
    private val activeUtterances = ConcurrentHashMap.newKeySet<String>()
    private var pendingAloudText: String? = null
    private var fillerJob: Job? = null
    private var sleepJob: Job? = null

    fun initialize(prefs: LilyPreferences, onFinalTranscript: (String) -> Unit) {
        currentPrefs = prefs
        onFinalTranscriptCallback = onFinalTranscript
        runCatching { detectSttAndAudioHardware() }
        runCatching { ensureTtsInitialized() }
    }

    fun updatePreferences(prefs: LilyPreferences) {
        currentPrefs = prefs
        runCatching {
            textToSpeech?.apply {
                setSpeechRate(prefs.ttsSpeechRate)
                setPitch(prefs.ttsPitch)
                val locale = Locale.forLanguageTag(prefs.recognitionLanguageTag)
                if (isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) {
                    language = locale
                }
                if (prefs.voiceTtsVoiceName.isNotBlank()) {
                    runCatching { voices?.firstOrNull { it.name == prefs.voiceTtsVoiceName } }
                        .getOrNull()
                        ?.let { voice = it }
                }
            }
        }
        if (prefs.voiceSleepTimerMinutes > 0 && _state.value.isVoiceModeOpen && sleepJob?.isActive != true) {
            startSleepTimer(prefs.voiceSleepTimerMinutes)
        } else if (prefs.voiceSleepTimerMinutes == 0) {
            cancelSleepTimer()
        }
    }

    private fun detectSttAndAudioHardware() {
        val onDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        } else {
            false
        }
        val anyAvailable = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
        val note = when {
            onDevice -> "On-device offline speech recognition ready."
            anyAvailable -> "System SpeechRecognizer ready (offline pack preferred)."
            else -> "No Android SpeechRecognizer provider available."
        }
        val aecAvailable = runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)
        val (routeLabel, btConnected) = runCatching { detectAudioRoute() }.getOrDefault("Speakerphone" to false)
        _state.update {
            it.copy(
                isOnDeviceSttAvailable = onDevice,
                sttBackendNote = note,
                echoCancelerAvailable = aecAvailable,
                audioRouteLabel = routeLabel,
                isBluetoothRouted = btConnected
            )
        }
    }

    private fun detectAudioRoute(): Pair<String, Boolean> {
        val outputs = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val btDevice = outputs.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        if (btDevice != null) {
            val name = btDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
            return name to true
        }
        val wired = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (wired != null) return "Wired Headset" to false
        return "Speakerphone" to false
    }

    private fun ensureTtsInitialized() {
        if (textToSpeech != null) return
        textToSpeech = runCatching {
            TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val tts = textToSpeech ?: return@TextToSpeech
                val locale = Locale.forLanguageTag(currentPrefs.recognitionLanguageTag)
                tts.language = if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) {
                    locale
                } else {
                    Locale.getDefault()
                }
                tts.setSpeechRate(currentPrefs.ttsSpeechRate)
                tts.setPitch(currentPrefs.ttsPitch)

                val voiceOptions = runCatching {
                    tts.voices.orEmpty()
                        .filter { !it.isNetworkConnectionRequired }
                        .sortedBy { it.locale.toLanguageTag() }
                        .take(18)
                        .map { v ->
                            VoiceTtsOption(
                                name = v.name,
                                localeTag = v.locale.toLanguageTag(),
                                requiresNetwork = v.isNetworkConnectionRequired
                            )
                        }
                }.getOrDefault(emptyList())

                if (currentPrefs.voiceTtsVoiceName.isNotBlank()) {
                    runCatching { tts.voices?.firstOrNull { it.name == currentPrefs.voiceTtsVoiceName } }
                        .getOrNull()
                        ?.let { tts.voice = it }
                }

                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        scope.launch {
                            _state.update {
                                it.copy(phase = VoicePhase.SPEAKING, statusNote = "Lily is speaking...")
                            }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        scope.launch {
                            if (utteranceId != null) activeUtterances.remove(utteranceId)
                            if (activeUtterances.isEmpty()) {
                                abandonAudioFocus()
                                val ui = _state.value
                                val canContinueHandsFree = ui.isVoiceModeOpen &&
                                    currentPrefs.continuousVoiceMode &&
                                    !currentPrefs.voicePushToTalk &&
                                    !ui.batteryAwarePttForced &&
                                    !ui.isMuted &&
                                    !ui.isPausedByUser
                                if (canContinueHandsFree) {
                                    startListening()
                                } else {
                                    _state.update {
                                        it.copy(
                                            phase = if (ui.isMuted || ui.isPausedByUser) VoicePhase.PAUSED else VoicePhase.IDLE,
                                            statusNote = when {
                                                ui.isMuted -> "Microphone muted"
                                                ui.isPausedByUser -> "Call paused"
                                                ui.batteryAwarePttForced || currentPrefs.voicePushToTalk ->
                                                    "Push-to-Talk ready — tap orb to speak"
                                                else -> "Tap orb to speak"
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        scope.launch {
                            if (utteranceId != null) activeUtterances.remove(utteranceId)
                            abandonAudioFocus()
                            _state.update { it.copy(phase = VoicePhase.IDLE) }
                            diagnostics.log("VOICE_TTS", HealthState.DEGRADED, "TTS playback error ($utteranceId).")
                        }
                    }
                })
                _state.update { it.copy(ttsReady = true, availableTtsVoices = voiceOptions) }
                pendingAloudText?.let { queued ->
                    pendingAloudText = null
                    enqueueSpeech(queued)
                }
                scope.launch {
                    diagnostics.log("VOICE_TTS", HealthState.HEALTHY, "Android TTS ready (${voiceOptions.size} offline voices).")
                }
            } else {
                _state.update { it.copy(ttsReady = false) }
                scope.launch {
                    diagnostics.log("VOICE_TTS", HealthState.UNAVAILABLE, "Android TTS unavailable (code $status).")
                }
            }
        }
        }.getOrNull()
    }

    fun openVoiceSession(startListeningNow: Boolean = true) = runOnMain {
        val wakeWasActive = WakeWordEventBus.isRunning.value
        WakeWordEventBus.setVoiceSessionActive(true)
        runCatching { detectSttAndAudioHardware() }
        val gov = runCatching { governor.evaluate() }.getOrNull()
        val lowBatPtt = gov != null && !gov.isCharging && gov.batteryPercent in 1..15

        _state.update {
            it.copy(
                isVoiceModeOpen = true,
                isPausedByUser = false,
                partialTranscript = "",
                batteryAwarePttForced = lowBatPtt,
                statusNote = if (lowBatPtt) "Low battery (${gov.batteryPercent}%): switched to Push-to-Talk" else "Starting voice session..."
            )
        }
        if (currentPrefs.voiceSleepTimerMinutes > 0) {
            startSleepTimer(currentPrefs.voiceSleepTimerMinutes)
        }
        if (startListeningNow) {
            if (wakeWasActive) {
                scope.launch {
                    delay(220L)
                    if (_state.value.isVoiceModeOpen && !_state.value.isMuted && !_state.value.isPausedByUser) {
                        startListening()
                    }
                }
            } else {
                startListening()
            }
        }
    }

    fun closeVoiceSession() = runOnMain {
        fillerJob?.cancel()
        cancelSleepTimer()
        stopSpeechOutput()
        stopListeningInternal()
        abandonAudioFocus()
        WakeWordEventBus.setVoiceSessionActive(false)
        _state.update {
            it.copy(
                isVoiceModeOpen = false,
                isPausedByUser = false,
                phase = VoicePhase.IDLE,
                partialTranscript = "",
                statusNote = "Voice session ended"
            )
        }
    }

    fun togglePauseCall() {
        val nextPaused = !_state.value.isPausedByUser
        if (nextPaused) {
            stopSpeechOutput()
            stopListeningInternal()
            _state.update {
                it.copy(isPausedByUser = true, phase = VoicePhase.PAUSED, statusNote = "Voice call paused")
            }
        } else {
            _state.update { it.copy(isPausedByUser = false) }
            startListening()
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSec = 0) }
            return
        }
        _state.update { it.copy(sleepTimerRemainingSec = minutes * 60) }
        sleepJob = scope.launch {
            while (isActive && _state.value.sleepTimerRemainingSec > 0) {
                delay(1000L)
                _state.update { it.copy(sleepTimerRemainingSec = (it.sleepTimerRemainingSec - 1).coerceAtLeast(0)) }
            }
            if (_state.value.isVoiceModeOpen && _state.value.sleepTimerRemainingSec == 0) {
                closeVoiceSession()
            }
        }
    }

    private fun cancelSleepTimer() {
        sleepJob?.cancel()
        _state.update { it.copy(sleepTimerRemainingSec = 0) }
    }

    fun toggleMute() {
        val nextMuted = !_state.value.isMuted
        if (nextMuted) {
            stopListeningInternal()
            _state.update {
                it.copy(isMuted = true, phase = VoicePhase.PAUSED, statusNote = "Microphone muted")
            }
        } else {
            _state.update { it.copy(isMuted = false) }
            if (_state.value.isVoiceModeOpen && _state.value.phase != VoicePhase.SPEAKING && !_state.value.isPausedByUser) {
                startListening()
            }
        }
    }

    fun startListening() = runOnMain {
        if (_state.value.isMuted || _state.value.isPausedByUser) return@runOnMain
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _state.update {
                it.copy(
                    phase = VoicePhase.ERROR,
                    statusNote = "Microphone permission is required. Grant Microphone access and tap the orb."
                )
            }
            return@runOnMain
        }
        stopSpeechOutput()
        stopListeningInternal()

        val useOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        val standardAvailable = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

        val preferOffline = useOnDevice || currentPrefs.offlineLockdownMode
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentPrefs.recognitionLanguageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (preferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.update {
                    it.copy(
                        phase = VoicePhase.LISTENING,
                        partialTranscript = "",
                        statusNote = if (useOnDevice) "Listening (offline STT)..." else "Listening..."
                    )
                }
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                _state.update { it.copy(phase = VoicePhase.PROCESSING, statusNote = "Processing speech...") }
            }

            override fun onError(error: Int) {
                val msg = mapRecognizerError(error)
                stopListeningInternal()
                val recoverable = error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                if (recoverable && _state.value.isVoiceModeOpen && !_state.value.isMuted) {
                    _state.update { it.copy(phase = VoicePhase.PAUSED, statusNote = "$msg · Tap orb to speak.") }
                } else {
                    _state.update { it.copy(phase = VoicePhase.ERROR, statusNote = "$msg · Tap orb to retry.") }
                }
            }

            override fun onResults(results: Bundle?) {
                val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                stopListeningInternal()
                if (best.isNotEmpty()) {
                    _state.update {
                        it.copy(
                            phase = VoicePhase.PROCESSING,
                            finalTranscript = best,
                            partialTranscript = best,
                            currentResponsePreview = "",
                            statusNote = "Lily is thinking..."
                        )
                    }
                    runCatching { onFinalTranscriptCallback?.invoke(best) }
                } else {
                    _state.update { it.copy(phase = VoicePhase.PAUSED, statusNote = "Tap orb to speak.") }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                if (partial.isNotEmpty()) {
                    _state.update { it.copy(partialTranscript = partial) }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }

        val candidates = buildList<Pair<String, () -> SpeechRecognizer>> {
            if (useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add("on-device" to { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) })
            }
            if (standardAvailable) {
                add("system" to { SpeechRecognizer.createSpeechRecognizer(context) })
            }
        }

        if (candidates.isEmpty()) {
            _state.update {
                it.copy(
                    phase = VoicePhase.ERROR,
                    statusNote = "No Android speech recognition service is installed/enabled on this device."
                )
            }
            return@runOnMain
        }

        var started = false
        var lastError: Throwable? = null
        for ((modeLabel, factory) in candidates) {
            val candidate = runCatching { factory() }
                .onFailure { lastError = it }
                .getOrNull() ?: continue
            val startResult = runCatching {
                candidate.setRecognitionListener(listener)
                _state.update { it.copy(phase = VoicePhase.LISTENING, statusNote = "Initializing microphone ($modeLabel)...") }
                candidate.startListening(intent)
            }
            if (startResult.isSuccess) {
                speechRecognizer = candidate
                started = true
                break
            } else {
                lastError = startResult.exceptionOrNull()
                runCatching { candidate.destroy() }
            }
        }

        if (!started) {
            _state.update {
                it.copy(
                    phase = VoicePhase.ERROR,
                    statusNote = "Could not start speech recognition: ${lastError?.message ?: "Service unavailable"}"
                )
            }
        }
    }

    fun onResponseStreamingStarted() = runOnMain {
        spokenLengthCursor = 0
        _state.update { it.copy(currentResponsePreview = "", phase = VoicePhase.PROCESSING) }
        fillerJob?.cancel()
        if (currentPrefs.voiceFillerCuesEnabled && currentPrefs.ttsEnabled && _state.value.ttsReady) {
            fillerJob = scope.launch {
                delay(1250L)
                if (_state.value.currentResponsePreview.isBlank() && _state.value.phase == VoicePhase.PROCESSING) {
                    enqueueSpeech("Hmm, let me check.")
                }
            }
        }
    }

    fun onResponseTextChunk(accumulatedText: String, shouldSpeak: Boolean) = runOnMain {
        if (accumulatedText.isNotBlank()) fillerJob?.cancel()
        _state.update { it.copy(currentResponsePreview = accumulatedText) }
        if (!shouldSpeak || !currentPrefs.ttsEnabled || !_state.value.ttsReady) return@runOnMain

        val unspoken = accumulatedText.substring(spokenLengthCursor.coerceAtMost(accumulatedText.length))
        val boundaryIndex = findSentenceBoundary(unspoken)
        if (boundaryIndex > 0) {
            val sentence = unspoken.substring(0, boundaryIndex).trim()
            spokenLengthCursor += boundaryIndex
            if (sentence.isNotEmpty()) enqueueSpeech(sentence)
        }
    }

    fun onResponseCompleted(finalText: String, shouldSpeak: Boolean) = runOnMain {
        fillerJob?.cancel()
        _state.update { it.copy(currentResponsePreview = finalText) }
        if (!shouldSpeak || !currentPrefs.ttsEnabled || !_state.value.ttsReady) {
            _state.update { it.copy(phase = VoicePhase.PAUSED, statusNote = "Response ready. Tap orb to continue.") }
            return@runOnMain
        }

        val remaining = if (spokenLengthCursor < finalText.length) {
            finalText.substring(spokenLengthCursor).trim()
        } else ""
        spokenLengthCursor = finalText.length
        if (remaining.isNotEmpty()) {
            enqueueSpeech(remaining)
        } else if (activeUtterances.isEmpty() && _state.value.isVoiceModeOpen &&
            currentPrefs.continuousVoiceMode && !currentPrefs.voicePushToTalk && !_state.value.batteryAwarePttForced
        ) {
            startListening()
        }
    }

    fun interruptAndListen() {
        fillerJob?.cancel()
        stopSpeechOutput()
        if (_state.value.isVoiceModeOpen && !_state.value.isMuted && !_state.value.isPausedByUser) {
            startListening()
        } else {
            _state.update { it.copy(phase = VoicePhase.IDLE, statusNote = "Speech interrupted") }
        }
    }

    fun speakMessageAloud(text: String) = runOnMain {
        val clean = text.trim()
        if (clean.isEmpty()) return@runOnMain
        if (_state.value.phase == VoicePhase.SPEAKING) {
            stopSpeechOutput()
            return@runOnMain
        }
        ensureTtsInitialized()
        activeUtterances.clear()
        runCatching { textToSpeech?.stop() }
        if (textToSpeech != null && _state.value.ttsReady) {
            enqueueSpeech(clean)
        } else {
            pendingAloudText = clean
        }
    }

    fun stopSpeechOutput() {
        fillerJob?.cancel()
        activeUtterances.clear()
        runCatching { textToSpeech?.stop() }
        abandonAudioFocus()
        if (_state.value.phase == VoicePhase.SPEAKING) {
            _state.update { it.copy(phase = VoicePhase.IDLE, statusNote = "Playback stopped") }
        }
    }

    private fun enqueueSpeech(chunk: String) {
        requestAudioFocus()
        val id = UUID.randomUUID().toString()
        activeUtterances.add(id)
        val status = runCatching {
            textToSpeech?.speak(chunk, TextToSpeech.QUEUE_ADD, null, id)
        }.getOrDefault(TextToSpeech.ERROR)
        if (status != TextToSpeech.SUCCESS) {
            activeUtterances.remove(id)
        }
    }

    private fun findSentenceBoundary(text: String): Int {
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\n' || ch == '।') {
                if (i + 1 == text.length || text[i + 1].isWhitespace()) return i + 1
            }
        }
        return -1
    }

    private fun stopListeningInternal() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .build()
                .also { audioFocusRequest = it }
            runCatching { audioManager?.requestAudioFocus(req) }
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { runCatching { audioManager?.abandonAudioFocusRequest(it) } }
        }
    }

    private fun mapRecognizerError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Recognizer requested network"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech heard"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Silence timeout"
        else -> "Speech error ($error)"
    }

    fun release() {
        fillerJob?.cancel()
        sleepJob?.cancel()
        WakeWordEventBus.setVoiceSessionActive(false)
        stopSpeechOutput()
        stopListeningInternal()
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
    }

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
