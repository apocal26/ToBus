package com.tobus

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.TransitStop
import com.tobus.data.model.UserWidgetSettings
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.data.model.VehicleStopStatus
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.GlassCard
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassProgressBar
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassCheckbox
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.MapOverlayGlassPill
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.liquidGlassTopRefraction
import com.tobus.ui.screens.ActiveBusDirectionGlassPill
import com.tobus.ui.screens.GttAlertsGlassButton
import com.tobus.ui.screens.MapScreenTopBar
import com.tobus.ui.screens.RefreshProgressGlassButton
import com.tobus.ui.screens.SelectedBusInspectorCard
import com.tobus.ui.screens.SelectedStopArrivalsCard
import com.tobus.ui.screens.UserLocationGlassButton
import com.tobus.ui.theme.AccentCyan
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState
import kotlinx.coroutines.flow.MutableStateFlow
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
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class LiquidGlassOpticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun liquidGlassMotionAndElevation_respectCalibratedOpticalInvariants() {
        assertTrue(LiquidGlassElevation.MapChip <= LiquidGlassElevation.MapCircleButton)
        assertTrue(LiquidGlassElevation.MapCircleButton <= LiquidGlassElevation.MapPillDark)
        assertTrue(LiquidGlassElevation.MapPillDark <= LiquidGlassElevation.MapPillLight)
        assertTrue(LiquidGlassElevation.MapPillLight <= LiquidGlassElevation.DockCollapsed)
        assertTrue(LiquidGlassElevation.DockCollapsed <= LiquidGlassElevation.OverlayCardDark)
        assertTrue(LiquidGlassElevation.OverlayCardDark <= LiquidGlassElevation.OverlayCardLight)
        assertTrue(LiquidGlassElevation.OverlayCardLight <= LiquidGlassElevation.DockExpanded)
        assertTrue(LiquidGlassElevation.DockExpanded <= LiquidGlassElevation.ModalDialog)

        assertNotNull(LiquidGlassMotion.silkySpatial<Float>())
        assertNotNull(LiquidGlassMotion.silkyFast<Float>())
        assertNotNull(LiquidGlassMotion.silkyEffects<Color>())
        assertNotNull(liquidGlassTintedRimBrush(AccentGold))
        assertNotNull(liquidGlassTintedRimBrush(AccentCyan, topWhiteAlpha = 0.62f))

        assertNotNull(LiquidGlassBrushes.BandSurfaceBrush)
        assertNotNull(LiquidGlassBrushes.BandTopCatchlightBrush)
        assertNotNull(LiquidGlassBrushes.BandRimBrush)
        assertNotNull(LiquidGlassBrushes.CardSurfaceBrush)
        assertNotNull(LiquidGlassBrushes.CardTopSheenBrush)
        assertNotNull(LiquidGlassBrushes.CardRimBrush)
        assertNotNull(LiquidGlassBrushes.RecessedSurfaceBrush)
        assertNotNull(LiquidGlassBrushes.RecessedRimBrush)
        assertNotNull(LiquidGlassBrushes.TrackSurfaceBrush)
        assertNotNull(LiquidGlassBrushes.TrackRimBrush)
        assertNotNull(LiquidGlassBrushes.PillSpecularSheenBrush)
        assertNotNull(LiquidGlassBrushes.SubtleRowSurfaceBrush)
        assertNotNull(LiquidGlassBrushes.SubtleRowRimBrush)
        assertNotNull(LiquidGlassBrushes.HighContrastCircleRimBrush)
        assertNotNull(LiquidGlassBrushes.HighContrastCirclePressedRimBrush)
        assertNotNull(LiquidGlassBrushes.SubtleCircleRimBrush)
        assertNotNull(LiquidGlassBrushes.SubtleCircleActiveRimBrush)
    }

    @Test
    fun liquidGlassSpecularPress_isIsolatedFromMaterialExpressiveAndRendersInLiquidGlass() {
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        var observedExpressive = true

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style) {
                    observedExpressive = ToBusThemeTokens.isExpressive
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .liquidGlassSpecularPress(interactionSource = interaction, tint = AccentGold)
                            .liquidGlassTopRefraction(cornerRadius = 20.dp)
                            .testTag("specular_probe_box"),
                    ) {
                        Text(text = if (observedExpressive) "M3E" else "LG")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(observedExpressive)
        composeRule.onNodeWithTag("specular_probe_box").assertIsDisplayed()
        composeRule.onNodeWithText("LG").assertIsDisplayed()

        // Switch to Material Expressive: specular press modifier becomes a strict no-op
        style = AppVisualStyle.MATERIAL_EXPRESSIVE
        composeRule.waitForIdle()
        assertTrue(observedExpressive)
        composeRule.onNodeWithTag("specular_probe_box").assertIsDisplayed()
        composeRule.onNodeWithText("M3E").assertIsDisplayed()
    }

    @Test
    fun liquidGlassCorePrimitives_renderAndInteractAcrossDarkLightAndReducedMotion() {
        var switchChecked by mutableStateOf(false)
        var checkboxChecked by mutableStateOf(false)
        var selectedSegment by mutableIntStateOf(0)
        var circleClicked by mutableStateOf(false)
        var pillClicked by mutableStateOf(false)
        var isLightBasemap by mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassBand(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("Band Content")
                                SlidingGlassSegmentedControl(
                                    items = listOf("Linee", "Fermate"),
                                    selectedIndex = selectedSegment,
                                    labelProvider = { it },
                                    onSelect = { idx, _ -> selectedSegment = idx },
                                )
                                LiquidGlassSwitch(
                                    checked = switchChecked,
                                    onCheckedChange = { switchChecked = it },
                                    modifier = Modifier.testTag("lg_test_switch"),
                                )
                                LiquidGlassCheckbox(
                                    checked = checkboxChecked,
                                    onCheckedChange = { checkboxChecked = it },
                                    modifier = Modifier.testTag("lg_test_checkbox"),
                                )
                                LiquidGlassCheckbox(
                                    checked = false,
                                    indeterminate = true,
                                    onCheckedChange = null,
                                    modifier = Modifier.testTag("lg_test_checkbox_indeterminate"),
                                )
                                GlassProgressBar(
                                    progress = 0.62f,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp),
                                )
                            }
                        }

                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Card Content")
                                GlassCircleIconButton(
                                    icon = Icons.Rounded.Refresh,
                                    contentDescription = "Aggiorna",
                                    onClick = { circleClicked = true },
                                    highContrastOverlay = true,
                                    modifier = Modifier.testTag("lg_test_circle_btn"),
                                )
                            }
                        }

                        MapOverlayGlassPill(
                            onClick = { pillClicked = true },
                            isLightBasemap = isLightBasemap,
                            modifier = Modifier.testTag("lg_test_overlay_pill"),
                        ) {
                            Text(
                                text = "Linea 4",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }

                        LiquidGlassOverlaySurface(
                            isLightBasemap = isLightBasemap,
                            accentTint = AccentGold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lg_test_overlay_surface"),
                        ) {
                            Text(
                                text = "Overlay Surface",
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Band Content").assertIsDisplayed()
        composeRule.onNodeWithText("Card Content").assertIsDisplayed()
        composeRule.onNodeWithText("Overlay Surface").assertIsDisplayed()

        // Verify accessible 48dp touch targets & interactive toggles
        composeRule.onNodeWithTag("lg_test_circle_btn")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("lg_test_switch").performClick()
        composeRule.onNodeWithTag("lg_test_checkbox").performClick()
        composeRule.onNodeWithTag("lg_test_overlay_pill").performClick()
        composeRule.onNodeWithText("Fermate").performClick()
        composeRule.waitForIdle()

        assertTrue(circleClicked)
        assertTrue(switchChecked)
        assertTrue(checkboxChecked)
        assertTrue(pillClicked)
        assertEquals(1, selectedSegment)

        // Flip to light basemap and verify smoked glass overlay variants recompose cleanly
        isLightBasemap = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lg_test_overlay_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("lg_test_overlay_surface").assertIsDisplayed()
    }

    @Test
    fun liquidGlassMapControlsAndNavigation_renderAndInvokeCallbacksCleanly() {
        val nowMillis = 1_760_000_000_000L
        val pollFlow = MutableStateFlow(0.45f)
        var selectedDest by mutableStateOf(AppDestination.MAP)
        var railDest by mutableStateOf(AppDestination.MAP)
        var alertsOpened = false
        var gpsClicked = false
        var refreshClicked = false
        var busPillClicked = false
        var isLightBasemap by mutableStateOf(false)

        val sampleBus = BusVehicle(
            entityId = "e401",
            vehicleId = "6004",
            label = "6004",
            lineCode = "4",
            rawRouteId = "4U",
            directionId = 0,
            latitude = 45.0703,
            longitude = 7.6869,
            bearing = 180f,
            speedKmh = 22f,
            timestampSeconds = (nowMillis / 1000L) - 3L,
            tripId = "T401",
            stopId = "470",
            status = VehicleStopStatus.IN_TRANSIT_TO,
            contributingSources = setOf("MaTO Live"),
        )
        val healthyAssessment = VehicleHealthAssessment(
            depotName = null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 3L,
            stationarySeconds = 0L,
        )
        val uiState = ToBusUiState(
            settings = UserWidgetSettings(
                selectedLine = "4",
                appVisualStyle = AppVisualStyle.LIQUID_GLASS,
            ),
            favoriteLines = listOf("4", "15", "55"),
            favoriteStops = listOf(
                FavoriteStop(
                    stopId = "gtt:470",
                    stopCode = "470",
                    name = "PORTA NUOVA",
                    lat = 45.0620,
                    lon = 7.6786,
                    directionId = 0,
                    lineCode = "4",
                ),
            ),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MapScreenTopBar(
                            uiState = uiState,
                            pollProgressFlow = pollFlow,
                            isForegroundActive = true,
                            isLightBasemap = isLightBasemap,
                            isWideScreen = true,
                            activeReliableCount = 6,
                            depotCount = 0,
                            offRouteCount = 0,
                            staleOrStuckCount = 0,
                            directionTermini = mapOf(0 to "Falchera", 1 to "Strada del Drosso"),
                            focusedDirectionFilter = null,
                            onCycleDirectionFilter = {},
                            onOpenLinePicker = {},
                            onSelectLine = {},
                            onOpenAlertsDialog = { alertsOpened = true },
                            onUserLocationTap = { gpsClicked = true },
                            onRefresh = { refreshClicked = true },
                            onOpenFavoriteStop = {},
                        )

                        GttAlertsGlassButton(
                            lineAlertCategory = ServiceAlertCategory.DISRUPTION,
                            hasUnreadGeneralAlerts = true,
                            badgeCount = 3,
                            isLightBasemap = isLightBasemap,
                            onClick = { alertsOpened = true },
                            modifier = Modifier.testTag("lg_standalone_alerts_btn"),
                        )

                        UserLocationGlassButton(
                            isEnabled = true,
                            isLocating = false,
                            isLightBasemap = isLightBasemap,
                            onClick = { gpsClicked = true },
                            modifier = Modifier.testTag("lg_standalone_gps_btn"),
                        )

                        RefreshProgressGlassButton(
                            pollProgressFlow = pollFlow,
                            isRefreshing = false,
                            isLightBasemap = isLightBasemap,
                            onClick = { refreshClicked = true },
                            modifier = Modifier.testTag("lg_standalone_refresh_btn"),
                        )

                        ActiveBusDirectionGlassPill(
                            bus = sampleBus,
                            health = healthyAssessment,
                            nowMillis = nowMillis,
                            directionAccent = AccentGold,
                            isSelected = true,
                            isLightBasemap = isLightBasemap,
                            onClick = { busPillClicked = true },
                            modifier = Modifier.testTag("lg_bus_pill"),
                        )

                        DetachedSettingsIslandButton(
                            isSelected = selectedDest == AppDestination.WIDGET,
                            isLightBasemap = isLightBasemap,
                            onClick = { selectedDest = AppDestination.WIDGET },
                        )

                        GlassNavigationRail(
                            selected = railDest,
                            onSelect = { railDest = it },
                            isLightMapVisible = isLightBasemap,
                            modifier = Modifier.testTag("lg_nav_rail"),
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lg_standalone_alerts_btn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("lg_standalone_gps_btn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("lg_standalone_refresh_btn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithTag("lg_bus_pill").performClick()
        composeRule.onNodeWithTag("nav_widget_studio_screen").performClick()
        composeRule.waitForIdle()

        assertTrue(alertsOpened)
        assertTrue(gpsClicked)
        assertTrue(refreshClicked)
        assertTrue(busPillClicked)
        assertEquals(AppDestination.WIDGET, selectedDest)
        composeRule.onNodeWithTag("lg_nav_rail").assertIsDisplayed()

        // Switch to light basemap to verify high-contrast smoked glass branch
        isLightBasemap = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lg_bus_pill").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
    fun liquidGlassBusAndStopInspectors_handleLongNamesAndActionsOnCompact360dp() {
        val nowMillis = 1_760_000_000_000L
        var favoriteToggled = false
        var refreshed = false
        var stopClosed = false
        var busClosed = false
        var isLightBasemap by mutableStateOf(false)

        val sampleBus = BusVehicle(
            entityId = "e9058",
            vehicleId = "9058",
            label = "9058",
            lineCode = "58",
            rawRouteId = "58U",
            directionId = 0,
            latitude = 45.0432,
            longitude = 7.6418,
            bearing = 45f,
            speedKmh = 27f,
            timestampSeconds = (nowMillis / 1000L) - 4L,
            tripId = "T9058",
            stopId = "3427",
            status = VehicleStopStatus.IN_TRANSIT_TO,
            contributingSources = setOf("MaTO Live"),
        )
        val healthyAssessment = VehicleHealthAssessment(
            depotName = null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 4L,
            stationarySeconds = 0L,
        )
        val sampleStop = TransitStop(
            stopId = "gtt:3427",
            stopCode = "3427",
            name = "CORSO VITTORIO EMANUELE II NORD CAP",
            lat = 45.0680,
            lon = 7.6780,
            directionId = 0,
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SelectedBusInspectorCard(
                            bus = sampleBus,
                            isExternal = false,
                            isLightBasemap = isLightBasemap,
                            resolvedDirectionId = 0,
                            health = healthyAssessment,
                            terminusName = "Mirafiori Nord, Via Allason (Poste)",
                            currentStopName = "Corso Sebastopoli Ang. Via Gorizia",
                            nowMillis = nowMillis,
                            colorByDirection = true,
                            routeColorPalette = RouteColorPalette.TURIN_GOLD,
                            onSwitchToLine = null,
                            isFollowingBus = true,
                            onRecenterBus = {},
                            onClose = { busClosed = true },
                        )
                        SelectedStopArrivalsCard(
                            stop = sampleStop,
                            terminusName = "Mirafiori Nord, Via Allason (Poste)",
                            selectedLine = "58",
                            arrivals = emptyList(),
                            isLoading = false,
                            isFavorite = false,
                            isLightBasemap = isLightBasemap,
                            nowMillis = nowMillis,
                            colorByDirection = true,
                            routeColorPalette = RouteColorPalette.TURIN_GOLD,
                            onToggleFavorite = { favoriteToggled = true },
                            onRefresh = { refreshed = true },
                            onArrivalTap = { _, _ -> },
                            onClose = { stopClosed = true },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selected_bus_title").assertIsDisplayed()
        composeRule.onNodeWithTag("selected_bus_direction_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("selected_stop_title").assertIsDisplayed()

        composeRule.onNodeWithTag("favorite_stop_button").performClick()
        composeRule.onNodeWithTag("refresh_stop_arrivals_button").performClick()
        composeRule.onNodeWithTag("close_stop_card_button").performClick()
        composeRule.onNodeWithTag("close_bus_card_button").performClick()
        composeRule.waitForIdle()

        assertTrue(favoriteToggled)
        assertTrue(refreshed)
        assertTrue(stopClosed)
        assertTrue(busClosed)

        // Switch to light basemap and verify smoked glass inspector surfaces remain legible & intact
        isLightBasemap = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selected_bus_title").assertIsDisplayed()
        composeRule.onNodeWithTag("selected_stop_title").assertIsDisplayed()
    }
}
