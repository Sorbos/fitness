package com.sorbos.fitness.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.sorbos.fitness.FitnessApp
import com.sorbos.fitness.MainActivity
import com.sorbos.fitness.domain.PlanParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class Milestone2FlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()


    private val outDir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screens").apply { mkdirs() }
    private val app get() = ApplicationProvider.getApplicationContext<FitnessApp>()

    @Before fun seed(): Unit = runBlocking {
        val repo = app.repository
        val plan = (PlanParser.parse(File("../skill/fitness-coach/references/example-plan.json").readText()) as PlanParser.Result.Ok).plan
        repo.importPlan(plan)
        val today = repo.today()
        (13 downTo 0).forEach { repo.logWeight(today.minusDays(it.toLong()), 81.4 - 0.08 * (13 - it)) }
        repo.startSession(repo.activePlan.first()!!.versionId, plan.workout("upper-a")!!)
        val s = repo.openSession.first()!!
        repeat(3) { repo.logSet(s.id, "bench-press", it, 60.0, 10, 2) }
        repeat(3) { repo.logSet(s.id, "chest-supported-row", it, 40.0, 11, 2) }
        repo.finishSession(s)
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.activityRule.scenario.onActivity { activity ->
            val root = activity.window.decorView
            val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            root.draw(canvas)
            ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.let { dialog ->
                canvas.drawColor(0x99000000.toInt())
                val dv = dialog.window!!.decorView
                canvas.save()
                canvas.translate((root.width - dv.width) / 2f, (root.height - dv.height) / 2f)
                dv.draw(canvas)
                canvas.restore()
            }
            File(outDir, "m2-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun click(text: String) {
        val m = hasText(text) and hasClickAction()
        rule.waitUntilAtLeastOneExists(m, 5_000)
        rule.onAllNodes(m).onFirst().performClick()
    }

    @Test fun settingsWeightHistoryContextEditVersions() {
        rule.waitUntilAtLeastOneExists(hasText("Start Lower A"), 5_000)
        shot("01-today")

        // Settings: set the goal.
        click("Settings")
        rule.waitUntilAtLeastOneExists(hasText("Goal weight"), 5_000)
        rule.onNode(hasSetTextAction() and hasText("Age")).performTextReplacement("33")
        rule.onNode(hasSetTextAction() and hasText("Height")).performTextReplacement("183")
        rule.onNode(hasSetTextAction() and hasText("Goal weight")).performTextReplacement("77")
        shot("02-settings")
        click("Save")
        rule.waitUntilAtLeastOneExists(hasText("Start Lower A"), 5_000)

        // Weight tab: trend from the seeded two weeks, then update today's weigh-in.
        click("Weight")
        rule.waitUntilAtLeastOneExists(hasText("Goal: 77 kg", substring = true), 5_000)
        rule.onNodeWithText("Rate: -0.56 kg/week", substring = true).assertExists()
        rule.onNode(hasSetTextAction()).performTextReplacement("80.2")
        click("Update")
        rule.waitUntilAtLeastOneExists(hasText("Today: 80.2 kg"), 5_000)
        shot("03-weight")

        // History: open the workout and fix a set.
        click("History")
        click("Upper A")
        rule.waitUntilAtLeastOneExists(hasText("Chest-supported row"), 5_000)
        rule.onAllNodes(hasText("40 kg × 11 @2")).onFirst().performClick()
        rule.waitUntilAtLeastOneExists(hasText("Fix set"), 5_000)
        rule.onAllNodes(hasText("+")).onFirst().performClick()
        shot("04-fix-set")
        click("Save")
        rule.waitUntilAtLeastOneExists(hasText("40 kg × 12 @2"), 5_000)
        shot("05-session")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        // Plan tab: copy context.
        click("Plan")
        click("Copy context")
        shot("06-plan")
        lateinit var clip: ClipboardManager
        rule.activityRule.scenario.onActivity { clip = it.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
        rule.waitUntil(5_000) { clip.primaryClip != null } // the export is built in the background
        val text = clip.primaryClip!!.getItemAt(0).text.toString()
        assertTrue(text, text.startsWith("# fitness-context/v1"))
        assertTrue(text, text.contains("Goal weight 77 kg"))
        assertTrue(text, text.contains("chest-supported-row: 40×12 @2, 40×11 @2, 40×11 @2"))
        assertTrue(text, text.contains("bench-press 62.5 kg (0 misses)"))
        File(outDir, "m2-context.md").writeText(text)

        // Edit plan: bench to 4 sets, save.
        click("Edit plan")
        rule.waitUntilAtLeastOneExists(hasText("Barbell bench press"), 5_000)
        click("Barbell bench press")
        rule.waitUntilAtLeastOneExists(hasText("Edit exercise"), 5_000)
        rule.onAllNodes(hasText("+")).onFirst().performClick() // sets 3 → 4
        shot("07-edit-exercise")
        click("Done")
        rule.waitUntilAtLeastOneExists(hasText("4×6–10 @RIR 2 · rest 150s"), 5_000)
        shot("08-edit-plan")
        click("Save")
        rule.waitUntilAtLeastOneExists(hasText("Plan history"), 5_000)
        val saved = runBlocking { app.repository.activePlan.first()!!.plan }
        assertEquals(4, saved.workout("upper-a")!!.exercises[0].sets)
        assertEquals(listOf("Edited in app: Upper A › Barbell bench press: sets 3 → 4"), saved.changes)
        assertEquals(62.5, runBlocking { app.repository.currentWeights()["bench-press"] })

        click("Plan history")
        rule.waitUntilAtLeastOneExists(hasText("Edited in app", substring = true), 5_000)
        shot("09-plan-history")
        assertEquals(LocalDate.now(), app.repository.today())
    }
}
