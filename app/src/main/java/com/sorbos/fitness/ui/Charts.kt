package com.sorbos.fitness.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * Small hand-drawn charts. Marks follow one spec: 2dp lines, ≥4dp-radius dots with a
 * 2dp ring in the card colour, hairline solid gridlines, dashed reference lines in the
 * secondary text colour, text always in text colours (never the series colour).
 * Touch or drag a line chart to read exact values.
 */

private val axisDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val tipDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

data class ChartPalette(
    /** Series slot 1 (blue). */
    val series: Color,
    /** A lighter step of the same blue, for de-emphasised marks such as raw daily values. */
    val seriesSoft: Color,
    val grid: Color,
    val text: Color,
    /** The colour the chart sits on: dot rings use it. */
    val surface: Color,
    val tipBackground: Color,
    val tipText: Color,
)

@Composable
fun chartPalette(): ChartPalette {
    val cs = MaterialTheme.colorScheme
    // Charts sit in filled Cards.
    val surface = cs.surfaceContainerHighest
    val dark = surface.luminance() < 0.5f
    return ChartPalette(
        series = if (dark) Color(0xFF338CED) else Color(0xFF257DE0),
        seriesSoft = if (dark) Color(0xFF1B64BE) else Color(0xFF84B9F3),
        grid = cs.outlineVariant,
        text = cs.onSurfaceVariant,
        surface = surface,
        tipBackground = cs.inverseSurface,
        tipText = cs.inverseOnSurface,
    )
}

enum class SeriesStyle { LINE, DOTS, LINE_AND_DOTS }

data class ChartSeries(
    val name: String,
    /** Sorted by date. */
    val points: List<Pair<LocalDate, Double>>,
    val style: SeriesStyle,
    val color: Color,
    /** Points drawn with an extra outer ring (personal records). */
    val highlighted: Set<LocalDate> = emptySet(),
    /** Label for highlighted points; only the latest one is labelled on the chart. */
    val highlightLabel: String = "PR",
    /** Break the line where consecutive points are further apart than this many days. */
    val maxGapDays: Long? = null,
)

data class ReferenceLine(val label: String, val value: Double)

/** Rounded tick values covering [min]..[max], about [target] intervals. */
fun niceTicks(min: Double, max: Double, target: Int = 4, minStep: Double = 0.0): List<Double> {
    var lo = min
    var hi = max
    if (hi - lo < 1e-9) {
        lo -= 1.0
        hi += 1.0
    }
    val raw = (hi - lo) / target
    val mag = 10.0.pow(floor(log10(raw)))
    val step = when (raw / mag) {
        in 0.0..1.0 -> 1.0
        in 1.0..2.0 -> 2.0
        in 2.0..2.5 -> 2.5
        in 2.5..5.0 -> 5.0
        else -> 10.0
    }.times(mag).coerceAtLeast(minStep).let { if (minStep >= 1.0) ceil(it) else it }
    val start = floor(lo / step + 1e-9) * step
    val end = ceil(hi / step - 1e-9) * step
    val n = ((end - start) / step).roundToInt()
    return (0..n).map { start + it * step }
}

fun tickLabel(v: Double): String =
    if (abs(v - v.roundToInt()) < 1e-6) v.roundToInt().toString() else "%.1f".format(Locale.ROOT, v)

@Composable
fun ChartLegend(items: List<Pair<String, @Composable () -> Unit>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (label, key) ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                key()
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun LineKey(color: Color) = Canvas(Modifier.size(width = 16.dp, height = 10.dp)) {
    drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), StrokeCap.Round)
}

@Composable
fun DotKey(color: Color, ringed: Boolean = false) = Canvas(Modifier.size(14.dp)) {
    drawCircle(color, 4.dp.toPx())
    if (ringed) drawCircle(color, 6.5.dp.toPx(), style = Stroke(1.5.dp.toPx()))
}

