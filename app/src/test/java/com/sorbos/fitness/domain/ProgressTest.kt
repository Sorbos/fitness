package com.sorbos.fitness.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProgressTest {
    private val d0 = LocalDate.of(2026, 11, 2) // a Monday

    private fun set(session: Long, day: Long, w: Double, reps: Int, ex: String = "bench-press") =
        DatedSet(session, d0.plusDays(day), ex, w, reps, 2)

    @Test fun `epley estimate`() {
        assertEquals(80.0, Progress.e1rm(60.0, 10), 1e-9)
        assertEquals(100.0, Progress.e1rm(100.0, 1), 1e-9)
    }

    @Test fun `best set per session and PRs only when beaten`() {
        val p = Progress.exercise(
            "bench-press",
            listOf(
                set(1, 0, 60.0, 8), set(1, 0, 60.0, 7), // 76
                set(2, 3, 60.0, 10), set(2, 3, 60.0, 9), // 80: PR
                set(3, 7, 62.5, 6), // 75
                set(4, 10, 64.0, 7), // 78.9: not a PR
                set(5, 14, 64.0, 10), // 85.3: PR
                set(6, 17, 60.0, 10), // 80 ties an old best: not a PR
            ),
        )
        assertFalse(p.bodyweight)
        assertEquals(listOf(76.0, 80.0, 75.0, 78.93, 85.33, 80.0), p.sessions.map { Math.round(it.value * 100) / 100.0 })
        assertEquals(listOf(false, true, false, false, true, false), p.sessions.map { it.isPr })
        assertEquals(2, p.prCount)
        assertEquals(10, p.sessions[1].bestReps)
        assertEquals(64.0, p.best.bestWeight, 1e-9)
    }

    @Test fun `a repeated equal best is not a PR`() {
        val p = Progress.exercise("x", listOf(set(1, 0, 50.0, 10), set(2, 2, 50.0, 10)))
        assertEquals(listOf(false, false), p.sessions.map { it.isPr })
    }

    @Test fun `bodyweight exercise tracks reps`() {
        val p = Progress.exercise("pull-up", listOf(set(1, 0, 0.0, 6, "pull-up"), set(2, 3, 0.0, 8, "pull-up")))
        assertTrue(p.bodyweight)
        assertEquals(listOf(6.0, 8.0), p.sessions.map { it.value })
        assertTrue(p.sessions[1].isPr)
    }

    @Test fun `once weight is added, bodyweight sets stop counting`() {
        val p = Progress.exercise("pull-up", listOf(set(1, 0, 0.0, 10, "pull-up"), set(2, 3, 5.0, 6, "pull-up")))
        assertFalse(p.bodyweight)
        assertEquals(1, p.sessions.size)
        assertEquals(5.0, p.sessions.single().topWeight, 1e-9)
    }

    @Test fun `exercises ordered by most recent session`() {
        val list = Progress.byExercise(listOf(set(1, 0, 60.0, 8), set(2, 5, 100.0, 10, "leg-press")))
        assertEquals(listOf("leg-press", "bench-press"), list.map { it.exerciseId })
    }

    @Test fun `sessions per week fills empty weeks`() {
        val today = d0.plusDays(16) // Wednesday of the third week
        val weeks = Progress.sessionsPerWeek(listOf(d0, d0.plusDays(2), d0.plusDays(15)), today, weeks = 4)
        assertEquals(listOf(d0.minusWeeks(1), d0, d0.plusWeeks(1), d0.plusWeeks(2)), weeks.map { it.weekStart })
        assertEquals(listOf(0, 2, 0, 1), weeks.map { it.sessions })
    }

    @Test fun `weight average line skips days with no data in the window`() {
        val entries = listOf(WeighIn(d0, 80.0), WeighIn(d0.plusDays(1), 81.0), WeighIn(d0.plusDays(10), 79.0))
        val line = Progress.weightAverageLine(entries)
        assertEquals(d0 to 80.0, line.first())
        assertEquals(80.5, line[1].second, 1e-9)
        // Days 8 and 9 have nothing in their 7-day window.
        assertFalse(line.any { it.first == d0.plusDays(8) || it.first == d0.plusDays(9) })
        assertEquals(d0.plusDays(10) to 79.0, line.last())
    }

    @Test fun `nice ticks`() {
        assertEquals(listOf(76.0, 78.0, 80.0, 82.0), com.sorbos.fitness.ui.niceTicks(76.4, 81.6))
        assertEquals(listOf(60.0, 70.0, 80.0, 90.0), com.sorbos.fitness.ui.niceTicks(62.0, 85.3))
        assertEquals(listOf(79.0, 79.5, 80.0, 80.5, 81.0), com.sorbos.fitness.ui.niceTicks(80.0, 80.0))
        // Reps: whole numbers only, even where 2.5 would be the natural step.
        assertEquals(listOf(5.0, 6.0, 7.0), com.sorbos.fitness.ui.niceTicks(5.0, 7.0, minStep = 1.0))
        assertEquals(listOf(0.0, 3.0, 6.0, 9.0, 12.0), com.sorbos.fitness.ui.niceTicks(1.0, 10.0, minStep = 1.0))
    }
}
