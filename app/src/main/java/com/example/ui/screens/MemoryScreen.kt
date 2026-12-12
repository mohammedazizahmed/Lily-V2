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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.data.db.MemoryEntryEntity
import com.example.core.model.MemoryCategory
import com.example.core.model.MemoryPrivacyTier
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.CoralError

@Composable
fun MemoryScreen(
    memories: List<MemoryEntryEntity>,
    exportedJson: String?,
    vaultLockEnabled: Boolean,
    isVaultUnlocked: Boolean,
    onUnlockVault: () -> Unit,
    onLockVault: () -> Unit,
    onApproveMemory: (String) -> Unit,
    onTogglePinMemory: (String, Boolean) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onForgetLastHour: () -> Unit,
    onAddMemory: (MemoryCategory, String, String, MemoryPrivacyTier, String, Boolean, Int?) -> Unit,
    onExportMemories: () -> Unit,
    onDismissExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val pendingSuggestions = remember(memories) { memories.filter { !it.isApproved } }
    val approvedMemories = remember(memories, searchQuery, selectedCategory, selectedTag) {
        memories.filter { it.isApproved }
            .filter { selectedCategory == null || it.category == selectedCategory }
            .filter { selectedTag == null || it.tags.contains(selectedTag!!, ignoreCase = true) }
            .filter {
                searchQuery.isBlank() ||
                    it.title.contains(searchQuery, ignoreCase = true) ||
                    it.content.contains(searchQuery, ignoreCase = true) ||
                    it.tags.contains(searchQuery, ignoreCase = true)
            }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Model-Independent Memory",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Persisted in Lily Core with privacy tiers, pins, tags, and provenance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(
                        onClick = onExportMemories,
                        modifier = Modifier.testTag("export_memory_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = "Export memories JSON")
                    }
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_memory_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add memory")
                    }
                }
            }
        }

        // Quick privacy controls row: Forget Last Hour + Vault Lock status
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onForgetLastHour,
                    modifier = Modifier.testTag("forget_last_hour_button")
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Forget Last Hour")
                }
                if (vaultLockEnabled) {
                    if (isVaultUnlocked) {
                        OutlinedButton(onClick = onLockVault) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Lock Vault")
                        }
                    } else {
                        Button(
                            onClick = onUnlockVault,
                            modifier = Modifier.testTag("unlock_vault_button")
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Unlock Vault")
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Search memories or #tags...") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("memory_search_field")
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null && selectedTag == null,
                    onClick = {
                        selectedCategory = null
                        selectedTag = null
                    },
                    label = { Text("All") }
                )
                listOf("personal", "work", "pod").forEach { tag ->
                    FilterChip(
                        selected = selectedTag == tag,
                        onClick = { selectedTag = if (selectedTag == tag) null else tag },
                        label = { Text("#$tag") }
                    )
                }
                MemoryCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat.name,
                        onClick = { selectedCategory = if (selectedCategory == cat.name) null else cat.name },
                        label = { Text(cat.label) }
                    )
                }
            }
        }

        if (pendingSuggestions.isNotEmpty()) {
            item {
                Text(
                    text = "Awaiting Your Approval (${pendingSuggestions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = AmberSecondary
                )
            }
            items(pendingSuggestions, key = { "pending_${it.id}" }) { entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(entry.content, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Why Lily suggested this: ${entry.provenance}", style = MaterialTheme.typography.labelSmall)
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onApproveMemory(entry.id) }) {
                                Icon(Icons.Rounded.Check, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Approve")
                            }
                            OutlinedButton(onClick = { onDeleteMemory(entry.id) }) {
                                Icon(Icons.Rounded.Close, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }
        }

        if (approvedMemories.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("No matching memories yet.", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Say \"Remember that I work on Redmi 15\" in chat or tap + to add an entry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(approvedMemories, key = { it.id }) { entry ->
                val isVaultHidden = entry.privacyTier == MemoryPrivacyTier.VAULT.name &&
                    vaultLockEnabled && !isVaultUnlocked
                val tierColor = when (entry.privacyTier) {
                    MemoryPrivacyTier.VAULT.name -> CoralError
                    MemoryPrivacyTier.SENSITIVE.name -> AmberSecondary
                    else -> CalmBluePrimary
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("memory_card_${entry.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    color = SageTealPrimary.copy(alpha = 0.14f),
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = entry.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SageTealPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Surface(
                                    color = tierColor.copy(alpha = 0.16f),
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = entry.privacyTier,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tierColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                if (entry.tags.isNotBlank()) {
                                    Text(
                                        text = "#${entry.tags}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(entry.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isVaultHidden) "[Vault-locked memory — unlock Vault above to reveal]" else entry.content,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isVaultHidden) CoralError else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Why Lily remembers this: ${entry.provenance}" +
                                    if (entry.expiresAt != null) " · Auto-expires" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column {
                            IconButton(onClick = { onTogglePinMemory(entry.id, !entry.isPinned) }) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = if (entry.isPinned) "Unpin memory" else "Pin memory",
                                    tint = if (entry.isPinned) AmberSecondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteMemory(entry.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete memory")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddMemoryDialog(
            onDismiss = { showAddDialog = false },
            onSave = { cat, title, content, tier, tags, pinned, expireHours ->
                onAddMemory(cat, title, content, tier, tags, pinned, expireHours)
                showAddDialog = false
            }
        )
    }

    if (exportedJson != null) {
        AlertDialog(
            onDismissRequest = onDismissExport,
            title = { Text("Exported Memories (JSON)") },
            text = {
                Text(
                    text = exportedJson,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = onDismissExport) { Text("Close") }
            }
        )
    }
}

@Composable
private fun AddMemoryDialog(
    onDismiss: () -> Unit,
    onSave: (MemoryCategory, String, String, MemoryPrivacyTier, String, Boolean, Int?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("personal") }
    var category by remember { mutableStateOf(MemoryCategory.PREFERENCE) }
    var tier by remember { mutableStateOf(MemoryPrivacyTier.STANDARD) }
    var pinned by remember { mutableStateOf(false) }
    var expireHours by remember { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Memory") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = cat == category,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryPrivacyTier.entries.forEach { t ->
                        FilterChip(
                            selected = t == tier,
                            onClick = { tier = t },
                            label = { Text(t.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Memory content") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("Tag (e.g. personal, work, pod)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pin (Immune to Forget Last Hour)", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = pinned, onCheckedChange = { pinned = it })
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(null to "No Expiry", 1 to "1h", 24 to "24h", 168 to "7d").forEach { (hrs, lbl) ->
                        FilterChip(
                            selected = expireHours == hrs,
                            onClick = { expireHours = hrs },
                            label = { Text(lbl) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(category, title, content, tier, tags, pinned, expireHours) },
                enabled = content.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