@Composable
fun TimeChart(
    series: List<ChartSeries>,
    format: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
    reference: ReferenceLine? = null,
    xRange: ClosedRange<LocalDate>? = null,
    height: Dp = 200.dp,
    /** Whole-number ticks only (counts such as reps). */
    integerY: Boolean = false,
) {
    val palette = chartPalette()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = palette.text)
    val tipStyle = MaterialTheme.typography.labelMedium.copy(color = palette.tipText)
    val visible = series.map { s -> s.copy(points = s.points.filter { xRange == null || it.first in xRange }) }
    val all = visible.flatMap { it.points }
    if (all.isEmpty()) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("Nothing logged in this range yet.", color = palette.text, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    var start = xRange?.start ?: all.minOf { it.first }
    var end = xRange?.endInclusive ?: all.maxOf { it.first }
    if (start == end) {
        start = start.minusDays(3)
        end = end.plusDays(3)
    }
    val days = ChronoUnit.DAYS.between(start, end).toFloat()
    val ticks = niceTicks(
        (all.map { it.second } + listOfNotNull(reference?.value)).min(),
        (all.map { it.second } + listOfNotNull(reference?.value)).max(),
        minStep = if (integerY) 1.0 else 0.0,
    )
    val yMin = ticks.first()
    val yMax = ticks.last()
    val dates = all.map { it.first }.distinct().sorted()
    var selected by remember(series, xRange) { mutableStateOf<LocalDate?>(null) }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description }
            .pointerInput(dates, start, end) {
                val plotLeft = gutter(measurer, ticks, labelStyle).toFloat()
                fun pick(x: Float) {
                    val frac = ((x - plotLeft) / (size.width - plotLeft)).coerceIn(0f, 1f)
                    val day = start.plusDays((frac * days).roundToInt().toLong())
                    selected = dates.minBy { abs(ChronoUnit.DAYS.between(it, day)) }
                }
                detectTapGestures { pick(it.x) }
            }
            .pointerInput(dates, start, end) {
                val plotLeft = gutter(measurer, ticks, labelStyle).toFloat()
                fun pick(x: Float) {
                    val frac = ((x - plotLeft) / (size.width - plotLeft)).coerceIn(0f, 1f)
                    val day = start.plusDays((frac * days).roundToInt().toLong())
                    selected = dates.minBy { abs(ChronoUnit.DAYS.between(it, day)) }
                }
                detectHorizontalDragGestures(onDragStart = { pick(it.x) }) { change, _ -> pick(change.position.x); change.consume() }
            },
    ) {
        val left = gutter(measurer, ticks, labelStyle).toFloat()
        // Room above the top gridline for a "PR" label on a point that sits on it.
        val top = (if (visible.any { it.highlighted.isNotEmpty() }) 26.dp else 14.dp).toPx()
        val bottom = size.height - 20.dp.toPx()
        val right = size.width - 6.dp.toPx()
        fun x(d: LocalDate) = left + (right - left) * (ChronoUnit.DAYS.between(start, d) / days)
        fun y(v: Double) = bottom - (bottom - top) * ((v - yMin) / (yMax - yMin)).toFloat()

        // Gridlines and y labels.
        ticks.forEach { t ->
            drawLine(palette.grid, Offset(left, y(t)), Offset(right, y(t)), 1f)
            val l = measurer.measure(tickLabel(t), labelStyle)
            drawText(l, topLeft = Offset(left - l.size.width - 6.dp.toPx(), y(t) - l.size.height / 2))
        }
        // X labels: four evenly spaced dates.
        (0..3).forEach { i ->
            val d = start.plusDays((days * i / 3).roundToInt().toLong())
            val l = measurer.measure(d.format(axisDate), labelStyle)
            val cx = x(d).coerceIn(left + l.size.width / 2, right - l.size.width / 2)
            drawText(l, topLeft = Offset(cx - l.size.width / 2, bottom + 4.dp.toPx()))
        }
        // Reference line: dashed, full width, named with its value.
        reference?.let { r ->
            val ry = y(r.value)
            drawLine(
                palette.text, Offset(left, ry), Offset(right, ry), 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
            )
            val l = measurer.measure("${r.label} ${format(r.value)}", labelStyle)
            val above = ry - l.size.height - 2.dp.toPx() >= 0f
            backedText(l, Offset(left + 4.dp.toPx(), if (above) ry - l.size.height - 2.dp.toPx() else ry + 2.dp.toPx()), palette.surface)
        }
        // Series: lines first, then dots on top.
        visible.forEach { s ->
            if (s.style == SeriesStyle.DOTS || s.points.size < 2) return@forEach
            val path = Path()
            s.points.forEachIndexed { i, (d, v) ->
                val gap = i > 0 && s.maxGapDays != null && ChronoUnit.DAYS.between(s.points[i - 1].first, d) > s.maxGapDays
                if (i == 0 || gap) path.moveTo(x(d), y(v)) else path.lineTo(x(d), y(v))
            }
            drawPath(path, s.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        visible.forEach { s ->
            if (s.style == SeriesStyle.LINE) return@forEach
            val r = (if (s.style == SeriesStyle.DOTS) 3.dp else 4.dp).toPx()
            s.points.forEach { (d, v) ->
                val c = Offset(x(d), y(v))
                if (s.style != SeriesStyle.DOTS) drawCircle(palette.surface, r + 2.dp.toPx(), c)
                drawCircle(s.color, r, c)
                if (d in s.highlighted) drawCircle(s.color, r + 3.5.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
            }
            s.points.lastOrNull { it.first in s.highlighted }?.let { (d, v) ->
                val l = measurer.measure(s.highlightLabel, labelStyle)
                val cx = x(d).coerceIn(left + l.size.width / 2, right - l.size.width / 2)
                val ly = (y(v) - r - 6.dp.toPx() - l.size.height).coerceAtLeast(0f)
                drawText(l, topLeft = Offset(cx - l.size.width / 2, ly))
            }
        }
        // Lone line points (a line needs two) still show as dots.
        visible.filter { it.style == SeriesStyle.LINE && it.points.size == 1 }.forEach { s ->
            val (d, v) = s.points.single()
            drawCircle(s.color, 4.dp.toPx(), Offset(x(d), y(v)))
        }

        selected?.let { d -> drawTip(measurer, d, visible, format, tipStyle, palette, x(d), top, bottom, left, right) }
    }
}

/** Text on a rounded patch of the card colour, so it stays readable over marks (reference-line labels). */
private fun DrawScope.backedText(l: TextLayoutResult, at: Offset, surface: Color) {
    val pad = 3.dp.toPx()
    drawRoundRect(
        surface.copy(alpha = 0.9f),
        Offset(at.x - pad, at.y),
        Size(l.size.width + pad * 2, l.size.height.toFloat()),
        CornerRadius(4.dp.toPx()),
    )
    drawText(l, topLeft = at)
}

private fun androidx.compose.ui.unit.Density.gutter(measurer: TextMeasurer, ticks: List<Double>, style: TextStyle): Int =
    ticks.maxOf { measurer.measure(tickLabel(it), style).size.width } + 10.dp.roundToPx()

private fun DrawScope.drawTip(
    measurer: TextMeasurer,
    day: LocalDate,
    series: List<ChartSeries>,
    format: (Double) -> String,
    style: TextStyle,
    palette: ChartPalette,
    cx: Float,
    top: Float,
    bottom: Float,
    left: Float,
    right: Float,
) {
    drawLine(palette.text, Offset(cx, top), Offset(cx, bottom), 1f)
    val lines = buildList {
        add(day.format(tipDate))
        series.forEach { s ->
            s.points.firstOrNull { it.first == day }?.let { (_, v) ->
                add("${s.name}: ${format(v)}" + if (day in s.highlighted) " · ${s.highlightLabel}" else "")
            }
        }
    }
    val layouts: List<TextLayoutResult> = lines.map { measurer.measure(it, style) }
    val pad = 8.dp.toPx()
    val w = layouts.maxOf { it.size.width } + pad * 2
    val h = layouts.sumOf { it.size.height } + pad * 2
    val boxLeft = if (cx + 8.dp.toPx() + w <= right) cx + 8.dp.toPx() else max(left, cx - 8.dp.toPx() - w)
    drawRoundRect(palette.tipBackground, Offset(boxLeft, top), Size(w, h), CornerRadius(6.dp.toPx()))
    var ty = top + pad
    layouts.forEach {
        drawText(it, topLeft = Offset(boxLeft + pad, ty))
        ty += it.size.height
    }
}

/**
 * Columns from one baseline. With [showValues] each non-empty cap carries its value;
 * otherwise tap a column to read it. [labels] go under every [labelEvery]th column
 * (counted from the newest), [tips] are the tooltip titles.
 */
@Composable
fun ColumnChart(
    values: List<Double?>,
    labels: List<String>,
    description: String,
    modifier: Modifier = Modifier,
    format: (Double) -> String = { tickLabel(it) },
    showValues: Boolean = true,
    tips: List<String> = labels,
    reference: ReferenceLine? = null,
    labelEvery: Int = 3,
    height: Dp = 140.dp,
) {
    val palette = chartPalette()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = palette.text)
    val tipStyle = MaterialTheme.typography.labelMedium.copy(color = palette.tipText)
    val maxV = maxOf(values.filterNotNull().maxOrNull() ?: 0.0, reference?.value ?: 0.0).takeIf { it > 0 } ?: 1.0
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description }
            .pointerInput(values) {
                if (!showValues) {
                    detectTapGestures { p ->
                        val i = (p.x / (size.width.toFloat() / values.size)).toInt().coerceIn(0, values.size - 1)
                        selected = i.takeIf { values[it] != null }
                    }
                }
            },
    ) {
        val top = 18.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        val band = size.width / values.size
        val w = minOf(24.dp.toPx(), band * 0.6f)
        val r = minOf(4.dp.toPx(), w / 2)
        fun y(v: Double) = bottom - (bottom - top) * (v / maxV).toFloat()
        drawLine(palette.grid, Offset(0f, bottom), Offset(size.width, bottom), 1f)
        values.forEachIndexed { i, v ->
            val cx = band * i + band / 2
            if (v != null && v > 0) {
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = cx - w / 2, top = y(v), right = cx + w / 2, bottom = bottom,
                            topLeftCornerRadius = CornerRadius(r), topRightCornerRadius = CornerRadius(r),
                        ),
                    )
                }
                drawPath(path, if (selected == null || selected == i) palette.series else palette.seriesSoft)
                if (showValues) {
                    val l = measurer.measure(format(v), labelStyle)
                    drawText(l, topLeft = Offset(cx - l.size.width / 2, y(v) - l.size.height - 2.dp.toPx()))
                }
            }
            if ((values.size - 1 - i) % labelEvery == 0) {
                val l = measurer.measure(labels[i], labelStyle)
                val lx = (cx - l.size.width / 2).coerceIn(0f, size.width - l.size.width)
                drawText(l, topLeft = Offset(lx, bottom + 4.dp.toPx()))
            }
        }
        reference?.let { ref ->
            val ry = y(ref.value)
            drawLine(
                palette.text, Offset(0f, ry), Offset(size.width, ry), 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
            )
            val l = measurer.measure("${ref.label} ${format(ref.value)}", labelStyle)
            backedText(l, Offset(4.dp.toPx(), (ry - l.size.height - 2.dp.toPx()).coerceAtLeast(0f)), palette.surface)
        }
        selected?.let { i ->
            val v = values[i] ?: return@let
            val layouts = listOf(tips[i], format(v)).map { measurer.measure(it, tipStyle) }
            val pad = 8.dp.toPx()
            val tw = layouts.maxOf { it.size.width } + pad * 2
            val th = layouts.sumOf { it.size.height } + pad * 2
            val cx = band * i + band / 2
            val left = (cx - tw / 2).coerceIn(0f, size.width - tw)
            drawRoundRect(palette.tipBackground, Offset(left, 0f), Size(tw, th), CornerRadius(6.dp.toPx()))
            var ty = pad
            layouts.forEach {
                drawText(it, topLeft = Offset(left + pad, ty))
                ty += it.size.height
            }
        }
    }
}
