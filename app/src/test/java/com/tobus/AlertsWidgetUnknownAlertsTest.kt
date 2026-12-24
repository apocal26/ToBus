package com.tobus

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.LiveFeedSnapshot
import com.tobus.data.network.GttRealtimeRepository
import com.tobus.data.preferences.ToBusPreferences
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
        shadowOf(AppWidgetManager.getInstance(app)).createWidget(
            FavoriteAlertsWidgetProvider::class.java,
            R.layout.widget_favorite_alerts,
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
}
