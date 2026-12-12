package com.example

import android.app.Application
import com.example.brain.BrainRouter
import com.example.brain.BuiltInDeterministicBrain
import com.example.brain.LiteRtLmBrainAdapter
import com.example.brain.ModelFileManager
import com.example.brain.OnlineKnowledgeLookup
import com.example.capability.action.AndroidActionExecutor
import com.example.capability.notification.LilyNotifier
import com.example.capability.voice.VoiceCoordinator
import com.example.core.data.db.LilyDatabase
import com.example.core.data.prefs.LilyPreferencesRepository
import com.example.core.model.HealthState
import com.example.core.model.LilyPreferences
import com.example.core.orchestrator.LilyOrchestrator
import com.example.core.orchestrator.ThermalBatteryGovernor
import com.example.core.rl.ReinforcementLearningEngine
import com.example.core.repository.AuditRepository
import com.example.core.repository.ConversationRepository
import com.example.core.repository.DiagnosticsRepository
import com.example.core.repository.HabitRepository
import com.example.core.repository.JournalRepository
import com.example.core.repository.MacroRepository
import com.example.core.repository.MemoryRepository
import com.example.core.repository.ModelRegistryRepository
import com.example.core.repository.ModelSlotRepository
import com.example.core.repository.PodRepository
import com.example.core.repository.SkillRepository
import com.example.core.repository.TaskRepository
import com.example.core.repository.TodoRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LilyAppContainer(private val app: Application) {
    val database = LilyDatabase.getInstance(app)
    val preferencesRepository = LilyPreferencesRepository(app)

    val conversationRepository = ConversationRepository(database.conversationDao())
    val memoryRepository = MemoryRepository(database.memoryDao())
    val taskRepository = TaskRepository(database.lilyTaskDao())
    val modelRegistryRepository = ModelRegistryRepository(database.modelRegistryDao())
    val modelSlotRepository = ModelSlotRepository(database.modelSlotDao())
    val diagnosticsRepository = DiagnosticsRepository(database.diagnosticsDao())
    val skillRepository = SkillRepository(database.skillConfigDao())

    val journalRepository = JournalRepository(database.journalDao())
    val habitRepository = HabitRepository(database.habitDao())
    val macroRepository = MacroRepository(database.macroDao())
    val todoRepository = TodoRepository(database.todoDao())
    val podRepository = PodRepository(database.podDao())
    val auditRepository = AuditRepository(database.auditLogDao())

    val builtInBrain = BuiltInDeterministicBrain(app)
    val liteRtLmAdapter = LiteRtLmBrainAdapter(app)
    val modelFileManager = ModelFileManager(app)
    val brainRouter = BrainRouter(
        builtInBrain = builtInBrain,
        liteRtAdapter = liteRtLmAdapter,
        modelRegistry = modelRegistryRepository,
        modelSlotRepo = modelSlotRepository,
        prefsRepo = preferencesRepository,
        diagnostics = diagnosticsRepository
    )

    val actionExecutor = AndroidActionExecutor(app)
    val notifier = LilyNotifier(app)
    val voiceCoordinator = VoiceCoordinator(app, diagnosticsRepository)
    val thermalGovernor = ThermalBatteryGovernor(app)
    val onlineKnowledgeLookup = OnlineKnowledgeLookup()
    val rlEngine = ReinforcementLearningEngine(app)

    val orchestrator = LilyOrchestrator(
        context = app,
        prefsRepo = preferencesRepository,
        conversationRepo = conversationRepository,
        memoryRepo = memoryRepository,
        taskRepo = taskRepository,
        skillRepo = skillRepository,
        modelRegistry = modelRegistryRepository,
        modelSlotRepo = modelSlotRepository,
        journalRepo = journalRepository,
        habitRepo = habitRepository,
        macroRepo = macroRepository,
        todoRepo = todoRepository,
        auditRepo = auditRepository,
        diagnostics = diagnosticsRepository,
        brainRouter = brainRouter,
        actionExecutor = actionExecutor,
        thermalGovernor = thermalGovernor,
        onlineLookup = onlineKnowledgeLookup,
        rlEngine = rlEngine
    )

    suspend fun panicWipeAllUserData() {
        liteRtLmAdapter.unloadModel()
        rlEngine.resetPolicy()
        modelFileManager.modelsDirectory().deleteRecursively()
        database.conversationDao().deleteAll()
        database.memoryDao().deleteAll()
        database.lilyTaskDao().deleteAll()
        database.journalDao().deleteAll()
        database.habitDao().deleteAll()
        database.todoDao().deleteAll()
        database.podDao().deleteAll()
        database.auditLogDao().clearAll()
        preferencesRepository.setActiveBrainId(LilyPreferences.BUILTIN_BRAIN_ID)
        modelRegistryRepository.clearAllLoadedExceptBuiltIn()
        modelRegistryRepository.activatePrimary(LilyPreferences.BUILTIN_BRAIN_ID)
        auditRepository.record("SECURITY", "PanicWipe", "All user conversations, memories, tasks, and local models wiped.")
    }
}

class LilyApplication : Application() {
    lateinit var container: LilyAppContainer
        private set

    private val startupExceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + startupExceptionHandler)

    companion object {
        @Suppress("unused")
        private const val SOLE_DEVELOPER_PROVENANCE =
            "Sole Developer: Mohammed Aziz Ahmed — Project Lily · https://www.facebook.com/share/1FHKEHN6wb/"
    }

    override fun onCreate() {
        super.onCreate()
        container = LilyAppContainer(this)

        appScope.launch {
            runCatching {
                container.skillRepository.seedBuiltInSkills()
                container.macroRepository.seedDefaultsIfEmpty()
                container.modelSlotRepository.seedDefaultsIfEmpty()
                container.memoryRepository.pruneExpired()
                val recovered = container.taskRepository.recoverInterruptedTasksOnStartup()
                if (recovered > 0) {
                    container.diagnosticsRepository.log(
                        "TASK_SCHEDULER",
                        HealthState.RECOVERING,
                        "Recovered $recovered interrupted task(s) as PAUSED after process restart."
                    )
                }
                container.brainRouter.initializePrimaryBrainOnStartup()
                container.diagnosticsRepository.log(
                    "LILY_CORE",
                    HealthState.HEALTHY,
                    "Lily Core initialized (v${BuildConfig.VERSION_NAME})."
                )
            }
        }
    }
}
