package com.sorbos.fitness.domain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

data class LoggedSet(val weight: Double, val reps: Int, val rir: Int)

enum class Outcome { HIT, HOLD, MISS, DELOAD, SKIPPED }

data class ProgressionResult(val outcome: Outcome, val weight: Double, val misses: Int)

object Progression {
    /**
     * The rule from SPEC.md, applied to one exercise after a finished session.
     * [sets] are the sets logged in that session, in order. Extra sets beyond
     * the plan are ignored. Skipped (no change) when not all planned sets were
     * logged, or when any of them used a weight other than the working weight.
     */
    fun evaluate(ex: Exercise, workingWeight: Double, misses: Int, sets: List<LoggedSet>): ProgressionResult {
        val planned = sets.take(ex.sets)
        if (planned.size < ex.sets || planned.any { !sameWeight(it.weight, workingWeight) }) {
            return ProgressionResult(Outcome.SKIPPED, workingWeight, misses)
        }
        if (planned.all { it.reps >= ex.repsMax } && planned.last().rir >= ex.rir) {
            return ProgressionResult(Outcome.HIT, round2(workingWeight + ex.increment), 0)
        }
        if (planned.any { it.reps < ex.repsMin }) {
            val m = misses + 1
            return if (m >= 2) {
                ProgressionResult(Outcome.DELOAD, roundDown(workingWeight * 0.9, ex.increment), 0)
            } else {
                ProgressionResult(Outcome.MISS, workingWeight, m)
            }
        }
        return ProgressionResult(Outcome.HOLD, workingWeight, misses)
    }

    fun roundDown(value: Double, step: Double): Double = round2(floor(value / step + 1e-9) * step)

    fun sameWeight(a: Double, b: Double): Boolean = abs(a - b) < 1e-6

    private fun round2(v: Double): Double = (v * 100).roundToLong() / 100.0
}
