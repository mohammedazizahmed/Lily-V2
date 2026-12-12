package com.example.ui.screens

import com.example.ui.theme.*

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.data.db.AuditLogEntity
import com.example.core.model.LilyPreferences
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.CalmMintSuccess
import com.example.ui.theme.CoralError

@Composable
fun SecurityTabContent(
    prefs: LilyPreferences,
    auditLogs: List<AuditLogEntity>,
    exportedAuditJson: String?,
    onSetSecurityFlags: (offlineLockdown: Boolean, biometricLock: Boolean, vaultLock: Boolean) -> Unit,
    onExportAuditLogs: () -> Unit,
    onDismissAuditExport: () -> Unit,
    onPanicWipe: () -> Unit
) {
    var showPanicConfirm by remember { mutableStateOf(false) }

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
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = CalmBluePrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Zero-Trust Privacy & Biometrics", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    SecuritySwitchRow(
                        title = "Offline Lockdown Mode",
                        subtitle = "Blocks model downloads & web launches; keeps Lily 100% air-gapped.",
                        checked = prefs.offlineLockdownMode,
                        testTag = "offline_lockdown_switch",
                        onCheckedChange = {
                            onSetSecurityFlags(it, prefs.biometricLockEnabled, prefs.vaultLockEnabled)
                        }
                    )
                    SecuritySwitchRow(
                        title = "App Biometric / Device Lock",
                        subtitle = "Requires fingerprint, face, or PIN/pattern when opening Lily.",
                        checked = prefs.biometricLockEnabled,
                        testTag = "biometric_lock_switch",
                        onCheckedChange = {
                            onSetSecurityFlags(prefs.offlineLockdownMode, it, prefs.vaultLockEnabled)
                        }
                    )
                    SecuritySwitchRow(
                        title = "Memory Vault Lock",
                        subtitle = "Redacts VAULT-tier memories until unlocked with biometrics.",
                        checked = prefs.vaultLockEnabled,
                        testTag = "vault_lock_switch",
                        onCheckedChange = {
                            onSetSecurityFlags(prefs.offlineLockdownMode, prefs.biometricLockEnabled, it)
                        }
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Emergency Panic Wipe",
                        style = MaterialTheme.typography.titleMedium,
                        color = CoralError
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Irreversibly erases local chats, memories, tasks, journal, habits, macros, POD drafts, and downloaded models.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showPanicConfirm = true },
                        modifier = Modifier.testTag("panic_wipe_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = CoralError)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Erase All Local Data", color = CoralError)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Security & Action Audit Trail (${auditLogs.size})", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onExportAuditLogs) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Export JSON")
                }
            }
        }

        items(auditLogs.take(40), key = { it.id }) { log ->
            val outcomeColor = when (log.outcome) {
                "BLOCKED" -> CoralError
                "ALLOWED" -> CalmMintSuccess
                else -> AmberSecondary
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${log.category} · ${log.action}", style = MaterialTheme.typography.labelLarge, color = SageTealPrimary)
                        Surface(color = outcomeColor.copy(alpha = 0.16f), shape = MaterialTheme.shapes.small) {
                            Text(
                                text = log.outcome,
                                style = MaterialTheme.typography.labelSmall,
                                color = outcomeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(log.detail, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (showPanicConfirm) {
        AlertDialog(
            onDismissRequest = { showPanicConfirm = false },
            title = { Text("Confirm Panic Wipe") },
            text = {
                Text("All local Lily chats, memories, tasks, journal entries, POD listings, and imported models will be permanently erased.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CoralError),
                    onClick = {
                        showPanicConfirm = false
                        onPanicWipe()
                    }
                ) {
                    Text("Yes, Wipe Everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPanicConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (exportedAuditJson != null) {
        AlertDialog(
            onDismissRequest = onDismissAuditExport,
            title = { Text("Audit Log Export (JSON)") },
            text = {
                Text(
                    text = exportedAuditJson,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = onDismissAuditExport) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SecuritySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
