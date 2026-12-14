package com.sorbos.fitness.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sorbos.fitness.domain.Outcome
import com.sorbos.fitness.domain.Plan
import com.sorbos.fitness.domain.PlanParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class FitnessRepositoryTest {
    private lateinit var db: FitnessDb
    private lateinit var repo: FitnessRepository
    private var clock = 1_000_000L
    private val plan: Plan =
        (PlanParser.parse(File("../skill/fitness-coach/references/example-plan.json").readText()) as PlanParser.Result.Ok).plan

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), FitnessDb::class.java)
            .allowMainThreadQueries()
            .build()
        repo = FitnessRepository(db) { clock++ }
    }

    @After fun tearDown() = db.close()

    private suspend fun weight(id: String) = repo.currentWeights()[id]

    private suspend fun session(workoutId: String): Session {
        val active = repo.activePlan.first()!!
        repo.startSession(active.versionId, plan.workout(workoutId)!!)
        return repo.openSession.first()!!
    }

    private suspend fun log(s: Session, ex: String, weight: Double, vararg reps: Int, rir: Int = 2) =
        reps.forEachIndexed { i, r -> repo.logSet(s.id, ex, i, weight, r, rir) }

    @Test fun `import sets plan weights, rotation and keeps the plan active`() = runTest {
        repo.importPlan(plan)
        assertEquals(plan, repo.activePlan.first()!!.plan)
        assertEquals(60.0, weight("bench-press"))
        assertEquals(140.0, weight("leg-press"))
        assertEquals(0.0, weight("pull-up"))
        assertNull(weight("chest-supported-row"))
        assertEquals("upper-a", repo.appState.first().nextWorkoutId)
    }

    @Test fun `full session progresses lifts and advances the rotation`() = runTest {
        repo.importPlan(plan)
        val s = session("upper-a")
        assertEquals("Upper A", s.workoutName)

        log(s, "bench-press", 60.0, 10, 10, 10)                 // hit → 62.5
        log(s, "chest-supported-row", 40.0, 12, 12, 12)         // first use sets 40, then hit → 42.5
        repo.logSet(s.id, "lat-pulldown", 0, 50.0, 12, 2)       // first use → 50
        repo.logSet(s.id, "lat-pulldown", 1, 45.0, 15, 2)       // today-only weight → skipped
        log(s, "cable-triceps-pushdown", 20.0, 15)              // 1 of 2 sets → skipped

        val sets = repo.setsForSession(s.id).first()
        assertTrue(sets.single { it.exerciseId == "lat-pulldown" && it.setIndex == 1 }.dayOverride)

        val changes = repo.finishSession(s).associateBy { it.exerciseName }
        assertEquals(Outcome.HIT, changes["Barbell bench press"]!!.outcome)
        assertEquals(Outcome.HIT, changes["Chest-supported row"]!!.outcome)
        assertEquals(Outcome.SKIPPED, changes["Lat pulldown"]!!.outcome)
        assertEquals(Outcome.SKIPPED, changes["Cable triceps pushdown"]!!.outcome)
        assertEquals(4, changes.size) // the shoulder press had no sets

        assertEquals(62.5, weight("bench-press"))
        assertEquals(42.5, weight("chest-supported-row"))
        assertEquals(50.0, weight("lat-pulldown"))
        assertNull(repo.openSession.first())
        assertEquals("lower-a", repo.appState.first().nextWorkoutId)
        assertEquals(listOf(10, 10, 10), repo.previousSets.first()["bench-press"]!!.map { it.reps })
    }

    @Test fun `two misses in a row deload, and previous sets follow the latest session`() = runTest {
        repo.importPlan(plan)
        repeat(2) { n ->
            val s = session("upper-a")
            log(s, "bench-press", 60.0, 7, 5, 4 + n)
            val bench = repo.finishSession(s).single { it.exerciseName == "Barbell bench press" }
            assertEquals(if (n == 0) Outcome.MISS else Outcome.DELOAD, bench.outcome)
        }
        assertEquals(52.5, weight("bench-press"))
        assertEquals(listOf(7, 5, 5), repo.previousSets.first()["bench-press"]!!.map { it.reps })
        // Two upper-a sessions in a row: the rotation still advances from the one just done.
        assertEquals("lower-a", repo.appState.first().nextWorkoutId)
    }

    @Test fun `starting while a session is open resumes it`() = runTest {
        repo.importPlan(plan)
        val s = session("upper-a")
        val again = repo.startSession(repo.activePlan.first()!!.versionId, plan.workout("lower-a")!!)
        assertEquals(s.id, again)
    }

    @Test fun `discard deletes the session and its sets without progressing`() = runTest {
        repo.importPlan(plan)
        val s = session("upper-a")
        log(s, "bench-press", 60.0, 10, 10, 10)
        repo.startRest(clock + 60_000, 60, "x")
        repo.discardSession(s)
        assertNull(repo.openSession.first())
        assertTrue(repo.setsForSession(s.id).first().isEmpty())
        assertEquals(60.0, weight("bench-press"))
        assertEquals("upper-a", repo.appState.first().nextWorkoutId)
        assertNull(repo.appState.first().restEndsAt)
    }

    @Test fun `re-import keeps progressed weights unless the plan sets them`() = runTest {
        repo.importPlan(plan)
        val s = session("upper-a")
        log(s, "bench-press", 60.0, 10, 10, 10)
        log(s, "chest-supported-row", 40.0, 12, 12, 12)
        repo.finishSession(s)

        // Plan sets bench back to 60 (explicit), row has no weight (keep 42.5).
        repo.importPlan(plan.copy(name = "v2"))
        assertEquals(60.0, weight("bench-press"))
        assertEquals(42.5, weight("chest-supported-row"))
        assertEquals("v2", repo.activePlan.first()!!.plan.name)
        assertEquals("upper-a", repo.appState.first().nextWorkoutId)
    }

    @Test fun `manual working weight resets misses`() = runTest {
        repo.importPlan(plan)
        val s = session("upper-a")
        log(s, "bench-press", 60.0, 5, 5, 5)
        repo.finishSession(s)
        repo.setWorkingWeight("bench-press", 57.5)
        val s2 = session("upper-a")
        log(s2, "bench-press", 57.5, 5, 5, 5)
        // Would be a deload if the earlier miss still counted.
        assertEquals(Outcome.MISS, repo.finishSession(s2).single { it.exerciseName == "Barbell bench press" }.outcome)
    }
}
