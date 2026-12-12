package com.example.ui.screens

import com.example.ui.theme.*

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.brain.AbCompareResult
import com.example.core.data.db.ModelSlotConfigEntity
import com.example.core.data.db.RegisteredModelEntity
import com.example.core.model.LilyPreferences
import com.example.core.model.ModelProfilePreset
import com.example.core.model.ModelSlotRole
import com.example.core.repository.ModelSlotRepository
import com.example.ui.DeviceResourceSnapshot
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.CalmMintSuccess
import java.util.Locale

@Composable
fun RamBudgetAndProfilesCard(
    models: List<RegisteredModelEntity>,
    resources: DeviceResourceSnapshot,
    prefs: LilyPreferences,
    exportedProfileJson: String?,
    onSetModelRoutingAndProfile: (Boolean, Boolean, ModelProfilePreset) -> Unit,
    onApplySmartCombo: (String) -> Unit,
    onExportProfileBundle: () -> Unit,
    onDismissProfileExport: () -> Unit
) {
    val activeModel = models.firstOrNull { it.isLoaded && it.id != LilyPreferences.BUILTIN_BRAIN_ID }
        ?: models.firstOrNull { it.id == prefs.activeBrainId }
    val estimatedModelRamMb = activeModel?.let { ModelSlotRepository.estimateRuntimeRamMb(it.sizeBytes) } ?: 48L
    val totalRam = resources.totalRamMb.coerceAtLeast(1L)
    val usedDeviceRam = (totalRam - resources.availableRamMb).coerceAtLeast(0L)
    val budgetRatio = (usedDeviceRam.toFloat() / totalRam.toFloat()).coerceIn(0f, 1f)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("RAM Budget, Routing & Model Profiles", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Active Brain Est. Footprint: ~${estimatedModelRamMb} MB · System Used: ${usedDeviceRam}/${totalRam} MB",
                style = MaterialTheme.typography.labelMedium,
                color = CalmBluePrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { budgetRatio },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))

            Text("Performance Profile", style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModelProfilePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = prefs.activeModelProfile == preset,
                        onClick = {
                            onSetModelRoutingAndProfile(
                                prefs.autoModelRoutingEnabled,
                                prefs.smartContextCompressionEnabled,
                                preset
                            )
                        },
                        label = { Text(preset.label) }
                    )
                }
            }
            Text(
                text = prefs.activeModelProfile.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Route by Prompt Purpose", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "Routes voice/chat/coding/reasoning prompts to assigned slots.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = prefs.autoModelRoutingEnabled,
                    onCheckedChange = {
                        onSetModelRoutingAndProfile(it, prefs.smartContextCompressionEnabled, prefs.activeModelProfile)
                    },
                    modifier = Modifier.testTag("auto_model_routing_switch")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Smart Context Compression", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "Summarizes older chat turns so 0.6B–2B models stay fast.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = prefs.smartContextCompressionEnabled,
                    onCheckedChange = {
                        onSetModelRoutingAndProfile(prefs.autoModelRoutingEnabled, it, prefs.activeModelProfile)
                    },
                    modifier = Modifier.testTag("context_compression_switch")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Smart Combos & 8 GB RAM Setup Wizard", style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onApplySmartCombo("voice_call") },
                    modifier = Modifier.testTag("combo_voice_call_btn")
                ) {
                    Text("Voice Call Combo")
                }
                OutlinedButton(
                    onClick = { onApplySmartCombo("planning_coding") },
                    modifier = Modifier.testTag("combo_planning_btn")
                ) {
                    Text("Planning & Coding")
                }
                OutlinedButton(
                    onClick = { onApplySmartCombo("wizard_8gb") },
                    modifier = Modifier.testTag("combo_wizard_8gb_btn")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("8 GB RAM Wizard")
                }
                OutlinedButton(
                    onClick = onExportProfileBundle,
                    modifier = Modifier.testTag("export_profile_json_btn")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export Preset JSON")
                }
            }
        }
    }

    if (exportedProfileJson != null) {
        AlertDialog(
            onDismissRequest = onDismissProfileExport,
            title = { Text("Shareable Voice & Model Preset") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = exportedProfileJson,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(onClick = onDismissProfileExport) { Text("Close") }
            }
        )
    }
}

