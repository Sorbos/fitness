package com.sorbos.fitness.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sorbos.fitness.data.ProgressionChange
import com.sorbos.fitness.domain.Outcome
import com.sorbos.fitness.domain.load
import com.sorbos.fitness.domain.upcomingWorkout

private enum class Screen { TODAY, WORKOUT, PLAN }

@Composable
fun FitnessRoot(vm: MainViewModel = viewModel()) {
    val planLoaded by vm.plan.collectAsStateWithLifecycle()
    val weights by vm.weights.collectAsStateWithLifecycle()
    val session by vm.openSession.collectAsStateWithLifecycle()
    val lastSession by vm.lastSession.collectAsStateWithLifecycle()
    val appState by vm.appState.collectAsStateWithLifecycle()
    val sets by vm.sessionSets.collectAsStateWithLifecycle()
    val previous by vm.previousSets.collectAsStateWithLifecycle()

    var screen by rememberSaveable { mutableStateOf(Screen.TODAY) }
    var results by remember { mutableStateOf<List<ProgressionChange>?>(null) }

    NotificationPermission()
    BackHandler(enabled = screen != Screen.TODAY) { screen = Screen.TODAY }

    val loaded = planLoaded
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val active = loaded.value
    val open = session

    when {
        screen == Screen.PLAN -> PlanScreen(
            active = active?.plan,
            weights = weights,
            vm = vm,
            onBack = { screen = Screen.TODAY },
        )
        screen == Screen.WORKOUT && open != null -> WorkoutScreen(
            workout = active?.plan?.workout(open.workoutId),
            session = open,
            sets = sets,
            weights = weights,
            previous = previous,
            appState = appState,
            vm = vm,
            onBack = { screen = Screen.TODAY },
            onFinished = { results = it; screen = Screen.TODAY },
        )
        else -> TodayScreen(
            plan = active?.plan,
            next = active?.plan?.upcomingWorkout(appState.nextWorkoutId),
            session = open,
            lastSession = lastSession,
            weights = weights,
            onStart = { vm.startWorkout(it); screen = Screen.WORKOUT },
            onResume = { screen = Screen.WORKOUT },
            onOpenPlan = { screen = Screen.PLAN },
        )
    }

    results?.let { ResultsDialog(it) { results = null } }
}

@Composable
private fun ResultsDialog(changes: List<ProgressionChange>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Workout done") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (changes.isEmpty()) Text("No sets logged.")
                changes.forEach { Text(describe(it), style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

private fun describe(c: ProgressionChange): String = when (c.outcome) {
    Outcome.HIT -> "↑ ${c.exerciseName}: ${load(c.oldWeight)} → ${load(c.newWeight)}"
    Outcome.HOLD -> "= ${c.exerciseName}: stay at ${load(c.newWeight)}"
    Outcome.MISS -> "! ${c.exerciseName}: below range, stay at ${load(c.newWeight)} (drops after a 2nd miss)"
    Outcome.DELOAD -> "↓ ${c.exerciseName}: second miss, ${load(c.oldWeight)} → ${load(c.newWeight)}"
    Outcome.SKIPPED -> "· ${c.exerciseName}: unchanged (not all sets logged, or a different weight)"
}

@Composable
private fun NotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
