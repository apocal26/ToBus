package com.tobus.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.tobus.ui.foundation.hiddenFromTalkBack
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Content under a full screen one leaves the accessibility tree, and is back when that screen closes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HiddenFromTalkBackTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `covered content cannot be reached until it is uncovered`() {
        var covered by mutableStateOf(true)
        composeRule.setContent {
            Box(Modifier.hiddenFromTalkBack(covered)) { Text("Rimuovi fermata preferita") }
        }
        composeRule.onNodeWithText("Rimuovi fermata preferita").assertDoesNotExist()

        covered = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Rimuovi fermata preferita").assertIsDisplayed()
    }
}