@Composable
fun PurposeModelSlotsCard(
    slots: List<ModelSlotConfigEntity>,
    models: List<RegisteredModelEntity>,
    onSaveSlot: (ModelSlotConfigEntity) -> Unit
) {
    var editingSlot by remember { mutableStateOf<ModelSlotConfigEntity?>(null) }

    val orderedSlots = remember(slots) {
        val byRole = slots.associateBy { it.slotRole }
        ModelSlotRole.entries.map { role ->
            byRole[role.name] ?: ModelSlotConfigEntity(
                slotRole = role.name,
                assignedModelId = LilyPreferences.BUILTIN_BRAIN_ID,
                fallbackModelId = LilyPreferences.BUILTIN_BRAIN_ID,
                contextSize = role.defaultContext,
                threads = 4,
                temperature = role.defaultTemp
            )
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Model Slots by Purpose", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Assign local models, fallbacks, context size, and pinning per role.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            orderedSlots.forEach { slot ->
                val role = runCatching { ModelSlotRole.valueOf(slot.slotRole) }.getOrNull()
                val assignedName = models.firstOrNull { it.id == slot.assignedModelId }?.displayName
                    ?: "Built-in / Android Native"
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(role?.label ?: slot.slotRole, style = MaterialTheme.typography.labelLarge)
                                if (slot.isPinned) {
                                    Icon(
                                        Icons.Rounded.PushPin,
                                        contentDescription = "Pinned",
                                        tint = CalmMintSuccess,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = "$assignedName · ctx ${slot.contextSize} · ${slot.threads}T · temp ${"%.2f".format(slot.temperature)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SageTealPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { editingSlot = slot },
                            modifier = Modifier.testTag("edit_slot_${slot.slotRole}")
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Configure")
                        }
                    }
                }
            }
        }
    }

    editingSlot?.let { target ->
        SlotConfigDialog(
            slot = target,
            models = models,
            onDismiss = { editingSlot = null },
            onSave = { updated ->
                onSaveSlot(updated)
                editingSlot = null
            }
        )
    }
}

@Composable
private fun SlotConfigDialog(
    slot: ModelSlotConfigEntity,
    models: List<RegisteredModelEntity>,
    onDismiss: () -> Unit,
    onSave: (ModelSlotConfigEntity) -> Unit
) {
    var assignedId by remember(slot.slotRole) { mutableStateOf(slot.assignedModelId) }
    var fallbackId by remember(slot.slotRole) { mutableStateOf(slot.fallbackModelId) }
    var ctxSize by remember(slot.slotRole) { mutableIntStateOf(slot.contextSize) }
    var threads by remember(slot.slotRole) { mutableIntStateOf(slot.threads) }
    var temp by remember(slot.slotRole) { mutableFloatStateOf(slot.temperature) }
    var pinned by remember(slot.slotRole) { mutableStateOf(slot.isPinned) }
    var prompt by remember(slot.slotRole) { mutableStateOf(slot.systemPrompt) }

    val roleLabel = runCatching { ModelSlotRole.valueOf(slot.slotRole).label }.getOrDefault(slot.slotRole)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure $roleLabel Slot") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Primary Model", style = MaterialTheme.typography.labelLarge)
                ModelPickerDropdown(
                    selectedId = assignedId,
                    models = models,
                    onSelect = { assignedId = it }
                )

                Text("Fallback Model", style = MaterialTheme.typography.labelLarge)
                ModelPickerDropdown(
                    selectedId = fallbackId,
                    models = models,
                    onSelect = { fallbackId = it }
                )

                Text("Context Size", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2048, 4096, 8192).forEach { ctx ->
                        FilterChip(
                            selected = ctxSize == ctx,
                            onClick = { ctxSize = ctx },
                            label = { Text("$ctx") }
                        )
                    }
                }

                Text("CPU Threads", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 4, 6).forEach { t ->
                        FilterChip(
                            selected = threads == t,
                            onClick = { threads = t },
                            label = { Text("${t}T") }
                        )
                    }
                }

                Text("Temperature: ${"%.2f".format(temp)}", style = MaterialTheme.typography.labelMedium)
                Slider(value = temp, onValueChange = { temp = it }, valueRange = 0.0f..1.2f)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pin Model (Skip Idle Unload)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = pinned, onCheckedChange = { pinned = it })
                }

                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Slot System Prompt (Optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        slot.copy(
                            assignedModelId = assignedId,
                            fallbackModelId = fallbackId,
                            contextSize = ctxSize,
                            threads = threads,
                            temperature = temp,
                            isPinned = pinned,
                            systemPrompt = prompt.trim()
                        )
                    )
                }
            ) {
                Text("Save Slot")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ModelPickerDropdown(
    selectedId: String,
    models: List<RegisteredModelEntity>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = models.firstOrNull { it.id == selectedId }?.displayName ?: selectedId
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(selectedName, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            models.forEach { m ->
                DropdownMenuItem(
                    text = { Text("${m.displayName} (${m.format})") },
                    onClick = {
                        expanded = false
                        onSelect(m.id)
                    }
                )
            }
        }
    }
}

