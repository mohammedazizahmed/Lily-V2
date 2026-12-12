# PROJECT_STATE.md — Project Lily

## 1. Project Identity & Version
- **Project Name:** Project Lily
- **Version:** `1.2.0` (Live Voice Chat, Multi-Model Role Slots, Benchmarks & A/B Compare)
- **Application ID:** `com.aistudio.projectlily.kxmpzq`
- **Target Hardware:** Redmi 15 (Snapdragon 685, 8 GB RAM, 256 GB storage, Android 16 / `targetSdk = 36`, `minSdk = 24`, non-rooted, zero-budget/open-source)

## 2. Current Architecture
Three decoupled layers:
1. **Lily Core (`com.example.core.*`):** Room `v3` (`lily_core.db` with `MIGRATION_1_2` & `MIGRATION_2_3`), DataStore (`lily_prefs`), `MemoryRepository`, `TaskRepository`, `ConversationRepository`, `ModelRegistryRepository`, `ModelSlotRepository`, `DiagnosticsRepository`, `SkillRepository`, `JournalRepository`, `HabitRepository`, `MacroRepository`, `TodoRepository`, `PodRepository`, `AuditRepository`, `PromptInjectionFirewall`, `AutonomyPolicyGuard`, `GoalPlanEngine`, `ContextCompressor`, `BiometricAuthHelper`, `QuickCalculator`, `ThermalBatteryGovernor`, `LilyOrchestrator`, and `LilyTaskWorker`.
2. **Brain Engine (`com.example.brain.*`):** `BrainProvider`, `BuiltInDeterministicBrain`, `LiteRtLmBrainAdapter` (`litertlm-android:0.18.0`), `GgufMetadataInspector`, `Utf8StreamBuffer` & `RepetitionGuard`, `ModelFileManager` (honors Offline Lockdown), and `BrainRouter` (purpose slot auto-router, benchmarks, sequential A/B compare).
3. **Capability System (`com.example.capability.*`):** `DeterministicIntentMatcher`, `AndroidActionExecutor`, `ClipboardHelper`, `LilyQuickTileService`, `VoiceCoordinator` (Bluetooth/wired routing, AEC detection, offline TTS voice discovery, sleep timer, spoken latency filler cues, battery-aware PTT), `WakeWordForegroundService`, `LilyAccessibilityService`, and `LilyNotifier` (Focus-mode & Quiet Hours aware).

## 3. Implemented vs. Partial vs. Planned (Future Waves)
- **Implemented (`v1.0.0` + `v1.1.0` + `v1.2.0`):**
  - Model-agnostic companion with 4 switchable Personas (`Lily Companion`, `Focus Coach`, `POD Strategist`, `Bangla / Sylheti Buddy`), Quick Model Switcher in chat, and per-model/per-slot prompt tuning.
  - **Live Voice Chat (`VoiceOverlaySheet` + `VoiceCoordinator`):** Animated orb, live partial captions + shared chat transcript, sentence-chunked TTS, instant barge-in, Pause/Resume & Mute controls, Push-to-Talk vs. Hands-Free toggle, Short-Reply voice mode, `Standard`/`Car`/`Walking`/`Live Translate`/`Interview Prep` call modes, Sleep Timer (`Off`/`15m`/`30m`), Bluetooth/wired headset routing + `AcousticEchoCanceler` detection, offline Android `TextToSpeech.voices` picker, spoken latency filler cues, battery-aware (<15%) PTT switch, and spoken pending-action confirmations (`"yes"` / `"cancel"`).
  - **Multi-Model Loading & Slots (`ModelSlotsAndCompareCards` + `ModelSlotRepository` + `BrainRouter`):** Role-based model slots (`Chat`, `Reasoning`, `Coding`, `Translation`, `Voice STT`, `Voice TTS`, `Embeddings`, `OCR`) with primary/fallback models, context size, threads, temperature, and Pin protection against idle auto-unload; RAM budget bar & estimator; `Fast`/`Balanced`/`Quality`/`Battery Saver` profiles; Smart Combos & 8 GB RAM Wizard; Smart `ContextCompressor` for older chat turns; on-device Benchmark (`tok/s` + latency); sequential A/B Model Compare Mode; and shareable JSON preset export.
  - Focus/Pomodoro 25m timer, Quick Calculator, Offline "Ask My Notes", Life Hub (`Journal & Habits`, `Smart To-Do`, `POD Studio`), Android `ACTION_SEND` share target, Clipboard Clean/Summarize, `LilyQuickTileService`, Macros, `PromptInjectionFirewall`, `AutonomyPolicyGuard` (Kill Switch, banking/password blocklist, mandatory confirm verbs, Quiet Hours), `GoalPlanEngine` (preview/edit/dry-run, sequential `Plan -> Act -> Observe -> Verify`, Save Run as Macro), Biometric App/Vault Lock, Offline Lockdown, Audit Logs, and Panic Wipe.
- **Partially Implemented / Architectural Hooks:**
  - GGUF execution: Inspects & validates GGUF v1–v3 headers accurately; live neural inference runs via LiteRT-LM (`.litertlm`).
  - Wake-Word: Low-power `AudioRecord` RMS/VAD trigger inside foreground microphone service; neural keyword spotting can swap in later.
- **Planned for Wave 2 / Wave 3 (Not Yet Implemented):**
  - CameraX + on-device ML Kit OCR/QR screen/document scanner & screenshot attachments in task logs.
  - Lock-screen / Home-screen Glance widgets & System Alert floating bubble overlay.
  - Local Piper C++ TTS binary / personal voice cloning, speculative draft-model decoding, and offline Android IME keyboard.
  - Optional Desktop PC offload companion bridge (heavy planning / vision / browser research agent on PC with phone as permission authority).

## 4. Permissions & Manifest Components
- `INTERNET`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `WAKE_LOCK`.
- `<queries>` for launchable apps, `https`, `RecognitionService`, `TTS_SERVICE`.
- Services/Activities: `MainActivity` (`singleTop`, `ACTION_SEND` `text/plain`), `WakeWordForegroundService`, `LilyQuickTileService`, optional `LilyAccessibilityService`.

## 5. Next Verification Steps
1. Verify Live Voice Chat (Car Mode, Bluetooth headset routing, Offline TTS voice picker, Sleep Timer), Quick Model Switcher, Role Slots, Benchmark, and A/B Compare on physical Redmi 15.
2. When ready for Wave 2, prioritize CameraX/ML Kit document OCR & Glance home-screen widget.
