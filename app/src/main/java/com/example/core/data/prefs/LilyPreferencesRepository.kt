package com.example.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AutonomyLevel
import com.example.core.model.LilyPreferences
import com.example.core.model.ModelProfilePreset
import com.example.core.model.SamplingSettings
import com.example.core.model.VoiceCallMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.lilyDataStore: DataStore<Preferences> by preferencesDataStore(name = "lily_prefs")

class LilyPreferencesRepository(private val context: Context) {

    private object Keys {
        val ACTIVE_BRAIN_ID = stringPreferencesKey("active_brain_id")
        val ACTIVE_PERSONA_ID = stringPreferencesKey("active_persona_id")
        val AUTONOMY_LEVEL = stringPreferencesKey("autonomy_level")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val PRIORITIZE_CONVERSATION = booleanPreferencesKey("prioritize_conversation")
        val AUTONOMY_KILL_SWITCH = booleanPreferencesKey("autonomy_kill_switch")
        val REQUIRE_CHARGING_HEAVY = booleanPreferencesKey("require_charging_heavy")
        val OFFLINE_LOCKDOWN = booleanPreferencesKey("offline_lockdown")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val VAULT_LOCK = booleanPreferencesKey("vault_lock")
        val THERMAL_GOVERNOR = booleanPreferencesKey("thermal_governor")
        val IDLE_UNLOAD_MINUTES = intPreferencesKey("idle_unload_minutes")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_AUTO_SPEAK_VOICE = booleanPreferencesKey("tts_auto_speak_voice")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val VOICE_TTS_VOICE_NAME = stringPreferencesKey("voice_tts_voice_name")
        val CONTINUOUS_VOICE_MODE = booleanPreferencesKey("continuous_voice_mode")
        val VOICE_PTT = booleanPreferencesKey("voice_ptt")
        val VOICE_SHORT_REPLY = booleanPreferencesKey("voice_short_reply")
        val VOICE_FILLER_CUES = booleanPreferencesKey("voice_filler_cues")
        val VOICE_SLEEP_TIMER = intPreferencesKey("voice_sleep_timer")
        val VOICE_CALL_MODE = stringPreferencesKey("voice_call_mode")
        val SMART_CONTEXT_COMPRESS = booleanPreferencesKey("smart_context_compress")
        val AUTO_MODEL_ROUTING = booleanPreferencesKey("auto_model_routing")
        val MODEL_PROFILE_PRESET = stringPreferencesKey("model_profile_preset")
        val BARGE_IN_ENABLED = booleanPreferencesKey("barge_in_enabled")
        val RECOGNITION_LANG = stringPreferencesKey("recognition_lang")
        val WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
        val WAKE_WORD_PHRASE = stringPreferencesKey("wake_word_phrase")
        val WAKE_WORD_SENSITIVITY = floatPreferencesKey("wake_word_sensitivity")
        val PROACTIVE_ENABLED = booleanPreferencesKey("proactive_enabled")
        val QUIET_START = intPreferencesKey("quiet_start")
        val QUIET_END = intPreferencesKey("quiet_end")
        val ONLINE_KNOWLEDGE_FALLBACK = booleanPreferencesKey("online_knowledge_fallback")
        val AUTO_RL_OPTIMIZATION = booleanPreferencesKey("auto_rl_optimization")
        val TEMPERATURE = floatPreferencesKey("sampling_temperature")
        val TOP_K = intPreferencesKey("sampling_top_k")
        val TOP_P = floatPreferencesKey("sampling_top_p")
        val MAX_TOKENS = intPreferencesKey("sampling_max_tokens")
        val REPEAT_PENALTY = floatPreferencesKey("sampling_repeat_penalty")
    }