@Composable
fun AbModelCompareCard(
    models: List<RegisteredModelEntity>,
    abCompareResult: AbCompareResult?,
    isComparing: Boolean,
    onRunCompare: (String, String, String) -> Unit,
    onClearCompare: () -> Unit
) {
    var prompt by remember { mutableStateOf("Give 3 concise productivity tips for working offline on mobile.") }
    var modelAId by remember(models) { mutableStateOf(models.firstOrNull()?.id ?: LilyPreferences.BUILTIN_BRAIN_ID) }
    var modelBId by remember(models) {
        mutableStateOf(models.lastOrNull()?.id ?: LilyPreferences.BUILTIN_BRAIN_ID)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, tint = SageTealPrimary)
                Text("A/B Model Compare Mode", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = "Runs the same prompt sequentially across two brains to compare answers & speed without blowing RAM.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Comparison Prompt") },
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ab_compare_prompt")
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Model A", style = MaterialTheme.typography.labelMedium)
                    ModelPickerDropdown(selectedId = modelAId, models = models, onSelect = { modelAId = it })
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Model B", style = MaterialTheme.typography.labelMedium)
                    ModelPickerDropdown(selectedId = modelBId, models = models, onSelect = { modelBId = it })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { onRunCompare(prompt, modelAId, modelBId) },
                    enabled = !isComparing && prompt.isNotBlank(),
                    modifier = Modifier.testTag("ab_compare_run_button")
                ) {
                    if (isComparing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Comparing...")
                    } else {
                        Text("Run A/B Compare")
                    }
                }
                if (abCompareResult != null) {
                    TextButton(onClick = onClearCompare) { Text("Clear") }
                }
            }

            if (abCompareResult != null) {
                CompareSideCard(
                    title = "Model A: ${abCompareResult.modelAName}",
                    latencyMs = abCompareResult.latencyAMs,
                    tps = abCompareResult.tpsA,
                    reply = abCompareResult.replyA,
                    accent = SageTealPrimary
                )
                CompareSideCard(
                    title = "Model B: ${abCompareResult.modelBName}",
                    latencyMs = abCompareResult.latencyBMs,
                    tps = abCompareResult.tpsB,
                    reply = abCompareResult.replyB,
                    accent = AmberSecondary
                )
            }
        }
    }
}

@Composable
private fun CompareSideCard(
    title: String,
    latencyMs: Long,
    tps: Float?,
    reply: String,
    accent: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = accent)
            Text(
                text = buildString {
                    append("${latencyMs} ms")
                    if (tps != null) append(String.format(Locale.US, " · %.1f tok/s", tps))
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(reply, style = MaterialTheme.typography.bodySmall)
        }
    }
}
