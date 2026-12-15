package com.sorbos.fitness.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.sorbos.fitness.FitnessApp
import com.sorbos.fitness.MainActivity
import com.sorbos.fitness.domain.DayHealth
import com.sorbos.fitness.domain.PlanParser
import com.sorbos.fitness.health.HealthSource
import com.sorbos.fitness.health.HealthStatus
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class HealthFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val outDir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screens").apply { mkdirs() }
    private val app get() = ApplicationProvider.getApplicationContext<FitnessApp>()

    private class FakeHealth : HealthSource {
        override val permissions = setOf("read")
        override suspend fun status() = HealthStatus.CONNECTED
        override suspend fun readDays(from: LocalDate, to: LocalDate, zone: ZoneId): List<DayHealth> {
            val wobble = listOf(12, -20, 5, 30, -8, 0, 18)
            return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.mapIndexed { i, d ->
                val last = d == to
                DayHealth(
                    date = d,
                    sleepMin = if (last) 352 else 430 + wobble[i % 7],
                    restingHr = if (last) 57 else 51 + i % 3,
                    hrvMs = if (last) 39.0 else 48.0 + wobble[i % 7] / 4.0,
                    steps = if (i % 9 == 4) null else 7000L + 400 * wobble[i % 7] + (if (last) -3000 else 0),
                )
            }.toList()
        }
    }

    @Before fun seed(): Unit = runBlocking {
        val plan = (PlanParser.parse(File("../skill/fitness-coach/references/example-plan.json").readText()) as PlanParser.Result.Ok).plan
        app.repository.importPlan(plan)
        app.healthSource = FakeHealth()
        // The app re-reads Health Connect whenever it comes back to the foreground.
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.activityRule.scenario.onActivity { activity ->
            val root = activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bmp))
            File(outDir, "m4-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun click(text: String) {
        val m = hasText(text) and hasClickAction()
        rule.waitUntilAtLeastOneExists(m, 5_000)
        rule.onAllNodes(m).onFirst().performClick()
    }

    @Test fun lastNightRecoveryAndSettings() {
        rule.waitUntilAtLeastOneExists(hasText("Last night"), 5_000)
        rule.waitUntilAtLeastOneExists(hasText("5 h 52"), 5_000)
        rule.waitUntilAtLeastOneExists(hasText("+5 vs usual"), 5_000)
        shot("01-today")

        click("Last night")
        rule.waitUntilAtLeastOneExists(hasText("Resting heart rate"), 5_000)
        shot("02-recovery")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        click("Settings")
        rule.waitUntilAtLeastOneExists(hasText("Connected. Last 14 days", substring = true), 5_000)
        shot("03-settings")
    }
}
