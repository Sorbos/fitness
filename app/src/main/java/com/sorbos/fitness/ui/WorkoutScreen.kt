package com.sorbos.fitness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sorbos.fitness.data.AppState
import com.sorbos.fitness.data.ExerciseState
import com.sorbos.fitness.data.Session
import com.sorbos.fitness.data.SetLog
import com.sorbos.fitness.domain.Exercise
import com.sorbos.fitness.domain.PlanDiff
import com.sorbos.fitness.domain.Progression
import com.sorbos.fitness.domain.Workout
import com.sorbos.fitness.domain.fmtNum
import com.sorbos.fitness.domain.kg
import com.sorbos.fitness.domain.load
import com.sorbos.fitness.data.ProgressionChange
import kotlinx.coroutines.delay

/** A weight question, shown by the screen (not inside the lazy list, where items can be recycled). */
private class WeightPrompt(val title: String, val initial: Double?, val message: String, val onConfirm: (Double) -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutScreen(
    workout: Workout?,
    session: Session,
    sets: List<SetLog>,
    weights: Map<String, ExerciseState>,
    previous: Map<String, List<SetLog>>,
    appState: AppState,
    vm: MainViewModel,
    onBack: () -> Unit,
    onFinished: (List<ProgressionChange>) -> Unit,
) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var confirmFinish by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf<WeightPrompt?>(null) }
    val byExercise = sets.groupBy { it.exerciseId }.mapValues { (_, v) -> v.sortedBy { it.setIndex } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(session.workoutName) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = { TextButton(onClick = { confirmDiscard = true }) { Text("Discard") } },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    RestBar(appState, onExtend = { vm.extendRest(30) }, onSkip = { vm.skipRest() })
                    Button(onClick = { confirmFinish = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Finish workout")
                    }
                }
            }
        },
    ) { padding ->
        if (workout == null) {
            Text(
                "This workout is no longer in the active plan. Finish or discard it.",
                modifier = Modifier.padding(padding).padding(16.dp),
            )
            return@Scaffold
        }
        LazyColumn(
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 12.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            items(workout.exercises.distinctBy { it.id }, key = { it.id }) { ex ->
                ExerciseCard(
                    ex = ex,
                    logged = byExercise[ex.id].orEmpty(),
                    state = weights[ex.id],
                    previous = previous[ex.id].orEmpty(),
                    onLog = { idx, w, reps, rir -> vm.logSet(session, ex, idx, w, reps, rir) },
                    onUndo = { vm.deleteSet(it) },
                    onSetWorking = { vm.setWorkingWeight(ex.id, it) },
                    onAskWeight = { prompt = it },
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    prompt?.let { p ->
        WeightDialog(p.title, p.initial, p.message, onDismiss = { prompt = null }) {
            p.onConfirm(it)
            prompt = null
        }
    }
    if (confirmFinish) {
        ConfirmDialog(
            title = "Finish ${session.workoutName}?",
            text = "${sets.size} sets logged. Lifts with every planned set logged will progress.",
            confirm = "Finish",
            onDismiss = { confirmFinish = false },
        ) {
            confirmFinish = false
            vm.finishWorkout(session, onFinished)
        }
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = "Discard this workout?",
            text = "All ${sets.size} logged sets are deleted and nothing progresses.",
            confirm = "Discard",
            onDismiss = { confirmDiscard = false },
        ) {
            confirmDiscard = false
            vm.discardWorkout(session)
            onBack()
        }
    }
}

@Composable
private fun ExerciseCard(
    ex: Exercise,
    logged: List<SetLog>,
    state: ExerciseState?,
    previous: List<SetLog>,
    onLog: (setIndex: Int, weight: Double, reps: Int, rir: Int) -> Unit,
    onUndo: (SetLog) -> Unit,
    onSetWorking: (Double) -> Unit,
    onAskWeight: (WeightPrompt) -> Unit,
) {
    var showExtra by remember { mutableStateOf(false) }
    val done = logged.size >= ex.sets

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(ex.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        PlanDiff.describe(ex) + (if (ex.rest > 0) " · rest ${ex.rest}s" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {
                    onAskWeight(
                        WeightPrompt(
                            "Working weight: ${ex.name}",
                            state?.workingWeightKg ?: ex.weight,
                            "Used for every session from now on. Resets the miss count.",
                            onSetWorking,
                        ),
                    )
                }) {
                    Text(state?.let { load(it.workingWeightKg) } ?: "Set weight")
                }
            }
            ex.notes?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }

            logged.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Set ${i + 1}", Modifier.weight(0.25f), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${if (s.weightKg == 0.0) "BW" else kg(s.weightKg)} × ${s.reps}  @${s.rir}" + if (s.dayOverride) "  (today)" else "",
                        Modifier.weight(0.6f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (i == logged.lastIndex) {
                        TextButton(onClick = { onUndo(s) }) { Text("Undo") }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }
                }
            }

            if (!done || showExtra) {
                if (logged.isNotEmpty()) HorizontalDivider()
                PendingSet(
                    ex = ex,
                    index = logged.size,
                    lastWeightToday = logged.lastOrNull()?.weightKg,
                    working = state?.workingWeightKg,
                    previous = previous,
                    onLog = { w, reps, rir -> onLog(logged.size, w, reps, rir); showExtra = false },
                    onAskWeight = onAskWeight,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "✓ All sets done",
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(onClick = { showExtra = true }) { Text("+ Extra set") }
                }
            }
        }
    }

}

