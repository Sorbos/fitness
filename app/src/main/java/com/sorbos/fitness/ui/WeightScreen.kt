package com.sorbos.fitness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sorbos.fitness.data.Profile
import com.sorbos.fitness.domain.Progress
import com.sorbos.fitness.domain.WeighIn
import com.sorbos.fitness.domain.WeightTrend
import com.sorbos.fitness.domain.fmtNum
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

fun parseDecimal(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightScreen(
    entries: List<WeighIn>,
    profile: Profile,
    today: LocalDate,
    onLog: (Double) -> Unit,
    onDelete: (LocalDate) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val todays = entries.firstOrNull { it.date == today }
    var text by remember(todays) { mutableStateOf(todays?.kg?.let { fmtNum(it) }.orEmpty()) }
    val value = parseDecimal(text)?.takeIf { it in 20.0..400.0 }
    val focus = LocalFocusManager.current
    val trend = WeightTrend.compute(entries, today, profile.goalKg)

    Scaffold(topBar = { TopAppBar(title = { Text("Weight") }) }) { padding ->
        LazyColumn(
            Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (todays == null) "Today's weigh-in" else "Today: ${fmtNum(todays.kg)} kg", style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = text,
                                onValueChange = { text = it },
                                suffix = { Text("kg") },
                                singleLine = true,
                                isError = text.isNotBlank() && value == null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                            Button(onClick = { value?.let(onLog); focus.clearFocus() }, enabled = value != null) {
                                Text(if (todays == null) "Save" else "Update")
                            }
                        }
                        Text(
                            "Weigh in the same way each day, e.g. after waking up. Day-to-day swings are mostly water; the 7-day average is what counts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (entries.isNotEmpty()) item { WeightChartCard(entries, profile.goalKg, today) }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Trend", style = MaterialTheme.typography.titleMedium)
                        Text("7-day average: " + (trend.average7?.let { "%.1f kg".format(Locale.ROOT, it) } ?: "no weigh-ins this week"))
                        Text(
                            "Rate: " + (
                                trend.ratePerWeek?.let { "%+.2f kg/week".format(Locale.ROOT, it) }
                                    ?: "needs 5 weigh-ins over a week"
                                ) + (profile.targetRateKgPerWeek?.let { " (target −${fmtNum(it)})" } ?: ""),
                        )
                        if (profile.goalKg == null) {
                            TextButton(onClick = onOpenSettings, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                                Text("Set a goal weight in Settings")
                            }
                        } else {
                            Text(
                                "Goal: ${fmtNum(profile.goalKg)} kg" +
                                    (trend.weeksToGoal?.let { " · about ${Math.round(it)} weeks at this rate" } ?: ""),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            if (entries.isNotEmpty()) {
                item { Text("History", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp)) }
            }
            items(entries.sortedByDescending { it.date }, key = { it.date.toString() }) { e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.date.format(dayFormat), Modifier.weight(1f))
                    Text("${fmtNum(e.kg)} kg", Modifier.weight(0.6f))
                    Text(
                        WeightTrend.average7(entries, e.date)?.let { "avg %.1f".format(Locale.ROOT, it) }.orEmpty(),
                        Modifier.weight(0.6f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    IconButton(onClick = { onDelete(e.date) }) { Icon(Icons.Filled.Close, "Delete ${e.date}") }
                }
                HorizontalDivider()
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private enum class Range(val label: String, val days: Long?) { MONTH("30 days", 30), QUARTER("90 days", 90), ALL("All", null) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeightChartCard(entries: List<WeighIn>, goalKg: Double?, today: LocalDate) {
    var range by rememberSaveable { mutableStateOf(Range.QUARTER) }
    val palette = chartPalette()
    val sorted = entries.sortedBy { it.date }
    val from = range.days?.let { today.minusDays(it - 1) }
    val xRange = from?.let { it..today }
    val average = Progress.weightAverageLine(sorted)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Range.entries.forEach { r ->
                    FilterChip(selected = range == r, onClick = { range = r }, label = { Text(r.label) })
                }
            }
            TimeChart(
                series = listOf(
                    ChartSeries("Weigh-in", sorted.map { it.date to it.kg }, SeriesStyle.DOTS, palette.seriesSoft),
                    ChartSeries("7-day avg", average, SeriesStyle.LINE, palette.series, maxGapDays = 1),
                ),
                format = { "%.1f kg".format(Locale.ROOT, it) },
                description = "Bodyweight chart: ${sorted.size} weigh-ins" +
                    (average.lastOrNull()?.let { ", 7-day average now %.1f kg".format(Locale.ROOT, it.second) } ?: "") +
                    (goalKg?.let { ", goal ${fmtNum(it)} kg" } ?: ""),
                reference = goalKg?.let { ReferenceLine("Goal", it) },
                xRange = xRange,
                height = 220.dp,
            )
            ChartLegend(
                listOf(
                    "Weigh-in" to { DotKey(palette.seriesSoft) },
                    "7-day average" to { LineKey(palette.series) },
                ),
            )
        }
    }
}
