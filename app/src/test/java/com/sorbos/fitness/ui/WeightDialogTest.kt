package com.sorbos.fitness.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression: at a common phone size (411dp wide), the weight dialog with the
 * platform default width re-measured forever. It now uses an explicit width.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class WeightDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun settlesAtPhoneSize() {
        rule.setContent { FitnessTheme { WeightDialog("W", null, "m", {}, {}) } }
        rule.onNodeWithText("OK").assertExists()
    }
}
