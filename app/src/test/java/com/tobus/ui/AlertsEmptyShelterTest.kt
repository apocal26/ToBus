package com.tobus.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.illustration.AlertsEmptyShelter
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The stop with its shelter shown while there is no arrival alert. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertsEmptyShelterTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show(reducedMotion: Boolean) {
        composeRule.setContent {
            ToBusTheme {
                CompositionLocalProvider(LocalToBusReducedMotion provides reducedMotion) {
                    Box(Modifier.width(300.dp)) { AlertsEmptyShelter() }
                }
            }
        }
    }

    private fun touchEverything() {
        val scene = composeRule.onNodeWithTag("alerts_empty_shelter")
        scene.performTouchInput { click(Offset(width * 0.25f, centerY)) }
        // Twice in a row on the bus: the second finds it already leaving
        scene.performTouchInput { click(Offset(width * 0.75f, centerY)) }
        scene.performTouchInput { click(Offset(width * 0.75f, centerY)) }
        for (direction in listOf(-1f, 1f)) {
            scene.performTouchInput {
                down(center)
                repeat(12) { moveBy(Offset(direction * width / 6f, 0f)) }
                up()
            }
        }
    }

    /** waitForIdle returns only when nothing asks for another frame: a scene that never rests would drain the battery. */
    @Test
    fun itComesToRestAfterEveryGesture() {
        show(reducedMotion = false)
        composeRule.waitForIdle()
        val before = composeRule.mainClock.currentTime
        touchEverything()
        composeRule.waitForIdle()
        assertTrue(composeRule.mainClock.currentTime - before < 20_000)
    }

    @Test
    fun withReducedMotionNothingMoves() {
        show(reducedMotion = true)
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        val before = composeRule.mainClock.currentTime
        touchEverything()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertTrue(composeRule.mainClock.currentTime - before < 1_500)
    }

    /** The text under it already says that there are no alerts. */
    @Test
    fun talkBackDoesNotReadIt() {
        show(reducedMotion = true)
        composeRule.onNodeWithTag("alerts_empty_shelter")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }
}
