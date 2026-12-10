package com.tobus

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.AlertTimeRange
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.ServiceAlertInfo
import com.tobus.data.model.StopArrival
import com.tobus.data.model.UserWidgetSettings
import com.tobus.ui.screens.FavoriteAlertsWidgetPreviewCard
import com.tobus.ui.screens.StopsLiveWidgetPreviewCard
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.widget.WidgetExpressiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetExpressiveStyleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun themedContext(nightMode: Boolean): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val cfg = Configuration(base.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (nightMode) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return base.createConfigurationContext(cfg)
    }

    private fun assertContrastAtLeast(
        label: String,
        fg: Int,
        bg: Int,
        minRatio: Double = 4.5,
    ) {
        val opaqueFg = Color.rgb(Color.red(fg), Color.green(fg), Color.blue(fg))
        val opaqueBg = Color.rgb(Color.red(bg), Color.green(bg), Color.blue(bg))
        val ratio = ColorUtils.calculateContrast(opaqueFg, opaqueBg)
        assertTrue(
            "$label contrast ${"%.2f".format(ratio)}:1 is below $minRatio:1 (fg=#${Integer.toHexString(fg)}, bg=#${Integer.toHexString(bg)})",
            ratio >= minRatio,
        )
    }

    @Test
    fun expressiveWidgetColorTokens_meetWcagAA_inBothLightAndDark() {
        for (isDark in listOf(false, true)) {
            val mode = if (isDark) "Dark" else "Light"
            val ctx = themedContext(nightMode = isDark)

            val surface = ContextCompat.getColor(ctx, R.color.widget_exp_surface)
            val card = ContextCompat.getColor(ctx, R.color.widget_exp_card)
            val mapPill = ContextCompat.getColor(ctx, R.color.widget_exp_map_pill)
            val primary = ContextCompat.getColor(ctx, R.color.widget_exp_primary)
            val onPrimary = ContextCompat.getColor(ctx, R.color.widget_exp_on_primary)
            val primaryContainer = ContextCompat.getColor(ctx, R.color.widget_exp_primary_container)
            val onPrimaryContainer = ContextCompat.getColor(ctx, R.color.widget_exp_on_primary_container)
            val rowHighlight = ContextCompat.getColor(ctx, R.color.widget_exp_row_highlight_bg)
            val secondaryContainer = ContextCompat.getColor(ctx, R.color.widget_exp_secondary_container)
            val onSecondaryContainer = ContextCompat.getColor(ctx, R.color.widget_exp_on_secondary_container)
            val tertiary = ContextCompat.getColor(ctx, R.color.widget_exp_tertiary)
            val onTertiary = ContextCompat.getColor(ctx, R.color.widget_exp_on_tertiary)
            val onSurface = ContextCompat.getColor(ctx, R.color.widget_exp_on_surface)
            val onSurfaceVariant = ContextCompat.getColor(ctx, R.color.widget_exp_on_surface_variant)
            val etaSchedBg = ContextCompat.getColor(ctx, R.color.widget_exp_eta_sched_bg)
            val liveBg = ContextCompat.getColor(ctx, R.color.widget_exp_live_bg)
            val liveInk = ContextCompat.getColor(ctx, R.color.widget_exp_live_ink)

            assertContrastAtLeast("$mode onSurface on surface", onSurface, surface)
            assertContrastAtLeast("$mode onSurfaceVariant on surface", onSurfaceVariant, surface)
            assertContrastAtLeast("$mode onSurface on card", onSurface, card)
            assertContrastAtLeast("$mode onSurfaceVariant on card", onSurfaceVariant, card)
            assertContrastAtLeast("$mode onSurface on mapPill", onSurface, mapPill)
            assertContrastAtLeast("$mode onSurfaceVariant on mapPill", onSurfaceVariant, mapPill)
            assertContrastAtLeast("$mode onPrimary on primary", onPrimary, primary)
            assertContrastAtLeast("$mode onPrimaryContainer on primaryContainer", onPrimaryContainer, primaryContainer)
            assertContrastAtLeast("$mode onPrimaryContainer on rowHighlight", onPrimaryContainer, rowHighlight)
            assertContrastAtLeast("$mode onSecondaryContainer on secondaryContainer", onSecondaryContainer, secondaryContainer)
            assertContrastAtLeast("$mode onTertiary on tertiary", onTertiary, tertiary)
            assertContrastAtLeast("$mode onSurfaceVariant on etaSchedBg", onSurfaceVariant, etaSchedBg)
            assertContrastAtLeast("$mode liveInk on liveBg", liveInk, liveBg)
            assertContrastAtLeast("$mode liveInk on card", liveInk, card)
            assertContrastAtLeast("$mode liveInk on rowHighlight", liveInk, rowHighlight)

            val alertPairs = listOf(
                "CRITICAL" to (R.color.widget_exp_alert_critical_ink to R.color.widget_exp_alert_critical_bg),
                "DISRUPTION" to (R.color.widget_exp_alert_disruption_ink to R.color.widget_exp_alert_disruption_bg),
                "NOTICE" to (R.color.widget_exp_alert_notice_ink to R.color.widget_exp_alert_notice_bg),
                "POSITIVE" to (R.color.widget_exp_alert_positive_ink to R.color.widget_exp_alert_positive_bg),
                "INFO" to (R.color.widget_exp_alert_info_ink to R.color.widget_exp_alert_info_bg),
            )
            for ((cat, pair) in alertPairs) {
                val ink = ContextCompat.getColor(ctx, pair.first)
                val bg = ContextCompat.getColor(ctx, pair.second)
                assertContrastAtLeast("$mode $cat status ink on alert card", ink, bg)
                assertContrastAtLeast("$mode $cat title onSurface on alert card", onSurface, bg)
                assertContrastAtLeast("$mode $cat body onSurfaceVariant on alert card", onSurfaceVariant, bg)
            }
        }
    }

    @Test
    fun expressiveRemoteViews_applyCleanlyAcrossAllWidgetFamiliesAndModes() {
        for (isDark in listOf(false, true)) {
            val ctx = themedContext(nightMode = isDark)
            val parent = FrameLayout(ctx)

            // 1. Wide & Square Map Widgets (Primary & Direction-1 Secondary badges)
            for (layoutRes in listOf(R.layout.widget_bus_map, R.layout.widget_bus_map_square)) {
                for (useSecondary in listOf(false, true)) {
                    val rv = RemoteViews(ctx.packageName, layoutRes)
                    rv.setTextViewText(R.id.widget_line_badge, "4")
                    rv.setTextViewText(R.id.widget_status_text, "5 mezzi")
                    rv.setTextViewText(R.id.widget_time_pill, "12:30")
                    WidgetExpressiveTheme.applyMapWidgetChrome(ctx, rv, useSecondaryBadge = useSecondary)
                    val inflated = rv.apply(ctx, parent)
                    assertNotNull(inflated.findViewById<TextView>(R.id.widget_line_badge))
                    assertNotNull(inflated.findViewById<ImageButton>(R.id.widget_refresh_btn))
                    assertNotNull(inflated.findViewById<ImageView>(R.id.widget_live_dot))
                }
            }

            // 2. Stop Arrivals Widget & Line Row Item
            val stopRv = RemoteViews(ctx.packageName, R.layout.widget_stop_arrivals)
            WidgetExpressiveTheme.applyStopWidgetChrome(ctx, stopRv)
            val stopView = stopRv.apply(ctx, parent)
            assertNotNull(stopView.findViewById<ImageView>(R.id.stop_widget_scroll_chevron))
            assertNotNull(stopView.findViewById<TextView>(R.id.stop_widget_title))

            for (isPrimary in listOf(true, false)) {
                val rowRv = RemoteViews(ctx.packageName, R.layout.widget_stop_line_item)
                WidgetExpressiveTheme.applyStopRowChrome(
                    context = ctx,
                    views = rowRv,
                    isPrimaryLine = isPrimary,
                    useSecondaryBadge = isPrimary,
                    hasAnyLive = isPrimary,
                )
                WidgetExpressiveTheme.applyStopEtaChip(ctx, rowRv, R.id.widget_line_eta1, isRealtime = true, isFirst = true)
                WidgetExpressiveTheme.applyStopEtaChip(ctx, rowRv, R.id.widget_line_eta2, isRealtime = true, isFirst = false)
                WidgetExpressiveTheme.applyStopEtaChip(ctx, rowRv, R.id.widget_line_eta3, isRealtime = false, isFirst = false)
                val rowView = rowRv.apply(ctx, parent)
                assertNotNull(rowView.findViewById<TextView>(R.id.widget_line_badge))
            }

            // 3. Favorite Alerts Widget (all 4 header states) & Alert Row Item (all 5 categories + inactive)
            for (state in WidgetExpressiveTheme.AlertsHeaderState.entries) {
                val alertsRv = RemoteViews(ctx.packageName, R.layout.widget_favorite_alerts)
                WidgetExpressiveTheme.applyAlertsWidgetChrome(
                    context = ctx,
                    views = alertsRv,
                    state = state,
                    hasCriticalAlert = state == WidgetExpressiveTheme.AlertsHeaderState.HAS_ALERTS,
                )
                val alertsView = alertsRv.apply(ctx, parent)
                assertNotNull(alertsView.findViewById<ImageView>(R.id.alerts_widget_scroll_chevron))
            }

            for (cat in ServiceAlertCategory.entries) {
                for (active in listOf(true, false)) {
                    val itemRv = RemoteViews(ctx.packageName, R.layout.widget_favorite_alert_item)
                    itemRv.setViewVisibility(R.id.widget_alert_line2, View.VISIBLE)
                    itemRv.setViewVisibility(R.id.widget_alert_line_more, View.VISIBLE)
                    WidgetExpressiveTheme.applyAlertRowChrome(
                        context = ctx,
                        views = itemRv,
                        category = cat,
                        isActiveNow = active,
                        visibleLinePillIds = intArrayOf(R.id.widget_alert_line1, R.id.widget_alert_line2),
                        hasExtraMoreBadge = true,
                    )
                    val itemView = itemRv.apply(ctx, parent)
                    assertNotNull(itemView.findViewById<TextView>(R.id.widget_alert_status))
                }
            }
        }
    }

    @Test
    fun styleGuard_onlyActivatesExpressiveWhenMaterialExpressiveSelected() {
        val glassSettings = UserWidgetSettings(appVisualStyle = AppVisualStyle.LIQUID_GLASS)
        val expressiveSettings = UserWidgetSettings(appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE)
        assertFalse(WidgetExpressiveTheme.isExpressive(glassSettings))
        assertTrue(WidgetExpressiveTheme.isExpressive(expressiveSettings))
    }

    @Test
    fun liquidGlassWidgetDefaults_remainUnchanged() {
        val ctx = themedContext(nightMode = false)
        val parent = FrameLayout(ctx)
        val mapRv = RemoteViews(ctx.packageName, R.layout.widget_bus_map)
        val mapView = mapRv.apply(ctx, parent)
        val statusText = mapView.findViewById<TextView>(R.id.widget_status_text)
        assertEquals(0xF2FFFFFF.toInt(), statusText.currentTextColor)

        val stopRv = RemoteViews(ctx.packageName, R.layout.widget_stop_arrivals)
        val stopView = stopRv.apply(ctx, parent)
        val stopTitle = stopView.findViewById<TextView>(R.id.stop_widget_title)
        assertEquals(0xFFFFFFFF.toInt(), stopTitle.currentTextColor)
    }

    @Test
    fun widgetStudioPreviews_renderCleanlyInExpressiveAndLiquidGlass() {
        val nowMillis = 1_735_000_000_000L
        val favStop = FavoriteStop(
            stopId = "gtt:1234",
            stopCode = "1234",
            name = "Porta Nuova",
            lineCode = "4",
            lat = 45.062,
            lon = 7.678,
            directionId = 0,
            terminusName = "Falchera",
        )
        val arrivals = listOf(
            StopArrival(
                lineCode = "4",
                headsign = "Falchera",
                arrivalEpochSeconds = (nowMillis / 1000L) + 180L,
                isRealtime = true,
            ),
        )
        val alert = ServiceAlertInfo(
            id = "a1",
            headerText = "Deviazione linea 4",
            descriptionText = "Cantiere in Corso Giulio Cesare",
            affectedLines = setOf("4"),
            activePeriods = listOf(
                AlertTimeRange(
                    startEpochSeconds = (nowMillis / 1000L) - 600L,
                    endEpochSeconds = (nowMillis / 1000L) + 3600L,
                ),
            ),
        )
        val expressiveState = ToBusUiState(
            settings = UserWidgetSettings(
                selectedLine = "4",
                routeColorPalette = RouteColorPalette.TURIN_GOLD,
                appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
            ),
            favoriteStops = listOf(favStop),
            favoriteLines = listOf("4"),
            stopWidgetPreviewByStopId = mapOf("gtt:1234" to arrivals),
            allAlerts = listOf(alert),
            nowMillis = nowMillis,
        )

        composeRule.setContent {
            ToBusTheme(
                palette = RouteColorPalette.TURIN_GOLD,
                visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
            ) {
                androidx.compose.foundation.layout.Column {
                    StopsLiveWidgetPreviewCard(
                        uiState = expressiveState,
                        timeLabel = "12:30",
                        onRefreshPreview = {},
                    )
                    FavoriteAlertsWidgetPreviewCard(
                        uiState = expressiveState,
                        timeLabel = "12:30",
                        onRefreshPreview = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Porta Nuova").assertIsDisplayed()
        composeRule.onNodeWithText("Deviazione linea 4").assertIsDisplayed()
    }
}
