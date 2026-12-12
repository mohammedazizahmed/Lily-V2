package com.example.capability.voice

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sqrt

data class WakeTriggerEvent(
    val matchedPhrase: String,
    val trailingCommand: String = ""
)

object WakeWordEventBus {
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _lastTriggerNote = MutableStateFlow("Inactive")
    val lastTriggerNote: StateFlow<String> = _lastTriggerNote.asStateFlow()

    private val _wakeTriggered = MutableSharedFlow<WakeTriggerEvent>(extraBufferCapacity = 4)
    val wakeTriggered: SharedFlow<WakeTriggerEvent> = _wakeTriggered.asSharedFlow()

    @Volatile
    internal var isVoiceSessionActive: Boolean = false
        private set

    internal fun setVoiceSessionActive(active: Boolean) {
        isVoiceSessionActive = active
    }

    internal fun setRunning(running: Boolean, note: String) {
        _isRunning.value = running
        _lastTriggerNote.value = note
    }

    internal fun emitTriggered(phrase: String, trailingCommand: String = "") {
        val summary = if (trailingCommand.isNotBlank()) {
            "Heard \"$phrase\" -> \"$trailingCommand\""
        } else {
            "Heard \"$phrase\""
        }
        _lastTriggerNote.value = summary
        _wakeTriggered.tryEmit(WakeTriggerEvent(phrase, trailingCommand))
    }
}

/**
 * Compliant Android 14–16 foreground microphone listener for Lily wake-word detection.
 * Stage 1: Low-power AudioRecord VAD gate (never writes audio to disk).
 * Stage 2: SpeechRecognizer verification using [WakePhraseMatcher] so any natural
 * address to Lily ("oi lily", "hey lily", "hi lily", "lily ...", etc.) triggers cleanly.
 */
class WakeWordForegroundService : Service() {

