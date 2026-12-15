package com.sorbos.fitness.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** A sleep session as Health Connect stores it; [awake] are the stages spent awake or out of bed. */
data class SleepSpan(val start: Instant, val end: Instant, val awake: List<Pair<Instant, Instant>> = emptyList())

/** One day of recovery data. Any field is null when the watch sent nothing for that day. */
data class DayHealth(
    val date: LocalDate,
    /** Minutes asleep in sessions that ended on this day (the night before it). */
    val sleepMin: Int? = null,
    val restingHr: Int? = null,
    val hrvMs: Double? = null,
    val steps: Long? = null,
) {
    val isEmpty get() = sleepMin == null && restingHr == null && hrvMs == null && steps == null
}

/** Today's values next to the usual ones (median of the 14 days before). */
data class RecoverySummary(
    val today: DayHealth,
    val sleepUsualMin: Int?,
    val restingHrUsual: Int?,
    val hrvUsual: Double?,
    /** Yesterday's steps: today's are still counting. */
    val stepsYesterday: Long?,
)

object Recovery {
    /** Minutes asleep per wake-up day; awake stages are subtracted, naps count toward the day they end on. */
    fun sleepByDay(spans: List<SleepSpan>, zone: ZoneId): Map<LocalDate, Int> =
        distinctSleep(spans).groupBy { it.end.atZone(zone).toLocalDate() }.mapValues { (_, list) ->
            list.sumOf { s ->
                val total = Duration.between(s.start, s.end).toMinutes()
                val awake = s.awake.sumOf { (a, b) -> Duration.between(a, b).toMinutes() }
                (total - awake).coerceAtLeast(0)
            }.toInt()
        }

    /**
     * The same night can arrive from two apps (the watch and the phone, say). Keep the
     * longest session and drop any other that overlaps a kept one.
     */
    fun distinctSleep(spans: List<SleepSpan>): List<SleepSpan> {
        val kept = mutableListOf<SleepSpan>()
        spans.sortedByDescending { Duration.between(it.start, it.end) }.forEach { s ->
            if (kept.none { it.start < s.end && s.start < it.end }) kept += s
        }
        return kept.sortedBy { it.start }
    }

    /** Combines per-type daily values into one row per day, oldest first, leaving out days with nothing. */
    fun combine(
        sleep: Map<LocalDate, Int>,
        restingHr: Map<LocalDate, Int>,
        hrv: Map<LocalDate, Double>,
        steps: Map<LocalDate, Long>,
    ): List<DayHealth> =
        (sleep.keys + restingHr.keys + hrv.keys + steps.keys).toSortedSet().map { d ->
            DayHealth(d, sleep[d], restingHr[d], hrv[d], steps[d]?.takeIf { it > 0 })
        }.filterNot { it.isEmpty }

    fun summary(days: List<DayHealth>, today: LocalDate): RecoverySummary? {
        val byDate = days.associateBy { it.date }
        val todays = byDate[today] ?: DayHealth(today)
        val before = days.filter { it.date.isBefore(today) && it.date >= today.minusDays(14) }
        val s = RecoverySummary(
            today = todays,
            sleepUsualMin = median(before.mapNotNull { it.sleepMin?.toDouble() })?.roundToInt(),
            restingHrUsual = median(before.mapNotNull { it.restingHr?.toDouble() })?.roundToInt(),
            hrvUsual = median(before.mapNotNull { it.hrvMs }),
            stepsYesterday = byDate[today.minusDays(1)]?.steps,
        )
        return if (todays.isEmpty && s.stepsYesterday == null) null else s
    }

    fun median(xs: List<Double>): Double? {
        if (xs.size < 3) return null
        val s = xs.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    fun hm(minutes: Int): String = "${minutes / 60} h ${"%02d".format(Locale.ROOT, minutes % 60)}"
}
