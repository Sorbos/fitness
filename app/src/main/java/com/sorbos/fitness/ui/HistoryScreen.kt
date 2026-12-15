package com.sorbos.fitness.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.sorbos.fitness.data.Session
import com.sorbos.fitness.data.SessionSummary
import com.sorbos.fitness.data.SetLog
import com.sorbos.fitness.domain.Plan
import com.sorbos.fitness.domain.fmtNum
import com.sorbos.fitness.domain.kg
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFormat = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)

fun formatDate(epochMs: Long): String = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(dateFormat)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(sessions: List<SessionSummary>, onOpen: (Long) -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("History") }) }) { padding ->
        if (sessions.isEmpty()) {
            Text("No finished workouts yet.", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        LazyColumn(
            Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            items(sessions, key = { it.session.id }) { s ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(s.session.id) }) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.session.workoutName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                formatDate(s.session.finishedAt!!),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text("${s.setCount} sets")
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    session: Session?,
    sets: List<SetLog>,
    plan: Plan?,
    onBack: () -> Unit,
    onUpdate: (SetLog) -> Unit,
    onDeleteSet: (SetLog) -> Unit,
    onDeleteSession: () -> Unit,
) {
    var editing by remember { mutableStateOf<SetLog?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val names = plan?.rotation?.flatMap { it.exercises }?.associate { it.id to it.name }.orEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(session?.workoutName ?: "Workout") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { if (session != null) TextButton(onClick = { confirmDelete = true }) { Text("Delete") } },
            )
        },
    ) { padding ->
        if (session == null) return@Scaffold
        LazyColumn(
            Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    session.finishedAt?.let { formatDate(it) }.orEmpty() +
                        " · tap a set to fix it. Fixes don't change working weights.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val byExercise = sets.sortedBy { it.loggedAt }.groupBy { it.exerciseId }
            items(byExercise.keys.toList(), key = { it }) { id ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(names[id] ?: id, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        byExercise.getValue(id).sortedBy { it.setIndex }.forEachIndexed { i, s ->
                            Row(Modifier.fillMaxWidth().clickable { editing = s }.padding(vertical = 6.dp)) {
                                Text("Set ${i + 1}", Modifier.weight(0.3f))
                                Text("${kg(s.weightKg)} × ${s.reps} @${s.rir}", Modifier.weight(0.7f))
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { set ->
        EditSetDialog(
            set = set,
            onDismiss = { editing = null },
            onSave = { onUpdate(it); editing = null },
            onDelete = { onDeleteSet(set); editing = null },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this workout?",
            text = "Its sets are removed from history. Working weights stay as they are.",
            confirm = "Delete",
            onDismiss = { confirmDelete = false },
        ) { confirmDelete = false; onDeleteSession() }
    }
}

@Composable
private fun EditSetDialog(set: SetLog, onDismiss: () -> Unit, onSave: (SetLog) -> Unit, onDelete: () -> Unit) {
    var weight by remember { mutableStateOf(fmtNum(set.weightKg)) }
    var reps by remember { mutableStateOf(set.reps) }
    var rir by remember { mutableStateOf(set.rir) }
    val w = parseDecimal(weight)?.takeIf { it in 0.0..1000.0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(0.9f),
        title = { Text("Fix set") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it },
                    suffix = { Text("kg") },
                    singleLine = true,
                    isError = w == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    Stepper("Reps", reps, 0..100) { reps = it }
                    Stepper("RIR", rir, 0..5) { rir = it }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = w != null, onClick = { onSave(set.copy(weightKg = w!!, reps = reps, rir = rir)) }) { Text("Save") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete set", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
