package com.tobus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.tobus.data.model.AppLocale
import com.tobus.ui.screens.StopArrivalAlertsScreen
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The arrival alerts lie over the map and the settings, still there underneath. On a tablet (25/12/2026) a tap beside the
 * column reached the navigation bar and the line button below: the line picker opened where nobody could see it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArrivalAlertsScreenTouchTest {
    @get:Rule
    val compose = createComposeRule()

    private var touchesUnderneath = 0
    private var dismissed = 0

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun systemLanguage() = AppLocale.setTestLocaleOverride(null)

    private fun show() = compose.setContent {
        ToBusTheme {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().clickable { touchesUnderneath++ })
                StopArrivalAlertsScreen(
                    rules = emptyList(),
                    activeLiveRuleIds = emptySet(),
                    allLines = emptyList(),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = { emptyList() },
                    onSaveRule = {},
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onStopLiveTracking = {},
                    onDismiss = { dismissed++ },
                )
            }
        }
    }

    private fun tapAt(xShare: Float, yShare: Float) =
        compose.onRoot().performTouchInput {
            down(Offset(width * xShare, height * yShare))
            up()
        }

    @Test
    @Config(qualifiers = "w1680dp-h1050dp-xhdpi")
    fun besideTheColumnOfATabletNothingUnderneathIsTouched() {
        show()
        tapAt(0.03f, 0.5f)
        tapAt(0.97f, 0.1f)
        compose.waitForIdle()
        assertEquals(0, touchesUnderneath)
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-xxhdpi")
    fun onAPhoneTheTitleDoesNotLetTouchesThrough() {
        show()
        compose.onNodeWithText("Avvisi di arrivo").performTouchInput {
            down(center)
            up()
        }
        compose.waitForIdle()
        assertEquals(0, touchesUnderneath)
    }

    @Test
    @Config(qualifiers = "w1680dp-h1050dp-xhdpi")
    fun theButtonsOfTheScreenStillWork() {
        show()
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Indietro")).performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
    }
}
