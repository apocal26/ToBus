package com.tobus.ui.viewmodel

import com.tobus.data.model.AppLocale
import com.tobus.data.model.FavoriteStop
import com.tobus.data.network.GttRealtimeRepository
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertNotificationsCoordinatorLocaleTest {

    @After
    fun restoreLocale() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun `openStopArrivalAlertTarget localizes fallback stop name when stopName is blank`() {
        val context = RuntimeEnvironment.getApplication()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val uiState = MutableStateFlow(ToBusUiState())
        val repo = GttRealtimeRepository.getInstance(context)
        val prefs = ToBusPreferences.getInstance(context)
        val widgetCoord = WidgetPreviewCoordinator(context, repo, scope, uiState)
        val opened = mutableListOf<FavoriteStop>()
        val coordinator = AlertNotificationsCoordinator(
            appContext = context,
            preferences = prefs,
            repository = repo,
            scope = scope,
            uiState = uiState,
            widgetCoordinator = widgetCoord,
            syncLinePickerState = {},
            openFavoriteStop = { opened += it },
        )
        try {
            AppLocale.setTestLocaleOverride(false)
            coordinator.openStopArrivalAlertTarget(
                lineCode = "4",
                stopId = "1687",
                stopCode = "253",
                stopName = "",
                lat = 45.0626,
                lon = 7.6775,
                directionId = 0,
            )
            AppLocale.setTestLocaleOverride(true)
            coordinator.openStopArrivalAlertTarget(
                lineCode = "4",
                stopId = "1687",
                stopCode = "253",
                stopName = "",
                lat = 45.0626,
                lon = 7.6775,
                directionId = 0,
            )

            assertEquals(listOf("Stop 253", "Fermata 253"), opened.map { it.name })
        } finally {
            scope.cancel()
        }
    }
}
