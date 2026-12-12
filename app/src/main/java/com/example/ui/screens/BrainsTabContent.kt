package com.example.ui.screens

import com.example.ui.theme.*

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.brain.AbCompareResult
import com.example.brain.RecommendedModelCatalogItem
import com.example.core.data.db.ModelSlotConfigEntity
import com.example.core.data.db.RegisteredModelEntity
import com.example.core.model.CompatibilityStatus
import com.example.core.model.LilyPreferences
import com.example.core.model.ModelFormat
import com.example.core.model.ModelProfilePreset
import com.example.core.model.SamplingSettings
import com.example.core.rl.RlPolicySnapshot
import com.example.core.repository.ModelSlotRepository
import com.example.ui.DeviceResourceSnapshot
import com.example.ui.ModelDownloadUiState
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.CalmCalmMintSuccess
import com.example.ui.theme.CoralError
import java.util.Locale

@Composable
fun BrainsTabContent(
    models: List<RegisteredModelEntity>,
    modelSlots: List<ModelSlotConfigEntity>,
    recommendedModels: List<RecommendedModelCatalogItem>,
    downloadState: ModelDownloadUiState,
    resources: DeviceResourceSnapshot,
    prefs: LilyPreferences,
    autoLoadOnDeviceImport: Boolean,
    abCompareResult: AbCompareResult?,
    isComparing: Boolean,
    exportedProfileJson: String?,
    onImportModelClick: () -> Unit,
    onToggleAutoLoadOnDeviceImport: (Boolean) -> Unit,
    onDownloadRecommended: (RecommendedModelCatalogItem) -> Unit,
    onCancelDownload: () -> Unit,
    onLoadModel: (String, Boolean) -> Unit,
    onUnloadModel: (String) -> Unit,
    onActivatePrimary: (String) -> Unit,
    onUpdateModelPrompt: (String, String) -> Unit,
    onRemoveModel: (RegisteredModelEntity) -> Unit,
    onUpdateSampling: (SamplingSettings) -> Unit,
    onUpdateGovernorConfig: (Boolean, Int) -> Unit,
    onAssignModelSlot: (ModelSlotConfigEntity) -> Unit,
    onApplySmartCombo: (String) -> Unit,
    onSetModelRoutingAndProfile: (Boolean, Boolean, ModelProfilePreset) -> Unit,
    onRunBenchmark: (String) -> Unit,
    onRunAbCompare: (String, String, String) -> Unit,
    onClearAbCompare: () -> Unit,
    onExportProfileBundle: () -> Unit,
    onDismissProfileExport: () -> Unit,
    rlPolicy: RlPolicySnapshot = RlPolicySnapshot(),
    onUpdateOnlineAndRlConfig: (Boolean, Boolean) -> Unit = { _, _ -> },
    onResetRlPolicy: () -> Unit = {}
) {
    var editingPromptModel by remember { mutableStateOf<RegisteredModelEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Load Model from Phone Storage",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Pick any .litertlm model from your phone's Downloads or internal storage to run offline, or pick a .gguf file to inspect cleanly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onImportModelClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_model_saf_button")
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Load Model from Phone Storage")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-load & activate after picking",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Automatically loads .litertlm safely on CPU and sets it as your active brain.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        Switch(
                            checked = autoLoadOnDeviceImport,
                            onCheckedChange = onToggleAutoLoadOnDeviceImport
                        )
                    }
                }
            }
        }

        if (downloadState.isDownloading) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(downloadState.statusText, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        if (downloadState.percent > 0) {
                            LinearProgressIndicator(
                                progress = { downloadState.percent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (downloadState.modelId != "device-import") {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(onClick = onCancelDownload) {
                                Text("Cancel Download")
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Device Memory, Battery & Thermal Governor", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "RAM: ${resources.availableRamMb}/${resources.totalRamMb} MB · Storage: ${resources.freeStorageGb} GB free · Battery: ${resources.governor.batteryPercent}% · Thermal: ${resources.thermalStatusLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = CalmBluePrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Thermal & Low-Battery Downshift", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "Auto-protects Redmi 15 when severe thermal or <15% battery.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.thermalGovernorEnabled,
                            onCheckedChange = { onUpdateGovernorConfig(it, prefs.idleUnloadMinutes) }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Idle Model Auto-Unload", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(5 to "5m", 10 to "10m", 30 to "30m", 0 to "Off").forEach { (mins, lbl) ->
                            FilterChip(
                                selected = prefs.idleUnloadMinutes == mins,
                                onClick = { onUpdateGovernorConfig(prefs.thermalGovernorEnabled, mins) },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Text("Installed & Registered Brains", style = MaterialTheme.typography.titleMedium)
        }

        items(models, key = { it.id }) { model ->
            RegisteredModelCard(
                model = model,
                onLoad = { gpu -> onLoadModel(model.id, gpu) },
                onUnload = { onUnloadModel(model.id) },
                onActivate = { onActivatePrimary(model.id) },
                onBenchmark = { onRunBenchmark(model.id) },
                onEditPrompt = { editingPromptModel = model },
                onDownloadCompatible = {
                    recommendedModels.firstOrNull()?.let(onDownloadRecommended)
                },
                onRemove = { onRemoveModel(model) }
            )
        }

        item {
            RamBudgetAndProfilesCard(
                models = models,
                resources = resources,
                prefs = prefs,
                exportedProfileJson = exportedProfileJson,
                onSetModelRoutingAndProfile = onSetModelRoutingAndProfile,
                onApplySmartCombo = onApplySmartCombo,
                onExportProfileBundle = onExportProfileBundle,
                onDismissProfileExport = onDismissProfileExport
            )
        }

        item {
            PurposeModelSlotsCard(
                slots = modelSlots,
                models = models,
                onSaveSlot = onAssignModelSlot
            )
        }

        item {
            AbModelCompareCard(
                models = models,
                abCompareResult = abCompareResult,
                isComparing = isComparing,
                onRunCompare = onRunAbCompare,
                onClearCompare = onClearAbCompare
            )
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CalmBluePrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Online Fallback & Self-Learning RL", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Checks Wikipedia & DuckDuckGo only when local models lack factual info, and learns faster routing & temperatures in the background with zero added delay.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Online Knowledge Fallback", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = if (prefs.offlineLockdownMode) {
                                    "Blocked while Offline Lockdown Mode is enabled."
                                } else {
                                    "Looks up live/world facts if local brain is unsure, then caches them offline."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.onlineKnowledgeFallbackEnabled && !prefs.offlineLockdownMode,
                            enabled = !prefs.offlineLockdownMode,
                            onCheckedChange = {
                                onUpdateOnlineAndRlConfig(it, prefs.autoRlOptimizationEnabled)
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Auto Self-Learning (Contextual RL)", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "UCB1 Bandit + Q-Learning adapts asynchronously after each reply.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.autoRlOptimizationEnabled,
                            onCheckedChange = {
                                onUpdateOnlineAndRlConfig(prefs.onlineKnowledgeFallbackEnabled, it)
                            }
                        )
                    }
                    val topArm = rlPolicy.arms.firstOrNull()
                    Text(
                        text = buildString {
                            append("RL Episodes: ${rlPolicy.totalEpisodes}")
                            append(" · Avg Reward: ${String.format(Locale.US, "%.2f", rlPolicy.avgReward)}")
                            append(" · Cached Facts: ${rlPolicy.learnedFacts.size}")
                            if (topArm != null) {
                                append("\nTop Policy: ${topArm.stateKey} -> ${topArm.actionKey} (Q=${String.format(Locale.US, "%.2f", topArm.qValue)})")
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = SageTealPrimary
                    )
                    if (rlPolicy.totalEpisodes > 0 || rlPolicy.learnedFacts.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onResetRlPolicy,
                            modifier = Modifier.testTag("reset_rl_policy_button")
                        ) {
                            Text("Reset RL Policy & Fact Cache")
                        }
                    }
                }
            }
        }

        item {
            Text("Downloadable Local Models (LiteRT-LM)", style = MaterialTheme.typography.titleMedium)
        }

        items(recommendedModels, key = { it.id }) { item ->
            val alreadyInstalled = models.any { it.id == item.id }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(item.approxSizeLabel, style = MaterialTheme.typography.labelMedium, color = SageTealPrimary)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${item.architecture.uppercase()} · ${item.quantization} · ctx ${item.contextLength}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CalmBluePrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(item.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onDownloadRecommended(item) },
                        enabled = !downloadState.isDownloading && !alreadyInstalled && !prefs.offlineLockdownMode,
                        modifier = Modifier.testTag("download_catalog_${item.id}")
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            when {
                                alreadyInstalled -> "Already Installed"
                                prefs.offlineLockdownMode -> "Blocked (Offline Lockdown)"
                                else -> "Download to Private Storage"
                            }
                        )
                    }
                }
            }
        }

        item {
            val sampling = prefs.sampling
            var tempDrag by remember(sampling.temperature) { mutableFloatStateOf(sampling.temperature) }
            var topPDrag by remember(sampling.topP) { mutableFloatStateOf(sampling.topP) }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Sampling Controls", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Temperature: ${"%.2f".format(tempDrag)}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = tempDrag,
                        onValueChange = { tempDrag = it },
                        onValueChangeFinished = { onUpdateSampling(sampling.copy(temperature = tempDrag)) },
                        valueRange = 0.0f..1.3f
                    )
                    Text("Top-K: ${sampling.topK}  •  Top-P: ${"%.2f".format(topPDrag)}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = topPDrag,
                        onValueChange = { topPDrag = it },
                        onValueChangeFinished = { onUpdateSampling(sampling.copy(topP = topPDrag)) },
                        valueRange = 0.2f..1.0f
                    )
                }
            }
        }
    }

    editingPromptModel?.let { target ->
        var promptText by remember(target.id) { mutableStateOf(target.customSystemPrompt) }
        AlertDialog(
            onDismissRequest = { editingPromptModel = null },
            title = { Text("Per-Model Prompt: ${target.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Optional model tuning note. Lily's active Persona & memories are always preserved above this.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        label = { Text("Model-specific guidance") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateModelPrompt(target.id, promptText)
                    editingPromptModel = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingPromptModel = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun RegisteredModelCard(
    model: RegisteredModelEntity,
    onLoad: (Boolean) -> Unit,
    onUnload: () -> Unit,
    onActivate: () -> Unit,
    onBenchmark: () -> Unit,
    onEditPrompt: () -> Unit,
    onDownloadCompatible: () -> Unit,
    onRemove: () -> Unit
) {
    val isBuiltIn = model.id == LilyPreferences.BUILTIN_BRAIN_ID
    val compat = runCatching { CompatibilityStatus.valueOf(model.compatibilityStatus) }
        .getOrDefault(CompatibilityStatus.INCOMPATIBLE)
    var showRuntimeInfoDialog by remember { mutableStateOf(false) }

    val statusColor = when {
        model.isPrimary -> MintSuccess
        compat == CompatibilityStatus.COMPATIBLE -> SageTealPrimary
        compat == CompatibilityStatus.INSPECTED_RUNTIME_MISSING -> AmberSecondary
        else -> CoralError
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("model_card_${model.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(model.displayName, style = MaterialTheme.typography.titleMedium)
                    val sizeMb = model.sizeBytes / (1024 * 1024)
                    val estRamMb = ModelSlotRepository.estimateRuntimeRamMb(model.sizeBytes)
                    Text(
                        text = buildString {
                            append("${model.format} · ${model.architecture} · ${model.quantization}")
                            if (sizeMb > 0) append(" · ${sizeMb} MB")
                            append(" · ~${estRamMb} MB RAM")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onEditPrompt) {
                        Icon(Icons.Rounded.EditNote, contentDescription = "Edit model prompt")
                    }
                    if (!isBuiltIn) {
                        IconButton(onClick = onRemove) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove model")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = statusColor.copy(alpha = 0.16f), shape = MaterialTheme.shapes.small) {
                    Text(
                        text = when {
                            model.isPrimary -> "PRIMARY BRAIN"
                            model.isLoaded -> "LOADED"
                            else -> model.compatibilityStatus
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                model.avgTokensPerSec?.let { tps ->
                    Surface(color = SageTealPrimary.copy(alpha = 0.14f), shape = MaterialTheme.shapes.small) {
                        Text(
                            text = buildString {
                                append(String.format(Locale.US, "%.1f tok/s", tps))
                                model.lastBenchmarkMs?.let { append(" (${it}ms)") }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = SageTealPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = model.compatibilityNotes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isBuiltIn && model.format == ModelFormat.LITERT_LM.name) {
                    if (model.isLoaded) {
                        OutlinedButton(onClick = onUnload) { Text("Unload Model") }
                    } else {
                        Button(onClick = { onLoad(false) }) { Text("Load Model (CPU)") }
                        if (model.supportsGpu) {
                            FilledTonalButton(onClick = { onLoad(true) }) { Text("Load Model (GPU)") }
                        }
                    }
                } else if (!isBuiltIn && model.format != ModelFormat.LITERT_LM.name) {
                    FilledTonalButton(onClick = { showRuntimeInfoDialog = true }) {
                        Text("Load Info (Requires .litertlm)")
                    }
                }
                if (!model.isPrimary && compat == CompatibilityStatus.COMPATIBLE) {
                    Button(onClick = onActivate) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Activate Primary")
                    }
                }
                if (compat == CompatibilityStatus.COMPATIBLE) {
                    OutlinedButton(
                        onClick = onBenchmark,
                        modifier = Modifier.testTag("benchmark_${model.id}")
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Benchmark")
                    }
                }
            }
        }
    }

    if (showRuntimeInfoDialog) {
        AlertDialog(
            onDismissRequest = { showRuntimeInfoDialog = false },
            title = { Text("${model.format} Runtime Notice") },
            text = {
                Text(
                    "\"${model.displayName}\" was inspected cleanly (${model.architecture}, ${model.quantization}), " +
                        "but this app's on-device neural engine runs LiteRT-LM (.litertlm) models rather than raw .gguf binaries. " +
                        "You can download a fast conversational .litertlm model below or import any .litertlm bundle to load and chat offline."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showRuntimeInfoDialog = false
                    onDownloadCompatible()
                }) {
                    Text("Download Fast .litertlm")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRuntimeInfoDialog = false }) { Text("Close") }
            }
        )
    }
}
