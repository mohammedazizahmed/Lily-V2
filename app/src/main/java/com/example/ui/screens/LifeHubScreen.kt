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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.core.data.db.HabitEntity
import com.example.core.data.db.JournalEntryEntity
import com.example.core.data.db.PodItemEntity
import com.example.core.data.db.TodoItemEntity
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.CalmMintSuccess
import com.example.ui.theme.CoralError
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeHubScreen(
    journalEntries: List<JournalEntryEntity>,
    habits: List<HabitEntity>,
    todos: List<TodoItemEntity>,
    podItems: List<PodItemEntity>,
    onAddJournalCheckIn: (String, String, String) -> Unit,
    onDeleteJournalEntry: (String) -> Unit,
    onAddHabit: (String) -> Unit,
    onCompleteHabitToday: (String) -> Unit,
    onDeleteHabit: (String) -> Unit,
    onAddTodo: (String, Int, String) -> Unit,
    onToggleTodoDone: (String, Boolean) -> Unit,
    onDeleteTodo: (String) -> Unit,
    onGeneratePodDraft: (String, Double, Double) -> Unit,
    onTogglePodPlatform: (PodItemEntity, String) -> Unit,
    onDeletePodItem: (String) -> Unit,
    onAskNotesOffline: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Journal & Habits", "Smart To-Do", "POD Studio")

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label) }
                )
            }
        }

        when (selectedTab) {
            0 -> JournalAndHabitsTab(
                entries = journalEntries,
                habits = habits,
                onAddCheckIn = onAddJournalCheckIn,
                onDeleteJournal = onDeleteJournalEntry,
                onAddHabit = onAddHabit,
                onCompleteHabitToday = onCompleteHabitToday,
                onDeleteHabit = onDeleteHabit,
                onAskNotesOffline = onAskNotesOffline
            )

            1 -> SmartTodoTab(
                todos = todos,
                onAddTodo = onAddTodo,
                onToggleDone = onToggleTodoDone,
                onDeleteTodo = onDeleteTodo
            )

            else -> PodStudioTab(
                items = podItems,
                onGenerateDraft = onGeneratePodDraft,
                onTogglePlatform = onTogglePodPlatform,
                onDeletePodItem = onDeletePodItem
            )
        }
    }
}

