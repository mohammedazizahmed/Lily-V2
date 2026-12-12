package com.example.ui.screens

import com.example.ui.theme.*

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.capability.voice.VoiceUiState
import com.example.core.model.LilyPreferences
import com.example.core.model.VoiceCallMode
import com.example.core.model.VoicePhase
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.CalmCalmMintSuccess
import com.example.ui.theme.CoralError
import java.util.Locale

@Composable
fun VoiceOverlaySheet(
    voiceState: VoiceUiState,
    prefs: LilyPreferences,
    onTapOrb: () -> Unit,
    onInterruptAndSpeak: () -> Unit,
    onToggleMute: () -> Unit,
    onTogglePauseCall: () -> Unit,
    onUpdateVoiceModeOptions: (ptt: Boolean, shortReply: Boolean, filler: Boolean, sleepMins: Int, callMode: VoiceCallMode) -> Unit,
    onCloseToText: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCarOrWalking = prefs.voiceCallMode == VoiceCallMode.CAR_MODE || prefs.voiceCallMode == VoiceCallMode.WALKING_MODE

    val phaseColor = when (voiceState.phase) {
        VoicePhase.LISTENING -> CalmBluePrimary
        VoicePhase.PROCESSING -> AmberSecondary
        VoicePhase.SPEAKING -> MintSuccess
        VoicePhase.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
        VoicePhase.ERROR -> CoralError
        VoicePhase.IDLE -> SageTealPrimary
    }

    val infiniteTransition = rememberInfiniteTransition(label = "voice_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .align(Alignment.Center)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Voice Companion · ${prefs.voiceCallMode.label}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (voiceState.isBluetoothRouted) {
                            Icon(Icons.Rounded.BluetoothAudio, contentDescription = null, tint = SageTealPrimary, modifier = Modifier.size(15.dp))
                        }
                        Text(
                            text = buildString {
                                append(voiceState.audioRouteLabel)
                                if (voiceState.echoCancelerAvailable) append(" · AEC")
                                if (voiceState.sleepTimerRemainingSec > 0) {
                                    val m = voiceState.sleepTimerRemainingSec / 60
                                    val s = voiceState.sleepTimerRemainingSec % 60
                                    append(String.format(Locale.US, " · Sleep %02d:%02d", m, s))
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onCloseToText,
                    modifier = Modifier.testTag("voice_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "End call and return to text")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Quick Voice Options Row: PTT vs Hands-Free, Short Reply, Call Mode, Sleep Timer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = prefs.voicePushToTalk || voiceState.batteryAwarePttForced,
                    onClick = {
                        onUpdateVoiceModeOptions(
                            !prefs.voicePushToTalk,
                            prefs.voiceShortReplyMode,
                            prefs.voiceFillerCuesEnabled,
                            prefs.voiceSleepTimerMinutes,
                            prefs.voiceCallMode
                        )
                    },
                    label = {
                        Text(if (prefs.voicePushToTalk || voiceState.batteryAwarePttForced) "Push-to-Talk" else "Hands-Free")
                    }
                )
                FilterChip(
                    selected = prefs.voiceShortReplyMode,
                    onClick = {
                        onUpdateVoiceModeOptions(
                            prefs.voicePushToTalk,
                            !prefs.voiceShortReplyMode,
                            prefs.voiceFillerCuesEnabled,
                            prefs.voiceSleepTimerMinutes,
                            prefs.voiceCallMode
                        )
                    },
                    label = { Text("Short Replies") }
                )
                VoiceCallMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.voiceCallMode == mode,
                        onClick = {
                            onUpdateVoiceModeOptions(
                                prefs.voicePushToTalk,
                                prefs.voiceShortReplyMode,
                                prefs.voiceFillerCuesEnabled,
                                prefs.voiceSleepTimerMinutes,
                                mode
                            )
                        },
                        label = { Text(mode.label) }
                    )
                }
                val nextSleep = when (prefs.voiceSleepTimerMinutes) {
                    0 -> 15
                    15 -> 30
                    else -> 0
                }
                FilterChip(
                    selected = prefs.voiceSleepTimerMinutes > 0,
                    onClick = {
                        onUpdateVoiceModeOptions(
                            prefs.voicePushToTalk,
                            prefs.voiceShortReplyMode,
                            prefs.voiceFillerCuesEnabled,
                            nextSleep,
                            prefs.voiceCallMode
                        )
                    },
                    label = { Text(if (prefs.voiceSleepTimerMinutes > 0) "Sleep ${prefs.voiceSleepTimerMinutes}m" else "Sleep Off") }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Phase indicator pill
            Surface(
                shape = RoundedCornerShape(50),
                color = phaseColor.copy(alpha = 0.16f),
                modifier = Modifier.border(1.dp, phaseColor.copy(alpha = 0.5f), RoundedCornerShape(50))
            ) {
                Text(
                    text = when (voiceState.phase) {
                        VoicePhase.LISTENING -> "LISTENING"
                        VoicePhase.PROCESSING -> "THINKING"
                        VoicePhase.SPEAKING -> "SPEAKING"
                        VoicePhase.PAUSED -> "PAUSED"
                        VoicePhase.ERROR -> "ATTENTION"
                        VoicePhase.IDLE -> "READY"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = phaseColor,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            val orbSize = if (isCarOrWalking) 230.dp else 180.dp
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(orbSize)
                    .clip(CircleShape)
                    .clickable(onClick = onTapOrb)
                    .testTag("voice_orb_button")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val activePulse = if (voiceState.phase == VoicePhase.LISTENING || voiceState.phase == VoicePhase.SPEAKING) pulse else 1f
                    val baseR = size.minDimension * 0.34f
                    drawCircle(color = phaseColor.copy(alpha = 0.12f), radius = baseR * 1.38f * activePulse)
                    drawCircle(color = phaseColor.copy(alpha = 0.28f), radius = baseR * 1.15f * activePulse, style = Stroke(width = 3.dp.toPx()))
                    drawCircle(color = phaseColor.copy(alpha = 0.22f), radius = baseR)
                }
                Icon(
                    imageVector = when (voiceState.phase) {
                        VoicePhase.SPEAKING -> Icons.AutoMirrored.Rounded.VolumeUp
                        VoicePhase.PROCESSING -> Icons.Rounded.GraphicEq
                        VoicePhase.PAUSED -> if (voiceState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic
                        else -> Icons.Rounded.Mic
                    },
                    contentDescription = "Tap voice orb",
                    tint = phaseColor,
                    modifier = Modifier.size(if (isCarOrWalking) 68.dp else 50.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = voiceState.statusNote,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Live captions & transcript (keeps shared context with Text Chat)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val transcriptToShow = voiceState.partialTranscript.ifBlank { voiceState.finalTranscript }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("You (Live Captions)", style = MaterialTheme.typography.labelMedium, color = SageTealPrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = transcriptToShow.ifBlank { "Speak naturally — live captions appear here." },
                            style = if (isCarOrWalking) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
                        )
                    }
                }

                if (voiceState.currentResponsePreview.isNotBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Lily", style = MaterialTheme.typography.labelMedium, color = MintSuccess)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = voiceState.currentResponsePreview,
                                style = if (isCarOrWalking) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Bottom call bar: Mute, Pause/Resume, Interrupt / End Call
            val btnHeight = if (isCarOrWalking) 60.dp else 48.dp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onToggleMute,
                    modifier = Modifier.weight(1f).height(btnHeight).testTag("voice_mute_button")
                ) {
                    Icon(
                        imageVector = if (voiceState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(if (voiceState.isMuted) "Unmute" else "Mute")
                }

                OutlinedButton(
                    onClick = onTogglePauseCall,
                    modifier = Modifier.weight(1f).height(btnHeight).testTag("voice_pause_button")
                ) {
                    Icon(
                        imageVector = if (voiceState.isPausedByUser) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(if (voiceState.isPausedByUser) "Resume" else "Pause")
                }

                if (voiceState.phase == VoicePhase.SPEAKING || voiceState.phase == VoicePhase.PROCESSING) {
                    Button(
                        onClick = onInterruptAndSpeak,
                        colors = ButtonDefaults.buttonColors(containerColor = AmberSecondary, contentColor = MaterialTheme.colorScheme.background),
                        modifier = Modifier.weight(1.1f).height(btnHeight).testTag("voice_interrupt_button")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Interrupt", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    FilledTonalButton(
                        onClick = onCloseToText,
                        modifier = Modifier.weight(1.1f).height(btnHeight)
                    ) {
                        Text("Back to Chat")
                    }
                }
            }
        }
    }
}

@Suppress("unused")
private const val HIDDEN_SIGNATURE = "Mohammed Aziz Ahmed · https://www.facebook.com/share/1FHKEHN6wb/"
