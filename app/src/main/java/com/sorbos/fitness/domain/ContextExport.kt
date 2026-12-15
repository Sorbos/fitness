package com.sorbos.fitness.domain

import java.time.LocalDate
import java.util.Locale

/** What the context export needs to know, gathered by the repository. */
data class ContextInput(
    val today: LocalDate,
    val ageYears: Int?,
    val heightCm: Int?,
    val goalKg: Double?,
    val targetRatePerWeek: Double?,
    val weighIns: List<WeighIn>,
    /** exerciseId → (working weight, misses) */
    val working: Map<String, Pair<Double, Int>>,
    val sessions: List<ExportSession>,
    val plan: Plan?,
    /** Health Connect days (null when not connected): adds the Recovery section. */
    val health: List<DayHealth>? = null,
)

data class ExportSession(val date: LocalDate, val workoutName: String, val sets: List<ExportSet>)

data class ExportSet(val exerciseId: String, val weight: Double, val reps: Int, val rir: Int)

/** Builds the `fitness-context/v1` Markdown that the user pastes into Claude. */
object ContextExport {
    const val FORMAT = "fitness-context/v1"

    fun build(input: ContextInput): String = buildString {
        appendLine("# $FORMAT")
        appendLine("Exported: ${input.today}")
        appendLine()

        appendLine("## Profile")
        val profile = listOfNotNull(
            input.ageYears?.let { "Age $it" },
            input.heightCm?.let { "Height $it cm" },
            input.goalKg?.let { "Goal weight ${fmtNum(it)} kg" },
            input.targetRatePerWeek?.let { "Target rate ${fmtNum(it)} kg/week" },
        )
        appendLine(if (profile.isEmpty()) "Not set" else profile.joinToString(" · "))
        appendLine()

        appendLine("## Bodyweight (7-day average)")
        val trend = WeightTrend.compute(input.weighIns, input.today, input.goalKg)
        if (trend.average7 == null) {
            appendLine("No weigh-ins in the last 7 days")
        } else {
            val parts = mutableListOf("Today ${one(trend.average7)}")
            WeightTrend.average7(input.weighIns, input.today.minusDays(7))?.let { parts += "1 wk ago ${one(it)}" }
            WeightTrend.average7(input.weighIns, input.today.minusDays(14))?.let { parts += "2 wk ago ${one(it)}" }
            parts += "Rate " + (trend.ratePerWeek?.let { signed(it) + " kg/wk" } ?: "not enough data")
            trend.weeksToGoal?.let { parts += "ETA ~${Math.round(it)} wk" }
            appendLine(parts.joinToString(" · "))
        }
        val recent = input.weighIns.filter { it.date.isAfter(input.today.minusDays(28)) && !it.date.isAfter(input.today) }
        if (recent.isNotEmpty()) {
            appendLine("Daily (last 28 days): " + recent.joinToString(", ") { "${it.date.toString().substring(5)} ${fmtNum(it.kg)}" })
        }
        appendLine()

        input.health?.let { appendRecovery(it, input.today) }

        appendLine("## Working weights")
        val ids = input.plan?.rotation?.flatMap { w -> w.exercises.map { it.id } }?.distinct().orEmpty()
        val ordered = ids + input.working.keys.filter { it !in ids }.sorted()
        val lines = ordered.mapNotNull { id ->
            input.working[id]?.let { (w, m) -> "$id ${kg(w)} ($m ${if (m == 1) "miss" else "misses"})" }
        }
        appendLine(if (lines.isEmpty()) "None yet" else lines.joinToString(" · "))
        appendLine()

        appendLine("## Sessions (last 28 days)")
        val sessions = input.sessions.filter { it.date.isAfter(input.today.minusDays(28)) }.sortedBy { it.date }
        if (sessions.isEmpty()) appendLine("None")
        sessions.forEach { s ->
            appendLine("### ${s.date} · ${s.workoutName}")
            s.sets.groupBy { it.exerciseId }.forEach { (id, sets) ->
                appendLine("$id: " + sets.joinToString(", ") { "${fmtNum(it.weight)}×${it.reps} @${it.rir}" })
            }
        }
        appendLine()

        appendLine("## Active plan")
        if (input.plan == null) {
            appendLine("None")
        } else {
            appendLine("Weights are left out of this plan on purpose; the current working weights are listed above.")
            appendLine("```json")
            appendLine(PlanParser.encodeCompact(withoutWeights(input.plan)))
            appendLine("```")
        }
    }

    private fun StringBuilder.appendRecovery(days: List<DayHealth>, today: LocalDate) {
        appendLine("## Recovery (watch via Health Connect, last 14 days)")
        val recent = days.filter { it.date.isAfter(today.minusDays(14)) && !it.date.isAfter(today) }
        if (recent.isEmpty()) {
            appendLine("No data")
            appendLine()
            return
        }
        Recovery.summary(days, today)?.let { s ->
            val usual = listOfNotNull(
                s.sleepUsualMin?.let { "sleep ${Recovery.hm(it)}" },
                s.restingHrUsual?.let { "resting HR $it" },
                s.hrvUsual?.let { "HRV ${Math.round(it)} ms" },
            )
            if (usual.isNotEmpty()) appendLine("Usual (14-day median): " + usual.joinToString(" · "))
        }
        recent.forEach { d ->
            val parts = listOfNotNull(
                d.sleepMin?.let { "sleep ${Recovery.hm(it)}" },
                d.restingHr?.let { "RHR $it" },
                d.hrvMs?.let { "HRV ${Math.round(it)} ms" },
                d.steps?.let { "steps $it" + if (d.date == today) " (so far)" else "" },
            )
            appendLine("${d.date.toString().substring(5)}: " + parts.joinToString(" · "))
        }
        appendLine()
    }

    /**
     * The exported plan drops `weight` so that Claude echoing the plan back can't
     * reset weights the app has progressed since the plan was imported.
     */
    fun withoutWeights(plan: Plan): Plan = plan.copy(
        rotation = plan.rotation.map { w -> w.copy(exercises = w.exercises.map { it.copy(weight = null) }) },
    )

    private fun one(v: Double) = String.format(Locale.ROOT, "%.1f", v)
    private fun signed(v: Double) = (if (v > 0) "+" else if (v < 0) "−" else "") + String.format(Locale.ROOT, "%.2f", kotlin.math.abs(v))
}
