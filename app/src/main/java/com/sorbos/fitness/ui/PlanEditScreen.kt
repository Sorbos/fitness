package com.sorbos.fitness.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sorbos.fitness.data.PlanVersion
import com.sorbos.fitness.domain.Exercise
import com.sorbos.fitness.domain.Plan
import com.sorbos.fitness.domain.PlanDiff
import com.sorbos.fitness.domain.PlanEdit
import com.sorbos.fitness.domain.PlanParser
import com.sorbos.fitness.domain.fmtNum

/** Which exercise the editor dialog is open for; index null = a new exercise. */
private data class EditTarget(val workoutId: String, val index: Int?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanEditScreen(original: Plan, onSave: (Plan) -> Unit, onBack: () -> Unit) {
    var plan by remember { mutableStateOf(original) }
    var target by remember { mutableStateOf<EditTarget?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    val changed = plan != original
    val leave = { if (changed) confirmLeave = true else onBack() }
    androidx.activity.compose.BackHandler { leave() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Edit plan") },
                navigationIcon = { IconButton(onClick = leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    TextButton(enabled = changed, onClick = {
                        errors = PlanParser.validate(plan)
                        if (errors.isEmpty()) { onSave(PlanEdit.withEditChangelog(original, plan)); onBack() }
                    }) { Text("Save") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Small tweaks here; bigger changes are easier with Claude. Saving keeps your working weights and your place in the rotation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                errors.forEach { Text("• $it", color = MaterialTheme.colorScheme.error) }
            }
            items(plan.rotation, key = { it.id }) { w ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(w.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        w.exercises.forEachIndexed { i, e ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable { target = EditTarget(w.id, i) }.padding(vertical = 6.dp)) {
                                    Text(e.name)
                                    Text(
                                        "${PlanDiff.describe(e)} · rest ${e.rest}s",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { plan = PlanEdit.moveExercise(plan, w.id, i, -1) }, enabled = i > 0) {
                                    Icon(Icons.Filled.KeyboardArrowUp, "Move ${e.name} up")
                                }
                                IconButton(onClick = { plan = PlanEdit.moveExercise(plan, w.id, i, +1) }, enabled = i < w.exercises.lastIndex) {
                                    Icon(Icons.Filled.KeyboardArrowDown, "Move ${e.name} down")
                                }
                                IconButton(onClick = { plan = PlanEdit.removeExercise(plan, w.id, i) }, enabled = w.exercises.size > 1) {
                                    Icon(Icons.Filled.Close, "Remove ${e.name}")
                                }
                            }
                        }
                        TextButton(onClick = { target = EditTarget(w.id, null) }) { Text("+ Add exercise") }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    target?.let { t ->
        val existing = t.index?.let { plan.workout(t.workoutId)!!.exercises[it] }
        ExerciseEditor(
            plan = plan,
            exercise = existing,
            onDismiss = { target = null },
            onDone = { e ->
                plan = if (t.index == null) PlanEdit.addExercise(plan, t.workoutId, e)
                else PlanEdit.renameLift(PlanEdit.replaceExercise(plan, t.workoutId, t.index, e), e.id, e.name)
                target = null
            },
        )
    }
    if (confirmLeave) {
        ConfirmDialog("Discard changes?", "Your edits to the plan haven't been saved.", "Discard", { confirmLeave = false }) {
            confirmLeave = false
            onBack()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExerciseEditor(plan: Plan, exercise: Exercise?, onDismiss: () -> Unit, onDone: (Exercise) -> Unit) {
    var name by remember { mutableStateOf(exercise?.name.orEmpty()) }
    var sets by remember { mutableStateOf(exercise?.sets ?: 3) }
    var min by remember { mutableStateOf(exercise?.repsMin ?: 8) }
    var max by remember { mutableStateOf(exercise?.repsMax ?: 12) }
    var rir by remember { mutableStateOf(exercise?.rir ?: 2) }
    var rest by remember { mutableStateOf(exercise?.rest ?: 120) }
    var increment by remember { mutableStateOf(fmtNum(exercise?.increment ?: 2.5)) }
    var notes by remember { mutableStateOf(exercise?.notes.orEmpty()) }
    val inc = parseDecimal(increment)?.takeIf { it > 0 && it <= 50 }
    val ok = name.isNotBlank() && inc != null && min <= max

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (exercise == null) "Add exercise" else "Edit exercise") },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close") } },
                    actions = {
                        TextButton(enabled = ok, onClick = {
                            // Renaming keeps the id (history stays linked); a new exercise gets one from its name.
                            val id = exercise?.id ?: PlanEdit.idFor(plan, name)
                            onDone(
                                Exercise(
                                    id = id, name = name.trim(), sets = sets, reps = listOf(min, max), rir = rir,
                                    weight = exercise?.weight, increment = inc!!, rest = rest,
                                    notes = notes.trim().ifEmpty { null },
                                ),
                            )
                        }) { Text("Done") }
                    },
                )
            },
        ) { padding ->
            Column(
                Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (exercise == null && name.isNotBlank()) {
                    val reuse = plan.rotation.flatMap { it.exercises }.firstOrNull { it.name.equals(name.trim(), true) }
                    Text(
                        if (reuse != null) "Same lift as in another workout: shares its history and weight."
                        else "New lift: you'll be asked for a starting weight the first time.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Stepper("Sets", sets, 1..10) { sets = it }
                    Stepper("RIR", rir, 0..5) { rir = it }
                }
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Stepper("Reps min", min, 1..100) { min = it; if (max < it) max = it }
                    Stepper("Reps max", max, 1..100) { max = it; if (min > it) min = it }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Rest", Modifier.weight(1f))
                    OutlinedButton(onClick = { rest = (rest - 15).coerceAtLeast(0) }) { Text("−15s") }
                    Text("${rest}s", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = { rest = (rest + 15).coerceAtMost(900) }) { Text("+15s") }
                }
                OutlinedTextField(
                    value = increment,
                    onValueChange = { increment = it },
                    label = { Text("Weight step") },
                    suffix = { Text("kg") },
                    supportingText = { Text("Added after a successful session. 2.5 for barbells, 1–2 for dumbbells, 5–10 for machines.") },
                    isError = inc == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanVersionsScreen(versions: List<PlanVersion>, onActivate: (Long) -> Unit, onBack: () -> Unit) {
    var confirm by remember { mutableStateOf<PlanVersion?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Plan history") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(versions, key = { it.id }) { v ->
                val plan = remember(v.json) { PlanParser.decodeStored(v.json) }
                Card(
                    Modifier.fillMaxWidth(),
                    colors = if (v.active) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    else CardDefaults.cardColors(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(v.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    (if (v.source == "APP_EDIT") "Edited in app" else "Imported") + " · " + formatDate(v.createdAt),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (v.active) Text("Active", fontWeight = FontWeight.SemiBold)
                            else TextButton(onClick = { confirm = v }) { Text("Use this") }
                        }
                        plan.changes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        Text(
                            plan.rotation.joinToString(" → ") { it.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    confirm?.let { v ->
        ConfirmDialog(
            "Use \"${v.name}\" again?",
            "It becomes the active plan. Working weights stay as they are.",
            "Use this plan",
            { confirm = null },
        ) { onActivate(v.id); confirm = null }
    }
}
