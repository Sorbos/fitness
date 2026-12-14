package com.sorbos.fitness.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlanParserTest {
    private val example = File("../skill/fitness-coach/references/example-plan.json").readText()

    private fun ok(text: String) = PlanParser.parse(text) as? PlanParser.Result.Ok
        ?: error("expected Ok, got ${PlanParser.parse(text)}")

    private fun errors(text: String): List<String> =
        (PlanParser.parse(text) as? PlanParser.Result.Error)?.messages ?: error("expected Error")

    private fun mutate(transform: (String) -> String) = transform(example)

    @Test fun `skill example plan is valid`() {
        val plan = ok(example).plan
        assertEquals(4, plan.rotation.size)
        val bench = plan.rotation[0].exercises[0]
        assertEquals("bench-press", bench.id)
        assertEquals(60.0, bench.weight!!, 0.0)
        assertEquals(6, bench.repsMin)
        assertEquals(10, bench.repsMax)
    }

    @Test fun `defaults apply when fields are omitted`() {
        val row = ok(example).plan.rotation[0].exercises[1]
        assertEquals(null, row.weight)
        assertEquals(2.5, row.increment, 0.0)
        val plan = ok(example.replaceFirst(", \"rest\": 150 },", " },")).plan
        assertEquals(120, plan.rotation[0].exercises[0].rest)
    }

    @Test fun `plan inside chat text with a json fence is extracted`() {
        val chat = "Here's your updated plan:\n\n```json\n$example\n```\n\nGood luck!"
        assertEquals(4, ok(chat).plan.rotation.size)
    }

    @Test fun `unlabelled fence works too`() {
        assertEquals(4, ok("```\n$example\n```").plan.rotation.size)
    }

    @Test fun `two json blocks are rejected`() {
        val e = errors("```json\n$example\n```\nand\n```json\n$example\n```")
        assertTrue(e.single().contains("2 JSON blocks"))
    }

    @Test fun `no json at all`() {
        assertTrue(errors("hello").single().startsWith("No plan found"))
    }

    @Test fun `unknown fields are rejected`() {
        val e = errors(mutate { it.replace("\"sets\": 3, \"reps\": [6, 10]", "\"sets\": 3, \"repz\": 5, \"reps\": [6, 10]") })
        assertTrue(e.single(), e.single().contains("repz"))
    }

    @Test fun `wrong format version`() {
        val e = errors(mutate { it.replace("fitness-plan/v1", "fitness-plan/v2") })
        assertTrue(e.single().startsWith("format must be"))
    }

    @Test fun `reps min greater than max`() {
        val e = errors(mutate { it.replace("\"reps\": [6, 10], \"rir\": 2, \"weight\": 60", "\"reps\": [10, 6], \"rir\": 2, \"weight\": 60") })
        assertEquals(listOf("Upper A › Barbell bench press: reps [10, 6] must satisfy 1 ≤ min ≤ max ≤ 100"), e)
    }

    @Test fun `non-kebab id and bad rir are both reported`() {
        val e = errors(mutate {
            it.replace("\"id\": \"bench-press\"", "\"id\": \"Bench Press\"")
                .replace("\"rir\": 2, \"weight\": 60", "\"rir\": 9, \"weight\": 60")
        })
        assertEquals(2, e.size)
        assertTrue(e.any { "kebab-case" in it })
        assertTrue(e.any { "rir must be 0–5" in it })
    }

    @Test fun `one id for two different lifts is rejected`() {
        val e = errors(mutate { it.replace("\"id\": \"incline-db-press\"", "\"id\": \"bench-press\"") })
        assertTrue(e.single(), "one lift, one id" in e.single())
    }

    @Test fun `duplicate workout ids`() {
        val e = errors(mutate { it.replace("\"id\": \"upper-b\"", "\"id\": \"upper-a\"") })
        assertTrue(e.any { "workout id \"upper-a\" is used more than once" in it })
    }

    @Test fun `malformed json gives a short message`() {
        val e = errors(mutate { it.replaceFirst("\"name\":", "\"name\"") })
        assertTrue(e.single().length <= 300)
    }

    @Test fun `stored plans round-trip`() {
        val plan = ok(example).plan
        assertEquals(plan, PlanParser.decodeStored(PlanParser.encode(plan)))
    }

    @Test fun `rotation wraps and recovers from unknown ids`() {
        val plan = ok(example).plan
        assertEquals("lower-a", plan.nextWorkoutAfter("upper-a").id)
        assertEquals("upper-a", plan.nextWorkoutAfter("lower-b").id)
        assertEquals("upper-a", plan.nextWorkoutAfter("gone").id)
        assertEquals("upper-a", plan.upcomingWorkout(null).id)
        assertEquals("upper-b", plan.upcomingWorkout("upper-b").id)
    }
}
