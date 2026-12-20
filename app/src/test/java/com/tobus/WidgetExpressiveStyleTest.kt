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
import com.tobus.widget.FavoriteAlertsWidgetCache
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.StopWidgetRowCache
import com.tobus.widget.WidgetExpressiveTheme
import com.tobus.widget.formatEtaChipLabel
import com.tobus.widget.resolveAlertLineLimits
import com.tobus.widget.widgetGlassAccentInkColorRes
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

    private fun compositeOnOpaque(color: Int, backdrop: Int): Int {
        val opaqueBackdrop = Color.rgb(Color.red(backdrop), Color.green(backdrop), Color.blue(backdrop))
        return ColorUtils.compositeColors(color, opaqueBackdrop)
    }

    private fun assertContrastAtLeast(
        label: String,
        fg: Int,
        bg: Int,
        minRatio: Double = 4.5,
    ) {
        val opaqueBg = Color.rgb(Color.red(bg), Color.green(bg), Color.blue(bg))
        val effectiveFg = if (Color.alpha(fg) < 255) ColorUtils.compositeColors(fg, opaqueBg) else fg
        val ratio = ColorUtils.calculateContrast(effectiveFg, opaqueBg)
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
    fun liquidGlassWidgetColorTokens_meetWcagAA_inBothLightAndDark() {
        for (isDark in listOf(false, true)) {
            val mode = if (isDark) "DarkGlass" else "LightGlass"
            val ctx = themedContext(nightMode = isDark)
            val wallpaperBackdrop = if (isDark) Color.BLACK else Color.WHITE

            val surface = compositeOnOpaque(ContextCompat.getColor(ctx, R.color.widget_glass_surface), wallpaperBackdrop)
            val card = compositeOnOpaque(ContextCompat.getColor(ctx, R.color.widget_glass_card), surface)
            val pill = compositeOnOpaque(ContextCompat.getColor(ctx, R.color.widget_glass_pill), wallpaperBackdrop)
            val onSurface = ContextCompat.getColor(ctx, R.color.widget_glass_on_surface)
            val onSurfaceSec = ContextCompat.getColor(ctx, R.color.widget_glass_on_surface_secondary)
            val onSurfaceVar = ContextCompat.getColor(ctx, R.color.widget_glass_on_surface_variant)
            val liveBg = compositeOnOpaque(ContextCompat.getColor(ctx, R.color.widget_glass_eta_live_bg), card)
            val liveInk = ContextCompat.getColor(ctx, R.color.widget_glass_eta_live_ink)
            val schedBg = compositeOnOpaque(ContextCompat.getColor(ctx, R.color.widget_glass_eta_sched_bg), card)
            val schedInkRt = ContextCompat.getColor(ctx, R.color.widget_glass_eta_sched_ink_rt)
            val schedInk = ContextCompat.getColor(ctx, R.color.widget_glass_eta_sched_ink)
            val refreshBg = compositeOnOpaque(ContextCompat.getColor(ctx, R.color.widget_glass_refresh_bg), wallpaperBackdrop)
            val refreshTint = ContextCompat.getColor(ctx, R.color.widget_glass_refresh_tint)

            assertContrastAtLeast("$mode onSurface on surface", onSurface, surface)
            assertContrastAtLeast("$mode onSurfaceVariant on surface", onSurfaceVar, surface)
            assertContrastAtLeast("$mode onSurface on card", onSurface, card)
            assertContrastAtLeast("$mode onSurfaceSec on card", onSurfaceSec, card)
            assertContrastAtLeast("$mode onSurface on pill", onSurface, pill)
            assertContrastAtLeast("$mode onSurfaceVariant on pill", onSurfaceVar, pill)
            assertContrastAtLeast("$mode refreshTint on refreshBg", refreshTint, refreshBg)
            assertContrastAtLeast("$mode liveInk on liveBg", liveInk, liveBg)
            assertContrastAtLeast("$mode schedInkRt on schedBg", schedInkRt, schedBg)
            assertContrastAtLeast("$mode schedInk on schedBg", schedInk, schedBg)

            for (palette in RouteColorPalette.entries) {
                val accentInk = ContextCompat.getColor(ctx, palette.widgetGlassAccentInkColorRes)
                assertContrastAtLeast("$mode ${palette.id} accent on surface", accentInk, surface)
            }

            val alertPairs = listOf(
                "CRITICAL" to (R.color.widget_glass_alert_critical_ink to R.color.widget_glass_alert_critical_bg),
                "DISRUPTION" to (R.color.widget_glass_alert_disruption_ink to R.color.widget_glass_alert_disruption_bg),
                "NOTICE" to (R.color.widget_glass_alert_notice_ink to R.color.widget_glass_alert_notice_bg),
                "POSITIVE" to (R.color.widget_glass_alert_positive_ink to R.color.widget_glass_alert_positive_bg),
                "INFO" to (R.color.widget_glass_alert_info_ink to R.color.widget_glass_alert_info_bg),
            )
            for ((cat, pair) in alertPairs) {
                val ink = ContextCompat.getColor(ctx, pair.first)
                val bg = compositeOnOpaque(ContextCompat.getColor(ctx, pair.second), surface)
                assertContrastAtLeast("$mode $cat status ink on alert card", ink, bg)
                assertContrastAtLeast("$mode $cat title on alert card", onSurface, bg)
                assertContrastAtLeast("$mode $cat body on alert card", onSurfaceSec, bg)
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
            assertNotNull(stopView.findViewById<ImageView>(R.id.stop_widget_star))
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
                assertNotNull(alertsView.findViewById<TextView>(R.id.alerts_widget_title))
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
    fun liquidGlassWidgetDefaults_adaptAutomaticallyToLightAndDark() {
        for (isDark in listOf(false, true)) {
            val ctx = themedContext(nightMode = isDark)
            val parent = FrameLayout(ctx)
            val expectedOnSurface = ContextCompat.getColor(ctx, R.color.widget_glass_on_surface)

            val mapRv = RemoteViews(ctx.packageName, R.layout.widget_bus_map)
            val mapView = mapRv.apply(ctx, parent)
            assertEquals(expectedOnSurface, mapView.findViewById<TextView>(R.id.widget_status_text).currentTextColor)

            val stopRv = RemoteViews(ctx.packageName, R.layout.widget_stop_arrivals)
            val stopView = stopRv.apply(ctx, parent)
            assertEquals(expectedOnSurface, stopView.findViewById<TextView>(R.id.stop_widget_title).currentTextColor)
        }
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
            val glassOnSurface = ContextCompat.getColor(ctx, R.color.widget_glass_on_surface)
            val glassOnSurfaceSec = ContextCompat.getColor(ctx, R.color.widget_glass_on_surface_secondary)
            val glassOnSurfaceVar = ContextCompat.getColor(ctx, R.color.widget_glass_on_surface_variant)
            val refreshGlassTint = ContextCompat.getColor(ctx, R.color.widget_glass_refresh_tint)
            val glassLiveInk = ContextCompat.getColor(ctx, R.color.widget_glass_eta_live_ink)

            // 1. Wide & Square Map Widgets
            for (layoutRes in listOf(R.layout.widget_bus_map, R.layout.widget_bus_map_square)) {
                val expRv = RemoteViews(ctx.packageName, layoutRes)
                WidgetExpressiveTheme.applyMapWidgetChrome(ctx, expRv, useSecondaryBadge = true)
                val mapView = expRv.apply(ctx, parent)

                val refreshBtn = mapView.findViewById<ImageButton>(R.id.widget_refresh_btn)
                assertEquals(R.drawable.widget_exp_refresh_btn, Shadows.shadowOf(refreshBtn.background).createdFromResId)
                assertEquals(
                    ContextCompat.getColor(ctx, R.color.widget_exp_on_primary_container),
                    refreshBtn.imageTintList?.defaultColor,
                )

                // Reapply Liquid Glass on the EXACT SAME View hierarchy
                val glassRv = RemoteViews(ctx.packageName, layoutRes)
                WidgetExpressiveTheme.restoreLiquidGlassMapChrome(ctx, glassRv, palette, useSecondaryBadge = true)
                glassRv.reapply(ctx, mapView)

                assertEquals(R.drawable.widget_bg_rounded, Shadows.shadowOf(mapView.findViewById<View>(R.id.widget_root).background).createdFromResId)
                assertEquals(R.drawable.widget_pill_dark, Shadows.shadowOf(mapView.findViewById<View>(R.id.widget_header_pill).background).createdFromResId)
                assertEquals(palette.widgetSecondaryBadgeRes, Shadows.shadowOf(mapView.findViewById<View>(R.id.widget_line_badge).background).createdFromResId)
                assertEquals(palette.onSecondaryArgb, mapView.findViewById<TextView>(R.id.widget_line_badge).currentTextColor)
                assertEquals(R.drawable.widget_live_dot, Shadows.shadowOf(mapView.findViewById<ImageView>(R.id.widget_live_dot).drawable).createdFromResId)
                assertEquals(glassOnSurface, mapView.findViewById<TextView>(R.id.widget_status_text).currentTextColor)
                assertEquals(R.drawable.widget_refresh_btn_dark, Shadows.shadowOf(refreshBtn.background).createdFromResId)
                assertEquals(refreshGlassTint, refreshBtn.imageTintList?.defaultColor)
                val timePill = mapView.findViewById<TextView>(R.id.widget_time_pill)
                assertEquals(R.drawable.widget_pill_dark, Shadows.shadowOf(timePill.background).createdFromResId)
                assertEquals(glassOnSurfaceVar, timePill.currentTextColor)
            }

            // 2. Stop Arrivals Widget & Row Item
            val stopExpRv = RemoteViews(ctx.packageName, R.layout.widget_stop_arrivals)
            WidgetExpressiveTheme.applyStopWidgetChrome(ctx, stopExpRv)
            val stopView = stopExpRv.apply(ctx, parent)

            val stopGlassRv = RemoteViews(ctx.packageName, R.layout.widget_stop_arrivals)
            WidgetExpressiveTheme.restoreLiquidGlassStopChrome(ctx, stopGlassRv, palette)
            stopGlassRv.reapply(ctx, stopView)

            assertEquals(R.drawable.widget_bg_rounded, Shadows.shadowOf(stopView.findViewById<View>(R.id.stop_widget_root).background).createdFromResId)
            val starIcon = stopView.findViewById<ImageView>(R.id.stop_widget_star)
            assertEquals(
                ContextCompat.getColor(ctx, palette.widgetGlassAccentInkColorRes),
                starIcon.imageTintList?.defaultColor,
            )
            assertEquals(glassOnSurface, stopView.findViewById<TextView>(R.id.stop_widget_title).currentTextColor)
            assertEquals(glassOnSurfaceVar, stopView.findViewById<TextView>(R.id.stop_widget_subtitle).currentTextColor)
            val switchBtn = stopView.findViewById<TextView>(R.id.stop_widget_switch_btn)
            assertEquals(R.drawable.widget_pill_dark, Shadows.shadowOf(switchBtn.background).createdFromResId)
            assertEquals(glassOnSurface, switchBtn.currentTextColor)
            val stopRefresh = stopView.findViewById<ImageButton>(R.id.stop_widget_refresh_btn)
            assertEquals(R.drawable.widget_refresh_btn_dark, Shadows.shadowOf(stopRefresh.background).createdFromResId)
            assertEquals(refreshGlassTint, stopRefresh.imageTintList?.defaultColor)
            val stopEmpty = stopView.findViewById<TextView>(R.id.stop_widget_empty_text)
            assertEquals(R.drawable.widget_stop_row_bg, Shadows.shadowOf(stopEmpty.background).createdFromResId)
            assertEquals(glassOnSurfaceSec, stopEmpty.currentTextColor)

            // Stop row item (converted view recycling via reapply)
            val stopRowExpRv = RemoteViews(ctx.packageName, R.layout.widget_stop_line_item)
            WidgetExpressiveTheme.applyStopRowChrome(ctx, stopRowExpRv, isPrimaryLine = true, useSecondaryBadge = false, hasAnyLive = true)
            WidgetExpressiveTheme.applyStopEtaChip(ctx, stopRowExpRv, R.id.widget_line_eta1, isRealtime = true, isFirst = true)
            WidgetExpressiveTheme.applyStopEtaChip(ctx, stopRowExpRv, R.id.widget_line_eta2, isRealtime = true, isFirst = false)
            WidgetExpressiveTheme.applyStopEtaChip(ctx, stopRowExpRv, R.id.widget_line_eta3, isRealtime = false, isFirst = false)
            val stopRowView = stopRowExpRv.apply(ctx, parent)

            val stopRowGlassRv = RemoteViews(ctx.packageName, R.layout.widget_stop_line_item)
            WidgetExpressiveTheme.restoreLiquidGlassStopRowChrome(ctx, stopRowGlassRv, palette, isPrimaryLine = true, useSecondaryBadge = false, hasAnyLive = true)
            WidgetExpressiveTheme.restoreLiquidGlassStopEtaChip(ctx, stopRowGlassRv, R.id.widget_line_eta1, isRealtime = true, isFirst = true)
            WidgetExpressiveTheme.restoreLiquidGlassStopEtaChip(ctx, stopRowGlassRv, R.id.widget_line_eta2, isRealtime = true, isFirst = false)
            WidgetExpressiveTheme.restoreLiquidGlassStopEtaChip(ctx, stopRowGlassRv, R.id.widget_line_eta3, isRealtime = false, isFirst = false)
            stopRowGlassRv.reapply(ctx, stopRowView)

            assertEquals(palette.widgetStopHighlightBgRes, Shadows.shadowOf(stopRowView.findViewById<View>(R.id.widget_line_card).background).createdFromResId)
            assertEquals(palette.widgetPrimaryBadgeRes, Shadows.shadowOf(stopRowView.findViewById<View>(R.id.widget_line_badge).background).createdFromResId)
            assertEquals(palette.onPrimaryArgb, stopRowView.findViewById<TextView>(R.id.widget_line_badge).currentTextColor)
            assertEquals(glassOnSurface, stopRowView.findViewById<TextView>(R.id.widget_line_headsign).currentTextColor)
            assertEquals(glassLiveInk, stopRowView.findViewById<TextView>(R.id.widget_line_status).currentTextColor)
            assertEquals(R.drawable.widget_eta_chip_live, Shadows.shadowOf(stopRowView.findViewById<View>(R.id.widget_line_eta1).background).createdFromResId)
            assertEquals(glassLiveInk, stopRowView.findViewById<TextView>(R.id.widget_line_eta1).currentTextColor)
            assertEquals(R.drawable.widget_eta_chip_sched, Shadows.shadowOf(stopRowView.findViewById<View>(R.id.widget_line_eta2).background).createdFromResId)
            assertEquals(ContextCompat.getColor(ctx, R.color.widget_glass_eta_sched_ink_rt), stopRowView.findViewById<TextView>(R.id.widget_line_eta2).currentTextColor)
            assertEquals(ContextCompat.getColor(ctx, R.color.widget_glass_eta_sched_ink), stopRowView.findViewById<TextView>(R.id.widget_line_eta3).currentTextColor)

            // 3. Favorite Alerts Widget (all 4 states) & Alert Row Item
            for (state in WidgetExpressiveTheme.AlertsHeaderState.entries) {
                val alertsExpRv = RemoteViews(ctx.packageName, R.layout.widget_favorite_alerts)
                WidgetExpressiveTheme.applyAlertsWidgetChrome(ctx, alertsExpRv, state, hasCriticalAlert = true)
                val alertsView = alertsExpRv.apply(ctx, parent)

                val alertsGlassRv = RemoteViews(ctx.packageName, R.layout.widget_favorite_alerts)
                WidgetExpressiveTheme.restoreLiquidGlassAlertsChrome(
                    context = ctx,
                    views = alertsGlassRv,
                    state = state,
                    palette = palette,
                    topAlertCategory = ServiceAlertCategory.DISRUPTION,
                )
                alertsGlassRv.reapply(ctx, alertsView)

                assertEquals(R.drawable.widget_bg_rounded, Shadows.shadowOf(alertsView.findViewById<View>(R.id.alerts_widget_root).background).createdFromResId)
                assertEquals(glassOnSurface, alertsView.findViewById<TextView>(R.id.alerts_widget_title).currentTextColor)
                assertEquals(glassOnSurfaceVar, alertsView.findViewById<TextView>(R.id.alerts_widget_subtitle).currentTextColor)
                val alertsRefresh = alertsView.findViewById<ImageButton>(R.id.alerts_widget_refresh_btn)
                assertEquals(R.drawable.widget_refresh_btn_dark, Shadows.shadowOf(alertsRefresh.background).createdFromResId)
                assertEquals(refreshGlassTint, alertsRefresh.imageTintList?.defaultColor)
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
                context = ctx,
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
            assertEquals(ContextCompat.getColor(ctx, R.color.widget_glass_badge_neutral_ink), morePill.currentTextColor)
            assertEquals(glassOnSurface, alertRowView.findViewById<TextView>(R.id.widget_alert_title).currentTextColor)
            assertEquals(glassOnSurfaceSec, alertRowView.findViewById<TextView>(R.id.widget_alert_body).currentTextColor)
        }
    }

    @Test
    fun perWidgetThemeOverrides_enforceLightOrDarkInBothExpressiveAndLiquidGlass() {
        for (deviceDark in listOf(false, true)) {
            val ctx = themedContext(nightMode = deviceDark)
            val parent = FrameLayout(ctx)

            // Fixed light/dark token pairs must retain WCAG contrast even under opposite device night mode
            assertContrastAtLeast(
                "Fixed Exp light onSurface on surface (deviceDark=$deviceDark)",
                ContextCompat.getColor(ctx, R.color.widget_exp_light_on_surface),
                ContextCompat.getColor(ctx, R.color.widget_exp_light_surface),
            )
            assertContrastAtLeast(
                "Fixed Exp dark onSurface on surface (deviceDark=$deviceDark)",
                ContextCompat.getColor(ctx, R.color.widget_exp_dark_on_surface),
                ContextCompat.getColor(ctx, R.color.widget_exp_dark_surface),
            )
            assertContrastAtLeast(
                "Fixed Glass light onSurface on pill (deviceDark=$deviceDark)",
                ContextCompat.getColor(ctx, R.color.widget_glass_light_on_surface),
                compositeOnOpaque(ContextCompat.getColor(ctx, R.color.widget_glass_light_map_pill), Color.WHITE),
            )
            assertContrastAtLeast(
                "Fixed Glass dark onSurface on pill (deviceDark=$deviceDark)",
                ContextCompat.getColor(ctx, R.color.widget_glass_dark_on_surface),
                compositeOnOpaque(ContextCompat.getColor(ctx, R.color.widget_glass_dark_map_pill), Color.BLACK),
            )

            // Explicit Light & Classic force light chrome in BOTH Expressive and Liquid Glass
            for (lightTheme in listOf(WidgetThemeMode.LIGHT, WidgetThemeMode.CLASSIC)) {
                val expRv = RemoteViews(ctx.packageName, R.layout.widget_bus_map)
                WidgetExpressiveTheme.applyMapWidgetChrome(ctx, expRv, useSecondaryBadge = false, themeMode = lightTheme)
                val expView = expRv.apply(ctx, parent)
                assertEquals(R.drawable.widget_exp_light_bg_rounded, Shadows.shadowOf(expView.findViewById<View>(R.id.widget_root).background).createdFromResId)
                assertEquals(R.drawable.widget_exp_light_map_pill, Shadows.shadowOf(expView.findViewById<View>(R.id.widget_header_pill).background).createdFromResId)

                val glassRv = RemoteViews(ctx.packageName, R.layout.widget_bus_map)
                WidgetExpressiveTheme.restoreLiquidGlassMapChrome(ctx, glassRv, RouteColorPalette.TURIN_GOLD, useSecondaryBadge = false, themeMode = lightTheme)
                val glassView = glassRv.apply(ctx, parent)
                assertEquals(R.drawable.widget_glass_light_bg_rounded, Shadows.shadowOf(glassView.findViewById<View>(R.id.widget_root).background).createdFromResId)
                assertEquals(R.drawable.widget_glass_light_map_pill, Shadows.shadowOf(glassView.findViewById<View>(R.id.widget_header_pill).background).createdFromResId)
                assertEquals(ContextCompat.getColor(ctx, R.color.widget_glass_light_on_surface), glassView.findViewById<TextView>(R.id.widget_status_text).currentTextColor)
            }

            // Explicit Dark & Satellite force dark chrome in BOTH Expressive and Liquid Glass
            for (darkTheme in listOf(WidgetThemeMode.DARK, WidgetThemeMode.SATELLITE)) {
                val expRv = RemoteViews(ctx.packageName, R.layout.widget_bus_map_square)
                WidgetExpressiveTheme.applyMapWidgetChrome(ctx, expRv, useSecondaryBadge = true, themeMode = darkTheme)
                val expView = expRv.apply(ctx, parent)
                assertEquals(R.drawable.widget_exp_dark_bg_rounded, Shadows.shadowOf(expView.findViewById<View>(R.id.widget_root).background).createdFromResId)
                assertEquals(R.drawable.widget_exp_dark_map_pill, Shadows.shadowOf(expView.findViewById<View>(R.id.widget_header_pill).background).createdFromResId)

                val glassRv = RemoteViews(ctx.packageName, R.layout.widget_bus_map_square)
                WidgetExpressiveTheme.restoreLiquidGlassMapChrome(ctx, glassRv, RouteColorPalette.TURIN_GOLD, useSecondaryBadge = true, themeMode = darkTheme)
                val glassView = glassRv.apply(ctx, parent)
                assertEquals(R.drawable.widget_glass_dark_bg_rounded, Shadows.shadowOf(glassView.findViewById<View>(R.id.widget_root).background).createdFromResId)
                assertEquals(R.drawable.widget_glass_dark_map_pill, Shadows.shadowOf(glassView.findViewById<View>(R.id.widget_header_pill).background).createdFromResId)
                assertEquals(ContextCompat.getColor(ctx, R.color.widget_glass_dark_on_surface), glassView.findViewById<TextView>(R.id.widget_status_text).currentTextColor)
            }
        }
    }

    @Test
    fun responsiveStopAndAlertHelpers_scaleWithoutClippingOrDeadSpace() {
        // Narrow Stop ETA chips omit clocks so 2 chips fit cleanly on 2x2 / 3x2
        assertEquals(
            "● 3 min",
            formatEtaChipLabel(3, "09:00", isRealtime = true, index = 0, visibleArrivalCount = 2, density = StopWidgetRowCache.DensityMode.NARROW, nowWord = "Ora"),
        )
        assertEquals(
            "○ 14'",
            formatEtaChipLabel(14, "09:11", isRealtime = false, index = 1, visibleArrivalCount = 2, density = StopWidgetRowCache.DensityMode.NARROW, nowWord = "Ora"),
        )
        // Standard Stop ETA chips keep chip 2 compact when 3 arrivals exist so all 3 fit cleanly
        assertEquals(
            "● 14'",
            formatEtaChipLabel(14, "09:11", isRealtime = true, index = 1, visibleArrivalCount = 3, density = StopWidgetRowCache.DensityMode.STANDARD, nowWord = "Ora"),
        )
        // Standard Stop ETA chip 2 includes clock when only 2 arrivals exist
        assertEquals(
            "● 14' · 09:11",
            formatEtaChipLabel(14, "09:11", isRealtime = true, index = 1, visibleArrivalCount = 2, density = StopWidgetRowCache.DensityMode.STANDARD, nowWord = "Ora"),
        )

        // Favorite Alerts concise validity removes duplicate "Attivo ·" prefix
        assertEquals("fino al 20/12", FavoriteAlertsWidgetProvider.formatConciseValidity("Attivo · fino al 20/12", isActiveNow = true))
        assertEquals("until 20/12", FavoriteAlertsWidgetProvider.formatConciseValidity("Active · until 20/12", isActiveNow = true))

        // Readable monitored lines subtitle
        val singleSub = FavoriteAlertsWidgetProvider.formatMonitoredLinesSubtitle(listOf("4"), "08:57", isNarrow = false)
        assertTrue(singleSub == "Linea 4 · 08:57" || singleSub == "Line 4 · 08:57")
        assertEquals("L. 4, 15 · 08:57", FavoriteAlertsWidgetProvider.formatMonitoredLinesSubtitle(listOf("4", "15"), "08:57", isNarrow = true))

        // Single-alert card expands body lines on 4x2 & 4x3 to eliminate empty space
        val standardProfile = FavoriteAlertsWidgetProvider.resolveLayoutProfile(widthDp = 300, heightDp = 150)
        assertEquals(2 to 4, resolveAlertLineLimits(standardProfile, isSingleAlert = true))
        assertEquals(2 to 2, resolveAlertLineLimits(standardProfile, isSingleAlert = false))

        // Short 4x1 strip keeps headline concise without clipping
        val stripProfile = FavoriteAlertsWidgetProvider.resolveLayoutProfile(widthDp = 300, heightDp = 80)
        assertEquals(1 to 1, resolveAlertLineLimits(stripProfile, isSingleAlert = true))
        assertEquals(1 to 0, resolveAlertLineLimits(stripProfile, isSingleAlert = false))
    }

    @Test
    @Config(sdk = [28])
    fun expressivePreS_fallbackTokensAndCobaltBadge_meetWcagAA_inBothLightAndDark() {
        for (isDark in listOf(false, true)) {
            val mode = if (isDark) "PreS-Dark" else "PreS-Light"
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

        val baseCtx = ApplicationProvider.getApplicationContext<Context>()
        val cobaltDrawable = ContextCompat.getDrawable(baseCtx, R.drawable.widget_badge_cobalt) as? android.graphics.drawable.GradientDrawable
        assertNotNull("Expected GradientDrawable for widget_badge_cobalt", cobaltDrawable)
        val cobaltFill = cobaltDrawable!!.color?.defaultColor
        assertNotNull("Expected solid fill color for widget_badge_cobalt", cobaltFill)
        assertContrastAtLeast(
            "Cobalt badge onPrimaryArgb on widget_badge_cobalt",
            RouteColorPalette.COBALT_MAGENTA.onPrimaryArgb,
            cobaltFill!!,
        )
        assertContrastAtLeast(
            "Cobalt badge explicit #0B0F1A on widget_badge_cobalt",
            0xFF0B0F1A.toInt(),
            cobaltFill,
        )
    }
}
