package com.sorbos.fitness.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.sorbos.fitness.FitnessApp
import com.sorbos.fitness.MainActivity
import com.sorbos.fitness.data.Profile
import com.sorbos.fitness.data.Session
import com.sorbos.fitness.data.SetLog
import com.sorbos.fitness.domain.PlanParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class Milestone3FlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val outDir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screens").apply { mkdirs() }
    private val app get() = ApplicationProvider.getApplicationContext<FitnessApp>()

    /** Eight weeks of training (bench creeping up, pull-up reps climbing) and daily weigh-ins drifting down. */
    @Before fun seed(): Unit = runBlocking {
        val repo = app.repository
        val dao = app.database.dao()
        val plan = (PlanParser.parse(File("../skill/fitness-coach/references/example-plan.json").readText()) as PlanParser.Result.Ok).plan
        repo.importPlan(plan)
        repo.saveProfile(Profile(goalKg = 77.0))
        val today = repo.today()
        val versionId = repo.activePlan.first()!!.versionId
        val zone = ZoneId.systemDefault()
        val wobble = listOf(0.3, -0.2, 0.1, -0.4, 0.2, 0.0, -0.1)
        (55 downTo 0).forEach { back ->
            if (back % 9 != 4) repo.logWeight(today.minusDays(back.toLong()), 81.6 - 0.07 * (55 - back) + wobble[back % 7])
        }
        // Sessions on a 2-2-3 day pattern, alternating upper and lower.
        var back = 54
        var n = 0
        while (back >= 1) {
            val day = today.minusDays(back.toLong())
            val at = day.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
            val upper = n % 2 == 0
            val sid = dao.insertSession(Session(planVersionId = versionId, workoutId = if (upper) "upper-a" else "lower-a", workoutName = if (upper) "Upper A" else "Lower A", startedAt = at - 3_600_000, finishedAt = at))
            fun log(ex: String, w: Double, reps: List<Int>) = reps.forEachIndexed { i, r ->
                runBlocking { dao.insertSet(SetLog(sessionId = sid, exerciseId = ex, setIndex = i, weightKg = w, reps = r, rir = 2, loggedAt = at, dayOverride = false)) }
            }
            val week = n / 4
            if (upper) {
                val bench = 60.0 + 2.5 * (week / 2)
                log("bench-press", bench, listOf(8 + week % 2 * 2, 8 + week % 2, 8))
                log("pull-up", 0.0, listOf(5 + week / 2, 5 + week / 3, 5))
            } else {
                log("leg-press", 140.0 + 10 * (week / 3), listOf(10, 9, 9))
            }
            n++
            back -= if (n % 3 == 0) 3 else 2
        }
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.activityRule.scenario.onActivity { activity ->
            val root = activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bmp))
            File(outDir, "m3-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun click(text: String) {
        val m = hasText(text) and hasClickAction()
        rule.waitUntilAtLeastOneExists(m, 5_000)
        rule.onAllNodes(m).onFirst().performClick()
    }

    @Test fun chartsAndProgress() {
        rule.waitUntilAtLeastOneExists(hasText("Start Upper A"), 5_000)

        click("Weight")
        rule.waitUntilAtLeastOneExists(hasContentDescription("Bodyweight chart", substring = true), 5_000)
        shot("01-weight")
        rule.onAllNodes(hasContentDescription("Bodyweight chart", substring = true)).onFirst()
            .performTouchInput { click(Offset(width * 0.7f, height / 2f)) }
        shot("02-weight-tip")
        click("All")
        shot("03-weight-all")

        click("Progress")
        rule.waitUntilAtLeastOneExists(hasText("Barbell bench press"), 5_000)
        rule.waitUntilAtLeastOneExists(hasText("Workouts per week"), 5_000)
        shot("04-progress")

        click("Barbell bench press")
        rule.waitUntilAtLeastOneExists(hasText("Est. 1RM"), 5_000)
        rule.waitUntilAtLeastOneExists(hasText("Personal record"), 5_000)
        shot("05-bench")
        rule.onAllNodes(hasContentDescription("Est. 1RM over", substring = true)).onFirst()
            .performTouchInput { click(Offset(width * 0.98f, height / 2f)) }
        shot("06-bench-tip")

        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        click("Pull-up (assisted if needed)")
        rule.waitUntilAtLeastOneExists(hasText("Best reps"), 5_000)
        shot("07-pullup")
    }
}
