package com.example.ui.screens

import com.example.ui.theme.*

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteSearch
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.db.ConversationMessageEntity
import com.example.core.data.db.RegisteredModelEntity
import com.example.core.model.AutonomyLevel
import com.example.core.model.FocusTimerState
import com.example.core.model.MessageRole
import com.example.core.model.PersonaPreset
import com.example.core.orchestrator.OrchestratorLiveState
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.MintSuccess
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun CompanionScreen(
    messages: List<ConversationMessageEntity>,
    liveState: OrchestratorLiveState,
    activeBrain: RegisteredModelEntity?,
    models: List<RegisteredModelEntity>,
    manualBrainOverrideId: String?,
    autoModelRoutingEnabled: Boolean,
    autonomyLevel: AutonomyLevel,
    wakeWordRunning: Boolean,
    offlineLockdown: Boolean,
    personas: List<PersonaPreset>,
    activePersonaId: String,
    pendingSharedText: String?,
    downloadState: com.example.ui.ModelDownloadUiState,
    statusBanner: String?,
    onDismissStatusBanner: () -> Unit,
    onSelectPersona: (PersonaPreset) -> Unit,
    onSelectManualBrainOverride: (String?) -> Unit,
    onToggleFocusTimer: () -> Unit,
    onAnalyzeClipboard: () -> Unit,
    onProcessSharedText: (String) -> Unit,
    onDismissSharedText: () -> Unit,
    onSendMessage: (String) -> Unit,
    onCancelGeneration: () -> Unit,
    onConfirmAction: (Boolean) -> Unit,
    onDismissFallback: () -> Unit,
    onOpenVoice: () -> Unit,
    onLoadModelFromDevice: () -> Unit,
    onOpenBrainsTab: () -> Unit,
    onClearChat: () -> Unit,
    onOpenDrawer: () -> Unit,
    onMessageFeedback: (String, Boolean) -> Unit = { _, _ -> },
    onRegenerateMessage: (String) -> Unit = {},
    onSpeakMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    var inputText by rememberSaveable { mutableStateOf("") }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var headerMoreMenuOpen by remember { mutableStateOf(false) }
    var plusMenuOpen by remember { mutableStateOf(false) }
    var isInputFocused by remember { mutableStateOf(false) }
    val inputFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isImeVisible = imeBottomPx > 0
    val showScrollToBottom by remember {
        derivedStateOf { listState.canScrollForward }
    }

    val activePersona = remember(personas, activePersonaId) {
        personas.firstOrNull { it.id == activePersonaId } ?: personas.first()
    }
    val effectiveChipModelName = remember(manualBrainOverrideId, models, activeBrain, autoModelRoutingEnabled) {
        if (manualBrainOverrideId != null) {
            models.firstOrNull { it.id == manualBrainOverrideId }?.displayName ?: "Manual"
        } else if (autoModelRoutingEnabled) {
            val activeLabel = activeBrain?.displayName?.let {
                if (activeBrain.id == com.example.core.model.LilyPreferences.BUILTIN_BRAIN_ID) "Built-in" else it
            } ?: "Built-in"
            "Auto · $activeLabel"
        } else {
            activeBrain?.displayName ?: "Built-in"
        }
    }

    LaunchedEffect(messages.size, liveState.streamingReply, liveState.isGenerating) {
        val lastIndex = listState.layoutInfo.totalItemsCount - 1
        if (lastIndex >= 0 && (messages.isNotEmpty() || liveState.isGenerating)) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > 0 && isInputFocused && !listState.isScrollInProgress) {
            val lastIndex = listState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                listState.scrollToItem(lastIndex)
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        // Minimalist Gemini/ChatGPT-style Header bar
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = if (isImeVisible) 4.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left: Navigation drawer menu button
                IconButton(
                    onClick = onOpenDrawer,
                    modifier = Modifier.testTag("header_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Open navigation menu",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Center: Clean inline "Lily · Model ⌄" switcher
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(horizontal = 6.dp)
                ) {
                    val isNeuralActive = (manualBrainOverrideId != null && manualBrainOverrideId != com.example.core.model.LilyPreferences.BUILTIN_BRAIN_ID) ||
                        (manualBrainOverrideId == null && activeBrain != null && activeBrain.id != com.example.core.model.LilyPreferences.BUILTIN_BRAIN_ID)
                    val pillLabel = if (effectiveChipModelName == "Lily Built-in Hybrid Brain") {
                        "Built-in"
                    } else {
                        effectiveChipModelName
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .clickable { modelMenuOpen = true }
                            .testTag("active_brain_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isNeuralActive) CalmBluePrimary else MintSuccess)
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = "Lily",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = pillLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = "Switch brain or persona",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = modelMenuOpen,
                        onDismissRequest = { modelMenuOpen = false }
                    ) {
                        val compatibleBrains = models.filter {
                            it.id == com.example.core.model.LilyPreferences.BUILTIN_BRAIN_ID ||
                                it.compatibilityStatus == com.example.core.model.CompatibilityStatus.COMPATIBLE.name
                        }
                        compatibleBrains.forEach { brain ->
                            val isSelected = if (manualBrainOverrideId != null) {
                                manualBrainOverrideId == brain.id
                            } else {
                                activeBrain?.id == brain.id
                            }
                            DropdownMenuItem(
                                leadingIcon = {
                                    if (isSelected) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = CalmBluePrimary)
                                    } else {
                                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                text = {
                                    Text(
                                        text = if (brain.id == com.example.core.model.LilyPreferences.BUILTIN_BRAIN_ID) {
                                            "Built-in Hybrid Brain"
                                        } else if (brain.isLoaded) {
                                            "${brain.displayName} (Loaded)"
                                        } else {
                                            brain.displayName
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                onClick = {
                                    modelMenuOpen = false
                                    onSelectManualBrainOverride(brain.id)
                                }
                            )
                        }
                        HorizontalDivider()
                        personas.forEach { persona ->
                            DropdownMenuItem(
                                leadingIcon = {
                                    if (persona.id == activePersonaId) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = SageTealPrimary)
                                    } else {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                text = { Text("Persona: ${persona.name}") },
                                onClick = {
                                    modelMenuOpen = false
                                    onSelectPersona(persona)
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, tint = CalmBluePrimary) },
                            text = { Text("Manage Brains & Download...") },
                            onClick = {
                                modelMenuOpen = false
                                onOpenBrainsTab()
                            }
                        )
                    }
                }

                // Right: New Chat (EditNote) & More options
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onClearChat,
                        enabled = messages.isNotEmpty(),
                        modifier = Modifier.testTag("clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EditNote,
                            contentDescription = "New conversation",
                            tint = if (messages.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { headerMoreMenuOpen = true },
                            modifier = Modifier.testTag("header_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More chat options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = headerMoreMenuOpen,
                            onDismissRequest = { headerMoreMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = CalmBluePrimary) },
                                text = { Text("Open Voice Chat") },
                                onClick = {
                                    headerMoreMenuOpen = false
                                    onOpenVoice()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Timer, contentDescription = null, tint = SageTealPrimary) },
                                text = { Text(if (liveState.focusTimer.isActive) "Pause Focus Timer" else "Start 25m Focus Timer") },
                                onClick = {
                                    headerMoreMenuOpen = false
                                    onToggleFocusTimer()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.ContentPasteSearch, contentDescription = null, tint = CalmBluePrimary) },
                                text = { Text("Analyze Clipboard") },
                                onClick = {
                                    headerMoreMenuOpen = false
                                    onAnalyzeClipboard()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Memory, contentDescription = null, tint = CalmBluePrimary) },
                                text = { Text("Brains & Downloads") },
                                onClick = {
                                    headerMoreMenuOpen = false
                                    onOpenBrainsTab()
                                }
                            )
                            if (messages.isNotEmpty()) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = CoralError) },
                                    text = { Text("Clear Chat History") },
                                    onClick = {
                                        headerMoreMenuOpen = false
                                        onClearChat()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Incoming Android Share-sheet text banner
        AnimatedVisibility(visible = pendingSharedText != null) {
            pendingSharedText?.let { shared ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("shared_text_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Shared to Lily (Firewall-Checked)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = shared.take(180),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onProcessSharedText("Summarize cleanly") }) {
                                Text("Summarize")
                            }
                            OutlinedButton(onClick = { onProcessSharedText("Remember this shared note") }) {
                                Text("Save Note")
                            }
                            TextButton(onClick = onDismissSharedText) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }
        }

        // Automatic fallback notification banner
        AnimatedVisibility(visible = liveState.lastFallbackBanner != null) {
            liveState.lastFallbackBanner?.let { banner ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = AmberSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissFallback) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss fallback notice")
                        }
                    }
                }
            }
        }

        // Assisted autonomy confirmation gate
        AnimatedVisibility(visible = liveState.pendingConfirmation != null) {
            liveState.pendingConfirmation?.let { action ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("assisted_confirm_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Confirm Action: ${action.title}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = action.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onConfirmAction(true) },
                                modifier = Modifier.testTag("confirm_action_button")
                            ) {
                                Text("Confirm")
                            }
                            OutlinedButton(
                                onClick = { onConfirmAction(false) },
                                modifier = Modifier.testTag("reject_action_button")
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = downloadState.isDownloading) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = downloadState.statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (downloadState.percent > 0) {
                        LinearProgressIndicator(
                            progress = { downloadState.percent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        AnimatedVisibility(visible = statusBanner != null && !downloadState.isDownloading) {
            statusBanner?.let { banner ->
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    onClick = onDismissStatusBanner,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "$banner (tap to dismiss)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Conversation list or zero-state welcome
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && !liveState.isGenerating) {
                ZeroStateCompanionView(
                    isCompact = isImeVisible,
                    onPickPrompt = { prompt -> onSendMessage(prompt) },
                    onOpenVoice = onOpenVoice,
                    onLoadModelFromDevice = onLoadModelFromDevice,
                    onOpenBrains = onOpenBrainsTab,
                    onAnalyzeClipboard = onAnalyzeClipboard,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val lastAssistantId = remember(messages) {
                    messages.lastOrNull { it.role == MessageRole.ASSISTANT.name }?.id
                }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(messages, key = { _, item -> item.id }) { _, msg ->
                        val brainLabel = remember(msg.brainIdUsed, models) {
                            when (msg.brainIdUsed) {
                                com.example.core.model.LilyPreferences.BUILTIN_BRAIN_ID -> "Built-in Brain"
                                "web-knowledge" -> "Web Knowledge"
                                "rl-learned-memory" -> "Learned Memory"
                                else -> models.firstOrNull { it.id == msg.brainIdUsed }?.displayName ?: msg.brainIdUsed
                            }
                        }
                        MessageBubble(
                            message = msg,
                            brainLabel = brainLabel,
                            showRegenerate = msg.id == lastAssistantId && !liveState.isGenerating,
                            onFeedback = { positive -> onMessageFeedback(msg.id, positive) },
                            onRegenerate = { onRegenerateMessage(msg.id) },
                            onShare = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, msg.content)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Lily reply"))
                            },
                            onCopy = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Lily reply", msg.content))
                                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                            },
                            onSpeak = { onSpeakMessage(msg.content) }
                        )
                    }
                    if (liveState.isGenerating) {
                        item(key = "streaming_bubble") {
                            StreamingBubble(
                                text = liveState.streamingReply.ifEmpty { "Thinking locally..." },
                                onCancel = onCancelGeneration
                            )
                        }
                    }
                    item(key = "chat_bottom_anchor") {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }

                // Floating scroll-to-bottom button (matches clean sample ergonomics)
                androidx.compose.animation.AnimatedVisibility(
                    visible = showScrollToBottom && messages.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                ) {
                    Surface(
                        onClick = {
                            coroutineScope.launch {
                                val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                listState.animateScrollToItem(lastIndex)
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("scroll_to_bottom_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDownward,
                                contentDescription = "Scroll to latest message",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = messages.isNotEmpty() && !isImeVisible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100))
        ) {
            Text(
                text = "Lily runs locally (${activePersona.name}) and can make mistakes.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 2.dp)
            )
        }

        // Message composer bar (pill with +, instant-focus BasicTextField, Mic, and prominent blue Voice circle)
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = if (isImeVisible) 6.dp else 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = androidx.compose.foundation.BorderStroke(
                    width = 1.dp,
                    color = if (isInputFocused) {
                        CalmBluePrimary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Plus / attachment button
                    Box {
                        IconButton(
                            onClick = { plusMenuOpen = true },
                            modifier = Modifier.testTag("composer_plus_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add attachments or actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = plusMenuOpen,
                            onDismissRequest = { plusMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = CalmBluePrimary) },
                                text = { Text("Load Model from Device...") },
                                onClick = {
                                    plusMenuOpen = false
                                    onLoadModelFromDevice()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.ContentPasteSearch, contentDescription = null, tint = CalmBluePrimary) },
                                text = { Text("Clean & Summarize Clipboard") },
                                onClick = {
                                    plusMenuOpen = false
                                    onAnalyzeClipboard()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Memory, contentDescription = null, tint = CalmBluePrimary) },
                                text = { Text("Manage Brains & Models") },
                                onClick = {
                                    plusMenuOpen = false
                                    onOpenBrainsTab()
                                }
                            )
                        }
                    }

                    // Compact instant-focus Text Input field
                    val tapFocusInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 42.dp)
                            .clickable(
                                interactionSource = tapFocusInteraction,
                                indication = null
                            ) { inputFocusRequester.requestFocus() }
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        BasicTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(CalmBluePrimary),
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (inputText.isNotBlank()) {
                                        onSendMessage(inputText)
                                        inputText = ""
                                    }
                                }
                            ),
                            decorationBox = { innerTextField ->
                                if (inputText.isEmpty()) {
                                    Text(
                                        text = "Ask Lily...",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                innerTextField()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(inputFocusRequester)
                                .onFocusChanged { isInputFocused = it.isFocused }
                                .testTag("chat_input_field")
                        )
                    }

                    val composerActionMode = when {
                        liveState.isGenerating -> 0
                        inputText.isNotBlank() -> 1
                        else -> 2
                    }
                    AnimatedContent(
                        targetState = composerActionMode,
                        transitionSpec = {
                            (fadeIn(tween(140)) + scaleIn(initialScale = 0.88f, animationSpec = tween(140)))
                                .togetherWith(fadeOut(tween(100)) + scaleOut(targetScale = 0.88f, animationSpec = tween(100)))
                        },
                        label = "composer_action_switch"
                    ) { mode ->
                        when (mode) {
                            0 -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    FilledIconButton(
                                        onClick = onCancelGeneration,
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.error
                                        ),
                                        modifier = Modifier
                                            .size(42.dp)
                                            .testTag("stop_generation_button")
                                    ) {
                                        Icon(Icons.Rounded.Stop, contentDescription = "Stop generation")
                                    }
                                }
                            }
                            1 -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    FilledIconButton(
                                        onClick = {
                                            onSendMessage(inputText)
                                            inputText = ""
                                        },
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = CalmBluePrimary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .size(42.dp)
                                            .testTag("send_message_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = "Send message",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            else -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = onOpenVoice,
                                        modifier = Modifier.testTag("composer_mic_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = "Voice input",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        FilledIconButton(
                                            onClick = onOpenVoice,
                                            colors = IconButtonDefaults.filledIconButtonColors(
                                                containerColor = CalmBluePrimary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = Modifier
                                                .size(42.dp)
                                                .testTag("open_voice_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.GraphicEq,
                                                contentDescription = "Open live voice chat",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZeroStateCompanionView(
    isCompact: Boolean,
    onPickPrompt: (String) -> Unit,
    onOpenVoice: () -> Unit,
    onLoadModelFromDevice: () -> Unit,
    onOpenBrains: () -> Unit,
    onAnalyzeClipboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = if (isCompact) 12.dp else 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (isCompact) Arrangement.Top else Arrangement.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = "Good day",
                style = if (isCompact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(if (isCompact) 8.dp else 14.dp))

        val suggestions = listOf(
            Triple("Explore local AI models", "Manage & download LiteRT-LM / inspect GGUF", onOpenBrains),
            Triple("Organize my daily tasks", "Plan studies, habits, and productivity") {
                onPickPrompt("Plan: Organize my daily routine")
            },
            Triple("Analyze clipboard text", "Clean, format, or summarize copied notes", onAnalyzeClipboard)
        )

        suggestions.forEach { (title, subtitle, action) ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp)
                    .clickable { action() }
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AssistChip(
                onClick = onLoadModelFromDevice,
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Load .litertlm") }
            )
            AssistChip(
                onClick = onOpenVoice,
                leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Voice Chat") }
            )
        }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ConversationMessageEntity,
    brainLabel: String,
    showRegenerate: Boolean = false,
    onFeedback: (Boolean) -> Unit = {},
    onRegenerate: () -> Unit = {},
    onShare: () -> Unit = {},
    onCopy: () -> Unit = {},
    onSpeak: () -> Unit = {}
) {
    val isUser = message.role == MessageRole.USER.name
    val isSystem = message.role == MessageRole.SYSTEM.name
    var feedbackState by rememberSaveable(message.id) { mutableStateOf<Boolean?>(null) }

    val urlRegex = remember { Regex("https?://\\S+") }
    val annotatedContent = remember(message.content) {
        buildAnnotatedString {
            append(message.content)
            urlRegex.findAll(message.content).forEach { match ->
                val cleanUrl = match.value.trimEnd('.', ',', ')', ']')
                val endIdx = match.range.first + cleanUrl.length
                addLink(
                    url = LinkAnnotation.Url(
                        url = cleanUrl,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = SageTealPrimary,
                                textDecoration = TextDecoration.Underline
                            )
                        )
                    ),
                    start = match.range.first,
                    end = endIdx
                )
            }
        }
    }

    if (isUser) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.widthIn(max = 420.dp)
            ) {
                Text(
                    text = annotatedContent,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }
    } else if (isSystem) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = annotatedContent,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = brainLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                )
            }
        }
    } else {
        // Editorial borderless assistant response with full action bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = annotatedContent,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(6.dp))
            val meta = buildString {
                append(brainLabel)
                message.latencyMs?.let { append(" · ${it}ms") }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        feedbackState = true
                        onFeedback(true)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("feedback_up_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ThumbUp,
                        contentDescription = "Helpful reply",
                        tint = if (feedbackState == true) MintSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = {
                        feedbackState = false
                        onFeedback(false)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("feedback_down_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ThumbDown,
                        contentDescription = "Needs improvement",
                        tint = if (feedbackState == false) CoralError else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (showRegenerate) {
                    IconButton(
                        onClick = onRegenerate,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("regenerate_${message.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Regenerate reply",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("share_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share reply",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copy_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy reply",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = onSpeak,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("speak_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Read reply aloud",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingBubble(text: String, onCancel: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Streaming locally...",
                style = MaterialTheme.typography.labelSmall,
                color = SageTealPrimary
            )
            TextButton(
                onClick = onCancel,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text("Cancel", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CompanionScreenPreview() {
    com.example.ui.theme.LilyTheme(darkTheme = true) {
        CompanionScreen(
            messages = emptyList(),
            liveState = OrchestratorLiveState(),
            activeBrain = null,
            models = emptyList(),
            manualBrainOverrideId = null,
            autoModelRoutingEnabled = true,
            autonomyLevel = AutonomyLevel.AUTHORIZED,
            wakeWordRunning = false,
            offlineLockdown = false,
            personas = PersonaPreset.defaults,
            activePersonaId = PersonaPreset.defaults.first().id,
            pendingSharedText = null,
            downloadState = com.example.ui.ModelDownloadUiState(),
            statusBanner = null,
            onDismissStatusBanner = {},
            onSelectPersona = {},
            onSelectManualBrainOverride = {},
            onToggleFocusTimer = {},
            onAnalyzeClipboard = {},
            onProcessSharedText = {},
            onDismissSharedText = {},
            onSendMessage = {},
            onCancelGeneration = {},
            onConfirmAction = {},
            onDismissFallback = {},
            onOpenVoice = {},
            onLoadModelFromDevice = {},
            onOpenBrainsTab = {},
            onClearChat = {},
            onOpenDrawer = {}
        )
    }
}

@Suppress("unused")
private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
