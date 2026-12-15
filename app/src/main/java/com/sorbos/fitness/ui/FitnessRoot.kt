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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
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

private enum class Tab(val label: String) { TODAY("Today"), WEIGHT("Weight"), HISTORY("History"), PROGRESS("Progress"), PLAN("Plan") }

/** Full-screen pages shown over the tabs. */
private enum class Page { NONE, WORKOUT, SETTINGS, PLAN_EDIT, PLAN_VERSIONS, SESSION, EXERCISE, RECOVERY }

@Composable
fun FitnessRoot(vm: MainViewModel = viewModel()) {
    val planLoaded by vm.plan.collectAsStateWithLifecycle()
    val weights by vm.weights.collectAsStateWithLifecycle()
    val session by vm.openSession.collectAsStateWithLifecycle()
    val lastSession by vm.lastSession.collectAsStateWithLifecycle()
    val appState by vm.appState.collectAsStateWithLifecycle()
    val sets by vm.sessionSets.collectAsStateWithLifecycle()
    val previous by vm.previousSets.collectAsStateWithLifecycle()
    val weighIns by vm.weighIns.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val finished by vm.finishedSessions.collectAsStateWithLifecycle()
    val versions by vm.planVersions.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val sessionDates by vm.sessionDates.collectAsStateWithLifecycle()
    val names by vm.exerciseNames.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val context = LocalContext.current
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { vm.refreshHealth() }
    val healthPermission = rememberLauncherForActivityResult(
        androidx.health.connect.client.PermissionController.createRequestPermissionResultContract(),
    ) { vm.refreshHealth() }

    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var page by rememberSaveable { mutableStateOf(Page.NONE) }
    var sessionId by rememberSaveable { mutableStateOf(0L) }
    var exerciseId by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ProgressionChange>?>(null) }

    NotificationPermission()
    BackHandler(enabled = page != Page.NONE || tab != Tab.TODAY) {
        if (page != Page.NONE) page = Page.NONE else tab = Tab.TODAY
    }

    val loaded = planLoaded
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val active = loaded.value
    val open = session
    val close = { page = Page.NONE }

    when {
        page == Page.WORKOUT && open != null -> WorkoutScreen(
            workout = active?.plan?.workout(open.workoutId),
            session = open,
            sets = sets,
            weights = weights,
            previous = previous,
            appState = appState,
            vm = vm,
            onBack = close,
            onFinished = { results = it; page = Page.NONE; tab = Tab.TODAY },
        )
        page == Page.SETTINGS -> SettingsScreen(profile, onSave = { vm.saveProfile(it) }, onBack = close) {
            HealthSettings(
                status = health.status,
                days = health.days,
                onConnect = { healthPermission.launch(vm.healthPermissions) },
                onManage = {
                    runCatching {
                        context.startActivity(android.content.Intent(androidx.health.connect.client.HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
                    }
                },
                onUpdate = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"),
                            ),
                        )
                    }
                },
            )
        }
        page == Page.RECOVERY -> RecoveryScreen(health.days, vm.today(), onBack = close)
        page == Page.PLAN_EDIT && active != null -> PlanEditScreen(active.plan, onSave = { vm.saveEditedPlan(it) }, onBack = close)
        page == Page.PLAN_VERSIONS -> PlanVersionsScreen(versions, onActivate = { vm.activateVersion(it) }, onBack = close)
        page == Page.EXERCISE -> ExerciseProgressScreen(
            progress = progress?.firstOrNull { it.exerciseId == exerciseId },
            name = exerciseLabel(exerciseId, names),
            onBack = close,
        )
        page == Page.SESSION -> {
            val s by remember(sessionId) { vm.session(sessionId) }.collectAsStateWithLifecycle(null)
            val detailSets by remember(sessionId) { vm.setsFor(sessionId) }.collectAsStateWithLifecycle(emptyList())
            SessionDetailScreen(
                session = s,
                sets = detailSets,
                plan = active?.plan,
                onBack = close,
                onUpdate = { vm.updateSet(it) },
                onDeleteSet = { vm.deleteSet(it) },
                onDeleteSession = { vm.deleteFinishedSession(sessionId); close() },
            )
        }
        else -> Scaffold(
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon(), contentDescription = null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
        ) { outer ->
            Box(Modifier.padding(outer).consumeWindowInsets(outer)) {
                when (tab) {
                    Tab.TODAY -> TodayScreen(
                        plan = active?.plan,
                        next = active?.plan?.upcomingWorkout(appState.nextWorkoutId),
                        session = open,
                        lastSession = lastSession,
                        weights = weights,
                        onStart = { vm.startWorkout(it); page = Page.WORKOUT },
                        onResume = { page = Page.WORKOUT },
                        onOpenPlan = { tab = Tab.PLAN },
                        onOpenSettings = { page = Page.SETTINGS },
                        recovery = health.days.takeIf { health.status == com.sorbos.fitness.health.HealthStatus.CONNECTED }
                            ?.let { com.sorbos.fitness.domain.Recovery.summary(it, vm.today()) },
                        onOpenRecovery = { page = Page.RECOVERY },
                    )
                    Tab.WEIGHT -> WeightScreen(
                        entries = weighIns,
                        profile = profile,
                        today = vm.today(),
                        onLog = { vm.logWeight(it) },
                        onDelete = { vm.deleteWeight(it) },
                        onOpenSettings = { page = Page.SETTINGS },
                    )
                    Tab.HISTORY -> HistoryScreen(finished) { sessionId = it; page = Page.SESSION }
                    Tab.PROGRESS -> ProgressScreen(
                        progress = progress,
                        sessionDates = sessionDates,
                        names = names,
                        today = vm.today(),
                        onOpen = { exerciseId = it; page = Page.EXERCISE },
                    )
                    Tab.PLAN -> PlanScreen(
                        active = active?.plan,
                        weights = weights,
                        vm = vm,
                        onEdit = { page = Page.PLAN_EDIT },
                        onHistory = { page = Page.PLAN_VERSIONS },
                    )
                }
            }
        }
    }

    results?.let { ResultsDialog(it) { results = null } }
}

private fun Tab.icon() = when (this) {
    Tab.TODAY -> Icons.Filled.Home
    Tab.WEIGHT -> Icons.Filled.Favorite
    Tab.HISTORY -> Icons.Filled.DateRange
    Tab.PROGRESS -> Icons.Filled.Star
    Tab.PLAN -> Icons.AutoMirrored.Filled.List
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