@Composable
private fun JournalAndHabitsTab(
    entries: List<JournalEntryEntity>,
    habits: List<HabitEntity>,
    onAddCheckIn: (String, String, String) -> Unit,
    onDeleteJournal: (String) -> Unit,
    onAddHabit: (String) -> Unit,
    onCompleteHabitToday: (String) -> Unit,
    onDeleteHabit: (String) -> Unit,
    onAskNotesOffline: (String) -> Unit
) {
    var mood by rememberSaveable { mutableStateOf("Calm") }
    var gratitude by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var newHabit by rememberSaveable { mutableStateOf("") }
    var searchNotes by rememberSaveable { mutableStateOf("") }

    val filteredEntries = remember(entries, searchNotes) {
        if (searchNotes.isBlank()) entries
        else entries.filter {
            it.note.contains(searchNotes, ignoreCase = true) ||
                it.gratitude.contains(searchNotes, ignoreCase = true) ||
                it.mood.contains(searchNotes, ignoreCase = true)
        }
    }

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
                    Text("Daily Check-In & Gratitude", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Calm", "Focused", "Energized", "Grateful", "Tired").forEach { m ->
                            FilterChip(
                                selected = mood == m,
                                onClick = { mood = m },
                                label = { Text(m) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = gratitude,
                        onValueChange = { gratitude = it },
                        label = { Text("One thing I'm grateful for...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Reflection / Timeline note") },
                        minLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("journal_note_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onAddCheckIn(mood, gratitude, note)
                            gratitude = ""
                            note = ""
                        },
                        enabled = gratitude.isNotBlank() || note.isNotBlank(),
                        modifier = Modifier.testTag("save_checkin_button")
                    ) {
                        Text("Save Daily Check-In")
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
                    Text("Habits & Streaks", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newHabit,
                            onValueChange = { newHabit = it },
                            placeholder = { Text("New daily habit...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onAddHabit(newHabit)
                                newHabit = ""
                            },
                            enabled = newHabit.isNotBlank()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add habit")
                        }
                    }
                }
            }
        }

        items(habits, key = { "habit_${it.id}" }) { habit ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(habit.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Streak: ${habit.streakCount}d · Best: ${habit.bestStreak}d",
                            style = MaterialTheme.typography.labelMedium,
                            color = CalmBluePrimary
                        )
                    }
                    Button(onClick = { onCompleteHabitToday(habit.id) }) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Done")
                    }
                    IconButton(onClick = { onDeleteHabit(habit.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete habit")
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
                Text("Journal Timeline (${filteredEntries.size})", style = MaterialTheme.typography.titleMedium)
                if (searchNotes.isNotBlank()) {
                    Button(onClick = { onAskNotesOffline(searchNotes) }) {
                        Text("Ask Lily")
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = searchNotes,
                onValueChange = { searchNotes = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Search timeline or ask offline notes...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(filteredEntries, key = { "journal_${it.id}" }) { entry ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${entry.dayKey} · Mood: ${entry.mood}",
                            style = MaterialTheme.typography.labelMedium,
                            color = SageTealPrimary
                        )
                        if (entry.gratitude.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Gratitude: ${entry.gratitude}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (entry.note.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(entry.note, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    IconButton(onClick = { onDeleteJournal(entry.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete journal entry")
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartTodoTab(
    todos: List<TodoItemEntity>,
    onAddTodo: (String, Int, String) -> Unit,
    onToggleDone: (String, Boolean) -> Unit,
    onDeleteTodo: (String) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableIntStateOf(2) }
    var tag by rememberSaveable { mutableStateOf("personal") }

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
                    Text("Smart Priority To-Do", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = { Text("What needs to get done?") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("todo_title_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(1 to "P1 High", 2 to "P2 Normal", 3 to "P3 Low").forEach { (p, label) ->
                            FilterChip(
                                selected = priority == p,
                                onClick = { priority = p },
                                label = { Text(label) }
                            )
                        }
                        listOf("personal", "work", "pod").forEach { t ->
                            FilterChip(
                                selected = tag == t,
                                onClick = { tag = t },
                                label = { Text("#$t") }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onAddTodo(title, priority, tag)
                            title = ""
                        },
                        enabled = title.isNotBlank(),
                        modifier = Modifier.testTag("add_todo_button")
                    ) {
                        Text("Add To-Do")
                    }
                }
            }
        }

        items(todos, key = { it.id }) { item ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = item.isDone,
                        onCheckedChange = { onToggleDone(item.id, it) }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (item.isDone) TextDecoration.LineThrough else TextDecoration.None
                        )
                        Text(
                            text = "Priority P${item.priority} · #${item.categoryTag}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.priority == 1) AmberSecondary else SageTealPrimary
                        )
                    }
                    IconButton(onClick = { onDeleteTodo(item.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete to-do")
                    }
                }
            }
        }
    }
}

@Composable
private fun PodStudioTab(
    items: List<PodItemEntity>,
    onGenerateDraft: (String, Double, Double) -> Unit,
    onTogglePlatform: (PodItemEntity, String) -> Unit,
    onDeletePodItem: (String) -> Unit
) {
    var niche by rememberSaveable { mutableStateOf("") }
    var revenueText by rememberSaveable { mutableStateOf("0") }
    var expenseText by rememberSaveable { mutableStateOf("0") }

    val totalRevCents = remember(items) { items.sumOf { it.revenueCents } }
    val totalExpCents = remember(items) { items.sumOf { it.expenseCents } }
    val netDollars = (totalRevCents - totalExpCents) / 100.0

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
                    Text("POD Studio · Zero-Budget Ops", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = String.format(
                            Locale.US,
                            "Listings: %d · Revenue: $%.2f · Expense: $%.2f · Net: $%.2f",
                            items.size, totalRevCents / 100.0, totalExpCents / 100.0, netDollars
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (netDollars >= 0) CalmMintSuccess else CoralError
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
                    Text("Generate Offline SEO Listing Draft", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = niche,
                        onValueChange = { niche = it },
                        label = { Text("Niche (e.g. Retro Programmer Cat)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pod_niche_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = revenueText,
                            onValueChange = { revenueText = it },
                            label = { Text("Revenue ($)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = expenseText,
                            onValueChange = { expenseText = it },
                            label = { Text("Expense ($)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val rev = revenueText.toDoubleOrNull() ?: 0.0
                            val exp = expenseText.toDoubleOrNull() ?: 0.0
                            onGenerateDraft(niche, rev, exp)
                            niche = ""
                        },
                        modifier = Modifier.testTag("generate_pod_button")
                    ) {
                        Text("Create Listing & Checklist")
                    }
                }
            }
        }

        items(items, key = { it.id }) { pod ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(pod.listingTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onDeletePodItem(pod.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete POD listing")
                        }
                    }
                    Text("Tags: ${pod.seoTags}", style = MaterialTheme.typography.labelSmall, color = SageTealPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(pod.description, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Redbubble", "Merch", "Etsy").forEach { platform ->
                            val isDone = pod.platformChecklist.contains("$platform:Done", ignoreCase = true)
                            FilterChip(
                                selected = isDone,
                                onClick = { onTogglePlatform(pod, platform) },
                                label = { Text(if (isDone) "$platform: Done" else platform) }
                            )
                        }
                    }
                }
            }
        }
    }
}
