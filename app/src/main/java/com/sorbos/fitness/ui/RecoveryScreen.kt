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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sorbos.fitness.domain.DayHealth
import com.sorbos.fitness.domain.Recovery
import com.sorbos.fitness.domain.RecoverySummary
import com.sorbos.fitness.health.HealthStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val tipDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

private fun signedDiff(now: Number, usual: Number): String {
    val d = now.toDouble() - usual.toDouble()
    val r = d.roundToInt()
    return when {
        r > 0 -> "+$r"
        r < 0 -> "−${-r}"
        else -> "±0"
    }
}

/** "Last night" on the Today screen: the numbers, each next to its usual value. */
@Composable
fun RecoveryCard(summary: RecoverySummary, onOpen: () -> Unit) {
    val t = summary.today
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Last night", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                t.sleepMin?.let { Stat("Sleep", Recovery.hm(it), summary.sleepUsualMin?.let { u -> "usual ${Recovery.hm(u)}" }) }
                t.restingHr?.let { Stat("Resting HR", "$it", summary.restingHrUsual?.let { u -> "${signedDiff(it, u)} vs usual" }) }
                t.hrvMs?.let { Stat("HRV", "${it.roundToInt()} ms", summary.hrvUsual?.let { u -> "${signedDiff(it, u)} vs usual" }) }
            }
            summary.stepsYesterday?.let {
                Text(
                    "Steps yesterday: ${"%,d".format(Locale.ENGLISH, it)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, note: String?) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecoveryScreen(days: List<DayHealth>, today: LocalDate, onBack: () -> Unit) {
    val dates = (29L downTo 0L).map { today.minusDays(it) }
    val byDate = days.associateBy { it.date }
    val summary = Recovery.summary(days, today)
    val palette = chartPalette()
    fun line(pick: (DayHealth) -> Double?) = days.filter { it.date in dates.first()..today }.mapNotNull { d -> pick(d)?.let { d.date to it } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Recovery") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Last 30 days from your watch, through Health Connect. Tap a chart to read a day. " +
                        "\"Usual\" is the median of the 14 days before today.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            item {
                ChartCard("Sleep") {
                    ColumnChart(
                        values = dates.map { d -> byDate[d]?.sleepMin?.let { it / 60.0 } },
                        labels = dates.map { it.format(shortDate) },
                        tips = dates.map { it.format(tipDate) },
                        format = { Recovery.hm((it * 60).roundToInt()) },
                        showValues = false,
                        reference = summary?.sleepUsualMin?.let { ReferenceLine("Usual", it / 60.0) },
                        labelEvery = 7,
                        description = "Hours of sleep per night, last 30 days",
                        height = 160.dp,
                    )
                }
            }
            item {
                ChartCard("Resting heart rate") {
                    TimeChart(
                        series = listOf(ChartSeries("Resting HR", line { it.restingHr?.toDouble() }, SeriesStyle.LINE_AND_DOTS, palette.series, maxGapDays = 3)),
                        format = { "${it.roundToInt()} bpm" },
                        description = "Resting heart rate, last 30 days",
                        reference = summary?.restingHrUsual?.let { ReferenceLine("Usual", it.toDouble()) },
                        xRange = dates.first()..today,
                        height = 160.dp,
                        integerY = true,
                    )
                }
            }
            if (days.any { it.hrvMs != null }) {
                item {
                    ChartCard("HRV (overnight RMSSD)") {
                        TimeChart(
                            series = listOf(ChartSeries("HRV", line { it.hrvMs }, SeriesStyle.LINE_AND_DOTS, palette.series, maxGapDays = 3)),
                            format = { "${it.roundToInt()} ms" },
                            description = "Heart rate variability, last 30 days",
                            reference = summary?.hrvUsual?.let { ReferenceLine("Usual", it) },
                            xRange = dates.first()..today,
                            height = 160.dp,
                        )
                    }
                }
            }
            item {
                ChartCard("Steps") {
                    ColumnChart(
                        values = dates.map { d -> byDate[d]?.steps?.toDouble() },
                        labels = dates.map { it.format(shortDate) },
                        tips = dates.map { it.format(tipDate) + if (it == today) " (so far)" else "" },
                        format = { "%,d".format(Locale.ENGLISH, it.roundToInt()) },
                        showValues = false,
                        labelEvery = 7,
                        description = "Steps per day, last 30 days",
                        height = 140.dp,
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** The Health Connect part of Settings. */
@Composable
fun HealthSettings(status: HealthStatus?, days: List<DayHealth>, onConnect: () -> Unit, onManage: () -> Unit, onUpdate: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Health Connect", style = MaterialTheme.typography.titleMedium)
            Text(
                "Reads sleep, resting heart rate, HRV and steps that your watch app shares with Health Connect. " +
                    "Read only, on this phone; it's added to the context you copy for Claude.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (status) {
                null -> Text("Checking…")
                HealthStatus.UNAVAILABLE -> Text("Health Connect isn't available on this phone.")
                HealthStatus.NEEDS_UPDATE -> {
                    Text("Health Connect needs an update first.")
                    Button(onClick = onUpdate) { Text("Update Health Connect") }
                }
                HealthStatus.NOT_CONNECTED -> Button(onClick = onConnect) { Text("Connect") }
                HealthStatus.CONNECTED -> {
                    val recent = days.filter { it.date.isAfter(LocalDate.now().minusDays(14)) }
                    fun has(pick: (DayHealth) -> Any?) = if (recent.any { pick(it) != null }) "✓" else "—"
                    Text("Connected. Last 14 days: sleep ${has { it.sleepMin }} · resting HR ${has { it.restingHr }} · HRV ${has { it.hrvMs }} · steps ${has { it.steps }}")
                    if (recent.isEmpty()) {
                        Text(
                            "No data yet. In the Garmin Connect app, check that Health Connect sharing is on, then open this app again.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = onConnect) { Text("Permissions") }
                        OutlinedButton(onClick = onManage) { Text("Open Health Connect") }
                    }
                }
            }
        }
    }
}
