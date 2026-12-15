package com.sorbos.fitness.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sorbos.fitness.domain.ExerciseProgress
import com.sorbos.fitness.domain.Progress
import com.sorbos.fitness.domain.SessionBest
import com.sorbos.fitness.domain.fmtNum
import com.sorbos.fitness.domain.kg
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val weekLabel = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val rowDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** "kebab-id" → "Kebab id", for exercises no stored plan names. */
fun exerciseLabel(id: String, names: Map<String, String>): String =
    names[id] ?: id.replace('-', ' ').replaceFirstChar { it.uppercase() }

fun metricName(p: ExerciseProgress) = if (p.bodyweight) "Best reps" else "Est. 1RM"

fun metricValue(p: ExerciseProgress, v: Double): String =
    if (p.bodyweight) "${v.toInt()} reps" else kg(Math.round(v * 10) / 10.0)

fun bestSet(b: SessionBest, bodyweight: Boolean): String =
    (if (bodyweight || b.bestWeight == 0.0) "BW" else kg(b.bestWeight)) + " × ${b.bestReps} @${b.bestRir}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    progress: List<ExerciseProgress>?,
    sessionDates: List<LocalDate>,
    names: Map<String, String>,
    today: LocalDate,
    onOpen: (String) -> Unit,
) {
    Scaffold(topBar = { TopAppBar(title = { Text("Progress") }) }) { padding ->
        LazyColumn(
            Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val weeks = Progress.sessionsPerWeek(sessionDates, today)
                Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Workouts per week", style = MaterialTheme.typography.titleMedium)
                        val recent = weeks.takeLast(4).sumOf { it.sessions }
                        Text(
                            "Last 4 weeks: $recent workouts (%.1f a week)".format(Locale.ROOT, recent / 4.0),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ColumnChart(
                            values = weeks.map { it.sessions.toDouble() },
                            labels = weeks.map { it.weekStart.format(weekLabel) },
                            description = "Workouts per week, last 12 weeks: " + weeks.joinToString { "${it.sessions}" },
                        )
                    }
                }
            }
            if (progress != null && progress.isEmpty()) {
                item {
                    Text(
                        "Finish a workout and each exercise gets a chart here.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!progress.isNullOrEmpty()) {
                item { Text("Exercises", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp)) }
            }
            items(progress.orEmpty(), key = { it.exerciseId }) { p ->
                ExerciseRow(p, exerciseLabel(p.exerciseId, names)) { onOpen(p.exerciseId) }
                HorizontalDivider()
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ExerciseRow(p: ExerciseProgress, name: String, onClick: () -> Unit) {
    val first = p.sessions.first().value
    val change = p.latest.value - first
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${metricName(p)} ${metricValue(p, p.latest.value)} · ${p.sessions.size} sessions" +
                    if (p.prCount > 0) " · ${p.prCount} PR" + (if (p.prCount > 1) "s" else "") else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (p.sessions.size > 1) {
            Text(
                (if (change >= 0) "+" else "−") +
                    if (p.bodyweight) "${abs(change).toInt()} reps" else kg(Math.round(abs(change) * 10) / 10.0),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun abs(v: Double) = kotlin.math.abs(v)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseProgressScreen(progress: ExerciseProgress?, name: String, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        if (progress == null) {
            Text("No finished sessions for this exercise.", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        val palette = chartPalette()
        val prs = progress.sessions.filter { it.isPr }.map { it.date }.toSet()
        LazyColumn(
            Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(metricName(progress), style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Best ${metricValue(progress, progress.best.value)} on ${progress.best.date.format(rowDate)}" +
                                if (progress.bodyweight) "" else " · from the best set, Epley formula",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TimeChart(
                            series = listOf(
                                ChartSeries(
                                    metricName(progress),
                                    progress.sessions.map { it.date to it.value },
                                    SeriesStyle.LINE_AND_DOTS,
                                    palette.series,
                                    highlighted = prs,
                                ),
                            ),
                            format = { metricValue(progress, it) },
                            integerY = progress.bodyweight,
                            description = "${metricName(progress)} over ${progress.sessions.size} sessions, " +
                                "latest ${metricValue(progress, progress.latest.value)}, ${prs.size} personal records",
                        )
                        if (prs.isNotEmpty()) {
                            ChartLegend(listOf("Session" to { DotKey(palette.series) }, "Personal record" to { DotKey(palette.series, ringed = true) }))
                        }
                    }
                }
            }
            if (!progress.bodyweight) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Top weight", style = MaterialTheme.typography.titleMedium)
                            TimeChart(
                                series = listOf(
                                    ChartSeries("Top weight", progress.sessions.map { it.date to it.topWeight }, SeriesStyle.LINE_AND_DOTS, palette.series),
                                ),
                                format = { kg(it) },
                                description = "Heaviest weight per session, latest ${kg(progress.latest.topWeight)}",
                                height = 160.dp,
                            )
                        }
                    }
                }
            }
            item { Text("Sessions", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp)) }
            items(progress.sessions.reversed(), key = { it.sessionId }) { b ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(b.date.format(rowDate), Modifier.weight(1f))
                    Text(bestSet(b, progress.bodyweight), Modifier.weight(1f))
                    Text(
                        (if (progress.bodyweight) "" else fmtNum(Math.round(b.value * 10) / 10.0)) + if (b.isPr) "  PR" else "",
                        Modifier.weight(0.6f),
                        fontWeight = if (b.isPr) FontWeight.SemiBold else null,
                    )
                }
                HorizontalDivider()
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
