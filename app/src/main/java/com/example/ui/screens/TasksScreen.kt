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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.data.db.LilyTaskEntity
import com.example.core.data.db.MacroEntity
import com.example.core.model.AutonomyLevel
import com.example.core.model.TaskState
import com.example.core.orchestrator.GoalPlanEngine
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CalmBluePrimary
import com.example.ui.theme.CalmCalmMintSuccess
import com.example.ui.theme.CoralError

@Composable
fun TasksScreen(
    tasks: List<LilyTaskEntity>,
    macros: List<MacroEntity>,
    autonomyLevel: AutonomyLevel,
    prioritizeConversation: Boolean,
    killSwitchActive: Boolean,
    requireChargingForHeavyTasks: Boolean,
    offlineLockdown: Boolean,
    onSetAutonomy: (AutonomyLevel) -> Unit,
    onTogglePrioritizeConversation: (Boolean) -> Unit,
    onToggleKillSwitch: (Boolean) -> Unit,
    onToggleRequireCharging: (Boolean) -> Unit,
    onPauseOrCancel: (String, Boolean) -> Unit,
    onResumeTask: (String) -> Unit,
    onStartPlannedTask: (String) -> Unit,
    onUpdateTaskPlanSteps: (String, List<String>) -> Unit,
    onSaveTaskAsMacro: (LilyTaskEntity) -> Unit,
    onCreateSamplePlan: (String) -> Unit,
    onClearFinished: () -> Unit,
    onRunMacro: (MacroEntity) -> Unit,
    onSaveMacro: (String, String, String) -> Unit,
    onDeleteMacro: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showMacroDialog by remember { mutableStateOf(false) }
    var editingPlanTask by remember { mutableStateOf<LilyTaskEntity?>(null) }
    var inspectingReportTask by remember { mutableStateOf<LilyTaskEntity?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val filteredTasks = remember(tasks, searchQuery) {
        if (searchQuery.isBlank()) tasks
        else tasks.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.goal.contains(searchQuery, ignoreCase = true) ||
                it.state.contains(searchQuery, ignoreCase = true)
        }
    }

    val completedCount = remember(tasks) { tasks.count { it.state == TaskState.COMPLETED.name } }
    val failedCount = remember(tasks) {
        tasks.count { it.state == TaskState.FAILED.name || it.state == TaskState.TIMED_OUT.name }
    }
    val successRate = remember(completedCount, failedCount) {
        val total = completedCount + failedCount
        if (total == 0) 100 else (completedCount * 100) / total
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Autonomy & Sequential Tasks",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Plan-Act-Observe-Verify queue with budgets, blocklists & replay macros.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (killSwitchActive) CoralError.copy(alpha = 0.14f) else CalmCalmMintSuccess.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (killSwitchActive) "Kill Switch Active" else "Autonomy Ready",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (killSwitchActive) CoralError else CalmCalmMintSuccess,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Button(
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (killSwitchActive) AmberSecondary else CoralError
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        onClick = { onToggleKillSwitch(!killSwitchActive) },
                        modifier = Modifier.testTag("global_kill_switch_button")
                    ) {
                        Icon(Icons.Rounded.StopCircle, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (killSwitchActive) "Resume Autonomy" else "Stop Everything")
                    }
                }
            }
        }

        // Autonomy Level & Resource Controls Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Autonomy Dial & Safety Boundaries", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = autonomyLevel.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AutonomyLevel.entries.forEach { level ->
                            FilterChip(
                                selected = level == autonomyLevel,
                                onClick = { onSetAutonomy(level) },
                                label = { Text(level.label, maxLines = 1) },
                                modifier = Modifier.testTag("autonomy_chip_${level.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Stats: $completedCount completed · $failedCount failed · ${successRate}% reliability",
                        style = MaterialTheme.typography.labelMedium,
                        color = CalmBluePrimary
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Prioritize Active Chat", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "Throttles background steps during live conversation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = prioritizeConversation, onCheckedChange = onTogglePrioritizeConversation)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Run Heavy Plans While Charging", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "Pauses multi-step loops cleanly if unplugged.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = requireChargingForHeavyTasks, onCheckedChange = onToggleRequireCharging)
                    }
                }
            }
        }

        // Replayable Macros Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Record & Replay Macros (${macros.size})", style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = { showMacroDialog = true },
                    modifier = Modifier.testTag("new_macro_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Macro")
                }
            }
        }

        items(macros, key = { "macro_${it.id}" }) { macro ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(macro.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Trigger: \"${macro.triggerPhrase}\" · Runs: ${macro.runCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SageTealPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = macro.commandsJoined.replace("\n", " -> "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { onRunMacro(macro) },
                        modifier = Modifier.testTag("run_macro_${macro.id}")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Run")
                    }
                    IconButton(onClick = { onDeleteMacro(macro.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete macro")
                    }
                }
            }
        }

        // Task Queue Header + Search
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Task Queue (${filteredTasks.size})", style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton(
                        onClick = { onCreateSamplePlan("Plan: Research offline AI workflow for mobile") }
                    ) {
                        Text("+ New Plan")
                    }
                    if (tasks.any { runCatching { TaskState.valueOf(it.state).isTerminal }.getOrDefault(false) }) {
                        TextButton(onClick = onClearFinished) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear Done")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Search task history or state...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (filteredTasks.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("No matching queued or completed tasks.", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap + New Plan or ask Lily to \"Plan: ...\" to preview, edit steps, dry-run, and execute sequentially.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredTasks, key = { it.id }) { task ->
                TaskItemCard(
                    task = task,
                    onPause = { onPauseOrCancel(task.id, false) },
                    onCancel = { onPauseOrCancel(task.id, true) },
                    onResume = { onResumeTask(task.id) },
                    onStartPlanned = { onStartPlannedTask(task.id) },
                    onEditPlan = { editingPlanTask = task },
                    onInspectReport = { inspectingReportTask = task },
                    onSaveAsMacro = { onSaveTaskAsMacro(task) }
                )
            }
        }
    }

    if (showMacroDialog) {
        NewMacroDialog(
            onDismiss = { showMacroDialog = false },
            onSave = { name, trigger, cmds ->
                onSaveMacro(name, trigger, cmds)
                showMacroDialog = false
            }
        )
    }

    editingPlanTask?.let { target ->
        val plan = remember(target.id, target.checkpointJson) {
            GoalPlanEngine.decodeOrRepair(target.checkpointJson, target.goal, autonomyLevel, offlineLockdown)
        }
        EditPlanDialog(
            taskTitle = target.title,
            initialSteps = plan.steps.map { it.title },
            dryRunText = GoalPlanEngine.dryRunPreview(plan),
            onDismiss = { editingPlanTask = null },
            onSaveSteps = { edited ->
                onUpdateTaskPlanSteps(target.id, edited)
                editingPlanTask = null
            },
            onSaveAndRun = { edited ->
                onUpdateTaskPlanSteps(target.id, edited)
                onStartPlannedTask(target.id)
                editingPlanTask = null
            }
        )
    }

    inspectingReportTask?.let { target ->
        AlertDialog(
            onDismissRequest = { inspectingReportTask = null },
            title = { Text("Run Report: ${target.title}") },
            text = {
                Text(
                    text = target.resultSummary ?: target.errorMessage ?: "State: ${target.state}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = { inspectingReportTask = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun EditPlanDialog(
    taskTitle: String,
    initialSteps: List<String>,
    dryRunText: String,
    onDismiss: () -> Unit,
    onSaveSteps: (List<String>) -> Unit,
    onSaveAndRun: (List<String>) -> Unit
) {
    val editableSteps = remember(taskTitle, initialSteps) {
        mutableStateListOf<String>().apply { addAll(initialSteps) }
    }
    var newStepText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Plan Preview & Edit: $taskTitle") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(dryRunText, style = MaterialTheme.typography.labelSmall, color = SageTealPrimary)
                editableSteps.forEachIndexed { idx, stepText ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = stepText,
                            onValueChange = { editableSteps[idx] = it },
                            label = { Text("Step ${idx + 1}") },
                            modifier = Modifier.weight(1f)
                        )
                        Column {
                            if (idx > 0) {
                                IconButton(onClick = {
                                    val tmp = editableSteps[idx - 1]
                                    editableSteps[idx - 1] = editableSteps[idx]
                                    editableSteps[idx] = tmp
                                }) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                }
                            }
                            if (idx < editableSteps.lastIndex) {
                                IconButton(onClick = {
                                    val tmp = editableSteps[idx + 1]
                                    editableSteps[idx + 1] = editableSteps[idx]
                                    editableSteps[idx] = tmp
                                }) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                }
                            }
                            if (editableSteps.size > 1) {
                                IconButton(onClick = { editableSteps.removeAt(idx) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove step")
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newStepText,
                        onValueChange = { newStepText = it },
                        placeholder = { Text("Add custom step...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        if (newStepText.isNotBlank() && editableSteps.size < 7) {
                            editableSteps.add(newStepText.trim())
                            newStepText = ""
                        }
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add step")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSaveAndRun(editableSteps.toList()) }) {
                Text("Run Plan")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onSaveSteps(editableSteps.toList()) }) { Text("Save Draft") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
private fun NewMacroDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var trigger by remember { mutableStateOf("") }
    var commands by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Replay Macro") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Macro Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text("Trigger Phrase (e.g. evening wrap)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = commands,
                    onValueChange = { commands = it },
                    label = { Text("Commands (one per line)") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, trigger, commands) },
                enabled = name.isNotBlank() && trigger.isNotBlank() && commands.isNotBlank()
            ) {
                Text("Save Macro")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun TaskItemCard(
    task: LilyTaskEntity,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    onResume: () -> Unit,
    onStartPlanned: () -> Unit,
    onEditPlan: () -> Unit,
    onInspectReport: () -> Unit,
    onSaveAsMacro: () -> Unit
) {
    val stateEnum = runCatching { TaskState.valueOf(task.state) }.getOrDefault(TaskState.FAILED)
    val badgeColor = when (stateEnum) {
        TaskState.COMPLETED -> MintSuccess
        TaskState.RUNNING, TaskState.PLANNING -> SageTealPrimary
        TaskState.QUEUED, TaskState.PAUSED, TaskState.WAITING_PERMISSION -> AmberSecondary
        TaskState.FAILED, TaskState.CANCELLED, TaskState.TIMED_OUT -> CoralError
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = task.state,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Priority ${task.priority}/10 · ${task.goal}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!stateEnum.isTerminal || task.progressPercent in 1..99) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            task.resultSummary?.let { summary ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (stateEnum == TaskState.COMPLETED) MintSuccess else MaterialTheme.colorScheme.onSurface
                )
            }

            task.errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(err, style = MaterialTheme.typography.bodySmall, color = CoralError)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (stateEnum == TaskState.PLANNING) {
                    Button(onClick = onStartPlanned) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Run Plan")
                    }
                    OutlinedButton(onClick = onEditPlan) {
                        Icon(Icons.Rounded.Edit, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Preview / Edit")
                    }
                } else if (!stateEnum.isTerminal) {
                    if (stateEnum == TaskState.PAUSED || stateEnum == TaskState.WAITING_PERMISSION) {
                        Button(onClick = onResume) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Resume")
                        }
                    } else {
                        OutlinedButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pause")
                        }
                    }
                    OutlinedButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Cancel, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Cancel")
                    }
                } else {
                    OutlinedButton(onClick = onInspectReport) {
                        Text("Run Report")
                    }
                    if (stateEnum == TaskState.COMPLETED) {
                        OutlinedButton(onClick = onSaveAsMacro) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save Macro")
                        }
                    }
                }
            }
        }
    }
}
