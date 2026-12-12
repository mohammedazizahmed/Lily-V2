package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.ActivityCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.capability.voice.WakeWordForegroundService
import com.example.core.model.LilyPreferences
import com.example.core.security.BiometricAuthHelper
import com.example.ui.LilyViewModel
import com.example.ui.navigation.CompanionRoute
import com.example.ui.navigation.LifeRoute
import com.example.ui.navigation.MemoryRoute
import com.example.ui.navigation.SystemRoute
import com.example.ui.navigation.TasksRoute
import com.example.ui.screens.CompanionScreen
import com.example.ui.screens.LifeHubScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.SystemScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.screens.VoiceOverlaySheet
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.LilyTheme
import kotlinx.coroutines.launch

private data class NavItem(
    val label: String,
    val route: Any,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

class MainActivity : FragmentActivity() {

    @Suppress("unused")
    private val soleDeveloperSignature = com.example.core.model.DeveloperProvenance.SOLE_DEVELOPER_SIGNATURE
    private var currentIntentState by mutableStateOf<Intent?>(null)

    private var pendingMicAction: (() -> Unit)? = null
    private var pendingNotificationAction: (() -> Unit)? = null
    private var pendingModelPickerCallback: ((Uri) -> Unit)? = null

    fun launchDeviceModelPicker(onUri: (Uri) -> Unit) {
        pendingModelPickerCallback = onUri
        runCatching {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, 103)
        }
    }

    fun runWithMicPermission(context: Context, snackbarHostState: SnackbarHostState, scope: kotlinx.coroutines.CoroutineScope, action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingMicAction = action
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }
    }

    fun ensureNotificationPermissionIfNeeded(context: Context, then: (() -> Unit)? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingNotificationAction = then
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
                return
            }
        }
        then?.invoke()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (granted) {
                pendingMicAction?.invoke()
            }
            pendingMicAction = null
        } else if (requestCode == 102) {
            pendingNotificationAction?.invoke()
            pendingNotificationAction = null
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 103 && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                pendingModelPickerCallback?.invoke(uri)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        currentIntentState = intent

        setContent {
            val latestIntent = currentIntentState
            val launchedFromWakeWord = latestIntent?.getBooleanExtra(
                WakeWordForegroundService.EXTRA_OPEN_VOICE_FROM_WAKE,
                false
            ) == true
            val sharedText = if (latestIntent?.action == Intent.ACTION_SEND && latestIntent.type == "text/plain") {
                latestIntent.getStringExtra(Intent.EXTRA_TEXT)
            } else null

            LilyAppRoot(
                launchedFromWakeWord = launchedFromWakeWord,
                incomingSharedText = sharedText
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        currentIntentState = intent
    }
}

fun isRouteSelected(
    destination: androidx.navigation.NavDestination?,
    route: Any
): Boolean = when (route) {
    is CompanionRoute -> destination?.hasRoute<CompanionRoute>() == true
    is TasksRoute -> destination?.hasRoute<TasksRoute>() == true
    is LifeRoute -> destination?.hasRoute<LifeRoute>() == true
    is MemoryRoute -> destination?.hasRoute<MemoryRoute>() == true
    is SystemRoute -> destination?.hasRoute<SystemRoute>() == true
    else -> false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LilyAppRoot(
    launchedFromWakeWord: Boolean = false,
    incomingSharedText: String? = null,
    viewModel: LilyViewModel = viewModel()
) {
    val context = LocalContext.current
    val fragmentActivity = context as? FragmentActivity
    val mainActivity = context as? MainActivity
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val macros by viewModel.macros.collectAsStateWithLifecycle()
    val journalEntries by viewModel.journalEntries.collectAsStateWithLifecycle()
    val habits by viewModel.habits.collectAsStateWithLifecycle()
    val todos by viewModel.todos.collectAsStateWithLifecycle()
    val podItems by viewModel.podItems.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val modelSlots by viewModel.modelSlots.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val wakeWordRunning by viewModel.wakeWordRunning.collectAsStateWithLifecycle()
    val wakeWordNote by viewModel.wakeWordStatusNote.collectAsStateWithLifecycle()
    val accessibilityConnected by viewModel.accessibilityConnected.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val resources by viewModel.deviceResources.collectAsStateWithLifecycle()
    val exportedMemoryJson by viewModel.exportedMemoryJson.collectAsStateWithLifecycle()
    val exportedAuditJson by viewModel.exportedAuditJson.collectAsStateWithLifecycle()
    val exportedProfileJson by viewModel.exportedProfileJson.collectAsStateWithLifecycle()
    val abCompareResult by viewModel.abCompareResult.collectAsStateWithLifecycle()
    val isComparing by viewModel.isComparing.collectAsStateWithLifecycle()
    val manualBrainOverrideId by viewModel.manualBrainOverrideId.collectAsStateWithLifecycle()
    val isAppUnlocked by viewModel.isAppUnlocked.collectAsStateWithLifecycle()
    val isVaultUnlocked by viewModel.isVaultUnlocked.collectAsStateWithLifecycle()
    val pendingSharedText by viewModel.pendingSharedText.collectAsStateWithLifecycle()
    val autoLoadOnDeviceImport by viewModel.autoLoadOnDeviceImport.collectAsStateWithLifecycle()
    val rlPolicy by viewModel.rlPolicy.collectAsStateWithLifecycle()

    fun launchDeviceModelPicker() {
        if (mainActivity != null) {
            mainActivity.launchDeviceModelPicker { uri ->
                viewModel.importModelUri(uri)
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("File picker unavailable.") }
        }
    }

    fun runWithMicPermission(action: () -> Unit) {
        if (mainActivity != null) {
            mainActivity.runWithMicPermission(context, snackbarHostState, scope, action)
        } else {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) action()
            else scope.launch { snackbarHostState.showSnackbar("Microphone permission required.") }
        }
    }

    fun ensureNotificationPermissionIfNeeded(then: (() -> Unit)? = null) {
        mainActivity?.ensureNotificationPermissionIfNeeded(context, then)
    }

    fun requestUnlock(isVault: Boolean) {
        BiometricAuthHelper.authenticate(
            activity = fragmentActivity,
            title = if (isVault) "Unlock Memory Vault" else "Unlock Lily",
            subtitle = "Verify your fingerprint or device screen lock",
            onSuccess = {
                if (isVault) viewModel.markVaultUnlocked() else viewModel.markAppUnlocked()
            },
            onFailureOrUnavailable = { msg ->
                if (!BiometricAuthHelper.isDeviceCredentialOrBiometricAvailable(context)) {
                    if (isVault) viewModel.markVaultUnlocked() else viewModel.markAppUnlocked()
                }
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

    LaunchedEffect(launchedFromWakeWord) {
        if (launchedFromWakeWord) {
            runWithMicPermission { viewModel.openVoiceSession() }
        }
    }

    LaunchedEffect(incomingSharedText) {
        if (!incomingSharedText.isNullOrBlank()) {
            viewModel.onIncomingSharedText(incomingSharedText)
        }
    }

    val activeBrain = remember(models, prefs.activeBrainId) {
        models.firstOrNull { it.isPrimary }
            ?: models.firstOrNull { it.id == prefs.activeBrainId }
            ?: models.firstOrNull { it.id == LilyPreferences.BUILTIN_BRAIN_ID }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val navItems = remember {
        listOf(
            NavItem("Lily", CompanionRoute, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_companion"),
            NavItem("Tasks", TasksRoute, Icons.Rounded.Checklist, Icons.Outlined.Checklist, "nav_tasks"),
            NavItem("Life", LifeRoute, Icons.AutoMirrored.Rounded.EventNote, Icons.AutoMirrored.Outlined.EventNote, "nav_life"),
            NavItem("Memory", MemoryRoute, Icons.Rounded.Psychology, Icons.Outlined.Psychology, "nav_memory"),
            NavItem("System", SystemRoute, Icons.Rounded.Tune, Icons.Outlined.Tune, "nav_system")
        )
    }

    fun navigateTo(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val systemUriHandler = LocalUriHandler.current
    val safeUriHandler = remember(systemUriHandler, scope, snackbarHostState) {
        object : UriHandler {
            override fun openUri(uri: String) {
                runCatching {
                    systemUriHandler.openUri(uri)
                }.onFailure {
                    scope.launch {
                        snackbarHostState.showSnackbar("No browser app available to open link.")
                    }
                }
            }
        }
    }

    CompositionLocalProvider(LocalUriHandler provides safeUriHandler) {
    LilyTheme(darkTheme = prefs.darkTheme) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (prefs.biometricLockEnabled && !isAppUnlocked) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Locked",
                            tint = CalmBluePrimary,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Lily is Locked", style = MaterialTheme.typography.headlineSmall)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Authenticate with biometrics or device lock to continue.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(onClick = { requestUnlock(isVault = false) }) {
                            Text("Unlock Lily")
                        }
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp

                val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                val scope = rememberCoroutineScope()

                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet {
                            Spacer(modifier = Modifier.height(24.dp))
                            Row(
                                modifier = Modifier.padding(horizontal = 24.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = CalmBluePrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Lily Assistant",
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(8.dp))
                            navItems.forEach { item ->
                                val selected = isRouteSelected(currentDestination, item.route)
                                NavigationDrawerItem(
                                    icon = { Icon(imageVector = if (selected) item.selectedIcon else item.unselectedIcon, contentDescription = null) },
                                    label = { Text(item.label) },
                                    selected = selected,
                                    onClick = {
                                        scope.launch { drawerState.close() }
                                        navigateTo(item.route)
                                    },
                                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                                )
                            }
                        }
                    }
                ) {
                    val isCompanionScreen = currentDestination?.hasRoute<CompanionRoute>() != false
                    val secondaryTitle = when {
                        currentDestination?.hasRoute<TasksRoute>() == true -> "Tasks & Automation"
                        currentDestination?.hasRoute<LifeRoute>() == true -> "Life Hub"
                        currentDestination?.hasRoute<MemoryRoute>() == true -> "Memory Vault"
                        currentDestination?.hasRoute<SystemRoute>() == true -> "System & Brains"
                        else -> "Lily"
                    }

                    Row(modifier = Modifier.fillMaxSize()) {
                        if (useNavRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))
                                navItems.forEach { item ->
                                    val selected = isRouteSelected(currentDestination, item.route)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTo(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = { Text(item.label) },
                                        modifier = Modifier.testTag("rail_${item.tag}")
                                    )
                                }
                            }
                        }

                        Scaffold(
                            modifier = Modifier.weight(1f),
                            contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            topBar = {
                                if (!isCompanionScreen) {
                                    TopAppBar(
                                        title = { Text(secondaryTitle, style = MaterialTheme.typography.titleLarge) },
                                        navigationIcon = {
                                            IconButton(
                                                onClick = { navigateTo(CompanionRoute) },
                                                modifier = Modifier.testTag("back_to_companion_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                    contentDescription = "Back to Lily chat"
                                                )
                                            }
                                        },
                                        actions = {
                                            if (!useNavRail) {
                                                IconButton(
                                                    onClick = { scope.launch { drawerState.open() } },
                                                    modifier = Modifier.testTag("secondary_menu_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Menu,
                                                        contentDescription = "Open navigation menu"
                                                    )
                                                }
                                            }
                                        },
                                        colors = TopAppBarDefaults.topAppBarColors(
                                            containerColor = MaterialTheme.colorScheme.background
                                        )
                                    )
                                }
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .consumeWindowInsets(innerPadding)
                                    .imePadding()
                            ) {
                                NavHost(
                                    navController = navController,
                                    startDestination = CompanionRoute,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                composable<CompanionRoute> {
                                    CompanionScreen(
                                        messages = messages,
                                        liveState = liveState,
                                        activeBrain = activeBrain,
                                        models = models,
                                        manualBrainOverrideId = manualBrainOverrideId,
                                        autoModelRoutingEnabled = prefs.autoModelRoutingEnabled,
                                        autonomyLevel = prefs.autonomyLevel,
                                        wakeWordRunning = wakeWordRunning,
                                        offlineLockdown = prefs.offlineLockdownMode,
                                        personas = viewModel.personas,
                                        activePersonaId = prefs.activePersonaId,
                                        pendingSharedText = pendingSharedText,
                                        downloadState = downloadState,
                                        statusBanner = statusBanner,
                                        onDismissStatusBanner = { viewModel.clearStatusBanner() },
                                        onSelectPersona = { viewModel.setActivePersona(it) },
                                        onSelectManualBrainOverride = { viewModel.setManualBrainOverride(it) },
                                        onToggleFocusTimer = { viewModel.toggleFocusTimer(25) },
                                        onAnalyzeClipboard = { viewModel.analyzeClipboardText() },
                                        onProcessSharedText = { prompt -> viewModel.processSharedText(prompt) },
                                        onDismissSharedText = { viewModel.dismissSharedText() },
                                        onSendMessage = { msg ->
                                            if (msg.lowercase().contains("remind")) ensureNotificationPermissionIfNeeded()
                                            viewModel.sendMessage(msg)
                                        },
                                        onCancelGeneration = { viewModel.cancelGeneration() },
                                        onConfirmAction = { approve -> viewModel.confirmPendingAction(approve) },
                                        onDismissFallback = { viewModel.clearFallbackBanner() },
                                        onOpenVoice = { runWithMicPermission { viewModel.openVoiceSession() } },
                                        onLoadModelFromDevice = { launchDeviceModelPicker() },
                                        onOpenBrainsTab = { navigateTo(SystemRoute) },
                                        onClearChat = { viewModel.clearConversation() },
                                        onOpenDrawer = { scope.launch { drawerState.open() } },
                                        onMessageFeedback = { msgId, pos -> viewModel.submitMessageFeedback(msgId, pos) },
                                        onRegenerateMessage = { msgId -> viewModel.regenerateReply(msgId) },
                                        onSpeakMessage = { text -> viewModel.speakMessage(text) }
                                    )
                                }

                                composable<TasksRoute> {
                                    TasksScreen(
                                        tasks = tasks,
                                        macros = macros,
                                        autonomyLevel = prefs.autonomyLevel,
                                        prioritizeConversation = prefs.prioritizeConversationOverBackground,
                                        killSwitchActive = prefs.autonomyKillSwitch,
                                        requireChargingForHeavyTasks = prefs.requireChargingForHeavyTasks,
                                        offlineLockdown = prefs.offlineLockdownMode,
                                        onSetAutonomy = { viewModel.setAutonomyLevel(it) },
                                        onTogglePrioritizeConversation = { viewModel.setPrioritizeConversation(it) },
                                        onToggleKillSwitch = { viewModel.setAutonomyKillSwitch(it) },
                                        onToggleRequireCharging = { viewModel.setRequireChargingForHeavyTasks(it) },
                                        onPauseOrCancel = { id, cancel -> viewModel.pauseOrCancelTask(id, cancel) },
                                        onResumeTask = { id -> viewModel.resumeTask(id) },
                                        onStartPlannedTask = { id -> viewModel.startPlannedTask(id) },
                                        onUpdateTaskPlanSteps = { id, steps -> viewModel.updateTaskPlanSteps(id, steps) },
                                        onSaveTaskAsMacro = { task -> viewModel.saveTaskAsMacro(task) },
                                        onCreateSamplePlan = { goal ->
                                            ensureNotificationPermissionIfNeeded()
                                            viewModel.sendMessage(goal)
                                        },
                                        onClearFinished = { viewModel.clearFinishedTasks() },
                                        onRunMacro = { macro ->
                                            viewModel.runMacro(macro)
                                            navigateTo(CompanionRoute)
                                        },
                                        onSaveMacro = { name, trigger, cmds -> viewModel.saveMacro(name, trigger, cmds) },
                                        onDeleteMacro = { viewModel.deleteMacro(it) }
                                    )
                                }

                                composable<LifeRoute> {
                                    LifeHubScreen(
                                        journalEntries = journalEntries,
                                        habits = habits,
                                        todos = todos,
                                        podItems = podItems,
                                        onAddJournalCheckIn = { m, g, n -> viewModel.addJournalCheckIn(m, g, n) },
                                        onDeleteJournalEntry = { viewModel.deleteJournalEntry(it) },
                                        onAddHabit = { viewModel.addHabit(it) },
                                        onCompleteHabitToday = { viewModel.completeHabitToday(it) },
                                        onDeleteHabit = { viewModel.deleteHabit(it) },
                                        onAddTodo = { t, p, tag -> viewModel.addTodo(t, p, tag) },
                                        onToggleTodoDone = { id, done -> viewModel.toggleTodoDone(id, done) },
                                        onDeleteTodo = { viewModel.deleteTodo(it) },
                                        onGeneratePodDraft = { niche, rev, exp -> viewModel.generatePodDraft(niche, rev, exp) },
                                        onTogglePodPlatform = { item, plat -> viewModel.togglePodPlatform(item, plat) },
                                        onDeletePodItem = { viewModel.deletePodItem(it) },
                                        onAskNotesOffline = { q ->
                                            viewModel.sendMessage("Ask my notes: $q")
                                            navigateTo(CompanionRoute)
                                        }
                                    )
                                }

                                composable<MemoryRoute> {
                                    MemoryScreen(
                                        memories = memories,
                                        exportedJson = exportedMemoryJson,
                                        vaultLockEnabled = prefs.vaultLockEnabled,
                                        isVaultUnlocked = isVaultUnlocked,
                                        onUnlockVault = { requestUnlock(isVault = true) },
                                        onLockVault = { viewModel.lockVault() },
                                        onApproveMemory = { viewModel.approveMemory(it) },
                                        onTogglePinMemory = { id, pin -> viewModel.togglePinMemory(id, pin) },
                                        onDeleteMemory = { viewModel.deleteMemory(it) },
                                        onForgetLastHour = { viewModel.forgetLastHour() },
                                        onAddMemory = { cat, title, content, tier, tags, pin, exp ->
                                            viewModel.addManualMemory(cat, title, content, tier, tags, pin, exp)
                                        },
                                        onExportMemories = { viewModel.exportMemories() },
                                        onDismissExport = { viewModel.dismissExportedMemory() }
                                    )
                                }

                                composable<SystemRoute> {
                                    SystemScreen(
                                        prefs = prefs,
                                        models = models,
                                        modelSlots = modelSlots,
                                        recommendedModels = viewModel.recommendedModels,
                                        downloadState = downloadState,
                                        resources = resources,
                                        voiceState = voiceState,
                                        wakeWordRunning = wakeWordRunning,
                                        wakeWordStatusNote = wakeWordNote,
                                        skills = skills,
                                        accessibilityConnected = accessibilityConnected,
                                        diagnostics = diagnostics,
                                        auditLogs = auditLogs,
                                        exportedAuditJson = exportedAuditJson,
                                        exportedProfileJson = exportedProfileJson,
                                        abCompareResult = abCompareResult,
                                        isComparing = isComparing,
                                        autoLoadOnDeviceImport = autoLoadOnDeviceImport,
                                        statusBanner = statusBanner,
                                        onDismissStatusBanner = { viewModel.clearStatusBanner() },
                                        onImportModelClick = { launchDeviceModelPicker() },
                                        onToggleAutoLoadOnDeviceImport = { viewModel.setAutoLoadOnDeviceImport(it) },
                                        onDownloadRecommended = { viewModel.downloadRecommendedModel(it) },
                                        onCancelDownload = { viewModel.cancelModelDownload() },
                                        onLoadModel = { id, gpu -> viewModel.loadModel(id, gpu) },
                                        onUnloadModel = { id -> viewModel.unloadModel(id) },
                                        onActivatePrimary = { id -> viewModel.activatePrimaryBrain(id) },
                                        onUpdateModelPrompt = { id, prompt -> viewModel.updateModelSystemPrompt(id, prompt) },
                                        onRemoveModel = { model -> viewModel.removeModel(model) },
                                        onUpdateSampling = { viewModel.updateSampling(it) },
                                        onUpdateGovernorConfig = { therm, idle -> viewModel.updateGovernorConfig(therm, idle) },
                                        onAssignModelSlot = { viewModel.assignModelSlot(it) },
                                        onApplySmartCombo = { viewModel.applySmartCombo(it) },
                                        onSetModelRoutingAndProfile = { auto, comp, prof ->
                                            viewModel.setModelRoutingAndProfile(auto, comp, prof)
                                        },
                                        onRunBenchmark = { viewModel.runBenchmark(it) },
                                        onRunAbCompare = { p, a, b -> viewModel.runAbCompare(p, a, b) },
                                        onClearAbCompare = { viewModel.clearAbCompare() },
                                        onExportProfileBundle = { viewModel.exportProfileBundle() },
                                        onDismissProfileExport = { viewModel.dismissProfileExport() },
                                        onUpdateVoiceSettings = { tts, auto, rate, pitch, cont, barge, lang ->
                                            viewModel.updateVoiceSettings(tts, auto, rate, pitch, cont, barge, lang)
                                        },
                                        onUpdateAdvancedVoiceOptions = { ptt, shortRep, filler, sleep, mode, ttsName ->
                                            viewModel.updateAdvancedVoiceOptions(ptt, shortRep, filler, sleep, mode, ttsName)
                                        },
                                        onToggleWakeWord = { enable, phrase, sens ->
                                            if (enable) {
                                                runWithMicPermission {
                                                    ensureNotificationPermissionIfNeeded {
                                                        viewModel.toggleWakeWordService(true, phrase, sens)
                                                    }
                                                }
                                            } else {
                                                viewModel.toggleWakeWordService(false, phrase, sens)
                                            }
                                        },
                                        onToggleProactive = { en, s, e -> viewModel.setProactiveConfig(en, s, e) },
                                        onToggleDarkTheme = { viewModel.setDarkTheme(it) },
                                        onSetSecurityFlags = { off, bio, vault -> viewModel.setSecurityFlags(off, bio, vault) },
                                        onExportAuditLogs = { viewModel.exportAuditLogs() },
                                        onDismissAuditExport = { viewModel.dismissAuditExport() },
                                        onPanicWipe = { viewModel.triggerPanicWipe() },
                                        onToggleSkill = { id, en -> viewModel.setSkillEnabled(id, en) },
                                        onOpenAccessibilitySettings = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }.onFailure {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Settings.ACTION_SETTINGS)
                                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                }.onFailure {
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("Unable to open device Settings.")
                                                    }
                                                }
                                            }
                                        },
                                        onRefreshDiagnostics = { viewModel.refreshDeviceResources() },
                                        onClearDiagnostics = { viewModel.clearDiagnostics() },
                                        rlPolicy = rlPolicy,
                                        onUpdateOnlineAndRlConfig = { online, rl -> viewModel.updateOnlineAndRlConfig(online, rl) },
                                        onResetRlPolicy = { viewModel.resetRlPolicy() }
                                    )
                                }
                            }
                        }
                    }
                    }
                }
                }
            }

            if (voiceState.isVoiceModeOpen && (!prefs.biometricLockEnabled || isAppUnlocked)) {
                VoiceOverlaySheet(
                    voiceState = voiceState,
                    prefs = prefs,
                    onTapOrb = {
                        if (voiceState.phase == com.example.core.model.VoicePhase.SPEAKING) {
                            viewModel.interruptVoiceAndListen()
                        } else {
                            viewModel.resumeVoiceListening()
                        }
                    },
                    onInterruptAndSpeak = { viewModel.interruptVoiceAndListen() },
                    onToggleMute = { viewModel.toggleVoiceMute() },
                    onTogglePauseCall = { viewModel.togglePauseVoiceCall() },
                    onUpdateVoiceModeOptions = { ptt, shortRep, filler, sleep, callMode ->
                        viewModel.updateAdvancedVoiceOptions(
                            ptt = ptt,
                            shortReply = shortRep,
                            filler = filler,
                            sleepMins = sleep,
                            callMode = callMode,
                            ttsVoiceName = prefs.voiceTtsVoiceName
                        )
                    },
                    onCloseToText = { viewModel.closeVoiceSession() }
                )
            }
        }
    }
}
}