    private val serviceHandler = CoroutineExceptionHandler { _, throwable ->
        WakeWordEventBus.setRunning(
            false,
            "Wake listener stopped safely: ${throwable.message ?: "Audio error"}"
        )
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + serviceHandler)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var monitorJob: Job? = null
    private var wakePhrase: String = "Hey Lily"
    private var sensitivity: Float = 0.6f
    private var foregroundPromoted: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always ensure startForeground() is attempted before any stopSelf() when launched as FGS
        if (!foregroundPromoted) {
            ensureNotificationChannel()
            val promoted = runCatching {
                val notification = buildNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                true
            }.onFailure { err ->
                WakeWordEventBus.setRunning(
                    false,
                    "Foreground mic blocked by Android: ${err.message ?: err.javaClass.simpleName}"
                )
            }.getOrDefault(false)
            foregroundPromoted = promoted
            if (!promoted) {
                runCatching { stopSelf() }
                return START_NOT_STICKY
            }
        }

        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly("Stopped by user")
            return START_NOT_STICKY
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelfCleanly("Missing microphone permission")
            return START_NOT_STICKY
        }

        wakePhrase = intent?.getStringExtra(EXTRA_WAKE_PHRASE) ?: "Hey Lily"
        sensitivity = intent?.getFloatExtra(EXTRA_SENSITIVITY, 0.6f) ?: 0.6f

        startTwoStageWakeLoop()
        return START_STICKY
    }

    private fun startTwoStageWakeLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            val sampleRate = 16000
            val minBuf = runCatching {
                AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            }.getOrDefault(4096).coerceAtLeast(2048)

            val rmsThreshold = (2600.0 - (sensitivity.coerceIn(0.1f, 1.0f) * 1850.0)).coerceAtLeast(550.0)
            var cooldownUntil = 0L

            WakeWordEventBus.setRunning(
                true,
                "Listening for \"Hey Lily\", \"Oi Lily\", \"Hi Lily\"..."
            )

            while (isActive) {
                if (WakeWordEventBus.isVoiceSessionActive) {
                    delay(400L)
                    continue
                }

                val nowWait = System.currentTimeMillis()
                if (nowWait < cooldownUntil) {
                    delay(250L)
                    continue
                }

                val speechDetected = waitForSpeechEnergyBurst(sampleRate, minBuf, rmsThreshold)
                if (!isActive || !speechDetected) {
                    delay(200L)
                    continue
                }

                if (!isSpeechRecognizerAvailable()) {
                    cooldownUntil = System.currentTimeMillis() + 4_500L
                    WakeWordEventBus.emitTriggered(wakePhrase)
                    continue
                }

                WakeWordEventBus.setRunning(true, "Checking if you addressed Lily...")
                val transcript = runCatching { captureShortVerificationTranscript() }.getOrDefault("")
                val match = WakePhraseMatcher.match(transcript, wakePhrase)

                if (match.matched) {
                    cooldownUntil = System.currentTimeMillis() + 4_000L
                    WakeWordEventBus.emitTriggered(
                        phrase = match.matchedAddress.ifBlank { wakePhrase },
                        trailingCommand = match.trailingCommand
                    )
                } else {
                    WakeWordEventBus.setRunning(
                        true,
                        "Listening for \"Hey Lily\", \"Oi Lily\", \"Hi Lily\"..."
                    )
                    cooldownUntil = System.currentTimeMillis() + 450L
                }
            }
        }
    }

    private suspend fun waitForSpeechEnergyBurst(
        sampleRate: Int,
        minBuf: Int,
        rmsThreshold: Double
    ): Boolean {
        if (WakeWordEventBus.isVoiceSessionActive) return false
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
        } catch (e: SecurityException) {
            stopSelfCleanly("Microphone access denied by system")
            return false
        } catch (e: Throwable) {
            WakeWordEventBus.setRunning(false, "Microphone unavailable: ${e.message ?: "Audio busy"}")
            stopSelfCleanly("Microphone unavailable")
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            delay(400L)
            return false
        }

        val buffer = ShortArray((minBuf / 2).coerceAtLeast(512))
        var consecutiveActiveFrames = 0
        var consecutiveErrors = 0
        var started = false
        try {
            recorder.startRecording()
            started = true
            while (serviceScope.isActive && !WakeWordEventBus.isVoiceSessionActive) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    consecutiveErrors = 0
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val s = buffer[i].toDouble()
                        sumSq += s * s
                    }
                    val rms = sqrt(sumSq / read)
                    if (rms > rmsThreshold) {
                        consecutiveActiveFrames++
                        if (consecutiveActiveFrames >= 3) {
                            return true
                        }
                    } else {
                        consecutiveActiveFrames = 0
                    }
                } else if (read < 0) {
                    consecutiveErrors++
                    if (consecutiveErrors >= 10) return false
                    delay(100L)
                }
                delay(25L)
            }
            return false
        } catch (_: Throwable) {
            return false
        } finally {
            runCatching {
                if (started && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            }
            runCatching { recorder.release() }
        }
    }

    private fun isSpeechRecognizerAvailable(): Boolean {
        val onDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(this) }.getOrDefault(false)
        } else {
            false
        }
        return onDevice || runCatching { SpeechRecognizer.isRecognitionAvailable(this) }.getOrDefault(false)
    }

    private suspend fun captureShortVerificationTranscript(): String {
        val deferred = CompletableDeferred<String>()
        val latestPartial = AtomicReference("")
        val recognizerRef = AtomicReference<SpeechRecognizer?>(null)

        mainHandler.post {
            try {
                val hasOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(this@WakeWordForegroundService) }.getOrDefault(false)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    if (hasOnDevice) {
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }

                val listener = object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotEmpty()) {
                            latestPartial.set(partial)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val best = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (!deferred.isCompleted) {
                            deferred.complete(best.ifEmpty { latestPartial.get() })
                        }
                    }

                    override fun onError(error: Int) {
                        if (!deferred.isCompleted) {
                            deferred.complete(latestPartial.get())
                        }
                    }
                }

                val candidates = buildList {
                    if (hasOnDevice) {
                        add { SpeechRecognizer.createOnDeviceSpeechRecognizer(this@WakeWordForegroundService) }
                    }
                    if (runCatching { SpeechRecognizer.isRecognitionAvailable(this@WakeWordForegroundService) }.getOrDefault(false)) {
                        add { SpeechRecognizer.createSpeechRecognizer(this@WakeWordForegroundService) }
                    }
                }

                var started = false
                for (factory in candidates) {
                    val candidate = runCatching { factory() }.getOrNull() ?: continue
                    val ok = runCatching {
                        candidate.setRecognitionListener(listener)
                        candidate.startListening(intent)
                    }.isSuccess
                    if (ok) {
                        recognizerRef.set(candidate)
                        started = true
                        break
                    } else {
                        runCatching { candidate.destroy() }
                    }
                }
                if (!started && !deferred.isCompleted) {
                    deferred.complete("")
                }
            } catch (_: Throwable) {
                if (!deferred.isCompleted) deferred.complete("")
            }
        }

        val result = withTimeoutOrNull(3_600L) { deferred.await() } ?: latestPartial.get()
        mainHandler.post {
            runCatching {
                recognizerRef.getAndSet(null)?.apply {
                    cancel()
                    destroy()
                }
            }
        }
        return result
    }

    private fun stopSelfCleanly(note: String) {
        monitorJob?.cancel()
        foregroundPromoted = false
        WakeWordEventBus.setRunning(false, note)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        runCatching { stopSelf() }
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        foregroundPromoted = false
        WakeWordEventBus.setRunning(false, "Wake-word listener stopped")
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.wake_word_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_lily_notification)
        .setContentTitle(getString(R.string.wake_word_notification_title))
        .setContentText(getString(R.string.wake_word_notification_text))
        .setOngoing(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                1,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_OPEN_VOICE_FROM_WAKE, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            PendingIntent.getService(
                this,
                2,
                Intent(this, WakeWordForegroundService::class.java).apply { action = ACTION_STOP },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    companion object {
        const val CHANNEL_ID = "lily_wake_word"
        const val NOTIFICATION_ID = 4101
        const val ACTION_STOP = "com.example.action.STOP_WAKE_WORD"
        const val EXTRA_WAKE_PHRASE = "extra_wake_phrase"
        const val EXTRA_SENSITIVITY = "extra_sensitivity"
        const val EXTRA_OPEN_VOICE_FROM_WAKE = "extra_open_voice_from_wake"

        fun start(context: Context, phrase: String, sensitivity: Float): Boolean {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                WakeWordEventBus.setRunning(false, "Microphone permission required for wake-word listener")
                return false
            }
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                putExtra(EXTRA_WAKE_PHRASE, phrase)
                putExtra(EXTRA_SENSITIVITY, sensitivity)
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.onFailure { err ->
                WakeWordEventBus.setRunning(
                    false,
                    "Unable to start foreground listener: ${err.message ?: err.javaClass.simpleName}"
                )
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, WakeWordForegroundService::class.java))
            }
        }

        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
