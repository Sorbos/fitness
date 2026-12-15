package com.sorbos.fitness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sorbos.fitness.data.ExerciseState
import com.sorbos.fitness.data.Session
import com.sorbos.fitness.domain.Plan
import com.sorbos.fitness.domain.Workout
import com.sorbos.fitness.domain.load
import com.sorbos.fitness.domain.repRange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    plan: Plan?,
    next: Workout?,
    session: Session?,
    lastSession: Session?,
    weights: Map<String, ExerciseState>,
    onStart: (Workout) -> Unit,
    onResume: () -> Unit,
    onOpenPlan: () -> Unit,
    onOpenSettings: () -> Unit,
    recovery: com.sorbos.fitness.domain.RecoverySummary? = null,
    onOpenRecovery: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Fitness") },
                actions = { TextButton(onClick = onOpenSettings) { Text("Settings") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (plan == null || next == null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("No plan yet", style = MaterialTheme.typography.titleLarge)
                        Text("Get a plan from Claude with the fitness-coach skill and import it, or start with the starter plan.")
                        Button(onClick = onOpenPlan) { Text("Import a plan") }
                    }
                }
                return@Column
            }

            if (session != null) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("In progress: ${session.workoutName}", style = MaterialTheme.typography.titleLarge)
                        Button(onClick = onResume, modifier = Modifier.fillMaxWidth()) { Text("Resume") }
                    }
                }
            }

            recovery?.let { RecoveryCard(it, onOpenRecovery) }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Next up", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(next.name, style = MaterialTheme.typography.headlineMedium)
                    next.exercises.forEach { e ->
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(e.name, modifier = Modifier.weight(1f).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${e.sets}×${repRange(e)} · " + (weights[e.id]?.let { load(it.workingWeightKg) } ?: "set on first use"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Button(
                        onClick = { onStart(next) },
                        enabled = session == null,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text("Start ${next.name}", fontWeight = FontWeight.SemiBold) }
                }
            }

            val others = plan.rotation.filter { it.id != next.id }
            if (others.isNotEmpty() && session == null) {
                Text("Or do another workout", style = MaterialTheme.typography.labelLarge)
                others.forEach { w ->
                    OutlinedButton(onClick = { onStart(w) }, modifier = Modifier.fillMaxWidth()) { Text(w.name) }
                }
            }

            lastSession?.finishedAt?.let {
                Text(
                    "Last workout: ${lastSession.workoutName}, ${relativeDay(it)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
