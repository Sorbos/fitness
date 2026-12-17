package com.sorbos.fitness.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sorbos.fitness.FitnessApp
import com.sorbos.fitness.data.ActivePlan
import com.sorbos.fitness.data.AppState
import com.sorbos.fitness.data.ExerciseState
import com.sorbos.fitness.data.PlanVersion
import com.sorbos.fitness.data.Profile
import com.sorbos.fitness.data.SessionSummary
import com.sorbos.fitness.domain.WeighIn
import com.sorbos.fitness.data.ProgressionChange
import com.sorbos.fitness.data.Session
import com.sorbos.fitness.data.SetLog
import com.sorbos.fitness.domain.Exercise
import com.sorbos.fitness.domain.Plan
import com.sorbos.fitness.domain.PlanDiff
import com.sorbos.fitness.domain.PlanParser
import com.sorbos.fitness.health.HealthStatus
import com.sorbos.fitness.domain.Workout
import com.sorbos.fitness.rest.RestTimer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ImportPreview {
    data class Valid(val plan: Plan, val changes: List<String>) : ImportPreview
    data class Invalid(val errors: List<String>) : ImportPreview
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as FitnessApp).repository

    private fun <T> state(flow: Flow<T>, initial: T): StateFlow<T> =
        flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    /** null until loaded; Loaded(null) when there is no plan. */
    data class Loaded<T>(val value: T)

    val plan: StateFlow<Loaded<ActivePlan?>?> =
        state(repo.activePlan.map { Loaded(it) }, null)
    val weights: StateFlow<Map<String, ExerciseState>> = state(repo.workingWeights, emptyMap())
    val openSession: StateFlow<Session?> = state(repo.openSession, null)
    val lastSession: StateFlow<Session?> = state(repo.lastFinishedSession, null)
    val appState: StateFlow<AppState> = state(repo.appState, AppState())
    val previousSets: StateFlow<Map<String, List<SetLog>>> = state(repo.previousSets, emptyMap())
    val sessionSets: StateFlow<List<SetLog>> = state(
        repo.openSession.flatMapLatest { s -> if (s == null) flowOf(emptyList()) else repo.setsForSession(s.id) },
        emptyList(),
    )

    suspend fun previewImport(text: String): ImportPreview =
        when (val r = PlanParser.parse(text)) {
            is PlanParser.Result.Error -> ImportPreview.Invalid(r.messages)
            is PlanParser.Result.Ok -> ImportPreview.Valid(
                r.plan,
                PlanDiff.diff(repo.activePlanOnce(), r.plan, repo.currentWeights()),
            )
        }

    fun starterPlanText(): String =
        getApplication<Application>().assets.open("example-plan.json").bufferedReader().use { it.readText() }

    fun acceptImport(plan: Plan) = viewModelScope.launch { repo.importPlan(plan) }

    fun startWorkout(workout: Workout) = viewModelScope.launch {
        val p = (plan.value?.value) ?: return@launch
        repo.startSession(p.versionId, workout)
        com.sorbos.fitness.rest.GarminLink.openOnWatch(getApplication())
    }

    fun logSet(session: Session, exercise: Exercise, setIndex: Int, weight: Double, reps: Int, rir: Int) =
        viewModelScope.launch {
            repo.logSet(session.id, exercise.id, setIndex, weight, reps, rir)
            if (exercise.rest > 0) {
                val next = setIndex + 2
                val label = if (next <= exercise.sets) "${exercise.name}: set $next of ${exercise.sets}"
                else "${exercise.name} done: next exercise"
                startRest(exercise.rest, label)
            }
        }

    private suspend fun startRest(seconds: Int, label: String) {
        val endsAt = System.currentTimeMillis() + seconds * 1000L
        repo.startRest(endsAt, seconds, label)
        RestTimer.schedule(getApplication(), endsAt, label, seconds)
    }

    fun extendRest(seconds: Int) = viewModelScope.launch {
        val s = appState.value
        val endsAt = s.restEndsAt ?: return@launch
        val newEnd = maxOf(endsAt, System.currentTimeMillis()) + seconds * 1000L
        repo.startRest(newEnd, (s.restTotalSec ?: 0) + seconds, s.restLabel.orEmpty())
        RestTimer.schedule(getApplication(), newEnd, s.restLabel.orEmpty(), (s.restTotalSec ?: 0) + seconds)
    }

    fun skipRest() = viewModelScope.launch {
        RestTimer.cancel(getApplication())
        repo.clearRest()
    }

    fun deleteSet(set: SetLog) = viewModelScope.launch { repo.deleteSet(set.id) }

    fun setWorkingWeight(exerciseId: String, weight: Double) = viewModelScope.launch {
        repo.setWorkingWeight(exerciseId, weight)
    }

    fun finishWorkout(session: Session, onDone: (List<ProgressionChange>) -> Unit) = viewModelScope.launch {
        RestTimer.cancel(getApplication())
        onDone(repo.finishSession(session))
    }

    fun discardWorkout(session: Session) = viewModelScope.launch {
        RestTimer.cancel(getApplication())
        repo.discardSession(session)
    }

    // ---- Milestone 2 ----

    val planVersions: StateFlow<List<PlanVersion>> = state(repo.planVersions, emptyList())
    val finishedSessions: StateFlow<List<SessionSummary>> = state(repo.finishedSessions, emptyList())
    val weighIns: StateFlow<List<WeighIn>> = state(repo.weighIns, emptyList())
    val profile: StateFlow<Profile> = state(repo.profile, Profile())

    fun today(): java.time.LocalDate = repo.today()

    // ---- Milestone 3 ----

    /** Per-exercise progress, most recently trained first. */
    val progress: StateFlow<List<com.sorbos.fitness.domain.ExerciseProgress>?> = state(
        repo.datedSets.map { com.sorbos.fitness.domain.Progress.byExercise(it) }
            .flowOn(kotlinx.coroutines.Dispatchers.Default),
        null,
    )
    val sessionDates: StateFlow<List<java.time.LocalDate>> = state(repo.sessionDates, emptyList())

    /** Exercise names from every plan version (newest wins), so dropped exercises keep their name. */
    val exerciseNames: StateFlow<Map<String, String>> = state(
        repo.planVersions.map { versions ->
            buildMap {
                versions.sortedBy { it.id }.forEach { v ->
                    runCatching { PlanParser.decodeStored(v.json) }.getOrNull()
                        ?.rotation?.forEach { w -> w.exercises.forEach { put(it.id, it.name) } }
                }
            }
        }.flowOn(kotlinx.coroutines.Dispatchers.Default),
        emptyMap(),
    )

    fun session(id: Long): Flow<Session?> = repo.session(id)
    fun setsFor(sessionId: Long): Flow<List<SetLog>> = repo.setsForSession(sessionId)

    fun copyContext(onReady: (String) -> Unit) = viewModelScope.launch {
        onReady(repo.contextExport(health.value.takeIf { it.status == HealthStatus.CONNECTED }?.days))
    }

    // ---- Health Connect ----

    data class HealthState(
        val status: HealthStatus? = null,
        /** Last [HEALTH_DAYS] days, oldest first. */
        val days: List<com.sorbos.fitness.domain.DayHealth> = emptyList(),
    )

    private val _health = kotlinx.coroutines.flow.MutableStateFlow(HealthState())
    val health: StateFlow<HealthState> = _health

    val healthPermissions: Set<String> get() = healthSource().permissions

    private fun healthSource() = (getApplication<Application>() as FitnessApp).healthSource!!

    /** Re-reads Health Connect; called whenever the app comes to the foreground and after a permission change. */
    fun refreshHealth() = viewModelScope.launch {
        val source = healthSource()
        val state = runCatching {
            val status = source.status()
            val today = repo.today()
            val days = if (status == HealthStatus.CONNECTED) {
                source.readDays(today.minusDays(HEALTH_DAYS - 1), today, java.time.ZoneId.systemDefault())
            } else {
                emptyList()
            }
            HealthState(status, days)
        }.getOrElse { HealthState(HealthStatus.UNAVAILABLE) }
        _health.value = state
    }

    companion object {
        const val HEALTH_DAYS = 60L
    }

    fun logWeight(kg: Double) = viewModelScope.launch { repo.logWeight(repo.today(), kg) }
    fun deleteWeight(date: java.time.LocalDate) = viewModelScope.launch { repo.deleteWeight(date) }
    fun saveProfile(profile: Profile) = viewModelScope.launch { repo.saveProfile(profile) }

    fun updateSet(set: SetLog) = viewModelScope.launch { repo.updateSet(set) }
    fun deleteFinishedSession(id: Long) = viewModelScope.launch { repo.deleteFinishedSession(id) }

    fun saveEditedPlan(plan: Plan) = viewModelScope.launch { repo.saveEditedPlan(plan) }
    fun activateVersion(id: Long) = viewModelScope.launch { repo.activateVersion(id) }
}
