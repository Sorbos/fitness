package com.sorbos.fitness.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressionTest {
    private val bench = Exercise("bench-press", "Bench", sets = 3, reps = listOf(6, 10), rir = 2, increment = 2.5)

    private fun sets(vararg reps: Int, weight: Double = 60.0, lastRir: Int = 2) =
        reps.mapIndexed { i, r -> LoggedSet(weight, r, if (i == reps.lastIndex) lastRir else 2) }

    private fun eval(s: List<LoggedSet>, misses: Int = 0, weight: Double = 60.0) =
        Progression.evaluate(bench, weight, misses, s)

    @Test fun `all sets at top of range at target RIR adds the increment`() {
        assertEquals(ProgressionResult(Outcome.HIT, 62.5, 0), eval(sets(10, 10, 10)))
    }

    @Test fun `hit resets misses`() {
        assertEquals(0, eval(sets(10, 10, 10), misses = 1).misses)
    }

    @Test fun `top of range but grinding the last set holds`() {
        assertEquals(Outcome.HOLD, eval(sets(10, 10, 10, lastRir = 1)).outcome)
    }

    @Test fun `inside the range holds and keeps misses`() {
        assertEquals(ProgressionResult(Outcome.HOLD, 60.0, 1), eval(sets(10, 9, 8), misses = 1))
    }

    @Test fun `any set below the range is a miss`() {
        assertEquals(ProgressionResult(Outcome.MISS, 60.0, 1), eval(sets(8, 7, 5)))
    }

    @Test fun `second miss in a row drops ten percent rounded down`() {
        // 60 × 0.9 = 54 → rounded down to a multiple of 2.5 = 52.5
        assertEquals(ProgressionResult(Outcome.DELOAD, 52.5, 0), eval(sets(6, 5, 4), misses = 1))
        val r = Progression.evaluate(bench, 62.5, 1, sets(5, 5, 5, weight = 62.5))
        assertEquals(55.0, r.weight, 0.0) // 56.25 → 55
    }

    @Test fun `extra sets beyond the plan are ignored`() {
        assertEquals(Outcome.HIT, eval(sets(10, 10, 10, 4)).outcome)
    }

    @Test fun `incomplete sessions are skipped`() {
        assertEquals(ProgressionResult(Outcome.SKIPPED, 60.0, 1), eval(sets(10, 10), misses = 1))
    }

    @Test fun `day-only weight change skips progression`() {
        val mixed = sets(10, 10) + LoggedSet(55.0, 12, 2)
        assertEquals(Outcome.SKIPPED, eval(mixed).outcome)
    }

    @Test fun `bodyweight exercises add load after a hit`() {
        val pullUp = Exercise("pull-up", "Pull-up", sets = 3, reps = listOf(5, 10), increment = 2.5)
        val r = Progression.evaluate(pullUp, 0.0, 0, List(3) { LoggedSet(0.0, 10, 2) })
        assertEquals(2.5, r.weight, 0.0)
    }

    @Test fun `machine increments round properly`() {
        val press = Exercise("leg-press", "Leg press", sets = 3, reps = listOf(8, 12), increment = 10.0)
        assertEquals(130.0, Progression.evaluate(press, 145.0, 1, List(3) { LoggedSet(145.0, 6, 2) }).weight, 0.0)
        assertEquals(1.5, Progression.roundDown(1.8, 0.5), 0.0)
        assertEquals(0.3, Progression.roundDown(0.3, 0.1), 0.0)
    }
}
