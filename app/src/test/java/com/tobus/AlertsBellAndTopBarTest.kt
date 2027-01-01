package com.tobus

import com.tobus.data.preferences.getReadAlertFingerprints
import com.tobus.data.preferences.markAlertFingerprintsRead
import com.tobus.data.preferences.markAlertFingerprintsSeen
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.ui.map.computeAlertsBellUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertsBellAndTopBarTest {

    private fun sampleAlert(
        id: String,
        header: String,
        lines: Set<String> = emptySet(),
    ): ServiceAlertInfo = ServiceAlertInfo(
        id = id,
        headerText = header,
        descriptionText = "Dettaglio avviso $id",
        affectedLines = lines,
    )

    @Test
    fun computeAlertsBellUiState_hidesUnreadBadgeAfterReadWhileKeepingLineBellColored() {
        val lineAlert = sampleAlert(
            id = "dev-12",
            header = "Deviazione linea 12 per lavori in Corso Vittorio",
            lines = setOf("12"),
        )
        val generalAlert1 = sampleAlert(
            id = "gen-1",
            header = "Deviazione linea 4 per evento",
            lines = setOf("4"),
        )
        val generalAlert2 = sampleAlert(
            id = "gen-2",
            header = "Lavori notturni linea 55",
            lines = setOf("55"),
        )
        val allAlerts = listOf(lineAlert, generalAlert1, generalAlert2)

        // 1. General-only unread alerts -> shows numeric badge, no line accent
        val generalUnread = computeAlertsBellUiState(
            lineAlerts = emptyList(),
            allAlerts = listOf(generalAlert1, generalAlert2),
            readAlertFingerprints = emptySet(),
            favoriteLines = listOf("4", "55"),
        )
        assertNull(generalUnread.lineAlertCategory)
        assertEquals(2, generalUnread.badgeCount)
        assertEquals(2, generalUnread.unreadGeneralAlertCount)
        assertFalse(generalUnread.isLineAlertBadge)

        // 2. After reading all general alerts -> badge count drops to 0
        val generalReadFps = listOf(generalAlert1, generalAlert2)
            .flatMap { FavoriteAlertNotifier.computeAlertFingerprints(it) }
            .toSet()
        val generalRead = computeAlertsBellUiState(
            lineAlerts = emptyList(),
            allAlerts = listOf(generalAlert1, generalAlert2),
            readAlertFingerprints = generalReadFps,
            favoriteLines = listOf("4", "55"),
        )
        assertNull(generalRead.lineAlertCategory)
        assertEquals(0, generalRead.badgeCount)
        assertEquals(0, generalRead.unreadGeneralAlertCount)

        // 3. Unread line alert -> shows line badge and colored bell category
        val lineUnread = computeAlertsBellUiState(
            lineAlerts = listOf(lineAlert),
            allAlerts = allAlerts,
            readAlertFingerprints = emptySet(),
            favoriteLines = listOf("4", "55"),
        )
        assertNotNull(lineUnread.lineAlertCategory)
        assertEquals(ServiceAlertCategory.DISRUPTION, lineUnread.lineAlertCategory)
        assertEquals(1, lineUnread.badgeCount)
        assertTrue(lineUnread.isLineAlertBadge)

        // 4. After reading ALL alerts (including the line alert) -> badge clears to 0,
        //    but lineAlertCategory remains non-null so the bell icon stays colored!
        val allReadFps = allAlerts
            .flatMap { FavoriteAlertNotifier.computeAlertFingerprints(it) }
            .toSet()
        val lineRead = computeAlertsBellUiState(
            lineAlerts = listOf(lineAlert),
            allAlerts = allAlerts,
            readAlertFingerprints = allReadFps,
            favoriteLines = listOf("4", "55"),
        )
        assertEquals(ServiceAlertCategory.DISRUPTION, lineRead.lineAlertCategory)
        assertEquals(0, lineRead.badgeCount)
        assertEquals(0, lineRead.unreadLineAlertCount)
        assertEquals(0, lineRead.unreadGeneralAlertCount)
        assertFalse(lineRead.isLineAlertBadge)

        // 5. A brand-new unread alert arrives later -> badge reappears with count 1
        val newAlert = sampleAlert(
            id = "gen-3",
            header = "Sciopero mezzi GTT domani",
            lines = setOf("4", "15"),
        )
        val afterNewAlert = computeAlertsBellUiState(
            lineAlerts = listOf(lineAlert),
            allAlerts = allAlerts + newAlert,
            readAlertFingerprints = allReadFps,
            favoriteLines = listOf("4", "55"),
        )
        assertEquals(ServiceAlertCategory.DISRUPTION, afterNewAlert.lineAlertCategory)
        assertEquals(1, afterNewAlert.badgeCount)
        assertFalse(afterNewAlert.isLineAlertBadge)
    }

    /** Video of 31/12/2026: 1 on the 10, 9+ on the 3 and on the 18, which had no notice at all. */
    @Test
    fun theBadgeLeavesOutTheNoticesOfOtherLines() {
        val others = (60..75).map { sampleAlert("o$it", "Linea $it deviata", setOf("$it")) }
        val favorite = sampleAlert("f", "Intensificazione linee 4 e 10", setOf("4", "10"))
        fun badge(all: List<ServiceAlertInfo>) = computeAlertsBellUiState(
            lineAlerts = emptyList(),
            allAlerts = all,
            readAlertFingerprints = emptySet(),
            favoriteLines = listOf("3", "10"),
        ).badgeCount
        assertEquals(0, badge(others))
        assertEquals(1, badge(others + favorite))
    }

    @Test
    fun preferences_readAlertFingerprints_persistIndependentlyFromNotificationSeenFingerprints() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ToBusPreferences.getInstance(context)
        val now = 1_765_000_000_000L

        val alert = sampleAlert(
            id = "persist-alert-1",
            header = "Deviazione temporanea linea 12",
            lines = setOf("12"),
        )
        val fps = FavoriteAlertNotifier.computeAlertFingerprints(alert).toSet()

        // Notification baseline seeding must not silently mark in-app alerts as read
        prefs.markAlertFingerprintsSeen(fps, nowMillis = now)
        assertFalse(prefs.getReadAlertFingerprints(nowMillis = now).keys.any { it in fps })

        // Explicit in-app read persists across lookups
        prefs.markAlertFingerprintsRead(fps, nowMillis = now)
        val stored = prefs.getReadAlertFingerprints(nowMillis = now + 5_000L)
        assertTrue(fps.all { it in stored })
    }
}
