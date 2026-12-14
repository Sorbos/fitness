package com.sorbos.fitness.data

import androidx.room.withTransaction
import com.sorbos.fitness.domain.Exercise
import com.sorbos.fitness.domain.LoggedSet
import com.sorbos.fitness.domain.Outcome
import com.sorbos.fitness.domain.Plan
import com.sorbos.fitness.domain.PlanParser
import com.sorbos.fitness.domain.Progression
import com.sorbos.fitness.domain.Workout
import com.sorbos.fitness.domain.nextWorkoutAfter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class ActivePlan(val versionId: Long, val plan: Plan)

data class ProgressionChange(
    val exerciseName: String,
    val outcome: Outcome,
    val oldWeight: Double,
    val newWeight: Double,
)

class FitnessRepository(
    private val db: FitnessDb,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.dao()

    val activePlan: Flow<ActivePlan?> = dao.activePlan().map { v ->
        v?.let { ActivePlan(it.id, PlanParser.decodeStored(it.json)) }
    }
    val workingWeights: Flow<Map<String, ExerciseState>> =
        dao.exerciseStates().map { list -> list.associateBy { it.exerciseId } }
    val openSession: Flow<Session?> = dao.openSession()
    val lastFinishedSession: Flow<Session?> = dao.lastFinishedSession()
    val appState: Flow<AppState> = dao.appState().map { it ?: AppState() }
    val previousSets: Flow<Map<String, List<SetLog>>> =
        dao.previousSets().map { list -> list.groupBy { it.exerciseId } }

    fun setsForSession(id: Long): Flow<List<SetLog>> = dao.setsForSession(id)

    suspend fun currentWeights(): Map<String, Double> =
        dao.exerciseStatesOnce().associate { it.exerciseId to it.workingWeightKg }

    suspend fun activePlanOnce(): Plan? = dao.activePlanOnce()?.let { PlanParser.decodeStored(it.json) }

    /** Import semantics from plan-format.md. */
    suspend fun importPlan(plan: Plan, source: String = "IMPORT") = db.withTransaction {
        val t = now()
        dao.deactivatePlans()
        dao.insertPlan(PlanVersion(json = PlanParser.encode(plan), name = plan.name, source = source, createdAt = t, active = true))
        plan.rotation.flatMap { it.exercises }.filter { it.weight != null }.distinctBy { it.id }.forEach {
            dao.upsertState(ExerciseState(it.id, it.weight!!, misses = 0, updatedAt = t))
        }
        val state = dao.appStateOnce() ?: AppState()
        dao.upsertAppState(state.copy(nextWorkoutId = plan.rotation.first().id))
    }

    suspend fun startSession(planVersionId: Long, workout: Workout): Long = db.withTransaction {
        dao.openSessionOnce()?.id ?: dao.insertSession(
            Session(planVersionId = planVersionId, workoutId = workout.id, workoutName = workout.name, startedAt = now()),
        )
    }

    /** Logs a set. The first weight ever logged for a lift becomes its working weight. */
    suspend fun logSet(sessionId: Long, exerciseId: String, setIndex: Int, weight: Double, reps: Int, rir: Int) =
        db.withTransaction {
            val state = dao.exerciseState(exerciseId)
            if (state == null) dao.upsertState(ExerciseState(exerciseId, weight, 0, now()))
            val override = state != null && !Progression.sameWeight(state.workingWeightKg, weight)
            dao.insertSet(SetLog(sessionId = sessionId, exerciseId = exerciseId, setIndex = setIndex, weightKg = weight, reps = reps, rir = rir, loggedAt = now(), dayOverride = override))
        }

    suspend fun deleteSet(id: Long) = dao.deleteSet(id)

    suspend fun setWorkingWeight(exerciseId: String, weight: Double) =
        dao.upsertState(ExerciseState(exerciseId, weight, misses = 0, updatedAt = now()))

    /** Runs progression for each exercise of the workout, closes the session, advances the rotation. */
    suspend fun finishSession(session: Session): List<ProgressionChange> = db.withTransaction {
        val plan = activePlanOnce()
        val workout = plan?.rotation?.firstOrNull { it.id == session.workoutId }
        val sets = dao.setsForSessionOnce(session.id).groupBy { it.exerciseId }
        val changes = mutableListOf<ProgressionChange>()
        workout?.exercises?.distinctBy { it.id }?.forEach { ex: Exercise ->
            val logged = sets[ex.id].orEmpty().sortedBy { it.setIndex }
            val state = dao.exerciseState(ex.id)
            if (logged.isEmpty() || state == null) return@forEach
            val r = Progression.evaluate(ex, state.workingWeightKg, state.misses, logged.map { LoggedSet(it.weightKg, it.reps, it.rir) })
            if (r.outcome != Outcome.SKIPPED) {
                dao.upsertState(state.copy(workingWeightKg = r.weight, misses = r.misses, updatedAt = now()))
            }
            changes += ProgressionChange(ex.name, r.outcome, state.workingWeightKg, r.weight)
        }
        dao.finishSession(session.id, now())
        val app = dao.appStateOnce() ?: AppState()
        val next = plan?.nextWorkoutAfter(session.workoutId)?.id ?: app.nextWorkoutId
        dao.upsertAppState(app.copy(nextWorkoutId = next, restEndsAt = null, restTotalSec = null, restLabel = null))
        changes
    }

    suspend fun discardSession(session: Session) = db.withTransaction {
        dao.deleteSetsForSession(session.id)
        dao.deleteSession(session.id)
        clearRest()
    }

    suspend fun startRest(endsAt: Long, totalSec: Int, label: String) {
        val app = dao.appStateOnce() ?: AppState()
        dao.upsertAppState(app.copy(restEndsAt = endsAt, restTotalSec = totalSec, restLabel = label))
    }

    suspend fun clearRest() {
        val app = dao.appStateOnce() ?: AppState()
        dao.upsertAppState(app.copy(restEndsAt = null, restTotalSec = null, restLabel = null))
    }
}
