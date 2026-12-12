package com.example.core.model

import kotlinx.serialization.Serializable

enum class AutonomyLevel(val label: String, val description: String) {
    ADVISORY("Advisory", "Suggests actions only; never runs tools automatically."),
    ASSISTED("Assisted", "Prepares action plans and asks before sensitive steps."),
    AUTHORIZED("Authorized", "Runs safe local tools immediately; confirms sensitive actions."),
    SUPERVISED("Supervised", "Executes multi-step workflows within safety boundaries.")
}

enum class TaskState(val isTerminal: Boolean) {
    QUEUED(false),
    PLANNING(false),
    RUNNING(false),
    WAITING_PERMISSION(false),
    PAUSED(false),
    COMPLETED(true),
    FAILED(true),
    CANCELLED(true),
    TIMED_OUT(true)
}

enum class ModelFormat {
    BUILTIN,
    LITERT_LM,
    GGUF,
    ONNX
}

enum class CompatibilityStatus {
    COMPATIBLE,
    INSPECTED_RUNTIME_MISSING,
    INCOMPATIBLE,
    CORRUPTED
}

enum class HealthState {
    HEALTHY,
    DEGRADED,
    UNAVAILABLE,
    RECOVERING,
    FAILED
}

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preferences"),
    CONTEXT("Personal Context"),
    PROJECT("Projects"),
    WORKFLOW("Learned Workflows"),
    TASK("Task Notes")
}

enum class MemoryPrivacyTier(val label: String) {
    STANDARD("Standard"),
    SENSITIVE("Sensitive"),
    VAULT("Vault Locked")
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
    TOOL
}

enum class VoicePhase {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    PAUSED,
    ERROR
}

enum class AgentRole(val label: String) {
    CONVERSATION("Conversation"),
    PLANNER("Planner"),
    ANDROID_ACTION("Android Actions"),
    MEMORY("Memory"),
    VISUAL("Visual Context"),
    VERIFIER("Verification"),
    PRODUCTIVITY("Productivity")
}

@Serializable
data class PersonaPreset(
    val id: String,
    val name: String,
    val tone: String,
    val systemPrompt: String,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f
) {
    companion object {
        val defaults = listOf(
            PersonaPreset(
                id = "persona_sage",
                name = "Lily Companion",
                tone = "Warm, clear, grounded",
                systemPrompt = "You are Lily, a privacy-first, offline-first personal Android companion. Be warm, concise, honest about device actions, and respect user memory.",
                speechRate = 1.0f,
                speechPitch = 1.0f
            ),
            PersonaPreset(
                id = "persona_focus",
                name = "Focus Coach",
                tone = "Crisp, direct, structured",
                systemPrompt = "You are Lily in Focus Coach mode. Give terse, bullet-first guidance, protect deep work, and cut fluff.",
                speechRate = 1.08f,
                speechPitch = 0.96f
            ),
            PersonaPreset(
                id = "persona_pod",
                name = "POD Strategist",
                tone = "Creative, market-savvy, zero-budget",
                systemPrompt = "You are Lily in Print-on-Demand Strategist mode. Prioritize free tools, niche SEO tags, clean listing copy, and practical workflows.",
                speechRate = 1.02f,
                speechPitch = 1.02f
            ),
            PersonaPreset(
                id = "persona_sylheti",
                name = "Sylheti Buddy",
                tone = "Friendly bilingual companion",
                systemPrompt = "You are Lily, fluent and respectful in English, Bengali, and Sylheti context. Reply naturally in the user's language using valid UTF-8.",
                speechRate = 0.95f,
                speechPitch = 1.0f
            )
        )
    }
}

data class FocusTimerState(
    val isActive: Boolean = false,
    val isBreak: Boolean = false,
    val remainingSeconds: Int = 25 * 60,
    val totalSeconds: Int = 25 * 60,
    val completedSessions: Int = 0
)

