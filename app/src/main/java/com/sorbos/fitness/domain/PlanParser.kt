package com.sorbos.fitness.domain

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

object PlanParser {
    const val FORMAT = "fitness-plan/v1"

    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = false
        explicitNulls = false
        prettyPrint = true
    }

    private val kebab = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
    private val fence = Regex("```([a-zA-Z]*)[ \\t]*\\r?\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)

    sealed interface Result {
        data class Ok(val plan: Plan, val json: String) : Result
        data class Error(val messages: List<String>) : Result
    }

    /**
     * Pulls the plan JSON out of whatever was pasted: a ```json fenced block
     * (surrounding chat text is ignored) or bare JSON. Returns the JSON text,
     * or an error message.
     */
    fun extractJson(text: String): kotlin.Result<String> {
        val blocks = fence.findAll(text)
            .filter { it.groupValues[1].isEmpty() || it.groupValues[1].equals("json", ignoreCase = true) }
            .map { it.groupValues[2].trim() }
            .toList()
        if (blocks.size == 1) return kotlin.Result.success(blocks[0])
        if (blocks.size > 1) return failure("Found ${blocks.size} JSON blocks. Paste only the plan.")
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) kotlin.Result.success(text.substring(start, end + 1))
        else failure("No plan found. Paste the JSON block from Claude.")
    }

    fun parse(text: String): Result {
        val raw = extractJson(text).getOrElse { return Result.Error(listOf(it.message ?: "No plan found")) }
        val plan = try {
            json.decodeFromString(Plan.serializer(), raw)
        } catch (e: SerializationException) {
            return Result.Error(listOf(firstLine(e.message)))
        } catch (e: IllegalArgumentException) {
            return Result.Error(listOf(firstLine(e.message)))
        }
        val errors = validate(plan)
        return if (errors.isEmpty()) Result.Ok(plan, raw) else Result.Error(errors)
    }

    private fun failure(message: String) = kotlin.Result.failure<String>(IllegalArgumentException(message))

    /** Decodes a plan that was validated before it was stored. */
    fun decodeStored(raw: String): Plan = json.decodeFromString(Plan.serializer(), raw)

    fun encode(plan: Plan): String = json.encodeToString(Plan.serializer(), plan)

    private val compact = Json(json) { prettyPrint = false }

    /** One line; used in the context export to keep the paste short. */
    fun encodeCompact(plan: Plan): String = compact.encodeToString(Plan.serializer(), plan)

    fun validate(plan: Plan): List<String> {
        val errors = mutableListOf<String>()
        if (plan.format != FORMAT) errors += "format must be \"$FORMAT\" (got \"${plan.format}\")"
        if (plan.name.isBlank()) errors += "name is empty"
        if (plan.rotation.size !in 1..10) errors += "rotation must have 1–10 workouts (has ${plan.rotation.size})"

        plan.rotation.groupingBy { it.id }.eachCount().filter { it.value > 1 }.keys
            .forEach { errors += "workout id \"$it\" is used more than once" }

        val namesById = mutableMapOf<String, String>()
        for (w in plan.rotation) {
            val wp = w.name.ifBlank { w.id }
            if (!kebab.matches(w.id)) errors += "$wp: id \"${w.id}\" must be kebab-case"
            if (w.name.isBlank()) errors += "${w.id}: name is empty"
            if (w.exercises.size !in 1..12) errors += "$wp: must have 1–12 exercises (has ${w.exercises.size})"
            w.exercises.groupingBy { it.id }.eachCount().filter { it.value > 1 }.keys
                .forEach { errors += "$wp: exercise id \"$it\" is used more than once" }

            for (e in w.exercises) {
                val p = "$wp › ${e.name.ifBlank { e.id }}"
                if (!kebab.matches(e.id)) errors += "$p: id \"${e.id}\" must be kebab-case"
                if (e.name.isBlank()) errors += "$p: name is empty"
                if (e.sets !in 1..10) errors += "$p: sets must be 1–10"
                if (e.reps.size != 2) {
                    errors += "$p: reps must be [min, max]"
                } else if (e.repsMin < 1 || e.repsMax > 100 || e.repsMin > e.repsMax) {
                    errors += "$p: reps [${e.repsMin}, ${e.repsMax}] must satisfy 1 ≤ min ≤ max ≤ 100"
                }
                if (e.rir !in 0..5) errors += "$p: rir must be 0–5"
                if (e.weight != null && (e.weight < 0 || e.weight > 1000)) errors += "$p: weight must be 0–1000 kg"
                if (e.increment <= 0 || e.increment > 50) errors += "$p: increment must be > 0 and ≤ 50"
                if (e.rest !in 0..900) errors += "$p: rest must be 0–900 seconds"
                val prior = namesById.putIfAbsent(e.id, e.name)
                if (prior != null && prior != e.name) {
                    errors += "$p: id \"${e.id}\" is also used for \"$prior\"; one lift, one id"
                }
            }
        }
        return errors
    }

    // kotlinx messages end with a dump of the JSON input; the first line is the useful part.
    private fun firstLine(message: String?): String =
        (message ?: "Invalid JSON").lineSequence().first().take(300)
}
