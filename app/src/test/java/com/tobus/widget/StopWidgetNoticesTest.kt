package com.tobus.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.AppLocale
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.ServiceAlertInfo
import com.tobus.data.model.ServiceAlertOrganizer
import com.tobus.data.network.GtfsRtProtobufParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Suspended and moved stops in the stop widget, from the GTT alerts feed of 25/12/2026 14:08 cut down to a few notices. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopWidgetNoticesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = 1_798_204_100_000L // 25/12/2026 14:08 in Turin
    private val raw = GtfsRtProtobufParser.parseServiceAlerts(
        checkNotNull(javaClass.getResourceAsStream("/gtt_alerts/stop_notices_20261225.pb")).readBytes(),
    )

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun systemLanguage() = AppLocale.setTestLocaleOverride(null)

    private fun stop(code: String) = FavoriteStop(stopId = code, stopCode = code, name = "", lat = 45.0, lon = 7.6, lineCode = "", directionId = 0)

    private fun saveAll(vararg codes: String) = StopWidgetNotices.save(
        context,
        codes.map(::stop),
        ServiceAlertOrganizer.cleanAndDeduplicate(raw, now / 1000),
        ServiceAlertOrganizer.longRunning(raw, now / 1000),
        now,
    )

    @Test
    fun eachStopSaysWhatGttSaysOfIt() {
        saveAll("1276", "3244", "1949")
        // "Sospesa e avanzata in via Ivrea": there is another place to wait
        assertEquals(StopWidgetNotice.MOVED, StopWidgetNotices.saved(context, "1276", now))
        assertEquals(StopWidgetNotice.SUSPENDED, StopWidgetNotices.saved(context, "3244", now))
        assertNull(StopWidgetNotices.saved(context, "1949", now))
    }

    @Test
    fun aNoticeNotConfirmedForHalfADayIsDropped() {
        saveAll("3244")
        assertEquals(StopWidgetNotice.SUSPENDED, StopWidgetNotices.saved(context, "3244", now + 11 * 3_600_000L))
        assertNull(StopWidgetNotices.saved(context, "3244", now + 13 * 3_600_000L))
        assertNull("Phone clock moved back", StopWidgetNotices.saved(context, "3244", now - 60_000L))
    }

    @Test
    fun aSuspensionOfSomeDaysIsNotCalledASuspension() {
        fun kind(title: String, text: String) = StopWidgetNotice.of(listOf(ServiceAlertInfo("1", title, text, emptySet())))
        assertEquals(
            StopWidgetNotice.OTHER,
            kind(
                "Fermata n.20454 - Brandizzo (Albergo Pineta) temporaneamente sospesa",
                "Da sabato 28 novembre 2026 Per tutte le giornate del sabato dalle ore 6.00 alle ore 15.00 circa.",
            ),
        )
        assertEquals(
            StopWidgetNotice.SUSPENDED,
            kind("Fermata n. 2823 \"Martiri della Libertà\" sospesa.", "Dalle ore 8.00 di giovedi' 22 ottobre 2026. Causa lavori Smat"),
        )
        assertNull(StopWidgetNotice.of(emptyList()))
    }

    @Test
    fun theNoticeReplacesTheLinesAndAlsoTheTimeWhereThereIsNoRoom() {
        fun text(notice: StopWidgetNotice?, narrow: Boolean) = stopWidgetSubtitle("1276", "2 linee", "16:52", notice, narrow)
        assertEquals("#1276 · 2 linee · 16:52", text(null, false))
        assertEquals("#1276 · 16:52", text(null, true))
        assertEquals("#1276 · ⚠\uFE0E spostata · 16:52", text(StopWidgetNotice.MOVED, false))
        assertEquals("⚠\uFE0E sospesa", text(StopWidgetNotice.SUSPENDED, true))
    }

    @Test
    fun anEmptyBoardGivesTheReasonOnlyWhenItWasReallyRead() {
        fun text(nothingRead: Boolean) =
            stopWidgetEmptyMessage("Campus Einaudi", emptyList(), savedBoardTime = null, nothingRead, StopWidgetNotice.SUSPENDED)
        assertEquals("Fermata sospesa secondo GTT. Tocca per i dettagli.", text(nothingRead = false))
        assertEquals("Dati non raggiungibili. Tocca ⟳ quando torna la rete.", text(nothingRead = true))
    }
}
