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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.example.capability.voice.VoiceUiState
import com.example.core.data.db.DiagnosticEventEntity
import com.example.core.data.db.SkillConfigEntity
import com.example.core.model.HealthState
import com.example.core.model.LilyPreferences
import com.example.core.model.VoiceCallMode
import com.example.ui.DeviceResourceSnapshot
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.MintSuccess
import com.example.ui.theme.CoralError

@Composable
fun VoiceAndWakeTabContent(
    prefs: LilyPreferences,
    voiceState: VoiceUiState,
    wakeWordRunning: Boolean,
    wakeWordStatusNote: String,
    onUpdateVoiceSettings: (Boolean, Boolean, Float, Float, Boolean, Boolean, String) -> Unit,
    onUpdateAdvancedVoiceOptions: (Boolean, Boolean, Boolean, Int, VoiceCallMode, String) -> Unit,
    onToggleWakeWord: (Boolean, String, Float) -> Unit,
    onToggleProactive: (Boolean, Int, Int) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit
) {
    var phraseInput by remember(prefs.wakeWordPhrase) { mutableStateOf(prefs.wakeWordPhrase) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Wake-Word Listener (Any \"Lily\" Address)", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = wakeWordStatusNote,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (wakeWordRunning) MintSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Recognizes anything addressing her (\"Oi Lily\", \"Hey Lily\", \"Hi Lily\", \"Lily...\") plus your custom phrase via a compliant foreground mic service. Android restricts background mic start when killed or locked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Enable Foreground Listener", style = MaterialTheme.typography.labelLarge)
                        Switch(
                            checked = wakeWordRunning,
                            onCheckedChange = { enable ->
                                onToggleWakeWord(enable, phraseInput, prefs.wakeWordSensitivity)
                            },
                            modifier = Modifier.testTag("wake_word_switch")
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = phraseInput,
                        onValueChange = { phraseInput = it },
                        label = { Text("Extra Custom Wake Phrase") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (phraseInput.trim() != prefs.wakeWordPhrase.trim() && phraseInput.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                onToggleWakeWord(wakeWordRunning, phraseInput.trim(), prefs.wakeWordSensitivity)
                            }
                        ) {
                            Text("Save Custom Wake Phrase")
                        }
                    }
                    var sliderSensitivity by remember(prefs.wakeWordSensitivity) {
                        mutableStateOf(prefs.wakeWordSensitivity)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Sensitivity: ${"%.0f".format(sliderSensitivity * 100)}%", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = sliderSensitivity,
                        onValueChange = { s -> sliderSensitivity = s },
                        onValueChangeFinished = {
                            onToggleWakeWord(wakeWordRunning, phraseInput, sliderSensitivity)
                        },
                        valueRange = 0.2f..1.0f
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Speech & Text-to-Speech", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${voiceState.sttBackendNote} · Route: ${voiceState.audioRouteLabel}" +
                            if (voiceState.echoCancelerAvailable) " · AEC Ready" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = CalmBluePrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingSwitchRow(
                        title = "Enable Text-to-Speech",
                        checked = prefs.ttsEnabled,
                        onCheckedChange = {
                            onUpdateVoiceSettings(
                                it, prefs.ttsAutoSpeakInVoiceMode, prefs.ttsSpeechRate,
                                prefs.ttsPitch, prefs.continuousVoiceMode, prefs.bargeInEnabled, prefs.recognitionLanguageTag
                            )
                        }
                    )
                    SettingSwitchRow(
                        title = "Continuous Turn-Taking in Voice Chat",
                        checked = prefs.continuousVoiceMode,
                        onCheckedChange = {
                            onUpdateVoiceSettings(
                                prefs.ttsEnabled, prefs.ttsAutoSpeakInVoiceMode, prefs.ttsSpeechRate,
                                prefs.ttsPitch, it, prefs.bargeInEnabled, prefs.recognitionLanguageTag
                            )
                        }
                    )
                    SettingSwitchRow(
                        title = "Allow Barge-In Interruption",
                        checked = prefs.bargeInEnabled,
                        onCheckedChange = {
                            onUpdateVoiceSettings(
                                prefs.ttsEnabled, prefs.ttsAutoSpeakInVoiceMode, prefs.ttsSpeechRate,
                                prefs.ttsPitch, prefs.continuousVoiceMode, it, prefs.recognitionLanguageTag
                            )
                        }
                    )
                    SettingSwitchRow(
                        title = "Push-to-Talk Mode (Manual Mic Trigger)",
                        checked = prefs.voicePushToTalk,
                        onCheckedChange = {
                            onUpdateAdvancedVoiceOptions(
                                it, prefs.voiceShortReplyMode, prefs.voiceFillerCuesEnabled,
                                prefs.voiceSleepTimerMinutes, prefs.voiceCallMode, prefs.voiceTtsVoiceName
                            )
                        }
                    )
                    SettingSwitchRow(
                        title = "Short-Reply Mode in Voice Chat",
                        checked = prefs.voiceShortReplyMode,
                        onCheckedChange = {
                            onUpdateAdvancedVoiceOptions(
                                prefs.voicePushToTalk, it, prefs.voiceFillerCuesEnabled,
                                prefs.voiceSleepTimerMinutes, prefs.voiceCallMode, prefs.voiceTtsVoiceName
                            )
                        }
                    )
                    SettingSwitchRow(
                        title = "Spoken Latency Filler Cues (\"Hmm, let me check\")",
                        checked = prefs.voiceFillerCuesEnabled,
                        onCheckedChange = {
                            onUpdateAdvancedVoiceOptions(
                                prefs.voicePushToTalk, prefs.voiceShortReplyMode, it,
                                prefs.voiceSleepTimerMinutes, prefs.voiceCallMode, prefs.voiceTtsVoiceName
                            )
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Voice Call Mode", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VoiceCallMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.voiceCallMode == mode,
                                onClick = {
                                    onUpdateAdvancedVoiceOptions(
                                        prefs.voicePushToTalk, prefs.voiceShortReplyMode, prefs.voiceFillerCuesEnabled,
                                        prefs.voiceSleepTimerMinutes, mode, prefs.voiceTtsVoiceName
                                    )
                                },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Sleep Timer", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Off", 15 to "15m", 30 to "30m").forEach { (mins, lbl) ->
                            FilterChip(
                                selected = prefs.voiceSleepTimerMinutes == mins,
                                onClick = {
                                    onUpdateAdvancedVoiceOptions(
                                        prefs.voicePushToTalk, prefs.voiceShortReplyMode, prefs.voiceFillerCuesEnabled,
                                        mins, prefs.voiceCallMode, prefs.voiceTtsVoiceName
                                    )
                                },
                                label = { Text(lbl) }
                            )
                        }
                    }

                    if (voiceState.availableTtsVoices.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Offline Android TTS Voice (${voiceState.availableTtsVoices.size})", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = prefs.voiceTtsVoiceName.isBlank(),
                                onClick = {
                                    onUpdateAdvancedVoiceOptions(
                                        prefs.voicePushToTalk, prefs.voiceShortReplyMode, prefs.voiceFillerCuesEnabled,
                                        prefs.voiceSleepTimerMinutes, prefs.voiceCallMode, ""
                                    )
                                },
                                label = { Text("System Default") }
                            )
                            voiceState.availableTtsVoices.take(8).forEach { voice ->
                                FilterChip(
                                    selected = prefs.voiceTtsVoiceName == voice.name,
                                    onClick = {
                                        onUpdateAdvancedVoiceOptions(
                                            prefs.voicePushToTalk, prefs.voiceShortReplyMode, prefs.voiceFillerCuesEnabled,
                                            prefs.voiceSleepTimerMinutes, prefs.voiceCallMode, voice.name
                                        )
                                    },
                                    label = { Text("${voice.localeTag} · ${voice.name.takeLast(8)}") }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Recognition Language", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("en-US" to "English", "bn-BD" to "Bengali", "en-GB" to "English UK").forEach { (tag, label) ->
                            FilterChip(
                                selected = prefs.recognitionLanguageTag == tag,
                                onClick = {
                                    onUpdateVoiceSettings(
                                        prefs.ttsEnabled, prefs.ttsAutoSpeakInVoiceMode, prefs.ttsSpeechRate,
                                        prefs.ttsPitch, prefs.continuousVoiceMode, prefs.bargeInEnabled, tag
                                    )
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    var speechRateDrag by remember(prefs.ttsSpeechRate) { mutableFloatStateOf(prefs.ttsSpeechRate) }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Speech Rate: ${"%.2f".format(speechRateDrag)}x", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = speechRateDrag,
                        onValueChange = { speechRateDrag = it },
                        onValueChangeFinished = {
                            onUpdateVoiceSettings(
                                prefs.ttsEnabled, prefs.ttsAutoSpeakInVoiceMode, speechRateDrag,
                                prefs.ttsPitch, prefs.continuousVoiceMode, prefs.bargeInEnabled, prefs.recognitionLanguageTag
                            )
                        },
                        valueRange = 0.6f..1.6f
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Proactive Intelligence & Appearance", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingSwitchRow(
                        title = "Proactive Reminders (Quiet Hours ${prefs.quietHoursStartHour}:00–${prefs.quietHoursEndHour}:00)",
                        checked = prefs.proactiveEnabled,
                        onCheckedChange = { onToggleProactive(it, prefs.quietHoursStartHour, prefs.quietHoursEndHour) }
                    )
                    SettingSwitchRow(
                        title = "Dark Calm Blue Theme",
                        checked = prefs.darkTheme,
                        onCheckedChange = onToggleDarkTheme
                    )
                }
            }
        }
    }
}

@Composable
fun SkillsTabContent(
    skills: List<SkillConfigEntity>,
    accessibilityConnected: Boolean,
    onToggleSkill: (String, Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, tint = SageTealPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (accessibilityConnected) "Accessibility Screen Reader: Connected" else "Accessibility Screen Reader: Optional / Off",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Opening apps like YouTube uses standard Android Intents and does not need Accessibility. Enable Accessibility only if you want Lily to read on-screen text when asked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(onClick = onOpenAccessibilitySettings) {
                        Text("Open Android Accessibility Settings")
                    }
                }
            }
        }

        items(skills, key = { it.id }) { skill ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(skill.name, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(skill.description, style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Permission: ${skill.requiredPermissions}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SageTealPrimary
                        )
                    }
                    Switch(
                        checked = skill.isEnabled,
                        onCheckedChange = { onToggleSkill(skill.id, it) }
                    )
                }
            }
        }
    }
}

