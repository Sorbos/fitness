package com.sorbos.fitness.domain

/** Small, pure edits to a plan made from the app. Validate the result with PlanParser.validate. */
object PlanEdit {
    /** "Bulgarian split squat (DB)" → "bulgarian-split-squat-db" */
    fun kebab(name: String): String =
        name.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "exercise" }

    /**
     * An id for a new exercise called [name]: reuses the id of a lift with the
     * same name anywhere in the plan (one lift, one id), else a fresh kebab-case
     * id that doesn't clash with another lift.
     */
    fun idFor(plan: Plan, name: String): String {
        val all = plan.rotation.flatMap { it.exercises }
        all.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }?.let { return it.id }
        val base = kebab(name)
        val taken = all.map { it.id }.toSet()
        if (base !in taken) return base
        return generateSequence(2) { it + 1 }.map { "$base-$it" }.first { it !in taken }
    }

    fun replaceExercise(plan: Plan, workoutId: String, index: Int, exercise: Exercise): Plan =
        mapWorkout(plan, workoutId) { it.copy(exercises = it.exercises.toMutableList().also { l -> l[index] = exercise }) }

    fun addExercise(plan: Plan, workoutId: String, exercise: Exercise): Plan =
        mapWorkout(plan, workoutId) { it.copy(exercises = it.exercises + exercise) }

    fun removeExercise(plan: Plan, workoutId: String, index: Int): Plan =
        mapWorkout(plan, workoutId) { it.copy(exercises = it.exercises.filterIndexed { i, _ -> i != index }) }

    /** Moves an exercise one place up (delta −1) or down (+1); out-of-range moves do nothing. */
    fun moveExercise(plan: Plan, workoutId: String, index: Int, delta: Int): Plan =
        mapWorkout(plan, workoutId) { w ->
            val to = index + delta
            if (to !in w.exercises.indices) return@mapWorkout w
            val l = w.exercises.toMutableList()
            l.add(to, l.removeAt(index))
            w.copy(exercises = l)
        }

    /** Renames a lift everywhere it appears (it is one lift with one id). */
    fun renameLift(plan: Plan, id: String, name: String): Plan = plan.copy(
        rotation = plan.rotation.map { w -> w.copy(exercises = w.exercises.map { if (it.id == id) it.copy(name = name) else it }) },
    )

    /**
     * The edited plan, ready to save: its `changes` describe this edit (not the
     * changelog of the plan it was based on), so plan history and Claude see what
     * was changed in the app.
     */
    fun withEditChangelog(original: Plan, edited: Plan): Plan {
        // Treat every lift as having a weight so the diff lists only structural changes.
        val noWeightLines = edited.rotation.flatMap { it.exercises }.associate { it.id to (it.weight ?: 0.0) }
        val lines = PlanDiff.diff(original, edited, noWeightLines).filter { it != "No changes" }
        return edited.copy(changes = lines.map { "Edited in app: $it" })
    }

    private fun mapWorkout(plan: Plan, workoutId: String, f: (Workout) -> Workout): Plan =
        plan.copy(rotation = plan.rotation.map { if (it.id == workoutId) f(it) else it })
}
