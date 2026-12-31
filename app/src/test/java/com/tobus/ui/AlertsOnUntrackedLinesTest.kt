package com.tobus.ui

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.notifications.StopArrivalLiveNotifier
import com.tobus.ui.arrivalalerts.QuickOneShotAlertDialog
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Line 40 never publishes positions, and alerts follow only vehicles with a position. The quick alert promised
 * "we'll alert you when the next bus is within 10 min" and then ended with "no buses in service": both false.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it-w412dp-h915dp-xxhdpi")
class AlertsOnUntrackedLinesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMillis = 1_798_126_860_000L
    private val stop = TransitStop("1829", "1829", "Carrera Est", 45.0790, 7.6350, directionId = 0)

    private fun showQuickAlert(line: String) {
        composeRule.setContent {
            ToBusTheme {
                QuickOneShotAlertDialog(
                    stop = stop,
                    lineCode = line,
                    headsign = "Caio Mario",
                    lineArrivals = listOf(StopArrival(line, "Caio Mario", nowMillis / 1000L + 25 * 60L, isRealtime = false)),
                    existingOneShotRule = null,
                    isLiveActive = false,
                    nowMillis = nowMillis,
                    onCheckLineWithoutLivePositions = { it == "40" },
                    onStartOneShot = { _, _, _, _ -> },
                    onCancelExisting = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertTexts(warning: Int, promise: Int) {
        composeRule.onAllNodesWithText("non trasmette la posizione", substring = true).assertCountEquals(warning)
        composeRule.onAllNodesWithText("Ti avviserà quando", substring = true).assertCountEquals(promise)
    }

    @Test
    fun quickAlertWarnsInsteadOfPromising() {
        showQuickAlert("40")
        assertTexts(warning = 1, promise = 0)
    }

    @Test
    fun quickAlertIsUnchangedOnTrackedLines() {
        showQuickAlert("4")
        assertTexts(warning = 0, promise = 1)
    }

    @Test
    fun endedAlertDoesNotClaimThatNoBusIsRunning() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val rule = StopArrivalAlertRule(
            id = "r40", lineCode = "40", stopId = "1829", stopCode = "1829", stopName = "Carrera Est",
            directionId = 0, lat = 45.0790, lon = 7.6350,
        )
        StopArrivalLiveNotifier.postOneShotAutoEndedNotification(
            context, rule, reasonEmptyLine = true, lineWithoutLivePositions = true,
        )
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val text = shadowOf(manager).allNotifications.single().extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(text, "non trasmette la posizione" in text)
        assertFalse(text, "in servizio" in text)
    }
}