    val preferences: Flow<LilyPreferences> = context.lilyDataStore.data.map { prefs ->
        val autonomy = prefs[Keys.AUTONOMY_LEVEL]?.let { raw ->
            runCatching { AutonomyLevel.valueOf(raw) }.getOrNull()
        } ?: AutonomyLevel.AUTHORIZED
        val callMode = prefs[Keys.VOICE_CALL_MODE]?.let { raw ->
            runCatching { VoiceCallMode.valueOf(raw) }.getOrNull()
        } ?: VoiceCallMode.STANDARD
        val profile = prefs[Keys.MODEL_PROFILE_PRESET]?.let { raw ->
            runCatching { ModelProfilePreset.valueOf(raw) }.getOrNull()
        } ?: ModelProfilePreset.BALANCED

        LilyPreferences(
            activeBrainId = prefs[Keys.ACTIVE_BRAIN_ID] ?: LilyPreferences.BUILTIN_BRAIN_ID,
            activePersonaId = prefs[Keys.ACTIVE_PERSONA_ID] ?: "persona_sage",
            autonomyLevel = autonomy,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            prioritizeConversationOverBackground = prefs[Keys.PRIORITIZE_CONVERSATION] ?: true,
            autonomyKillSwitch = prefs[Keys.AUTONOMY_KILL_SWITCH] ?: false,
            requireChargingForHeavyTasks = prefs[Keys.REQUIRE_CHARGING_HEAVY] ?: false,
            offlineLockdownMode = prefs[Keys.OFFLINE_LOCKDOWN] ?: false,
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            vaultLockEnabled = prefs[Keys.VAULT_LOCK] ?: false,
            thermalGovernorEnabled = prefs[Keys.THERMAL_GOVERNOR] ?: true,
            idleUnloadMinutes = prefs[Keys.IDLE_UNLOAD_MINUTES] ?: 10,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            ttsAutoSpeakInVoiceMode = prefs[Keys.TTS_AUTO_SPEAK_VOICE] ?: true,
            ttsSpeechRate = prefs[Keys.TTS_SPEECH_RATE] ?: 1.0f,
            ttsPitch = prefs[Keys.TTS_PITCH] ?: 1.0f,
            voiceTtsVoiceName = prefs[Keys.VOICE_TTS_VOICE_NAME] ?: "",
            continuousVoiceMode = prefs[Keys.CONTINUOUS_VOICE_MODE] ?: true,
            voicePushToTalk = prefs[Keys.VOICE_PTT] ?: false,
            voiceShortReplyMode = prefs[Keys.VOICE_SHORT_REPLY] ?: true,
            voiceFillerCuesEnabled = prefs[Keys.VOICE_FILLER_CUES] ?: true,
            voiceSleepTimerMinutes = prefs[Keys.VOICE_SLEEP_TIMER] ?: 0,
            voiceCallMode = callMode,
            smartContextCompressionEnabled = prefs[Keys.SMART_CONTEXT_COMPRESS] ?: true,
            autoModelRoutingEnabled = prefs[Keys.AUTO_MODEL_ROUTING] ?: true,
            activeModelProfile = profile,
            bargeInEnabled = prefs[Keys.BARGE_IN_ENABLED] ?: true,
            recognitionLanguageTag = prefs[Keys.RECOGNITION_LANG] ?: "en-US",
            wakeWordEnabled = prefs[Keys.WAKE_WORD_ENABLED] ?: false,
            wakeWordPhrase = prefs[Keys.WAKE_WORD_PHRASE] ?: "Hey Lily",
            wakeWordSensitivity = prefs[Keys.WAKE_WORD_SENSITIVITY] ?: 0.6f,
            proactiveEnabled = prefs[Keys.PROACTIVE_ENABLED] ?: true,
            quietHoursStartHour = prefs[Keys.QUIET_START] ?: 22,
            quietHoursEndHour = prefs[Keys.QUIET_END] ?: 7,
            onlineKnowledgeFallbackEnabled = prefs[Keys.ONLINE_KNOWLEDGE_FALLBACK] ?: true,
            autoRlOptimizationEnabled = prefs[Keys.AUTO_RL_OPTIMIZATION] ?: true,
            sampling = SamplingSettings(
                temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
                topK = prefs[Keys.TOP_K] ?: 20,
                topP = prefs[Keys.TOP_P] ?: 0.9f,
                maxTokens = prefs[Keys.MAX_TOKENS] ?: 512,
                repetitionPenalty = prefs[Keys.REPEAT_PENALTY] ?: 1.15f
            )
        )
    }

    suspend fun setActiveBrainId(brainId: String) {
        context.lilyDataStore.edit { it[Keys.ACTIVE_BRAIN_ID] = brainId }
    }

    suspend fun setActivePersonaId(personaId: String) {
        context.lilyDataStore.edit { it[Keys.ACTIVE_PERSONA_ID] = personaId }
    }

