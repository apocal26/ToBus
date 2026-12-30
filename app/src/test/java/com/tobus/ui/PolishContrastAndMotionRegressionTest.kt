package com.tobus.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tobus.AppDestination
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.TransitStop
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.data.model.VehicleStopStatus
import com.tobus.data.network.AppUpdateInfo
import com.tobus.ui.components.UpdateAvailableBanner
import com.tobus.ui.glass.GlassBottomSheetDialog
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.screens.ActiveBusDirectionGlassPill
import com.tobus.ui.screens.CompactDynamicIslandDockAndInspector
import com.tobus.ui.screens.GlassTimePickerDialog
import com.tobus.ui.screens.MapFleetSnapshot
import com.tobus.ui.screens.QuickOneShotAlertDialog
import com.tobus.ui.screens.SelectedBusInspectorCard
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.ui.theme.GlassTextBody
import com.tobus.ui.theme.GlassTextHero
import com.tobus.ui.theme.GlassTextSubtitle
import com.tobus.ui.theme.OverlayBusPillLightBottom
import com.tobus.ui.theme.OverlayBusPillLightTop
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.buildFallbackExpressiveScheme
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class PolishContrastAndMotionRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val fg = if (foreground.alpha < 1f) foreground.compositeOver(background) else foreground
        val l1 = fg.luminance().toDouble()
        val l2 = background.luminance().toDouble()
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun liquidGlassAndExpressiveContrast_meetsWcagAA() {
        val lightMapBg = Color(0xFFF3F4F6)

        // UpdateAvailableBanner Liquid Glass light map surface
        val updatePillSurface = OverlayPillLightMapFill.compositeOver(lightMapBg)
        assertTrue(
            "UpdateAvailableBanner title contrast must be >= 4.5:1",
            contrastRatio(GlassTextHero, updatePillSurface) >= 4.5,
        )
        assertTrue(
            "UpdateAvailableBanner subtitle contrast must be >= 4.5:1",
            contrastRatio(GlassTextBody, updatePillSurface) >= 4.5,
        )

        // Dimmed ActiveBusDirectionGlassPill on light map (no whole-pill alpha attenuation)
        val busPillTop = OverlayBusPillLightTop.compositeOver(lightMapBg)
        val busPillBottom = OverlayBusPillLightBottom.compositeOver(lightMapBg)
        assertTrue(
            "Dimmed bus pill top contrast must be >= 4.5:1",
            contrastRatio(GlassTextSubtitle, busPillTop) >= 4.5,
        )
        assertTrue(
            "Dimmed bus pill bottom contrast must be >= 4.5:1",
            contrastRatio(GlassTextSubtitle, busPillBottom) >= 4.5,
        )

        // Material 3 Expressive Light scheme checks
        val lightScheme = buildFallbackExpressiveScheme(RouteColorPalette.TURIN_GOLD, isDark = false)
        assertTrue(
            "Expressive primaryContainer/onPrimaryContainer contrast must be >= 4.5:1",
            contrastRatio(lightScheme.onPrimaryContainer, lightScheme.primaryContainer) >= 4.5,
        )
        assertTrue(
            "Expressive primaryContainer/onPrimaryContainer(0.85) contrast must be >= 4.5:1",
            contrastRatio(lightScheme.onPrimaryContainer.copy(alpha = 0.85f), lightScheme.primaryContainer) >= 4.5,
        )
        // AccentIconBadge Light darkened tint against tinted container over surfaceContainerLowest
        val accentGold = Color(RouteColorPalette.TURIN_GOLD.primaryArgb)
        val badgeContainer = accentGold.copy(alpha = 0.16f).compositeOver(lightScheme.surfaceContainerLowest)
        val darkenedIconTint = lerp(accentGold, Color(0xFF0A0D14), 0.54f)
        assertTrue(
            "AccentIconBadge light icon contrast must be >= 4.5:1",
            contrastRatio(darkenedIconTint, badgeContainer) >= 4.5,
        )
        // GlassCard (surfaceContainerLowest) inside GlassBand (surfaceContainerLow) Light separation
        assertTrue(
            "GlassCard surfaceContainerLowest must be visibly lighter than GlassBand surfaceContainerLow",
            lightScheme.surfaceContainerLowest.luminance() > lightScheme.surfaceContainerLow.luminance(),
        )

        // All 4 RouteColorPalettes in Light & Dark Expressive for the two-island bottom dock
        for (palette in RouteColorPalette.entries) {
            for (isDark in listOf(false, true)) {
                val scheme = buildFallbackExpressiveScheme(palette, isDark = isDark)
                assertTrue(
                    "Bottom dock neutral pill contrast must be >= 4.5:1 ($palette dark=$isDark)",
                    contrastRatio(scheme.onSurface, scheme.surfaceContainerHigh) >= 4.5,
                )
                assertTrue(
                    "Bottom dock search/settings tonal contrast must be >= 4.5:1 ($palette dark=$isDark)",
                    contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5,
                )
                assertTrue(
                    "Bottom dock active settings/line badge contrast must be >= 4.5:1 ($palette dark=$isDark)",
                    contrastRatio(scheme.onPrimary, scheme.primary) >= 4.5,
                )
            }
        }
    }

    @Test
    fun compactBottomDock_meetsTouchTargetsAndTalkBackSemantics_inBothStyles() {
        var isMapTab by mutableStateOf(true)
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    CompactDynamicIslandDockAndInspector(
                        uiState = ToBusUiState(
                            settings = com.tobus.data.model.UserWidgetSettings(selectedLine = "68B"),
                            favoriteLines = listOf("68B", "4"),
                        ),
                        fleetSnapshot = com.tobus.ui.screens.MapFleetSnapshot(
                            summary = com.tobus.ui.screens.LineFleetSummary(activeReliableCount = 8),
                        ),
                        isMapTabActive = isMapTab,
                        isLightBasemap = false,
                        isFollowingSelectedBus = false,
                        showSourceCount = false,
                        maxAvailableHeight = 800.dp,
                        onSelectDestination = { isMapTab = it == AppDestination.MAP },
                        onOpenLinePicker = {},
                        onOpenStopSearch = {},
                        onRecenterBus = {},
                        onCloseBus = {},
                        onSwitchToLine = {},
                        onToggleFavoriteStop = {},
                        onRefreshStopArrivals = {},
                        onFocusArrivalBus = { _, _ -> },
                        onQuickAlertLineClick = {},
                        onCloseStop = {},
                    )
                }
            }
        }

        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            style = s
            isMapTab = true
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("open_line_picker_pill")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
                .assertContentDescriptionContains("68+", substring = true)
            composeRule.onNodeWithTag("dock_stop_search_button")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
            composeRule.onNodeWithTag("nav_${AppDestination.WIDGET.route}")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_${AppDestination.MAP.route}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("open_line_picker_pill").assertIsDisplayed()
        }
    }

    @Test
    fun updateBannerAndDimmedBusPill_renderOnLightBasemap() {
        val sampleUpdate = AppUpdateInfo(
            tagName = "v2.0.0",
            title = "ToBus 2.0",
            releaseNotes = "Note",
            releasePageUrl = "https://example.com",
            apkDownloadUrl = null,
        )
        val dimmedBus = BusVehicle(
            entityId = "e1",
            vehicleId = "3245",
            label = "3245",
            rawRouteId = "12",
            lineCode = "12",
            tripId = null,
            directionId = 0,
            latitude = 45.07,
            longitude = 7.68,
            bearing = 0f,
            speedKmh = 0f,
            timestampSeconds = 1_700_000_000L,
            stopId = null,
            status = VehicleStopStatus.STOPPED_AT,
        )
        val depotHealth = VehicleHealthAssessment(
            depotName = "Venaria",
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 10L,
            stationarySeconds = 120L,
        )

        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                Box(modifier = Modifier.fillMaxSize()) {
                    UpdateAvailableBanner(
                        update = sampleUpdate,
                        isLightBasemap = true,
                        onOpenDialog = {},
                        onDismiss = {},
                    )
                    ActiveBusDirectionGlassPill(
                        bus = dimmedBus,
                        health = depotHealth,
                        nowMillis = 1_700_000_010_000L,
                        directionAccent = null,
                        isSelected = false,
                        isLightBasemap = true,
                        onClick = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("update_available_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("bus_chip_3245").assertIsDisplayed()
    }

    @Test
    fun quickOneShotAlertDialog_expiredStateAndClockNonTruncation() {
        val stop = TransitStop("40", "40", "PORTA NUOVA", 45.0622, 7.6786, 0)
        val nowMillis = 1_700_010_000_000L
        val expiredRule = StopArrivalAlertRule(
            id = "expired_1",
            lineCode = "12",
            stopId = "40",
            stopCode = "40",
            stopName = "PORTA NUOVA",
            directionId = 0,
            lat = 45.0622,
            lon = 7.6786,
            isOneShot = true,
            oneShotStartEpochMillis = nowMillis - 7_200_000L,
            oneShotEndEpochMillis = nowMillis - 3_600_000L,
        )

        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE, darkThemeOverride = false) {
                QuickOneShotAlertDialog(
                    stop = stop,
                    lineCode = "12",
                    headsign = "Allason Cap",
                    lineArrivals = emptyList(),
                    existingOneShotRule = expiredRule,
                    isLiveActive = false,
                    nowMillis = nowMillis,
                    onStartOneShot = { _, _, _, _ -> },
                    onCancelExisting = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_alert_existing_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_alert_existing_close_icon")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("quick_alert_close_existing_button")
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("quick_alert_cancel_existing_button")
            .assertHeightIsAtLeast(48.dp)
        val hasExpiredLabel = try {
            composeRule.onNodeWithText("Scaduto", substring = true).assertIsDisplayed()
            true
        } catch (_: AssertionError) {
            composeRule.onNodeWithText("Expired", substring = true).assertIsDisplayed()
            true
        }
        assertTrue(hasExpiredLabel)
    }

    @Test
    fun quickOneShotCreateMode_clockButtonIsNotTruncated_andMinimumTouchTargetsHold() {
        val stop = TransitStop("40", "40", "PORTA NUOVA", 45.0622, 7.6786, 0)
        val bus = BusVehicle(
            entityId = "b1",
            vehicleId = "3210",
            label = "3210",
            rawRouteId = "12",
            lineCode = "12",
            tripId = null,
            directionId = 0,
            latitude = 45.06,
            longitude = 7.67,
            bearing = 90f,
            speedKmh = 18f,
            timestampSeconds = 1_700_000_000L,
            stopId = "40",
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        val healthy = VehicleHealthAssessment(
            depotName = null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 5L,
            stationarySeconds = 0L,
        )

        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE, darkThemeOverride = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    SelectedBusInspectorCard(
                        bus = bus,
                        isExternal = false,
                        isLightBasemap = false,
                        resolvedDirectionId = 0,
                        health = healthy,
                        terminusName = "Allason Cap",
                        currentStopName = "Porta Nuova",
                        nowMillis = 1_700_000_005_000L,
                        colorByDirection = true,
                        onSwitchToLine = null,
                        onRecenterBus = {},
                        onClose = {},
                    )
                    QuickOneShotAlertDialog(
                        stop = stop,
                        lineCode = "12",
                        headsign = "Allason Cap",
                        lineArrivals = emptyList(),
                        existingOneShotRule = null,
                        isLiveActive = false,
                        nowMillis = 1_700_000_005_000L,
                        onStartOneShot = { _, _, _, _ -> },
                        onCancelExisting = {},
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("follow_bus_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("close_bus_card_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("quick_alert_close_button")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("quick_alert_mode_time").performClick()
        composeRule.waitForIdle()
        val pickBounds = composeRule.onNodeWithTag("quick_alert_pick_time_button").getUnclippedBoundsInRoot()
        assertTrue("Pick time button must be >= 48dp tall", pickBounds.bottom - pickBounds.top >= 48.dp)
        assertTrue("Pick time button must have ample width for clock text", pickBounds.right - pickBounds.left >= 240.dp)
    }

    @Test
    fun glassTimePickerDialog_actionButtonsMeet48dpTouchTarget() {
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                GlassTimePickerDialog(
                    title = "Orario",
                    initialMinuteOfDay = 8 * 60 + 15,
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("time_picker_cancel").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("time_picker_confirm").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun animationsEnabled_glassBottomSheetAndBottomBarSettleSmoothly() {
        var selected by mutableStateOf(AppDestination.MAP)
        var dismissed = 0

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides false) {
                ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        CompactDynamicIslandDockAndInspector(
                            uiState = ToBusUiState(),
                            fleetSnapshot = MapFleetSnapshot(),
                            isMapTabActive = selected == AppDestination.MAP,
                            isLightBasemap = false,
                            isFollowingSelectedBus = false,
                            showSourceCount = false,
                            maxAvailableHeight = 800.dp,
                            onSelectDestination = { selected = it },
                            onOpenLinePicker = {},
                            onOpenStopSearch = {},
                            onRecenterBus = {},
                            onCloseBus = {},
                            onSwitchToLine = {},
                            onToggleFavoriteStop = {},
                            onRefreshStopArrivals = {},
                            onFocusArrivalBus = { _, _ -> },
                            onQuickAlertLineClick = {},
                            onCloseStop = {},
                        )
                        GlassBottomSheetDialog(
                            onDismissRequest = { dismissed++ },
                        ) {
                            Text(
                                text = "Sheet Content",
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }
                }
            }
        }

        // Safe clock advance through sheet entrance spring
        repeat(10) { composeRule.mainClock.advanceTimeBy(48L) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sheet Content").assertIsDisplayed()

        // Switch bottom bar tab with animations active
        selected = AppDestination.WIDGET
        repeat(8) { composeRule.mainClock.advanceTimeBy(48L) }
        composeRule.waitForIdle()
        assertEquals(0, dismissed)
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun activeBusPill_showsDistanceWithGpsAndFallbackWithoutGps() {
        val busWithGps = BusVehicle(
            entityId = "e_1",
            vehicleId = "2810",
            label = "2810",
            rawRouteId = "4U",
            lineCode = "4",
            tripId = null,
            directionId = 0,
            latitude = 45.0703,
            longitude = 7.6869,
            bearing = 0f,
            speedKmh = 20f,
            timestampSeconds = 1_700_000_000L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        val busNoGps = busWithGps.copy(entityId = "e_2", vehicleId = "3215", label = "3215", lineCode = "12")
        val healthy = VehicleHealthAssessment(
            depotName = null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 5L,
            stationarySeconds = 0L,
        )

        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                Column {
                    ActiveBusDirectionGlassPill(
                        bus = busWithGps,
                        health = healthy,
                        nowMillis = 1_700_000_005_000L,
                        directionAccent = Color(0xFF00A8E8),
                        isSelected = false,
                        distanceMeters = 350,
                        directionLabel = "Falchera",
                        onClick = {},
                    )
                    ActiveBusDirectionGlassPill(
                        bus = busNoGps,
                        health = healthy,
                        nowMillis = 1_700_000_005_000L,
                        directionAccent = Color(0xFFFFB703),
                        isSelected = false,
                        distanceMeters = null,
                        directionLabel = "Allo Stadium",
                        onClick = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bus_chip_2810")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionContains("Tram", substring = true)
            .assertContentDescriptionContains("350 m", substring = true)
            .assertContentDescriptionContains("Falchera", substring = true)
        composeRule.onNodeWithText("350 m", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("bus_chip_3215")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertContentDescriptionContains("Bus", substring = true)
            .assertContentDescriptionContains("3215", substring = true)
            .assertContentDescriptionContains("Allo Stadium", substring = true)
        composeRule.onNodeWithText("#3215", useUnmergedTree = true).assertIsDisplayed()
    }
}
