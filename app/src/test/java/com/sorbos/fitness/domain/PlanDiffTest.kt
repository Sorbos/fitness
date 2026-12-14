package com.sorbos.fitness.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanDiffTest {
    private fun ex(id: String, name: String = id, sets: Int = 3, reps: List<Int> = listOf(6, 10), weight: Double? = null) =
        Exercise(id, name, sets, reps, weight = weight)

    private fun plan(vararg workouts: Workout) = Plan(PlanParser.FORMAT, "P", rotation = workouts.toList())

    @Test fun `first import summarises the plan and weights`() {
        val p = plan(Workout("a", "A", listOf(ex("bench", "Bench", weight = 60.0), ex("row", "Row"))))
        assertEquals(
            listOf("New plan: 1 workouts, 2 exercises", "Bench: starts at 60 kg", "Weight asked on first use: Row"),
            PlanDiff.diff(null, p, emptyMap()),
        )
    }

    @Test fun `field changes, additions and removals`() {
        val old = plan(Workout("a", "A", listOf(ex("bench", "Bench"), ex("fly", "Fly"))), Workout("b", "B", listOf(ex("squat"))))
        val new = plan(
            Workout("a", "A", listOf(ex("bench", "Bench", sets = 4, reps = listOf(5, 8)), ex("dip", "Dip"))),
            Workout("c", "C", listOf(ex("squat", "squat"))),
        )
        val d = PlanDiff.diff(old, new, mapOf("bench" to 60.0, "dip" to 0.0, "squat" to 100.0))
        assertEquals(
            listOf(
                "− Workout B",
                "− A: Fly",
                "A › Bench: sets 3 → 4; reps 6–10 → 5–8",
                "+ A: Dip 3×6–10 @RIR 2",
                "+ Workout C: squat",
            ),
            d,
        )
    }

    @Test fun `weight in plan that differs from working weight is shown, equal one is not`() {
        val old = plan(Workout("a", "A", listOf(ex("bench", "Bench"), ex("row", "Row"))))
        val new = plan(Workout("a", "A", listOf(ex("bench", "Bench", weight = 60.0), ex("row", "Row", weight = 50.0))))
        assertEquals(
            listOf("Bench: working weight 62.5 kg → 60 kg"),
            PlanDiff.diff(old, new, mapOf("bench" to 62.5, "row" to 50.0)),
        )
    }

    @Test fun `identical plan says no changes`() {
        val p = plan(Workout("a", "A", listOf(ex("bench"))))
        assertEquals(listOf("No changes"), PlanDiff.diff(p, p, mapOf("bench" to 60.0)))
    }

    @Test fun `reordering is reported`() {
        val old = plan(Workout("a", "A", listOf(ex("x"), ex("y"))), Workout("b", "B", listOf(ex("z"))))
        val new = plan(Workout("b", "B", listOf(ex("z"))), Workout("a", "A", listOf(ex("y"), ex("x"))))
        val d = PlanDiff.diff(old, new, mapOf("x" to 1.0, "y" to 1.0, "z" to 1.0))
        assertTrue(d.contains("A: exercise order changed"))
        assertTrue(d.contains("Rotation order changed"))
    }

    @Test fun `number formatting`() {
        assertEquals("60 kg", kg(60.0))
        assertEquals("62.5 kg", kg(62.5))
        assertEquals("1.25 kg", kg(1.25))
    }
}