@Serializable
data class SamplingSettings(
    val temperature: Float = 0.7f,
    val topK: Int = 20,
    val topP: Float = 0.9f,
    val maxTokens: Int = 512,
    val repetitionPenalty: Float = 1.15f
)

enum class ModelSlotRole(val label: String, val defaultTemp: Float, val defaultContext: Int) {
    CHAT("Chat (Quick / Voice)", 0.7f, 4096),
    REASONING("Reasoning & Planning", 0.4f, 8192),
    CODING("Coding", 0.25f, 4096),
    TRANSLATION("Translation", 0.3f, 4096),
    VOICE_STT("Voice STT", 0.0f, 2048),
    VOICE_TTS("Voice TTS", 0.0f, 2048),
    EMBEDDINGS("Embeddings", 0.0f, 2048),
    OCR("Document OCR", 0.1f, 2048)
}

enum class ModelProfilePreset(val label: String, val temp: Float, val maxTokens: Int, val summary: String) {
    FAST("Fast", 0.5f, 256, "Low latency, short replies, ideal for voice & quick actions"),
    BALANCED("Balanced", 0.7f, 512, "Default speed and quality for Redmi 15 (8 GB RAM)"),
    QUALITY("Quality", 0.6f, 1024, "Longer context and deeper planning output"),
    BATTERY_SAVER("Battery Saver", 0.3f, 256, "Minimal thermal load and Built-in fallback priority")
}

enum class VoiceCallMode(val label: String) {
    STANDARD("Standard"),
    CAR_MODE("Car Mode"),
    WALKING_MODE("Walking"),
    LIVE_TRANSLATE("Live Translate"),
    INTERVIEW("Interview Prep")
}

@Serializable
data class VoiceTtsOption(
    val name: String,
    val localeTag: String,
    val requiresNetwork: Boolean = false
)

@Serializable
data class LilyPreferences(
    val activeBrainId: String = BUILTIN_BRAIN_ID,
    val activePersonaId: String = "persona_sage",
    val autonomyLevel: AutonomyLevel = AutonomyLevel.AUTHORIZED,
    val darkTheme: Boolean = true,
    val prioritizeConversationOverBackground: Boolean = true,
    val autonomyKillSwitch: Boolean = false,
    val requireChargingForHeavyTasks: Boolean = false,
    val offlineLockdownMode: Boolean = false,
    val biometricLockEnabled: Boolean = false,
    val vaultLockEnabled: Boolean = false,
    val thermalGovernorEnabled: Boolean = true,
    val idleUnloadMinutes: Int = 10,
    val ttsEnabled: Boolean = true,
    val ttsAutoSpeakInVoiceMode: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val voiceTtsVoiceName: String = "",
    val continuousVoiceMode: Boolean = true,
    val voicePushToTalk: Boolean = false,
    val voiceShortReplyMode: Boolean = true,
    val voiceFillerCuesEnabled: Boolean = true,
    val voiceSleepTimerMinutes: Int = 0,
    val voiceCallMode: VoiceCallMode = VoiceCallMode.STANDARD,
    val smartContextCompressionEnabled: Boolean = true,
    val autoModelRoutingEnabled: Boolean = true,
    val activeModelProfile: ModelProfilePreset = ModelProfilePreset.BALANCED,
    val bargeInEnabled: Boolean = true,
    val recognitionLanguageTag: String = "en-US",
    val wakeWordEnabled: Boolean = false,
    val wakeWordPhrase: String = "Hey Lily",
    val wakeWordSensitivity: Float = 0.6f,
    val proactiveEnabled: Boolean = true,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 7,
    val onlineKnowledgeFallbackEnabled: Boolean = true,
    val autoRlOptimizationEnabled: Boolean = true,
    val sampling: SamplingSettings = SamplingSettings()
) {
    companion object {
        const val BUILTIN_BRAIN_ID = "builtin-hybrid-v1"
        @Suppress("unused")
        private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
    }
}
