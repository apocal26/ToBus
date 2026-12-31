package com.tobus.widget

import android.app.Notification
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.tobus.core.AppLocale
import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.notifications.StopArrivalLiveNotifier
import com.tobus.notifications.StopNoticeKind
import com.tobus.notifications.StopNoticeStore
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.widgetconfig.StopsLiveWidgetPreviewCard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Suspended and moved stops in the stop widget and in the arrival notifications, from the GTT alerts feed of 25/12/2026 14:08 cut down to a few notices. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopNoticeStoreTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = 1_798_204_100_000L // 25/12/2026 14:08 in Turin
    private val raw = GtfsRtProtobufParser.parseServiceAlerts(
        checkNotNull(javaClass.getResourceAsStream("/gtt_alerts/stop_notices_20261225.pb")).readBytes(),
    )

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun systemLanguage() = AppLocale.setTestLocaleOverride(null)

    private fun saveAll(vararg codes: String) = StopNoticeStore.save(
        context,
        codes.toList(),
        ServiceAlertOrganizer.cleanAndDeduplicate(raw, now / 1000),
        ServiceAlertOrganizer.longRunning(raw, now / 1000),
        now,
    )

    @Test
    fun eachStopSaysWhatGttSaysOfIt() {
        saveAll("1276", "3244", "1949")
        // "Sospesa e avanzata in via Ivrea": there is another place to wait
        assertEquals(StopNoticeKind.MOVED, StopNoticeStore.saved(context, "1276", now))
        assertEquals(StopNoticeKind.SUSPENDED, StopNoticeStore.saved(context, "3244", now))
        assertNull(StopNoticeStore.saved(context, "1949", now))
    }

    @Test
    fun widgetsAndAlertsKeepEachOthersStops() {
        saveAll("1276")
        saveAll("3244")
        assertEquals(StopNoticeKind.MOVED, StopNoticeStore.saved(context, "1276", now))
        assertEquals(StopNoticeKind.SUSPENDED, StopNoticeStore.saved(context, "3244", now))
    }

    @Test
    fun aNoticeNotConfirmedForHalfADayIsDropped() {
        saveAll("3244")
        assertEquals(StopNoticeKind.SUSPENDED, StopNoticeStore.saved(context, "3244", now + 11 * 3_600_000L))
        assertNull(StopNoticeStore.saved(context, "3244", now + 13 * 3_600_000L))
        assertNull("Phone clock moved back", StopNoticeStore.saved(context, "3244", now - 60_000L))
    }

    @Test
    fun aSuspensionOfSomeDaysIsNotCalledASuspension() {
        fun kind(title: String, text: String) = StopNoticeKind.of(listOf(ServiceAlertInfo("1", title, text, emptySet())))
        assertEquals(
            StopNoticeKind.OTHER,
            kind(
                "Fermata n.20454 - Brandizzo (Albergo Pineta) temporaneamente sospesa",
                "Da sabato 28 novembre 2026 Per tutte le giornate del sabato dalle ore 6.00 alle ore 15.00 circa.",
            ),
        )
        assertEquals(
            StopNoticeKind.SUSPENDED,
            kind("Fermata n. 2823 \"Martiri della Libertà\" sospesa.", "Dalle ore 8.00 di giovedi' 22 ottobre 2026. Causa lavori Smat"),
        )
        assertNull(StopNoticeKind.of(emptyList()))
    }

    @Test
    fun theNoticeReplacesTheLinesAndAlsoTheTimeWhereThereIsNoRoom() {
        fun text(notice: StopNoticeKind?, narrow: Boolean) = stopWidgetSubtitle("1276", "2 linee", "16:52", notice, narrow)
        assertEquals("#1276 · 2 linee · 16:52", text(null, false))
        assertEquals("#1276 · 16:52", text(null, true))
        assertEquals("#1276 · ⚠\uFE0E spostata · 16:52", text(StopNoticeKind.MOVED, false))
        assertEquals("⚠\uFE0E sospesa", text(StopNoticeKind.SUSPENDED, true))
    }

    @Test
    fun anEmptyBoardGivesTheReasonOnlyWhenItWasReallyRead() {
        fun text(nothingRead: Boolean) =
            stopWidgetEmptyMessage("Campus Einaudi", emptyList(), savedBoardTime = null, nothingRead, StopNoticeKind.SUSPENDED)
        assertEquals("Fermata sospesa secondo GTT. Tocca per i dettagli.", text(nothingRead = false))
        assertEquals("Dati non raggiungibili. Tocca ⟳ quando torna la rete.", text(nothingRead = true))
    }

    @Test
    fun theArrivalNotificationSaysFirstThatTheStopIsMoved() {
        saveAll("1276", "1949")
        fun text(stop: String): String {
            val rule = StopArrivalAlertRule(
                id = "r$stop", lineCode = "46", stopId = stop, stopCode = stop, stopName = "Vercelli", directionId = 0, lat = 45.1, lon = 7.7,
            )
            val track = ActiveLiveTrackState(
                ruleId = rule.id, windowInstanceKey = "w", lockedVehicleId = "2851", vehicleLabel = "2851",
                initialRemainingMeters = 3000.0, maxProgressPermille = 500, hasAlertedOnce = true, lastSeenAtMillis = now,
                lastRemainingMeters = 1200.0, lastEtaSeconds = 300, lastIntermediateStops = 3, isManualTest = false,
                windowEndEpochMillis = now + 3_600_000L,
            )
            return StopArrivalLiveNotifier.buildTrackingLiveNotification(
                context, rule, track, isArrivingNow = false, isTrafficPaused = false, alertSoundNow = false, nowMillis = now,
            ).extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        }
        val usual = text("1949")
        assertEquals("⚠\uFE0E Fermata spostata · $usual", text("1276"))
        assertEquals("14:13", usual.substringBefore(" · "))
    }

    @Test
    fun thePreviewInTheStudioSaysWhatTheWidgetSays() {
        // Without its end date: the preview reads the real clock
        val moved = raw.first { it.isAboutStop("1276") }.copy(activePeriods = emptyList())
        StopNoticeStore.save(context, listOf("1276"), listOf(moved), emptyList(), System.currentTimeMillis())
        val stop = FavoriteStop(stopId = "320", stopCode = "1276", name = "Vercelli", lineCode = "46", lat = 45.1, lon = 7.7, directionId = 1)
        compose.setContent {
            ToBusTheme { StopsLiveWidgetPreviewCard(ToBusUiState(favoriteStops = listOf(stop)), timeLabel = "17:01", onRefreshPreview = {}) }
        }
        compose.onNodeWithText("#1276 · ⚠\uFE0E spostata · 17:01").assertIsDisplayed()
        compose.onNodeWithText("Fermata spostata secondo GTT. Tocca per sapere dove.").assertIsDisplayed()
    }
}
