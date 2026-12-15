package com.sorbos.fitness.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class WeighIn(val date: LocalDate, val kg: Double)

data class Trend(
    /** Mean of the weigh-ins in the 7 days ending on [today], if any. */
    val average7: Double?,
    /** kg per week from a linear fit over the last 14 days (negative = losing). */
    val ratePerWeek: Double?,
    /** Weeks until the 7-day average reaches the goal at the current rate, if heading there. */
    val weeksToGoal: Double?,
)

object WeightTrend {
    /** 7-day average ending on [day] (inclusive), or null with no weigh-ins in that window. */
    fun average7(entries: List<WeighIn>, day: LocalDate): Double? {
        val window = entries.filter { !it.date.isAfter(day) && it.date.isAfter(day.minusDays(7)) }
        return if (window.isEmpty()) null else window.sumOf { it.kg } / window.size
    }

    /**
     * Slope of a least-squares line through the last 14 days of weigh-ins, in kg/week.
     * Needs at least 5 weigh-ins spanning at least 7 days, else null.
     */
    fun ratePerWeek(entries: List<WeighIn>, today: LocalDate): Double? {
        val window = entries.filter { !it.date.isAfter(today) && it.date.isAfter(today.minusDays(14)) }
        if (window.size < 5) return null
        val xs = window.map { ChronoUnit.DAYS.between(today, it.date).toDouble() }
        if (xs.max() - xs.min() < 7) return null
        val ys = window.map { it.kg }
        val mx = xs.average()
        val my = ys.average()
        val sxx = xs.sumOf { (it - mx) * (it - mx) }
        val sxy = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) }
        return sxy / sxx * 7
    }

    fun compute(entries: List<WeighIn>, today: LocalDate, goalKg: Double?): Trend {
        val avg = average7(entries, today)
        val rate = ratePerWeek(entries, today)
        val weeks = if (avg != null && rate != null && goalKg != null && rate != 0.0) {
            val remaining = goalKg - avg
            // Only meaningful when moving toward the goal.
            if (remaining == 0.0) 0.0 else (remaining / rate).takeIf { it > 0 }
        } else {
            null
        }
        return Trend(avg, rate, weeks)
    }
}
