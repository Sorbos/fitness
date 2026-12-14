package com.sorbos.fitness.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import org.robolectric.shadows.ShadowDialog
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import com.sorbos.fitness.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Drives the real app: starter plan → import → start → log sets → rest
 * timer → finish → progression results. Screenshots go to
 * app/build/screens when SCREENSHOT_DIR isn't set.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WorkoutFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val outDir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screens").apply { mkdirs() }

    /** Draws the activity window plus any open dialog window on top of it (dims the background like the real thing). */
    private fun shot(name: String) {
        rule.waitForIdle()
        rule.activityRule.scenario.onActivity { activity ->
            val root = activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            root.draw(canvas)
            val dialog = ShadowDialog.getLatestDialog()
            if (dialog != null && dialog.isShowing) {
                canvas.drawColor(0x99000000.toInt())
                val dv = dialog.window!!.decorView
                canvas.save()
                canvas.translate((root.width - dv.width) / 2f, (root.height - dv.height) / 2f)
                dv.draw(canvas)
                canvas.restore()
            }
            File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun clickText(text: String) {
        rule.waitUntilAtLeastOneExists(hasText(text), 5_000)
        rule.onNodeWithText(text).performClick()
    }

    @Test fun importStartLogFinish() {
        rule.waitUntilAtLeastOneExists(hasText("No plan yet"), 5_000)
        shot("01-empty")

        clickText("Import a plan")
        clickText("Use starter plan")
        rule.waitUntilAtLeastOneExists(hasText("Accept"), 5_000)
        shot("02-import-preview")
        clickText("Accept")
        rule.waitUntilAtLeastOneExists(hasText("1. Upper A"), 5_000)
        shot("03-plan")

        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitUntilAtLeastOneExists(hasText("Start Upper A"), 5_000)
        shot("04-today")
        clickText("Start Upper A")

        // Bench: three sets at the working weight, reps bumped to the top of the range.
        rule.waitUntilAtLeastOneExists(hasContentDescription("Log set"), 5_000)
        repeat(3) { n ->
            repeat(4) { rule.onAllNodes(hasText("+")).onFirst().performClick() } // reps 6 → 10
            rule.onAllNodesWithContentDescription("Log set").onFirst().performClick()
            // The set is written to the database asynchronously; wait until it shows.
            rule.waitUntil(5_000) { rule.onAllNodes(hasText("60 kg × 10  @2")).fetchSemanticsNodes().size == n + 1 }
        }
        rule.waitUntilAtLeastOneExists(hasText("✓ All sets done"), 5_000)
        shot("05-bench-done")
        clickText("Skip")
        rule.waitUntilDoesNotExist(hasText("Skip"), 5_000)

        // Row has no weight yet: "Weight?" asks for a starting weight.
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Chest-supported row"))
        rule.onAllNodes(hasText("Weight?")).onFirst().performClick()
        rule.waitUntilAtLeastOneExists(hasText("Starting weight: Chest-supported row"), 5_000)
        rule.onNode(hasSetTextAction()).performTextReplacement("40")
        shot("06-starting-weight")
        clickText("OK")
        rule.waitUntilAtLeastOneExists(hasText("40 kg"), 5_000)
        shot("07-workout")

        clickText("Finish workout")
        clickText("Finish")
        rule.waitUntilAtLeastOneExists(hasText("Workout done"), 5_000)
        rule.onNodeWithText("↑ Barbell bench press: 60 kg → 62.5 kg").assertExists()
        shot("08-results")
        clickText("OK")
        rule.waitUntilAtLeastOneExists(hasText("Start Lower A"), 5_000)
        shot("09-today-after")
    }
}
