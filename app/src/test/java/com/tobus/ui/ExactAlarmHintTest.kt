package com.tobus.ui

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tobus.ui.arrivalalerts.ExactAlarmHint
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/** Since the introduction no longer asks for the permission (31/12/2026), the quick alert has to say it is missing. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ExactAlarmHintTest {
    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() = ShadowAlarmManager.reset()

    @Test
    fun `the quick alert offers to be on time only while the permission is missing`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        composeRule.setContent { ToBusTheme { ExactAlarmHint() } }
        composeRule.onNodeWithTag("quick_alert_exact_alarm_hint").assertExists().assertHasClickAction()
    }

    @Test
    fun `with the permission it says nothing`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        composeRule.setContent { ToBusTheme { ExactAlarmHint() } }
        composeRule.onNodeWithTag("quick_alert_exact_alarm_hint").assertDoesNotExist()
    }
}
