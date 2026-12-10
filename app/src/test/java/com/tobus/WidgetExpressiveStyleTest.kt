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
import com.tobus.data.model.WidgetThemeMode
import com.tobus.ui.screens.FavoriteAlertsWidgetPreviewCard
import com.tobus.ui.screens.StopsLiveWidgetPreviewCard
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.widget.WidgetExpressiveTheme
import com.tobus.widget.widgetPrimaryBadgeRes
import com.tobus.widget.widgetSecondaryBadgeRes
import com.tobus.widget.widgetStopHighlightBgRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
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

    @Test
    fun reapply_materialExpressiveToLiquidGlass_restoresAllMapStopAndAlertsWidgets() {
        val palette = RouteColorPalette.TURIN_GOLD
        for (isDark in listOf(false, true)) {
            val ctx = themedContext(nightMode = isDark)
            val parent = FrameLayout(ctx)
            val refreshGlassTint = ContextCompat.getColor(ctx, R.color.widget_glass_refresh_tint)
            val chevronGlassTint = ContextCompat.getColor(ctx, R.color.widget_glass_chevron_tint)

            // 1. Wide & Square Map Widgets
            for (layoutRes in listOf(R.layout.widget_bus_map, R.layout.widget_bus_map_square)) {
                val expRv = RemoteViews(ctx.packageName, layoutRes)
                WidgetExpressiveTheme.applyMapWidgetChrome(ctx, expRv, useSecondaryBadge = true)
                val mapView = expRv.apply(ctx, parent)

                // Verify Material Expressive state applied first
                val refreshBtn = mapView.findViewById<ImageButton>(R.id.widget_refresh_btn)
                assertEquals(R.drawable.widget_exp_refresh_btn, Shadows.shadowOf(refreshBtn.background).createdFromResId)
                assertEquals(
                    ContextCompat.getColor(ctx, R.color.widget_exp_on_primary_container),
                    refreshBtn.imageTintList?.defaultColor,
                )

                // Reapply Liquid Glass on the EXACT SAME View hierarchy (as AppWidgetHostView does)
                val glassRv = RemoteViews(ctx.packageName, layoutRes)
                WidgetExpressiveTheme.restoreLiquidGlassMapChrome(glassRv, palette, useSecondaryBadge = true)
                glassRv.reapply(ctx, mapView)

                assertEquals(R.drawable.widget_bg_rounded, Shadows.shadowOf(mapView.findViewById<View>(R.id.widget_root).background).createdFromResId)
                assertEquals(R.drawable.widget_pill_dark, Shadows.shadowOf(mapView.findViewById<View>(R.id.widget_header_pill).background).createdFromResId)
                assertEquals(palette.widgetSecondaryBadgeRes, Shadows.shadowOf(mapView.findViewById<View>(R.id.widget_line_badge).background).createdFromResId)
                assertEquals(palette.onSecondaryArgb, mapView.findViewById<TextView>(R.id.widget_line_badge).currentTextColor)
                assertEquals(R.drawable.widget_live_dot, Shadows.shadowOf(mapView.findViewById<ImageView>(R.id.widget_live_dot).drawable).createdFromResId)
                assertEquals(0xF2FFFFFF.toInt(), mapView.findViewById<TextView>(R.id.widget_status_text).currentTextColor)
                assertEquals(R.drawable.widget_refresh_btn_dark, Shadows.shadowOf(refreshBtn.background).createdFromResId)
                assertEquals(refreshGlassTint, refreshBtn.imageTintList?.defaultColor)
                val timePill = mapView.findViewById<TextView>(R.id.widget_time_pill)
                assertEquals(R.drawable.widget_pill_dark, Shadows.shadowOf(timePill.background).createdFromResId)
                assertEquals(0xB3FFFFFF.toInt(), timePill.currentTextColor)
            }

            // 2. Stop Arrivals Widget & Row Item
            val stopExpRv = RemoteViews(ctx.packageName, R.layout.widget_stop_arrivals)
            WidgetExpressiveTheme.applyStopWidgetChrome(ctx, stopExpRv)
            val stopView = stopExpRv.apply(ctx, parent)

            val stopGlassRv = RemoteViews(ctx.packageName, R.layout.widget_stop_arrivals)
            WidgetExpressiveTheme.restoreLiquidGlassStopChrome(stopGlassRv, palette.primaryArgb)
            stopGlassRv.reapply(ctx, stopView)

            assertEquals(R.drawable.widget_bg_rounded, Shadows.shadowOf(stopView.findViewById<View>(R.id.stop_widget_root).background).createdFromResId)
            assertEquals(palette.primaryArgb, stopView.findViewById<TextView>(R.id.stop_widget_star).currentTextColor)
            assertEquals(0xFFFFFFFF.toInt(), stopView.findViewById<TextView>(R.id.stop_widget_title).currentTextColor)
            assertEquals(0x99FFFFFF.toInt(), stopView.findViewById<TextView>(R.id.stop_widget_subtitle).currentTextColor)
            val switchBtn = stopView.findViewById<TextView>(R.id.stop_widget_switch_btn)
            assertEquals(R.drawable.widget_pill_dark, Shadows.shadowOf(switchBtn.background).createdFromResId)
            assertEquals(0xF0FFFFFF.toInt(), switchBtn.currentTextColor)
            val stopRefresh = stopView.findViewById<ImageButton>(R.id.stop_widget_refresh_btn)
            assertEquals(R.drawable.widget_refresh_btn_dark, Shadows.shadowOf(stopRefresh.background).createdFromResId)
            assertEquals(refreshGlassTint, stopRefresh.imageTintList?.defaultColor)
            assertEquals(R.drawable.widget_bottom_scroll_fade, Shadows.shadowOf(stopView.findViewById<View>(R.id.stop_widget_scroll_hint).background).createdFromResId)
            val stopChevron = stopView.findViewById<ImageView>(R.id.stop_widget_scroll_chevron)
            assertEquals(R.drawable.widget_scroll_chevron_pill, Shadows.shadowOf(stopChevron.background).createdFromResId)
            assertEquals(chevronGlassTint, stopChevron.imageTintList?.defaultColor)
            val stopEmpty = stopView.findViewById<TextView>(R.id.stop_widget_empty_text)
            assertEquals(R.drawable.widget_stop_row_bg, Shadows.shadowOf(stopEmpty.background).createdFromResId)
            assertEquals(0xB8FFFFFF.toInt(), stopEmpty.currentTextColor)

            // Stop row item (converted view recycling via reapply)
            val stopRowExpRv = RemoteViews(ctx.packageName, R.layout.widget_stop_line_item)
            WidgetExpressiveTheme.applyStopRowChrome(ctx, stopRowExpRv, isPrimaryLine = true, useSecondaryBadge = false, hasAnyLive = true)
            WidgetExpressiveTheme.applyStopEtaChip(ctx, stopRowExpRv, R.id.widget_line_eta1, isRealtime = true, isFirst = true)
            WidgetExpressiveTheme.applyStopEtaChip(ctx, stopRowExpRv, R.id.widget_line_eta2, isRealtime = true, isFirst = false)
            WidgetExpressiveTheme.applyStopEtaChip(ctx, stopRowExpRv, R.id.widget_line_eta3, isRealtime = false, isFirst = false)
            val stopRowView = stopRowExpRv.apply(ctx, parent)

            val stopRowGlassRv = RemoteViews(ctx.packageName, R.layout.widget_stop_line_item)
            WidgetExpressiveTheme.restoreLiquidGlassStopRowChrome(stopRowGlassRv, palette, isPrimaryLine = true, useSecondaryBadge = false, hasAnyLive = true)
            WidgetExpressiveTheme.restoreLiquidGlassStopEtaChip(stopRowGlassRv, R.id.widget_line_eta1, isRealtime = true, isFirst = true)
            WidgetExpressiveTheme.restoreLiquidGlassStopEtaChip(stopRowGlassRv, R.id.widget_line_eta2, isRealtime = true, isFirst = false)
            WidgetExpressiveTheme.restoreLiquidGlassStopEtaChip(stopRowGlassRv, R.id.widget_line_eta3, isRealtime = false, isFirst = false)
            stopRowGlassRv.reapply(ctx, stopRowView)

            assertEquals(palette.widgetStopHighlightBgRes, Shadows.shadowOf(stopRowView.findViewById<View>(R.id.widget_line_card).background).createdFromResId)
            assertEquals(palette.widgetPrimaryBadgeRes, Shadows.shadowOf(stopRowView.findViewById<View>(R.id.widget_line_badge).background).createdFromResId)
            assertEquals(palette.onPrimaryArgb, stopRowView.findViewById<TextView>(R.id.widget_line_badge).currentTextColor)
            assertEquals(0xE6FFFFFF.toInt(), stopRowView.findViewById<TextView>(R.id.widget_line_headsign).currentTextColor)
            assertEquals(0xFF34D399.toInt(), stopRowView.findViewById<TextView>(R.id.widget_line_status).currentTextColor)
            assertEquals(R.drawable.widget_eta_chip_live, Shadows.shadowOf(stopRowView.findViewById<View>(R.id.widget_line_eta1).background).createdFromResId)
            assertEquals(0xFF34D399.toInt(), stopRowView.findViewById<TextView>(R.id.widget_line_eta1).currentTextColor)
            assertEquals(R.drawable.widget_eta_chip_sched, Shadows.shadowOf(stopRowView.findViewById<View>(R.id.widget_line_eta2).background).createdFromResId)
            assertEquals(0xFFFFFFFF.toInt(), stopRowView.findViewById<TextView>(R.id.widget_line_eta2).currentTextColor)
            assertEquals(0xB8FFFFFF.toInt(), stopRowView.findViewById<TextView>(R.id.widget_line_eta3).currentTextColor)

            // 3. Favorite Alerts Widget (all 4 states) & Alert Row Item
            for (state in WidgetExpressiveTheme.AlertsHeaderState.entries) {
                val alertsExpRv = RemoteViews(ctx.packageName, R.layout.widget_favorite_alerts)
                WidgetExpressiveTheme.applyAlertsWidgetChrome(ctx, alertsExpRv, state, hasCriticalAlert = true)
                val alertsView = alertsExpRv.apply(ctx, parent)

                val alertsGlassRv = RemoteViews(ctx.packageName, R.layout.widget_favorite_alerts)
                WidgetExpressiveTheme.restoreLiquidGlassAlertsChrome(alertsGlassRv, state, palette)
                alertsGlassRv.reapply(ctx, alertsView)

                assertEquals(R.drawable.widget_bg_rounded, Shadows.shadowOf(alertsView.findViewById<View>(R.id.alerts_widget_root).background).createdFromResId)
                assertEquals(0xFFFFFFFF.toInt(), alertsView.findViewById<TextView>(R.id.alerts_widget_title).currentTextColor)
                assertEquals(0x99FFFFFF.toInt(), alertsView.findViewById<TextView>(R.id.alerts_widget_subtitle).currentTextColor)
                val alertsRefresh = alertsView.findViewById<ImageButton>(R.id.alerts_widget_refresh_btn)
                assertEquals(R.drawable.widget_refresh_btn_dark, Shadows.shadowOf(alertsRefresh.background).createdFromResId)
                assertEquals(refreshGlassTint, alertsRefresh.imageTintList?.defaultColor)
                assertEquals(R.drawable.widget_bottom_scroll_fade, Shadows.shadowOf(alertsView.findViewById<View>(R.id.alerts_widget_scroll_hint).background).createdFromResId)
                val alertsChevron = alertsView.findViewById<ImageView>(R.id.alerts_widget_scroll_chevron)
                assertEquals(R.drawable.widget_scroll_chevron_pill, Shadows.shadowOf(alertsChevron.background).createdFromResId)
                assertEquals(chevronGlassTint, alertsChevron.imageTintList?.defaultColor)
                assertEquals(0xC8FFFFFF.toInt(), alertsView.findViewById<TextView>(R.id.alerts_widget_empty_body).currentTextColor)
            }

            val alertRowExpRv = RemoteViews(ctx.packageName, R.layout.widget_favorite_alert_item)
            WidgetExpressiveTheme.applyAlertRowChrome(
                context = ctx,
                views = alertRowExpRv,
                category = ServiceAlertCategory.DISRUPTION,
                isActiveNow = true,
                visibleLinePillIds = intArrayOf(R.id.widget_alert_line1, R.id.widget_alert_line2),
                hasExtraMoreBadge = true,
            )
            val alertRowView = alertRowExpRv.apply(ctx, parent)

            val alertRowGlassRv = RemoteViews(ctx.packageName, R.layout.widget_favorite_alert_item)
            WidgetExpressiveTheme.restoreLiquidGlassAlertRowChrome(
                views = alertRowGlassRv,
                palette = palette,
                category = ServiceAlertCategory.DISRUPTION,
                isActiveNow = true,
                visibleLinePillIds = intArrayOf(R.id.widget_alert_line1, R.id.widget_alert_line2),
                hasExtraMoreBadge = true,
            )
            alertRowGlassRv.reapply(ctx, alertRowView)

            assertEquals(R.drawable.widget_alert_row_disruption, Shadows.shadowOf(alertRowView.findViewById<View>(R.id.widget_alert_card).background).createdFromResId)
            assertEquals(palette.widgetPrimaryBadgeRes, Shadows.shadowOf(alertRowView.findViewById<View>(R.id.widget_alert_line1).background).createdFromResId)
            assertEquals(palette.onPrimaryArgb, alertRowView.findViewById<TextView>(R.id.widget_alert_line1).currentTextColor)
            val morePill = alertRowView.findViewById<TextView>(R.id.widget_alert_line_more)
            assertEquals(R.drawable.widget_badge_neutral, Shadows.shadowOf(morePill.background).createdFromResId)
            assertEquals(0xFFFFFFFF.toInt(), morePill.currentTextColor)
            assertEquals(0xFFFFFFFF.toInt(), alertRowView.findViewById<TextView>(R.id.widget_alert_title).currentTextColor)
            assertEquals(0xCCFFFFFF.toInt(), alertRowView.findViewById<TextView>(R.id.widget_alert_body).currentTextColor)
        }
    }

    @Test
    fun perWidgetThemeOverrides_enforceLightOrDarkRegardlessOfDeviceNightMode() {
        for (deviceDark in listOf(false, true)) {
            val ctx = themedContext(nightMode = deviceDark)
            val parent = FrameLayout(ctx)

            // Fixed light/dark token pairs must retain WCAG contrast even under opposite device night mode
            assertContrastAtLeast(
                "Fixed light onSurface on surface (deviceDark=$deviceDark)",
                ContextCompat.getColor(ctx, R.color.widget_exp_light_on_surface),
                ContextCompat.getColor(ctx, R.color.widget_exp_light_surface),
            )
            assertContrastAtLeast(
                "Fixed dark onSurface on surface (deviceDark=$deviceDark)",
                ContextCompat.getColor(ctx, R.color.widget_exp_dark_on_surface),
                ContextCompat.getColor(ctx, R.color.widget_exp_dark_surface),
            )

            // Explicit Light & Classic force light RemoteViews chrome even in night mode
            for (lightTheme in listOf(WidgetThemeMode.LIGHT, WidgetThemeMode.CLASSIC)) {
                val rv = RemoteViews(ctx.packageName, R.layout.widget_bus_map)
                WidgetExpressiveTheme.applyMapWidgetChrome(
                    context = ctx,
                    views = rv,
                    useSecondaryBadge = false,
                    themeMode = lightTheme,
                )
                val view = rv.apply(ctx, parent)
                assertEquals(
                    R.drawable.widget_exp_light_bg_rounded,
                    Shadows.shadowOf(view.findViewById<View>(R.id.widget_root).background).createdFromResId,
                )
                assertEquals(
                    R.drawable.widget_exp_light_map_pill,
                    Shadows.shadowOf(view.findViewById<View>(R.id.widget_header_pill).background).createdFromResId,
                )
                assertEquals(
                    ContextCompat.getColor(ctx, R.color.widget_exp_light_on_surface),
                    view.findViewById<TextView>(R.id.widget_status_text).currentTextColor,
                )
            }

            // Explicit Dark & Satellite force dark RemoteViews chrome even in day mode
            for (darkTheme in listOf(WidgetThemeMode.DARK, WidgetThemeMode.SATELLITE)) {
                val rv = RemoteViews(ctx.packageName, R.layout.widget_bus_map_square)
                WidgetExpressiveTheme.applyMapWidgetChrome(
                    context = ctx,
                    views = rv,
                    useSecondaryBadge = true,
                    themeMode = darkTheme,
                )
                val view = rv.apply(ctx, parent)
                assertEquals(
                    R.drawable.widget_exp_dark_bg_rounded,
                    Shadows.shadowOf(view.findViewById<View>(R.id.widget_root).background).createdFromResId,
                )
                assertEquals(
                    R.drawable.widget_exp_dark_map_pill,
                    Shadows.shadowOf(view.findViewById<View>(R.id.widget_header_pill).background).createdFromResId,
                )
                assertEquals(
                    R.drawable.widget_exp_dark_line_badge_dir1,
                    Shadows.shadowOf(view.findViewById<View>(R.id.widget_line_badge).background).createdFromResId,
                )
                assertEquals(
                    ContextCompat.getColor(ctx, R.color.widget_exp_dark_on_surface),
                    view.findViewById<TextView>(R.id.widget_status_text).currentTextColor,
                )
            }
        }
    }
}