@Composable
fun DiagnosticsTabContent(
    events: List<DiagnosticEventEntity>,
    resources: DeviceResourceSnapshot,
    onRefresh: () -> Unit,
    onClear: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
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
                        Text("System Health & Telemetry", style = MaterialTheme.typography.titleMedium)
                        Row {
                            TextButton(onClick = onRefresh) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Refresh")
                            }
                            TextButton(onClick = onClear) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                    }
                    Text(
                        text = "Lily v${com.example.BuildConfig.VERSION_NAME} (Build ${com.example.BuildConfig.VERSION_CODE}) · Free RAM: ${resources.availableRamMb}/${resources.totalRamMb} MB · Thermal: ${resources.thermalStatusLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Private chats are never logged here.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }

        items(events, key = { it.id }) { ev ->
            val health = runCatching { HealthState.valueOf(ev.healthState) }.getOrDefault(HealthState.HEALTHY)
            val color = when (health) {
                HealthState.HEALTHY -> MintSuccess
                HealthState.DEGRADED, HealthState.RECOVERING -> AmberSecondary
                HealthState.UNAVAILABLE, HealthState.FAILED -> CoralError
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(ev.component, style = MaterialTheme.typography.labelMedium, color = SageTealPrimary)
                        Surface(color = color.copy(alpha = 0.16f), shape = MaterialTheme.shapes.small) {
                            Text(
                                text = ev.healthState,
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(ev.summary, style = MaterialTheme.typography.bodySmall)
                    if (ev.latencyMs != null || ev.tokensPerSec != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        val metrics = buildString {
                            ev.latencyMs?.let { append("Latency: ${it}ms ") }
                            ev.tokensPerSec?.let { append("· ${"%.1f".format(it)} tok/s") }
                        }
                        Text(metrics, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
