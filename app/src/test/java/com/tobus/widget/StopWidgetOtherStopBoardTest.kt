package com.tobus.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Switching the stop widget from stop A to B (or changing its lines) while the read fails: the list
 * must not keep showing the buses of A under the name of B.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopWidgetOtherStopBoardTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val widgetId = 71
    private val inFifteenMinutes = System.currentTimeMillis() / 1000L + 900L

    @Before
    fun boardOfStopA() {
        val rows = listOf("9", "18").map {
            WidgetStopLineRow("A1", it, "Centro", true, false, listOf(WidgetEtaChip(inFifteenMinutes, true)))
        }
        StopWidgetRowCache.saveRows(app, widgetId, "A1", rows, selectedLines = emptySet())
    }

    private fun afterFailedRead(stopId: String, lines: Set<String> = emptySet()) =
        StopWidgetRowCache.boardAfterFailedRead(app, widgetId, stopId, lines)

    /** What the launcher really lists. */
    private fun rowsOnScreen(): Int = Robolectric.buildService(StopArrivalsWidgetService::class.java).create().get()
        .onGetViewFactory(Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        .apply { onCreate() }
        .count

    @Test
    fun anotherStopNeverShowsTheOldBoard() {
        assertNull(afterFailedRead("B2"))
        assertEquals(0, rowsOnScreen())
    }

    @Test
    fun anotherLineFilterNeverShowsTheOldBoard() {
        assertNull(afterFailedRead("A1", setOf("18")))
        assertEquals(0, rowsOnScreen())
    }

    @Test
    fun theSameBoardStaysWhenTheNetworkIsGone() {
        assertNotNull(afterFailedRead("a1"))
        assertEquals(2, rowsOnScreen())
    }

    @Test
    fun aBoardSavedByV110IsStillAccepted() {
        app.getSharedPreferences("tobus_stop_widget_rows_v1", Context.MODE_PRIVATE).edit().putString(
            "w_$widgetId",
            """{"stopId":"A1","ts":${System.currentTimeMillis()},"rows":[{"sid":"A1","line":"9","head":"Centro",""" +
                """"pri":true,"cyan":false,"etas":[{"t":$inFifteenMinutes,"rt":true}]}]}""",
        ).commit()
        assertNotNull(afterFailedRead("A1", setOf("9")))
        assertEquals(1, rowsOnScreen())
        assertNull(afterFailedRead("B2"))
    }
}
