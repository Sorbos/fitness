package com.sorbos.fitness.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** One logged set from a finished session, with the day that session happened. */
data class DatedSet(
    val sessionId: Long,
    val date: LocalDate,
    val exerciseId: String,
    val weightKg: Double,
    val reps: Int,
    val rir: Int,
)

/** An exercise's result in one session. */
data class SessionBest(
    val sessionId: Long,
    val date: LocalDate,
    /** The set that gives [value]. */
    val bestWeight: Double,
    val bestReps: Int,
    val bestRir: Int,
    /** Estimated 1RM (kg), or best reps for a bodyweight exercise. */
    val value: Double,
    /** Heaviest weight used in the session. */
    val topWeight: Double,
    /** Beats every earlier session. The first session is not a PR: there is nothing to beat. */
    val isPr: Boolean,
)

data class ExerciseProgress(
    val exerciseId: String,
    /** Logged without weight every time: progress is measured in reps, not kg. */
    val bodyweight: Boolean,
    /** Oldest first. */
    val sessions: List<SessionBest>,
) {
    val latest: SessionBest get() = sessions.last()
    val best: SessionBest get() = sessions.maxBy { it.value }
    val prCount: Int get() = sessions.count { it.isPr }
}

data class WeekCount(val weekStart: LocalDate, val sessions: Int)

object Progress {
    /** Epley estimate; a single rep is the weight itself. */
    fun e1rm(weight: Double, reps: Int): Double =
        if (reps <= 1) weight else weight * (1 + reps / 30.0)

    /** Per-exercise history, ordered by most recently trained first. */
    fun byExercise(sets: List<DatedSet>): List<ExerciseProgress> =
        sets.groupBy { it.exerciseId }
            .map { (id, list) -> exercise(id, list) }
            .filter { it.sessions.isNotEmpty() }
            .sortedWith(compareByDescending<ExerciseProgress> { it.latest.date }.thenBy { it.exerciseId })

    fun exercise(id: String, sets: List<DatedSet>): ExerciseProgress {
        val bodyweight = sets.all { it.weightKg == 0.0 }
        val sessions = sets.groupBy { it.sessionId }.values
            .sortedWith(compareBy({ it.first().date }, { it.first().sessionId }))
            .mapNotNull { s ->
                val counted = if (bodyweight) s else s.filter { it.weightKg > 0 }
                if (counted.isEmpty()) return@mapNotNull null
                fun score(x: DatedSet) = if (bodyweight) x.reps.toDouble() else e1rm(x.weightKg, x.reps)
                val best = counted.maxWith(compareBy<DatedSet> { score(it) }.thenBy { it.weightKg })
                SessionBest(
                    sessionId = best.sessionId,
                    date = best.date,
                    bestWeight = best.weightKg,
                    bestReps = best.reps,
                    bestRir = best.rir,
                    value = score(best),
                    topWeight = s.maxOf { it.weightKg },
                    isPr = false,
                )
            }
        var record = Double.NEGATIVE_INFINITY
        val marked = sessions.mapIndexed { i, b ->
            // Round so that float noise never makes a tie look like a record.
            val v = Math.round(b.value * 10) / 10.0
            val pr = i > 0 && v > record
            if (v > record) record = v
            b.copy(isPr = pr)
        }
        return ExerciseProgress(id, bodyweight, marked)
    }

    /** Sessions per Monday-start week, oldest first, for the [weeks] weeks ending with the current one. */
    fun sessionsPerWeek(dates: List<LocalDate>, today: LocalDate, weeks: Int = 12): List<WeekCount> {
        val thisWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val counts = dates.groupingBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.eachCount()
        return (weeks - 1 downTo 0).map { back ->
            val start = thisWeek.minusWeeks(back.toLong())
            WeekCount(start, counts[start] ?: 0)
        }
    }

    /** The 7-day average for every day from the first weigh-in to the last, skipping days with no data in their window. */
    fun weightAverageLine(entries: List<WeighIn>): List<Pair<LocalDate, Double>> {
        if (entries.isEmpty()) return emptyList()
        val first = entries.minOf { it.date }
        val last = entries.maxOf { it.date }
        return (0..ChronoUnit.DAYS.between(first, last)).mapNotNull { d ->
            val day = first.plusDays(d)
            WeightTrend.average7(entries, day)?.let { day to it }
        }
    }
}