    suspend fun setAutonomyLevel(level: AutonomyLevel) {
        context.lilyDataStore.edit { it[Keys.AUTONOMY_LEVEL] = level.name }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.lilyDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setPrioritizeConversation(enabled: Boolean) {
        context.lilyDataStore.edit { it[Keys.PRIORITIZE_CONVERSATION] = enabled }
    }

    suspend fun setAutonomyKillSwitch(enabled: Boolean) {
        context.lilyDataStore.edit { it[Keys.AUTONOMY_KILL_SWITCH] = enabled }
    }

    suspend fun setRequireChargingForHeavyTasks(enabled: Boolean) {
        context.lilyDataStore.edit { it[Keys.REQUIRE_CHARGING_HEAVY] = enabled }
    }

    suspend fun setSecurityFlags(offlineLockdown: Boolean, biometricLock: Boolean, vaultLock: Boolean) {
        context.lilyDataStore.edit {
            it[Keys.OFFLINE_LOCKDOWN] = offlineLockdown
            it[Keys.BIOMETRIC_LOCK] = biometricLock
            it[Keys.VAULT_LOCK] = vaultLock
        }
    }

    suspend fun setGovernorConfig(thermalGovernor: Boolean, idleUnloadMinutes: Int) {
        context.lilyDataStore.edit {
            it[Keys.THERMAL_GOVERNOR] = thermalGovernor
            it[Keys.IDLE_UNLOAD_MINUTES] = idleUnloadMinutes.coerceIn(0, 60)
        }
    }

    suspend fun setAdvancedVoiceOptions(
        pushToTalk: Boolean,
        shortReply: Boolean,
        fillerCues: Boolean,
        sleepTimerMinutes: Int,
        callMode: VoiceCallMode,
        ttsVoiceName: String
    ) {
        context.lilyDataStore.edit {
            it[Keys.VOICE_PTT] = pushToTalk
            it[Keys.VOICE_SHORT_REPLY] = shortReply
            it[Keys.VOICE_FILLER_CUES] = fillerCues
            it[Keys.VOICE_SLEEP_TIMER] = sleepTimerMinutes.coerceIn(0, 120)
            it[Keys.VOICE_CALL_MODE] = callMode.name
            it[Keys.VOICE_TTS_VOICE_NAME] = ttsVoiceName
        }
    }

    suspend fun setModelRoutingAndProfile(
        autoRouting: Boolean,
        smartCompression: Boolean,
        profile: ModelProfilePreset
    ) {
        context.lilyDataStore.edit {
            it[Keys.AUTO_MODEL_ROUTING] = autoRouting
            it[Keys.SMART_CONTEXT_COMPRESS] = smartCompression
            it[Keys.MODEL_PROFILE_PRESET] = profile.name
            it[Keys.TEMPERATURE] = profile.temp
            it[Keys.MAX_TOKENS] = profile.maxTokens
        }
    }

    suspend fun updateVoiceSettings(
        ttsEnabled: Boolean,
        autoSpeak: Boolean,
        speechRate: Float,
        pitch: Float,
        continuousVoice: Boolean,
        bargeIn: Boolean,
        languageTag: String
    ) {
        context.lilyDataStore.edit {
            it[Keys.TTS_ENABLED] = ttsEnabled
            it[Keys.TTS_AUTO_SPEAK_VOICE] = autoSpeak
            it[Keys.TTS_SPEECH_RATE] = speechRate.coerceIn(0.5f, 2.0f)
            it[Keys.TTS_PITCH] = pitch.coerceIn(0.6f, 1.6f)
            it[Keys.CONTINUOUS_VOICE_MODE] = continuousVoice
            it[Keys.BARGE_IN_ENABLED] = bargeIn
            it[Keys.RECOGNITION_LANG] = languageTag
        }
    }

    suspend fun setWakeWordConfig(enabled: Boolean, phrase: String, sensitivity: Float) {
        context.lilyDataStore.edit {
            it[Keys.WAKE_WORD_ENABLED] = enabled
            it[Keys.WAKE_WORD_PHRASE] = phrase.trim().ifEmpty { "Hey Lily" }
            it[Keys.WAKE_WORD_SENSITIVITY] = sensitivity.coerceIn(0.1f, 1.0f)
        }
    }

    suspend fun updateSampling(sampling: SamplingSettings) {
        context.lilyDataStore.edit {
            it[Keys.TEMPERATURE] = sampling.temperature.coerceIn(0.0f, 1.5f)
            it[Keys.TOP_K] = sampling.topK.coerceIn(1, 100)
            it[Keys.TOP_P] = sampling.topP.coerceIn(0.1f, 1.0f)
            it[Keys.MAX_TOKENS] = sampling.maxTokens.coerceIn(64, 2048)
            it[Keys.REPEAT_PENALTY] = sampling.repetitionPenalty.coerceIn(1.0f, 1.5f)
        }
    }

    suspend fun setProactiveConfig(enabled: Boolean, quietStart: Int, quietEnd: Int) {
        context.lilyDataStore.edit {
            it[Keys.PROACTIVE_ENABLED] = enabled
            it[Keys.QUIET_START] = quietStart.coerceIn(0, 23)
            it[Keys.QUIET_END] = quietEnd.coerceIn(0, 23)
        }
    }

    suspend fun setOnlineAndRlConfig(onlineFallbackEnabled: Boolean, autoRlEnabled: Boolean) {
        context.lilyDataStore.edit {
            it[Keys.ONLINE_KNOWLEDGE_FALLBACK] = onlineFallbackEnabled
            it[Keys.AUTO_RL_OPTIMIZATION] = autoRlEnabled
        }
    }

    private companion object {
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
