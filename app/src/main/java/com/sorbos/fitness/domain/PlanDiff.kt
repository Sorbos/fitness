package com.sorbos.fitness.domain

object PlanDiff {
    /**
     * Human-readable changes between the active plan and an incoming one,
     * shown before the user accepts an import. [working] = current working
     * weights by exercise id.
     */
    fun diff(old: Plan?, new: Plan, working: Map<String, Double>): List<String> {
        val lines = mutableListOf<String>()
        if (old == null) {
            val n = new.rotation.sumOf { it.exercises.size }
            lines += "New plan: ${new.rotation.size} workouts, $n exercises"
        } else {
            if (old.name != new.name) lines += "Plan renamed: ${old.name} → ${new.name}"
            val oldW = old.rotation.associateBy { it.id }
            val newIds = new.rotation.map { it.id }.toSet()
            old.rotation.filter { it.id !in newIds }.forEach { lines += "− Workout ${it.name}" }
            for (w in new.rotation) {
                val o = oldW[w.id]
                if (o == null) {
                    lines += "+ Workout ${w.name}: " + w.exercises.joinToString { it.name }
                    continue
                }
                if (o.name != w.name) lines += "Workout renamed: ${o.name} → ${w.name}"
                val oldEx = o.exercises.associateBy { it.id }
                val newExIds = w.exercises.map { it.id }.toSet()
                o.exercises.filter { it.id !in newExIds }.forEach { lines += "− ${w.name}: ${it.name}" }
                for (e in w.exercises) {
                    val oe = oldEx[e.id]
                    if (oe == null) {
                        lines += "+ ${w.name}: ${e.name} ${describe(e)}"
                    } else {
                        val c = fieldChanges(oe, e)
                        if (c.isNotEmpty()) lines += "${w.name} › ${e.name}: ${c.joinToString("; ")}"
                    }
                }
                if (o.exercises.map { it.id }.filter { it in newExIds } != w.exercises.map { it.id }.filter { it in oldEx }) {
                    lines += "${w.name}: exercise order changed"
                }
            }
            val oldOrder = old.rotation.map { it.id }.filter { it in newIds }
            val newOrder = new.rotation.map { it.id }.filter { it in oldW }
            if (oldOrder != newOrder) lines += "Rotation order changed"
        }

        val seen = mutableSetOf<String>()
        val firstUse = mutableListOf<String>()
        for (e in new.rotation.flatMap { it.exercises }) {
            if (!seen.add(e.id)) continue
            val current = working[e.id]
            when {
                e.weight != null && current == null -> lines += "${e.name}: starts at ${load(e.weight)}"
                e.weight != null && current != null && !Progression.sameWeight(e.weight, current) ->
                    lines += "${e.name}: working weight ${load(current)} → ${load(e.weight)}"
                e.weight == null && current == null -> firstUse += e.name
            }
        }
        if (firstUse.isNotEmpty()) lines += "Weight asked on first use: " + firstUse.joinToString()
        if (old != null && lines.isEmpty()) lines += "No changes"
        return lines
    }

    private fun fieldChanges(a: Exercise, b: Exercise): List<String> = buildList {
        if (a.name != b.name) add("renamed from ${a.name}")
        if (a.sets != b.sets) add("sets ${a.sets} → ${b.sets}")
        if (a.reps != b.reps) add("reps ${repRange(a)} → ${repRange(b)}")
        if (a.rir != b.rir) add("RIR ${a.rir} → ${b.rir}")
        if (a.increment != b.increment) add("increment ${kg(a.increment)} → ${kg(b.increment)}")
        if (a.rest != b.rest) add("rest ${a.rest}s → ${b.rest}s")
        if (a.notes != b.notes) add("notes changed")
    }

    fun describe(e: Exercise) = "${e.sets}×${repRange(e)} @RIR ${e.rir}"
}

fun repRange(e: Exercise) = if (e.repsMin == e.repsMax) "${e.repsMin}" else "${e.repsMin}–${e.repsMax}"

fun kg(v: Double): String = fmtNum(v) + " kg"

/** A working weight for display: 0 means a bodyweight exercise. */
fun load(v: Double): String = if (v == 0.0) "bodyweight" else kg(v)

fun fmtNum(v: Double): String =
    if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')
