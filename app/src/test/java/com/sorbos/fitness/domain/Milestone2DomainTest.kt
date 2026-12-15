package com.sorbos.fitness.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class WeightTrendTest {
    private val today = LocalDate.of(2026, 12, 15)

    /** One weigh-in a day for [days] days ending today, losing [perWeek] kg a week from [start]. */
    private fun series(days: Int, start: Double, perWeek: Double) =
        (days - 1 downTo 0).map { ago -> WeighIn(today.minusDays(ago.toLong()), start + perWeek / 7 * (days - 1 - ago)) }

    @Test fun `seven day average only uses the last seven days`() {
        val e = listOf(WeighIn(today.minusDays(7), 100.0), WeighIn(today.minusDays(6), 80.0), WeighIn(today, 82.0))
        assertEquals(81.0, WeightTrend.average7(e, today)!!, 1e-9)
        assertNull(WeightTrend.average7(emptyList(), today))
    }

    @Test fun `rate recovers a steady loss`() {
        assertEquals(-0.5, WeightTrend.ratePerWeek(series(14, 81.0, -0.5), today)!!, 1e-9)
    }

    @Test fun `rate needs enough data`() {
        assertNull(WeightTrend.ratePerWeek(series(4, 81.0, -0.5), today))          // too few
        assertNull(WeightTrend.ratePerWeek(series(6, 81.0, -0.5), today))          // spans < 7 days
        assertTrue(WeightTrend.ratePerWeek(series(8, 81.0, -0.5), today) != null)
    }

    @Test fun `eta when heading to the goal, none when moving away`() {
        val losing = WeightTrend.compute(series(14, 81.0, -0.5), today, goalKg = 77.0)
        // last-7-day average = 81 − 0.5/7 × 10 ≈ 80.29; (77 − 80.29) / −0.5 ≈ 6.57 weeks
        assertEquals(6.57, losing.weeksToGoal!!, 0.01)
        assertNull(WeightTrend.compute(series(14, 81.0, +0.5), today, goalKg = 77.0).weeksToGoal)
        assertNull(WeightTrend.compute(series(14, 81.0, -0.5), today, goalKg = null).weeksToGoal)
    }
}

class ContextExportTest {
    private val plan = (PlanParser.parse(File("../skill/fitness-coach/references/example-plan.json").readText()) as PlanParser.Result.Ok).plan
    private val today = LocalDate.of(2026, 12, 15)

    private fun export(
        weighIns: List<WeighIn> = (13 downTo 0).map { WeighIn(today.minusDays(it.toLong()), 81.0 - 0.07 * (13 - it)) },
        sessions: List<ExportSession> = listOf(
            ExportSession(today.minusDays(40), "Upper A", listOf(ExportSet("bench-press", 55.0, 8, 2))),
            ExportSession(today.minusDays(2), "Upper A", listOf(
                ExportSet("bench-press", 62.5, 10, 2), ExportSet("bench-press", 62.5, 9, 1),
                ExportSet("chest-supported-row", 40.0, 12, 2),
            )),
        ),
    ) = ContextExport.build(
        ContextInput(
            today = today, ageYears = 33, heightCm = 183, goalKg = 77.0, targetRatePerWeek = 0.5,
            weighIns = weighIns,
            working = mapOf("bench-press" to (62.5 to 0), "leg-press" to (150.0 to 1), "old-lift" to (20.0 to 0)),
            sessions = sessions, plan = plan,
        ),
    )

    @Test fun `has every section with the user's numbers`() {
        val t = export()
        assertTrue(t.startsWith("# fitness-context/v1\nExported: 2026-12-15"))
        assertTrue(t.contains("Age 33 · Height 183 cm · Goal weight 77 kg · Target rate 0.5 kg/week"))
        assertTrue(t, t.contains("Rate −0.49 kg/wk"))
        assertTrue(t.contains("ETA ~"))
        assertTrue(t.contains("bench-press 62.5 kg (0 misses) · leg-press 150 kg (1 miss) · old-lift 20 kg (0 misses)"))
        assertTrue(t.contains("### 2026-12-13 · Upper A\nbench-press: 62.5×10 @2, 62.5×9 @1\nchest-supported-row: 40×12 @2"))
        assertFalse("sessions older than 28 days are left out", t.contains("55×8"))
    }

    @Test fun `the plan inside is importable and carries no weights`() {
        val r = PlanParser.parse(export())
        assertTrue(r is PlanParser.Result.Ok)
        val p = (r as PlanParser.Result.Ok).plan
        assertTrue(p.rotation.flatMap { it.exercises }.all { it.weight == null })
        assertEquals(ContextExport.withoutWeights(plan), p)
    }

    @Test fun `empty data still exports cleanly`() {
        val t = export(weighIns = emptyList(), sessions = emptyList())
        assertTrue(t.contains("No weigh-ins in the last 7 days"))
        assertTrue(t.contains("## Sessions (last 28 days)\nNone"))
    }
}

class PlanEditTest {
    private val plan = (PlanParser.parse(File("../skill/fitness-coach/references/example-plan.json").readText()) as PlanParser.Result.Ok).plan

    @Test fun kebab() {
        assertEquals("bulgarian-split-squat-db", PlanEdit.kebab("Bulgarian split squat (DB)"))
        assertEquals("exercise", PlanEdit.kebab("!!!"))
    }

    @Test fun `same name reuses the lift's id, a clash gets a suffix`() {
        assertEquals("bench-press", PlanEdit.idFor(plan, "barbell bench press"))
        assertEquals("dips", PlanEdit.idFor(plan, "Dips"))
        assertEquals("leg-press-2", PlanEdit.idFor(plan, "Leg  press"))
    }

    @Test fun `edits keep the plan valid`() {
        var p = PlanEdit.addExercise(plan, "upper-a", Exercise(PlanEdit.idFor(plan, "Dips"), "Dips", 2, listOf(6, 10)))
        p = PlanEdit.moveExercise(p, "upper-a", 0, +1)
        p = PlanEdit.moveExercise(p, "upper-a", 0, -1) // out of range: no-op
        p = PlanEdit.removeExercise(p, "upper-a", 2)
        p = PlanEdit.replaceExercise(p, "upper-a", 0, p.rotation[0].exercises[0].copy(sets = 4))
        assertEquals(
            listOf("chest-supported-row", "bench-press", "lat-pulldown", "cable-triceps-pushdown", "dips"),
            p.rotation[0].exercises.map { it.id },
        )
        assertEquals(4, p.rotation[0].exercises[0].sets)
        assertEquals(emptyList<String>(), PlanParser.validate(p))
        assertEquals(plan.rotation.drop(1), p.rotation.drop(1))
    }

    @Test fun `renaming a lift renames it in every workout`() {
        val withTwo = PlanEdit.addExercise(plan, "lower-b", plan.rotation[0].exercises[0])
        val renamed = PlanEdit.renameLift(withTwo, "bench-press", "Bench")
        assertEquals(2, renamed.rotation.flatMap { it.exercises }.count { it.name == "Bench" })
        assertEquals(emptyList<String>(), PlanParser.validate(renamed))
    }

    @Test fun `edit changelog describes the edit only`() {
        val edited = PlanEdit.replaceExercise(plan, "upper-a", 0, plan.rotation[0].exercises[0].copy(sets = 4))
        assertEquals(
            listOf("Edited in app: Upper A › Barbell bench press: sets 3 → 4"),
            PlanEdit.withEditChangelog(plan, edited).changes,
        )
    }
}