@Composable
private fun PendingSet(
    ex: Exercise,
    index: Int,
    lastWeightToday: Double?,
    working: Double?,
    previous: List<SetLog>,
    onLog: (weight: Double, reps: Int, rir: Int) -> Unit,
    onAskWeight: (WeightPrompt) -> Unit,
) {
    val defaultWeight = lastWeightToday ?: working
    val prevSet = previous.getOrNull(index) ?: previous.lastOrNull()
    // Last time's reps only make sense if the weight is the same as last time.
    val defaultReps = prevSet
        ?.takeIf { defaultWeight != null && Progression.sameWeight(it.weightKg, defaultWeight) }
        ?.reps ?: ex.repsMin

    var weight by remember(ex.id, index, defaultWeight) { mutableStateOf(defaultWeight) }
    var reps by remember(ex.id, index, defaultReps) { mutableStateOf(defaultReps) }
    var rir by remember(ex.id, index) { mutableStateOf(ex.rir) }
    val askWeight = {
        onAskWeight(
            WeightPrompt(
                title = if (working == null) "Starting weight: ${ex.name}" else "Weight for this set",
                initial = weight ?: ex.weight,
                message = if (working == null) {
                    "Pick a weight you can do for ${ex.repsMax} reps with about ${ex.rir} left in the tank. It becomes the working weight."
                } else {
                    "For today only. To change it for good, tap the working weight above."
                },
                onConfirm = { weight = it },
            ),
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Set ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            prevSet?.let {
                Text(
                    "last: ${fmtNum(it.weightKg)}×${it.reps}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            if (weight == null) {
                Button(onClick = askWeight) { Text("Weight?") }
            } else {
                OutlinedButton(onClick = askWeight) { Text(load(weight!!)) }
            }
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Stepper("Reps", reps, 0..100) { reps = it }
            Stepper("RIR", rir, 0..5) { rir = it }
            FilledIconButton(
                onClick = { weight?.let { onLog(it, reps, rir) } },
                enabled = weight != null,
                modifier = Modifier.size(64.dp),
            ) { Icon(Icons.Filled.Check, "Log set", Modifier.size(32.dp)) }
        }
    }

}

@Composable
private fun RestBar(appState: AppState, onExtend: () -> Unit, onSkip: () -> Unit) {
    val endsAt = appState.restEndsAt ?: return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        // Wall clock once, then elapsed time from the frame clock (monotonic; virtual in tests).
        val wallStart = System.currentTimeMillis()
        val frameStart = withFrameMillis { it }
        now = wallStart
        while (now < endsAt) {
            delay(minOf(250L, endsAt - now))
            now = wallStart + (withFrameMillis { it } - frameStart)
        }
    }
    val remaining = ((endsAt - now) / 1000).coerceAtLeast(0)
    val total = (appState.restTotalSec ?: 1).coerceAtLeast(1)
    Column(Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (remaining > 0) "Rest %d:%02d".format(remaining / 60, remaining % 60) else "Rest over: go!",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (remaining > 0) TextButton(onClick = onExtend) { Text("+30s") }
            TextButton(onClick = onSkip) { Text(if (remaining > 0) "Skip" else "Dismiss") }
        }
        LinearProgressIndicator(
            progress = { 1f - remaining.toFloat() / total },
            modifier = Modifier.fillMaxWidth(),
        )
        appState.restLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
