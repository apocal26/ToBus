package com.tobus

import com.tobus.data.preferences.toggleFavoriteLine
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.widget.FavoriteAlertsWidgetCache
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.WidgetFavoriteAlertRow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Case of 24/12/2026: line 35 had its terminus moved, the vehicles were read without asking for the
 * alerts, then the GTT server stopped answering. The widget turned green: "Servizio regolare".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertsWidgetUnknownAlertsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val repo = GttRealtimeRepository.getInstance(app)
    private val previousSnapshot = repo.lastSnapshot
    private val previousFetch = repo.lastAlertsFetchMillis
    private val previousAlerts = repo.cachedAlerts

    @Before
    fun setUp() {
        // What a vehicle read without alerts leaves behind.
        repo.lastSnapshot = LiveFeedSnapshot(
            feedTimestampSeconds = 0L,
            fetchedAtMillis = System.currentTimeMillis(),
            allVehicles = emptyList(),
            availableLines = emptyList(),
            sourceStatuses = emptyList(),
            alerts = emptyList(),
        )
        repo.lastAlertsFetchMillis = 0L
        repo.cachedAlerts = emptyList()
        val prefs = ToBusPreferences.getInstance(app)
        if ("35" !in prefs.currentFavoriteLines()) prefs.toggleFavoriteLine("35")
        // Bound without running the provider, which would redraw in the background over this test
        shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(
            73,
            AppWidgetProviderInfo().apply { provider = ComponentName(app, FavoriteAlertsWidgetProvider::class.java) },
        )
        FavoriteAlertsWidgetCache.saveRows(
            app,
            listOf(WidgetFavoriteAlertRow("a", "35", listOf("35"), "Linea 35 capolinea spostato", "", "● Deviazione", true)),
        )
    }

    @After
    fun tearDown() {
        repo.lastSnapshot = previousSnapshot
        repo.lastAlertsFetchMillis = previousFetch
        repo.cachedAlerts = previousAlerts
        val prefs = ToBusPreferences.getInstance(app)
        if ("35" in prefs.currentFavoriteLines()) prefs.toggleFavoriteLine("35")
    }

    /** Same call as BusMapWidgetUpdater after a vehicle read: it hands over the alerts it knows. */
    private fun refreshFromKnownAlerts() = runBlocking {
        FavoriteAlertsWidgetProvider.refreshAllAlertWidgets(
            context = app,
            showLoading = false,
            preloadedAlerts = repo.lastKnownAlertsOrNull(),
            useCachedOnly = true,
        )
    }

    @Test
    fun unknownAlertsKeepTheSavedDetour() {
        assertNull("No read has succeeded: unknown, not empty", repo.lastKnownAlertsOrNull())
        refreshFromKnownAlerts()
        assertEquals(listOf("Linea 35 capolinea spostato"), FavoriteAlertsWidgetCache.loadRows(app).map { it.title })
    }

    @Test
    fun aRealEmptyAnswerClearsTheWidget() {
        repo.lastAlertsFetchMillis = System.currentTimeMillis()
        refreshFromKnownAlerts()
        assertEquals(emptyList<String>(), FavoriteAlertsWidgetCache.loadRows(app).map { it.title })
    }

    @Test
    fun aFailedReadIsNotSavedAsAllClear() {
        app.getSharedPreferences("tobus_alerts_widget_rows_v1", Context.MODE_PRIVATE).edit().clear().commit()
        shadowOf(app.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        runBlocking {
            FavoriteAlertsWidgetProvider.refreshAllAlertWidgets(
                context = app,
                showLoading = false,
                useCachedOnly = true,
                forceThemeSync = true,
            )
        }
        assertFalse(FavoriteAlertsWidgetCache.hasSavedRows(app))
    }

    /** With the server blocked the widget kept the old alerts but showed the current time. */
    @Test
    fun theTimeShownIsThatOfTheLastSuccessfulRead() {
        val readAt = System.currentTimeMillis() - 20 * 60_000L
        repo.lastAlertsFetchMillis = readAt
        refreshFromKnownAlerts()
        assertEquals(readAt, FavoriteAlertsWidgetCache.loadUpdatedAtMillis(app))
    }

    private fun alertOn35(endsAtMillis: Long) = ServiceAlertInfo(
        id = "event",
        headerText = "Linea 35 deviata",
        descriptionText = "Manifestazione in centro.",
        affectedLines = setOf("35"),
        activePeriods = listOf(AlertTimeRange(endsAtMillis / 1000L - 7_200L, endsAtMillis / 1000L)),
    )

    /** What the periodic tick does while the phone has no network. */
    private fun offlineTick() {
        shadowOf(app.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        runBlocking { FavoriteAlertsWidgetProvider.refreshAllAlertWidgets(context = app, showLoading = false) }
    }

    /** On 24/12 21 alerts out of 134 ended within three days. */
    @Test
    fun aDetourThatEndedWhileOfflineIsRemoved() {
        repo.lastAlertsFetchMillis = System.currentTimeMillis() - 3_600_000L
        repo.cachedAlerts = listOf(alertOn35(endsAtMillis = System.currentTimeMillis() - 60_000L))
        offlineTick()
        assertEquals(emptyList<String>(), FavoriteAlertsWidgetCache.loadRows(app).map { it.title })
    }

    /** Same case after the process was killed: only the rows on disk are left. */
    @Test
    fun savedRowsForgetOnlyTheAlertsThatEnded() {
        val now = System.currentTimeMillis()
        val rows = FavoriteAlertsWidgetProvider.buildAlertRows(
            alerts = listOf(alertOn35(endsAtMillis = now + 3_600_000L)),
            favoriteLines = listOf("35"),
        )
        // Rows saved by v1.1.0 have no end: they stay.
        val oldRow = WidgetFavoriteAlertRow("a", "35", listOf("35"), "Linea 35 capolinea spostato", "", "", true)
        FavoriteAlertsWidgetCache.saveRows(app, rows + oldRow)

        assertEquals(2, FavoriteAlertsWidgetCache.loadRows(app, now).size)
        assertEquals(
            listOf("Linea 35 capolinea spostato"),
            FavoriteAlertsWidgetCache.loadRows(app, now + 3_700_000L).map { it.title },
        )
    }

    @Test
    fun aReadOfAnotherDayShowsItsDate() {
        val readAt = 1_798_146_195_000L // 24/12/2026 22:03 in Turin
        assertEquals("22:03", FavoriteAlertsWidgetProvider.formatReadTime(readAt, readAt + 3_600_000L))
        assertEquals("24/12 22:03", FavoriteAlertsWidgetProvider.formatReadTime(readAt, readAt + 2 * 3_600_000L))
    }
}
