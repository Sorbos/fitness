package com.sorbos.fitness.domain

import kotlinx.serialization.Serializable

/** The `fitness-plan/v1` format. See skill/fitness-coach/references/plan-format.md. */
@Serializable
data class Plan(
    val format: String,
    val name: String,
    val changes: List<String> = emptyList(),
    val notes: String? = null,
    val rotation: List<Workout>,
) {
    fun workout(id: String?): Workout? = rotation.firstOrNull { it.id == id }
}

@Serializable
data class Workout(
    val id: String,
    val name: String,
    val exercises: List<Exercise>,
)

@Serializable
data class Exercise(
    val id: String,
    val name: String,
    val sets: Int,
    val reps: List<Int>,
    val rir: Int = 2,
    val weight: Double? = null,
    val increment: Double = 2.5,
    val rest: Int = 120,
    val notes: String? = null,
) {
    val repsMin: Int get() = reps[0]
    val repsMax: Int get() = reps[1]
}

/** Which workout comes after [currentId] in the rotation (wrapping). Unknown id → the first. */
fun Plan.nextWorkoutAfter(currentId: String?): Workout {
    val i = rotation.indexOfFirst { it.id == currentId }
    return if (i < 0) rotation.first() else rotation[(i + 1) % rotation.size]
}

/** The workout to do next: [storedNextId] if it still exists in the plan, else the first. */
fun Plan.upcomingWorkout(storedNextId: String?): Workout = workout(storedNextId) ?: rotation.first()
