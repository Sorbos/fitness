package com.sorbos.fitness.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Data logged with the milestone-1 app (schema 1) must survive the upgrade. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), FitnessDb::class.java)

    @Test fun `version 1 data survives the upgrade to 2`() = runBlocking {
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO ExerciseState (exerciseId, workingWeightKg, misses, updatedAt) VALUES ('bench-press', 62.5, 1, 1)")
            execSQL("INSERT INTO Session (id, planVersionId, workoutId, workoutName, startedAt, finishedAt) VALUES (1, 1, 'upper-a', 'Upper A', 1, 2)")
            execSQL("INSERT INTO SetLog (sessionId, exerciseId, setIndex, weightKg, reps, rir, loggedAt, dayOverride) VALUES (1, 'bench-press', 0, 62.5, 10, 2, 1, 0)")
            close()
        }
        helper.runMigrationsAndValidate(name, 2, true).close()

        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), FitnessDb::class.java, name).build()
        val repo = FitnessRepository(db)
        assertEquals(62.5, repo.currentWeights()["bench-press"])
        assertEquals(1, repo.finishedSessions.first().single().setCount)
        assertEquals(emptyList<Any>(), repo.weighIns.first())
        db.close()
    }
}
