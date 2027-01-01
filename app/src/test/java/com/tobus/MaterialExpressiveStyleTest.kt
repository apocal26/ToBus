package com.tobus

import com.tobus.data.preferences.clearMapWidgetPrefs
import com.tobus.data.preferences.getMapWidgetConfig
import com.tobus.data.preferences.setMapWidgetConfig
import com.tobus.data.preferences.setMapWidgetLine
import com.tobus.data.preferences.updateSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.tobus.ui.map.AppDestination
import com.tobus.ui.map.SettingsReturnToMapPillContent
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.ui.expressive.ExpressiveActionCard
import com.tobus.ui.expressive.ExpressiveLoadingCard
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.expressive.ExpressiveSettingsHeroHeader
import com.tobus.ui.expressive.ExpressiveSettingsSectionHeader
import com.tobus.ui.expressive.ExpressiveStatusPill
import com.tobus.ui.settings.ExpressiveToggleCard
import com.tobus.ui.expressive.ExpressiveWavyProgressBar
import com.tobus.ui.expressive.ExpressiveWavyRingProgress
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.expressive.expressiveSectionStyleForKey
import com.tobus.ui.expressive.formatExpressiveSectionTitle
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.linepicker.EditLinesButton
import com.tobus.ui.linepicker.FavoriteLineCard
import com.tobus.ui.linepicker.LineGroupHeader
import com.tobus.ui.linepicker.lineTileUi
import com.tobus.ui.linepicker.rememberLineTileStyle
import com.tobus.ui.map.ActiveBusDirectionGlassPill
import com.tobus.ui.map.GttAlertsGlassButton
import com.tobus.ui.map.MapScreenTopBar
import com.tobus.ui.settings.AppVisualStylePickerSection
import com.tobus.ui.settings.SettingsScreen
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.AccentAmberLightMode
import com.tobus.ui.theme.AccentCyanLightMode
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentEmeraldLightMode
import com.tobus.ui.theme.AccentOrangeLightMode
import com.tobus.ui.theme.AccentRedLightMode
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.buildFallbackExpressiveScheme
import com.tobus.ui.theme.expressiveBellColors
import com.tobus.ui.theme.expressiveDirectionColors
import com.tobus.ui.vehiclecard.SelectedBusInspectorCard
import com.tobus.ui.widgetconfig.WidgetMapConfigStep
import kotlin.math.max
import kotlin.math.min
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class MaterialExpressiveStyleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun wcagContrastRatio(a: Color, b: Color): Double {
        val lumA = a.luminance().toDouble()
        val lumB = b.luminance().toDouble()
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun appVisualStyle_fromIdParsesBothModesAndDefaultsSafely() {
        assertEquals(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.fromId(null))
        assertEquals(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.fromId(""))
        assertEquals(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.fromId("unknown_theme"))
        assertEquals(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.fromId("liquid_glass"))
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, AppVisualStyle.fromId("material_expressive"))
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, AppVisualStyle.fromId("MATERIAL_EXPRESSIVE"))
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, AppVisualStyle.fromId("  material_expressive  "))
    }

    @Test
    fun preferences_persistsAndRestoresAppVisualStyle() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = ToBusPreferences.getInstance(context)

        // Default is Liquid Glass
        val initial = prefs.currentSettings()
        assertEquals(AppVisualStyle.LIQUID_GLASS, initial.appVisualStyle)

        // Switch to Material Expressive and verify persistence
        prefs.updateSettings { it.copy(appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) }
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, prefs.currentSettings().appVisualStyle)

        // Switch back to Liquid Glass and verify persistence
        prefs.updateSettings { it.copy(appVisualStyle = AppVisualStyle.LIQUID_GLASS) }
        assertEquals(AppVisualStyle.LIQUID_GLASS, prefs.currentSettings().appVisualStyle)
    }

    @Test
    fun configBackupCodec_roundTripsAppVisualStyleAndHandlesLegacyBackups() {
        val nowMillis = 1_760_000_000_000L
        val settings = UserWidgetSettings(
            selectedLine = "4",
            appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
        )
        val encoded = ToBusConfigBackupCodec.encodeToJson(
            settings = settings,
            favoriteStops = emptyList(),
            favoriteLines = listOf("4", "15"),
            stopArrivalAlertRules = emptyList(),
            nowMillis = nowMillis,
            appVersion = "test",
        )

        val parsed = ToBusConfigBackupCodec.parseFromJson(encoded, nowMillis = nowMillis).getOrNull()
        assertNotNull(parsed)
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, parsed!!.settings.appVisualStyle)

        // Legacy backup without appVisualStyle key falls back to LIQUID_GLASS
        val legacyJson = JSONObject(encoded).apply {
            getJSONObject("settings").remove("appVisualStyle")
        }.toString()
        val legacyParsed = ToBusConfigBackupCodec.parseFromJson(legacyJson, nowMillis = nowMillis).getOrNull()
        assertNotNull(legacyParsed)
        assertEquals(AppVisualStyle.LIQUID_GLASS, legacyParsed!!.settings.appVisualStyle)
    }

    @Test
    fun fallbackExpressiveSchemes_satisfyWcagAaContrastInLightAndDarkForAllPalettes() {
        for (palette in RouteColorPalette.entries) {
            for (isDark in listOf(false, true)) {
                val scheme = buildFallbackExpressiveScheme(palette = palette, isDark = isDark)
                val modeLabel = "${palette.name}/${if (isDark) "DARK" else "LIGHT"}"

                assertTrue(
                    "$modeLabel primary vs onPrimary < 4.5",
                    wcagContrastRatio(scheme.primary, scheme.onPrimary) >= 4.5,
                )
                assertTrue(
                    "$modeLabel primary vs surfaceContainerHigh < 4.5",
                    wcagContrastRatio(scheme.primary, scheme.surfaceContainerHigh) >= 4.5,
                )
                assertTrue(
                    "$modeLabel onPrimaryContainer vs primaryContainer < 4.5",
                    wcagContrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5,
                )
                assertTrue(
                    "$modeLabel onSecondaryContainer vs secondaryContainer < 4.5",
                    wcagContrastRatio(scheme.onSecondaryContainer, scheme.secondaryContainer) >= 4.5,
                )
                assertTrue(
                    "$modeLabel onTertiaryContainer vs tertiaryContainer < 4.5",
                    wcagContrastRatio(scheme.onTertiaryContainer, scheme.tertiaryContainer) >= 4.5,
                )
                assertTrue(
                    "$modeLabel onSurface vs surface < 4.5",
                    wcagContrastRatio(scheme.onSurface, scheme.surface) >= 4.5,
                )
                assertTrue(
                    "$modeLabel onSurfaceVariant vs surfaceContainer < 4.5",
                    wcagContrastRatio(scheme.onSurfaceVariant, scheme.surfaceContainer) >= 4.5,
                )
                assertTrue(
                    "$modeLabel inverseOnSurface vs inverseSurface < 4.5",
                    wcagContrastRatio(scheme.inverseOnSurface, scheme.inverseSurface) >= 4.5,
                )

                if (!isDark) {
                    val lightInks = listOf(
                        "emerald" to AccentEmeraldLightMode,
                        "amber" to AccentAmberLightMode,
                        "orange" to AccentOrangeLightMode,
                        "cyan" to AccentCyanLightMode,
                        "red" to AccentRedLightMode,
                    )
                    for ((inkName, inkColor) in lightInks) {
                        assertTrue(
                            "$modeLabel $inkName ink vs surfaceContainer < 4.5",
                            wcagContrastRatio(inkColor, scheme.surfaceContainer) >= 4.5,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun materialExpressiveTheme_switchesLiveAndRendersExpressivePrimitives() {
        var currentStyle by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        var observedExpressive = false
        var switchChecked by mutableStateOf(true)
        var segmentedIdx by mutableStateOf(0)

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = currentStyle) {
                    observedExpressive = ToBusThemeTokens.isExpressive
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppVisualStylePickerSection(
                            selected = currentStyle,
                            onSelect = { currentStyle = it },
                        )
                        GlassBand(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(text = if (ToBusThemeTokens.isExpressive) "Expressive" else "Glass")
                                ExpressiveMorphingLoader(size = 44.dp)
                                ExpressiveWavyProgressBar(
                                    progress = 0.65f,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp),
                                )
                                SlidingGlassSegmentedControl(
                                    items = listOf("A", "B"),
                                    selectedIndex = segmentedIdx,
                                    labelProvider = { it },
                                    onSelect = { idx, _ -> segmentedIdx = idx },
                                )
                                LiquidGlassSwitch(
                                    checked = switchChecked,
                                    onCheckedChange = { switchChecked = it },
                                )
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(observedExpressive)
        composeRule.onNodeWithTag("app_visual_style_liquid_glass").assertIsDisplayed()
        composeRule.onNodeWithTag("app_visual_style_material_expressive").assertIsDisplayed()

        // Tap Material Expressive card -> theme flips dynamically
        composeRule.onNodeWithTag("app_visual_style_material_expressive").performClick()
        composeRule.waitForIdle()
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, currentStyle)
        assertTrue(observedExpressive)

        // Tap back to Liquid Glass -> original Glass theme restored cleanly
        composeRule.onNodeWithTag("app_visual_style_liquid_glass").performClick()
        composeRule.waitForIdle()
        assertEquals(AppVisualStyle.LIQUID_GLASS, currentStyle)
        assertFalse(observedExpressive)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun lightModeExpressive_usesLightSurfaceTokensWhileLiquidGlassStaysDark() {
        var style by mutableStateOf(AppVisualStyle.MATERIAL_EXPRESSIVE)
        var observedDarkSurface = true
        var observedLiveEmerald = AccentEmerald

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style) {
                    observedDarkSurface = ToBusThemeTokens.isDarkSurface
                    observedLiveEmerald = ToBusThemeTokens.liveEmerald
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AppVisualStylePickerSection(
                            selected = style,
                            onSelect = { style = it },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(observedDarkSurface)
        assertEquals(AccentEmeraldLightMode, observedLiveEmerald)

        // Switching to Liquid Glass in system Light Mode keeps obsidian dark surfaces 100% intact
        composeRule.onNodeWithTag("app_visual_style_liquid_glass").performClick()
        composeRule.waitForIdle()
        assertTrue(observedDarkSurface)
        assertEquals(AccentEmerald, observedLiveEmerald)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
    fun darkModeExpressive_usesDarkSurfaceTokens() {
        var observedDarkSurface = false
        var observedLiveEmerald = AccentEmeraldLightMode

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    observedDarkSurface = ToBusThemeTokens.isDarkSurface
                    observedLiveEmerald = ToBusThemeTokens.liveEmerald
                    ExpressiveStatusPill(
                        text = "DARK",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        assertTrue(observedDarkSurface)
        assertEquals(AccentEmerald, observedLiveEmerald)
        composeRule.onNodeWithText("DARK").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
    fun expressiveThemeOverride_followsLightClassicAndDarkSatelliteEvenInSystemNight() {
        var selectedMapStyle by mutableStateOf(MapStyle.POSITRON)
        var visualStyle by mutableStateOf(AppVisualStyle.MATERIAL_EXPRESSIVE)
        var observedDarkSurface = true
        var observedLiveEmerald = AccentEmerald

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                val effective = UserWidgetSettings(
                    appVisualStyle = visualStyle,
                    mapStyle = selectedMapStyle,
                    autoMapStyle = false,
                ).resolvedMapStyle(isSystemDark = true)
                ToBusTheme(
                    visualStyle = visualStyle,
                    darkThemeOverride = effective.isDark,
                ) {
                    observedDarkSurface = ToBusThemeTokens.isDarkSurface
                    observedLiveEmerald = ToBusThemeTokens.liveEmerald
                    AppVisualStylePickerSection(
                        selected = visualStyle,
                        onSelect = { visualStyle = it },
                        isDarkTheme = effective.isDark,
                    )
                }
            }
        }

        // Chiaro (POSITRON) -> Material You Light even when OS is in dark mode
        composeRule.waitForIdle()
        assertFalse(observedDarkSurface)
        assertEquals(AccentEmeraldLightMode, observedLiveEmerald)

        // Classico (VOYAGER) -> remains Light Material You
        selectedMapStyle = MapStyle.VOYAGER
        composeRule.waitForIdle()
        assertFalse(observedDarkSurface)
        assertEquals(AccentEmeraldLightMode, observedLiveEmerald)

        // Satellite -> switches whole Material Expressive app to Dark
        selectedMapStyle = MapStyle.SATELLITE
        composeRule.waitForIdle()
        assertTrue(observedDarkSurface)
        assertEquals(AccentEmerald, observedLiveEmerald)

        // Back to Chiaro, then switch to Liquid Glass -> Liquid Glass remains dark
        selectedMapStyle = MapStyle.POSITRON
        composeRule.waitForIdle()
        assertFalse(observedDarkSurface)
        visualStyle = AppVisualStyle.LIQUID_GLASS
        composeRule.waitForIdle()
        assertTrue(observedDarkSurface)
        assertEquals(AccentEmerald, observedLiveEmerald)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun rtlAndCompact360dpFontScale130_expressiveControlsRenderAndToggleSafely() {
        var switchChecked by mutableStateOf(true)
        var selectedDest by mutableStateOf(AppDestination.MAP)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalToBusReducedMotion provides true,
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.3f),
            ) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    val cs = MaterialTheme.colorScheme
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ExpressiveSettingsHeroHeader(
                            title = "Impostazioni avanzate",
                            subtitle = "Material 3 Expressive · 360dp 1.3x",
                            icon = Icons.Rounded.Notifications,
                        )
                        GttAlertsGlassButton(
                            lineAlertCategory = ServiceAlertCategory.DISRUPTION,
                            hasUnreadGeneralAlerts = true,
                            badgeCount = 12,
                            onClick = {},
                        )
                        ExpressiveWavyProgressBar(
                            progress = 0.55f,
                            animateWave = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp),
                        )
                        ExpressiveWavyRingProgress(
                            progressProvider = { 0.72f },
                            activeColor = cs.primary,
                            trackColor = cs.secondaryContainer,
                            animateWave = false,
                        )
                        LiquidGlassSwitch(
                            checked = switchChecked,
                            onCheckedChange = { switchChecked = it },
                            modifier = Modifier.testTag("rtl_expressive_switch"),
                        )
                        com.tobus.ui.map.MapSettingsGlassButton(
                            isLightBasemap = false,
                            onClick = { selectedDest = AppDestination.WIDGET },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Impostazioni avanzate").assertIsDisplayed()
        composeRule.onNodeWithText("9+").assertIsDisplayed()
        composeRule.onNodeWithTag("rtl_expressive_switch").performClick()
        composeRule.waitForIdle()
        assertFalse(switchChecked)
        composeRule.onNodeWithTag("nav_widget_studio_screen").performClick()
        composeRule.waitForIdle()
        assertEquals(AppDestination.WIDGET, selectedDest)
    }

    @Test
    fun expressiveGroupedShape_andSectionPalette_returnConsistentAndroid16Shapes() {
        val single = expressiveGroupedShape(index = 0, count = 1, outerRadius = 24.dp, innerRadius = 8.dp)
        assertEquals(RoundedCornerShape(24.dp), single)

        val first = expressiveGroupedShape(index = 0, count = 3, outerRadius = 24.dp, innerRadius = 8.dp)
        assertEquals(
            RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 8.dp, bottomEnd = 8.dp),
            first,
        )

        val middle = expressiveGroupedShape(index = 1, count = 3, outerRadius = 24.dp, innerRadius = 8.dp)
        assertEquals(RoundedCornerShape(8.dp), middle)

        val last = expressiveGroupedShape(index = 2, count = 3, outerRadius = 24.dp, innerRadius = 8.dp)
        assertEquals(
            RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            last,
        )

        // In the order they have on screen: canonical Settings sections never repeat adjacent medallion shapes or tonal roles
        val italianSections = listOf(
            "LINEA E PREFERITI",
            "NOTIFICHE E AVVISI",
            "ASPETTO",
            "MAPPA",
            "WIDGET HOME",
            "AVANZATE",
            "APP, BACKUP E SUPPORTO",
        )
        val englishSections = listOf(
            "LINE & FAVORITES",
            "NOTIFICATIONS & ALERTS",
            "APPEARANCE",
            "MAP",
            "HOME WIDGETS",
            "ADVANCED",
            "APP, BACKUP & SUPPORT",
        )
        for (sections in listOf(italianSections, englishSections)) {
            val resolved = sections.map { expressiveSectionStyleForKey(it) }
            for (i in 1 until resolved.size) {
                assertNotEquals(
                    "Adjacent sections ${sections[i - 1]} and ${sections[i]} repeated shape",
                    resolved[i - 1].first,
                    resolved[i].first,
                )
                assertNotEquals(
                    "Adjacent sections ${sections[i - 1]} and ${sections[i]} repeated tonal role",
                    resolved[i - 1].second,
                    resolved[i].second,
                )
            }
        }

        // Acronym & proper-noun preservation in expressive section titles
        assertEquals("Widget Home", formatExpressiveSectionTitle("WIDGET HOME"))
        assertEquals("Avvisi GTT e GPS", formatExpressiveSectionTitle("AVVISI GTT E GPS"))
    }

    @Test
    fun expressiveModularComponents_renderAndToggleCleanly() {
        var checked by mutableStateOf(false)
        var actionClicked by mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    val cs = MaterialTheme.colorScheme
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ExpressiveSettingsHeroHeader(
                            title = "Impostazioni",
                            subtitle = "Material 3 Expressive · Material You",
                            icon = Icons.Rounded.Notifications,
                        )
                        ExpressiveSettingsSectionHeader(
                            title = "MAPPA",
                            icon = Icons.Rounded.Notifications,
                            trailingBadge = "Live",
                        )
                        ExpressiveToggleCard(
                            title = "Mostra fermate",
                            subtitle = "Visualizza le fermate sulla mappa",
                            icon = Icons.Rounded.Notifications,
                            checked = checked,
                            onCheckedChange = { checked = it },
                            restingShape = expressiveGroupedShape(index = 0, count = 2, outerRadius = 24.dp, innerRadius = 6.dp),
                            testTag = "expressive_test_toggle",
                        )
                        ExpressiveActionCard(
                            title = "Avvisi arrivo",
                            subtitle = "Avvisa 5 min prima",
                            icon = Icons.Rounded.Notifications,
                            trailingLabel = "Gestisci",
                            restingShape = expressiveGroupedShape(index = 1, count = 2, outerRadius = 24.dp, innerRadius = 6.dp),
                            testTag = "expressive_test_action",
                            onClick = { actionClicked = true },
                        )
                        ExpressiveStatusPill(
                            text = "LIVE",
                            containerColor = cs.primaryContainer,
                            contentColor = cs.onPrimaryContainer,
                            dotColor = cs.primary,
                        )
                        ExpressiveWavyRingProgress(
                            progress = 0.7f,
                            activeColor = cs.primary,
                            trackColor = cs.secondaryContainer,
                        )
                        ExpressiveLoadingCard(message = "Caricamento passaggi…")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Impostazioni").assertIsDisplayed()
        composeRule.onNodeWithText("Mappa").assertIsDisplayed()
        composeRule.onNodeWithText("LIVE").assertIsDisplayed()
        composeRule.onNodeWithText("Caricamento passaggi…").assertIsDisplayed()
        composeRule.onNodeWithTag("expressive_test_toggle").performClick()
        composeRule.onNodeWithTag("expressive_test_action").performClick()
        composeRule.waitForIdle()
        assertTrue(checked)
        assertTrue(actionClicked)
    }

    @Test
    fun userWidgetSettings_resolvedMapStyleFollowsSystemInAutoMode() {
        val manualSatellite = UserWidgetSettings(
            mapStyle = MapStyle.SATELLITE,
            autoMapStyle = false,
        )
        assertEquals(MapStyle.SATELLITE, manualSatellite.resolvedMapStyle(isSystemDark = false))
        assertEquals(MapStyle.SATELLITE, manualSatellite.resolvedMapStyle(isSystemDark = true))

        val autoFromSatellite = UserWidgetSettings(
            mapStyle = MapStyle.SATELLITE,
            autoMapStyle = true,
        )
        assertEquals(MapStyle.VOYAGER, autoFromSatellite.resolvedMapStyle(isSystemDark = false))
        assertEquals(MapStyle.DARK, autoFromSatellite.resolvedMapStyle(isSystemDark = true))
    }

    @Test
    fun preferencesAndBackupCodec_roundTripAutoMapStyleAndHandleLegacyDefault() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = ToBusPreferences.getInstance(context)

        // Default is Auto enabled on first launch; disabled only when overridden
        assertTrue(prefs.currentSettings().autoMapStyle)
        prefs.updateSettings { it.copy(autoMapStyle = false) }
        assertFalse(prefs.currentSettings().autoMapStyle)
        prefs.updateSettings { it.copy(autoMapStyle = true) }
        assertTrue(prefs.currentSettings().autoMapStyle)

        val nowMillis = 1_760_000_000_000L
        val settings = UserWidgetSettings(
            selectedLine = "4",
            mapStyle = MapStyle.SATELLITE,
            autoMapStyle = false,
            appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
        )
        val encoded = ToBusConfigBackupCodec.encodeToJson(
            settings = settings,
            favoriteStops = emptyList(),
            favoriteLines = listOf("4"),
            stopArrivalAlertRules = emptyList(),
            nowMillis = nowMillis,
            appVersion = "test",
        )
        val parsed = ToBusConfigBackupCodec.parseFromJson(encoded, nowMillis = nowMillis).getOrNull()
        assertNotNull(parsed)
        assertFalse(parsed!!.settings.autoMapStyle)
        assertEquals(MapStyle.SATELLITE, parsed.settings.mapStyle)

        val legacyJson = JSONObject(encoded).apply {
            getJSONObject("settings").remove("autoMapStyle")
        }.toString()
        val legacyParsed = ToBusConfigBackupCodec.parseFromJson(legacyJson, nowMillis = nowMillis).getOrNull()
        assertNotNull(legacyParsed)
        assertTrue(legacyParsed!!.settings.autoMapStyle)
    }

    @Test
    fun widgetStudioScreen_autoMapStyleChipTogglesAndSelectsResolvedStyle() {
        var uiState by mutableStateOf(
            ToBusUiState(
                settings = UserWidgetSettings(
                    appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
                    mapStyle = MapStyle.DARK,
                    autoMapStyle = false,
                ),
            ),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    SettingsScreen(
                        uiState = uiState,
                        bottomNavClearance = 86.dp,
                        onOpenLinePicker = {},
                        onSelectMapStyle = { style ->
                            uiState = uiState.copy(
                                settings = uiState.settings.copy(
                                    mapStyle = style,
                                    autoMapStyle = false,
                                ),
                            )
                        },
                        onToggleAutoMapStyle = { enabled ->
                            uiState = uiState.copy(
                                settings = uiState.settings.copy(autoMapStyle = enabled),
                            )
                        },
                        onToggleVehicleLabels = {},
                        onToggleRouteLine = {},
                        onToggleColorByDirection = {},
                        onToggleHideInactiveInWidget = {},
                        onSelectRefreshInterval = {},
                        onSelectPreviewSize = {},
                        onSyncWidgetNow = {},
                        onEnsurePreviewRendered = {},
                        onOpenFavoriteStop = {},
                        onRemoveFavoriteStop = {},
                    )
                }
            }
        }

        val darkIdx = MapStyle.entries.indexOf(MapStyle.DARK)
        val voyagerIdx = MapStyle.entries.indexOf(MapStyle.VOYAGER)
        val satelliteIdx = MapStyle.entries.indexOf(MapStyle.SATELLITE)

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_studio_scroll_list").performScrollToNode(hasTestTag("map_style_auto_chip"))
        composeRule.onNodeWithTag("map_style_auto_chip")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertIsOff()
        composeRule.onNodeWithTag("map_style_$darkIdx")
            .performScrollTo()
            .assertIsSelected()

        // Enabling Auto on default (day) Robolectric config resolves to Classico (VOYAGER)
        composeRule.onNodeWithTag("map_style_auto_chip").performClick()
        composeRule.waitForIdle()
        assertTrue(uiState.settings.autoMapStyle)
        composeRule.onNodeWithTag("map_style_auto_chip").assertIsOn()
        composeRule.onNodeWithTag("map_style_$voyagerIdx")
            .performScrollTo()
            .assertIsSelected()

        // Selecting a manual style locks it and disables Auto
        composeRule.onNodeWithTag("map_style_$satelliteIdx")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertFalse(uiState.settings.autoMapStyle)
        assertEquals(MapStyle.SATELLITE, uiState.settings.mapStyle)
        composeRule.onNodeWithTag("map_style_auto_chip").assertIsOff()
    }

    @Test
    fun expressiveAlertBellColors_areDistinctPerCategoryAndPassWcagAaInLightAndDark() {
        for (isDark in listOf(false, true)) {
            val scheme = buildFallbackExpressiveScheme(palette = RouteColorPalette.TURIN_GOLD, isDark = isDark)
            val resolvedByCategory = ServiceAlertCategory.entries.associateWith { category ->
                category.expressiveBellColors(
                    isDarkSurface = isDark,
                    errorContainer = scheme.errorContainer,
                    onErrorContainer = scheme.onErrorContainer,
                    error = scheme.error,
                    onError = scheme.onError,
                )
            }

            // Every category pair (container & badge) satisfies WCAG AA >= 4.5:1
            for ((category, colors) in resolvedByCategory) {
                val label = "${category.name}/${if (isDark) "DARK" else "LIGHT"}"
                assertTrue(
                    "$label container contrast < 4.5",
                    wcagContrastRatio(colors.container, colors.onContainer) >= 4.5,
                )
                assertTrue(
                    "$label badge contrast < 4.5",
                    wcagContrastRatio(colors.badgeContainer, colors.onBadge) >= 4.5,
                )
            }

            // Strikes (CRITICAL) and detours (DISRUPTION) stay visually distinct; likewise POSITIVE vs INFO
            val critical = resolvedByCategory.getValue(ServiceAlertCategory.CRITICAL)
            val disruption = resolvedByCategory.getValue(ServiceAlertCategory.DISRUPTION)
            val positive = resolvedByCategory.getValue(ServiceAlertCategory.POSITIVE)
            val info = resolvedByCategory.getValue(ServiceAlertCategory.INFO)

            assertNotEquals(critical.container, disruption.container)
            assertNotEquals(critical.badgeContainer, disruption.badgeContainer)
            assertNotEquals(positive.container, info.container)
            assertNotEquals(positive.badgeContainer, info.badgeContainer)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun expressiveLinePickerReorderMode_rendersCleanlyAndCallsDone() {
        var doneClicked = false
        val tiles = listOf(
            LineSummary(lineCode = "4", rawRouteIds = setOf("4U"), activeVehicleCount = 6),
            LineSummary(lineCode = "15", rawRouteIds = setOf("15U"), activeVehicleCount = 4),
        ).map { lineTileUi(it, areCountsUnavailable = false) }

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    val tileStyle = rememberLineTileStyle()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LineGroupHeader(title = "Le tue linee", icon = Icons.Rounded.Star, detail = null, isFavorites = true) {
                            EditLinesButton(isEditing = true) { doneClicked = true }
                        }
                        tiles.forEachIndexed { index, tile ->
                            FavoriteLineCard(
                                tile = tile,
                                isSelected = index == 0,
                                isFavorite = true,
                                isEditing = true,
                                isBeingMoved = index == 0,
                                orderNumber = index + 1,
                                style = tileStyle,
                                onClick = {},
                                onLongClick = {},
                                onToggleFavorite = {},
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_order_badge_4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_order_badge_15", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("done_reorder_favorites_button")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertTrue(doneClicked)
    }

    @Test
    fun autoMapStyle_followsSystemThemeIndependentlyOfVisualStyle() {
        for (visualStyle in AppVisualStyle.entries) {
            val autoSettings = UserWidgetSettings(
                appVisualStyle = visualStyle,
                mapStyle = MapStyle.DARK,
                autoMapStyle = true,
            )
            assertEquals(MapStyle.VOYAGER, autoSettings.resolvedMapStyle(isSystemDark = false))
            assertEquals(MapStyle.DARK, autoSettings.resolvedMapStyle(isSystemDark = true))

            val forcedDark = autoSettings.copy(mapStyle = MapStyle.DARK, autoMapStyle = false)
            assertEquals(MapStyle.DARK, forcedDark.resolvedMapStyle(isSystemDark = false))
            assertEquals(MapStyle.DARK, forcedDark.resolvedMapStyle(isSystemDark = true))
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun visualStylePicker_cardsMatchHeightOnCompactScreenWithLargeFont() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalToBusReducedMotion provides true,
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.3f),
            ) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        AppVisualStylePickerSection(
                            selected = AppVisualStyle.MATERIAL_EXPRESSIVE,
                            onSelect = {},
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val glassBounds = composeRule
            .onNodeWithTag("app_visual_style_liquid_glass")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val expressiveBounds = composeRule
            .onNodeWithTag("app_visual_style_material_expressive")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        val diffDp = kotlin.math.abs(glassBounds.height.value - expressiveBounds.height.value)
        assertTrue(
            "Expected equal heights for visual style cards, got glass=${glassBounds.height}, expressive=${expressiveBounds.height}",
            diffDp <= 1f,
        )
    }

    @Test
    fun expressiveDirectionColors_passWcagAaAndDistinguishDirectionsForAllPalettes() {
        for (palette in RouteColorPalette.entries) {
            for (isDark in listOf(false, true)) {
                val scheme = buildFallbackExpressiveScheme(palette = palette, isDark = isDark)
                val dir0 = expressiveDirectionColors(
                    accent = Color(palette.primaryArgb),
                    surfaceBase = scheme.surfaceContainerLow,
                    isDarkSurface = isDark,
                )
                val dir1 = expressiveDirectionColors(
                    accent = Color(palette.secondaryArgb),
                    surfaceBase = scheme.surfaceContainerLow,
                    isDarkSurface = isDark,
                )
                val label = "${palette.name}/${if (isDark) "DARK" else "LIGHT"}"

                assertTrue(
                    "$label dir0 container contrast < 4.5",
                    wcagContrastRatio(dir0.container, dir0.onContainer) >= 4.5,
                )
                assertTrue(
                    "$label dir0 pill contrast < 4.5",
                    wcagContrastRatio(dir0.pillContainer, dir0.onPillContainer) >= 4.5,
                )
                assertTrue(
                    "$label dir1 container contrast < 4.5",
                    wcagContrastRatio(dir1.container, dir1.onContainer) >= 4.5,
                )
                assertTrue(
                    "$label dir1 pill contrast < 4.5",
                    wcagContrastRatio(dir1.pillContainer, dir1.onPillContainer) >= 4.5,
                )
                assertNotEquals("$label dir0 and dir1 containers must differ", dir0.container, dir1.container)
                assertNotEquals("$label dir0 and dir1 pills must differ", dir0.pillContainer, dir1.pillContainer)
            }
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
    fun expressiveBusAndStopInspectors_renderLongTitlesAndDirectionBadgesCleanlyOnCompact360dp() {
        val nowMillis = 1_760_000_000_000L
        val sampleBus = BusVehicle(
            entityId = "e9015",
            vehicleId = "9015",
            label = "9015",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 1,
            latitude = 45.0432,
            longitude = 7.6418,
            bearing = 90f,
            speedKmh = 24f,
            timestampSeconds = (nowMillis / 1000L) - 2L,
            tripId = "T9015",
            stopId = "1234",
            status = VehicleStopStatus.IN_TRANSIT_TO,
            contributingSources = setOf("MaTO Live", "BusOne Proxy"),
        )
        val healthyAssessment = VehicleHealthAssessment(
            depotName = null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 2L,
            stationarySeconds = 0L,
        )
        val sampleStop = TransitStop(
            stopId = "gtt:1234",
            stopCode = "1234",
            name = "CORSO VITTORIO EMANUELE II NORD",
            lat = 45.0680,
            lon = 7.6780,
            directionId = 0,
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SelectedBusInspectorCard(
                            bus = sampleBus,
                            isExternal = false,
                            isLightBasemap = false,
                            resolvedDirectionId = 1,
                            health = healthyAssessment,
                            terminusName = "Vittorio Emanuele II Cap",
                            currentStopName = "Corso Regina Margherita Est",
                            nowMillis = nowMillis,
                            colorByDirection = true,
                            routeColorPalette = RouteColorPalette.TURIN_GOLD,
                            onSwitchToLine = null,
                            isFollowingBus = true,
                            onRecenterBus = {},
                            onClose = {},
                        )
                        SelectedStopArrivalsCard(
                            stop = sampleStop,
                            terminusName = "Allason Cap",
                            selectedLine = "12",
                            arrivals = emptyList(),
                            isLoading = false,
                            isFavorite = false,
                            isLightBasemap = false,
                            nowMillis = nowMillis,
                            colorByDirection = true,
                            routeColorPalette = RouteColorPalette.TURIN_GOLD,
                            onToggleFavorite = {},
                            onRefresh = {},
                            onArrivalTap = { _, _ -> },
                            onClose = {},
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val busTitleBounds = composeRule
            .onNodeWithTag("selected_bus_title", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val lineBadgeBounds = composeRule
            .onNodeWithTag("selected_bus_line_badge")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleCenterY = (busTitleBounds.top.value + busTitleBounds.bottom.value) / 2f
        val badgeCenterY = (lineBadgeBounds.top.value + lineBadgeBounds.bottom.value) / 2f
        assertTrue(
            "Expected fleet number and line badge to sit on the same row, got titleCenterY=$titleCenterY vs badgeCenterY=$badgeCenterY",
            kotlin.math.abs(titleCenterY - badgeCenterY) <= 4f,
        )
        assertTrue(
            "Expected the fleet number to the right of the line badge, got titleLeft=${busTitleBounds.left}, badgeRight=${lineBadgeBounds.right}",
            busTitleBounds.left >= lineBadgeBounds.right,
        )
        // The destination is the title: whoever taps a vehicle wants to know where it goes
        val destination = composeRule.onNodeWithTag("selected_bus_direction_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Expected the destination above the fleet number", destination.bottom <= busTitleBounds.top)
        composeRule.onNodeWithTag("selected_stop_title").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
    fun inspectorHeaders_liquidGlass_busAndStopHaveTightIconAndTextAlignment() {
        assertInspectorHeadersAligned(AppVisualStyle.LIQUID_GLASS)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
    fun inspectorHeaders_materialExpressive_busAndStopHaveTightIconAndTextAlignment() {
        assertInspectorHeadersAligned(AppVisualStyle.MATERIAL_EXPRESSIVE)
    }

    private fun assertInspectorHeadersAligned(visualStyle: AppVisualStyle) {
        val nowMillis = 1_750_000_000_000L
        val sampleBus = BusVehicle(
            entityId = "e9026",
            vehicleId = "9026",
            label = "9026",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 1,
            latitude = 45.0680,
            longitude = 7.6780,
            bearing = 90f,
            speedKmh = 20f,
            timestampSeconds = (nowMillis / 1000L) - 2L,
            tripId = "T9026",
            stopId = "3550",
            status = VehicleStopStatus.IN_TRANSIT_TO,
            contributingSources = setOf("MaTO Live"),
        )
        val healthyAssessment = VehicleHealthAssessment(
            depotName = null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 2L,
            stationarySeconds = 0L,
        )
        val sampleStop = TransitStop(
            stopId = "gtt:3550",
            stopCode = "3550",
            name = "BRACCINI",
            lat = 45.0680,
            lon = 7.6780,
            directionId = 1,
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = visualStyle) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SelectedBusInspectorCard(
                            bus = sampleBus,
                            isExternal = false,
                            isLightBasemap = false,
                            resolvedDirectionId = 1,
                            health = healthyAssessment,
                            terminusName = "Vittorio Emanuele II Cap",
                            currentStopName = "Politecnico",
                            nowMillis = nowMillis,
                            colorByDirection = true,
                            routeColorPalette = RouteColorPalette.TURIN_GOLD,
                            onSwitchToLine = null,
                            isFollowingBus = true,
                            onRecenterBus = {},
                            onClose = {},
                        )
                        SelectedStopArrivalsCard(
                            stop = sampleStop,
                            terminusName = "Vittorio Emanuele II Cap",
                            selectedLine = "12",
                            arrivals = emptyList(),
                            isLoading = false,
                            isFavorite = false,
                            isLightBasemap = false,
                            nowMillis = nowMillis,
                            colorByDirection = true,
                            routeColorPalette = RouteColorPalette.TURIN_GOLD,
                            onToggleFavorite = {},
                            onRefresh = {},
                            onArrivalTap = { _, _ -> },
                            onClose = {},
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()

        // 1. Bus header alignment checks
        val busIcon = composeRule.onNodeWithTag("selected_bus_icon_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val busNumber = composeRule.onNodeWithTag("selected_bus_title").assertIsDisplayed().getUnclippedBoundsInRoot()
        val busTitle = composeRule.onNodeWithTag("selected_bus_direction_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val busClose = composeRule.onNodeWithTag("close_bus_card_button").assertIsDisplayed().getUnclippedBoundsInRoot()

        val busIconToTitleGap = busTitle.left.value - busIcon.right.value
        assertTrue(
            "[$visualStyle] Bus icon-to-title gap should be compact (<= 11dp), got $busIconToTitleGap",
            busIconToTitleGap in 6f..11f,
        )
        val busTitleToDirGap = busNumber.top.value - busTitle.bottom.value
        assertTrue(
            "[$visualStyle] Bus title-to-number vertical gap should be compact (<= 7dp), got $busTitleToDirGap",
            busTitleToDirGap in 0f..7f,
        )
        val busIconCenterY = (busIcon.top.value + busIcon.bottom.value) / 2f
        val busTextCenterY = (busTitle.top.value + busNumber.bottom.value) / 2f
        assertTrue(
            "[$visualStyle] Bus icon center ($busIconCenterY) should align with text block center ($busTextCenterY)",
            kotlin.math.abs(busIconCenterY - busTextCenterY) <= 5f,
        )
        val busCloseCenterY = (busClose.top.value + busClose.bottom.value) / 2f
        assertTrue(
            "[$visualStyle] Bus close button center ($busCloseCenterY) should align with icon center ($busIconCenterY)",
            kotlin.math.abs(busCloseCenterY - busIconCenterY) <= 4f,
        )

        // 2. Stop header alignment checks
        val stopIcon = composeRule.onNodeWithTag("selected_stop_icon_badge").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stopTitle = composeRule.onNodeWithTag("selected_stop_title").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stopMeta = composeRule.onNodeWithTag("selected_stop_meta_row").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stopClose = composeRule.onNodeWithTag("close_stop_card_button").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stopMaps = composeRule.onNodeWithTag("open_stop_in_maps_button").assertIsDisplayed().getUnclippedBoundsInRoot()

        val stopIconToTitleGap = stopTitle.left.value - stopIcon.right.value
        assertTrue(
            "[$visualStyle] Stop icon-to-title gap should be compact (6..11dp), got $stopIconToTitleGap",
            stopIconToTitleGap in 6f..11f,
        )
        val stopCloseHeight = stopClose.bottom.value - stopClose.top.value
        assertTrue(
            "[$visualStyle] Stop header action button height should be compact (<= 30dp), got $stopCloseHeight",
            stopCloseHeight <= 30f,
        )
        val stopMapsHeight = stopMaps.bottom.value - stopMaps.top.value
        assertTrue(
            "[$visualStyle] Stop maps pill height should have no hidden vertical bloat (<= 26dp), got $stopMapsHeight",
            stopMapsHeight <= 26f,
        )
        val stopRow1ToRow2Gap = stopMeta.top.value - stopClose.bottom.value
        val expectedGapRange = if (visualStyle == AppVisualStyle.MATERIAL_EXPRESSIVE) 6f..12f else 4f..10f
        assertTrue(
            "[$visualStyle] Stop Line 1 to Line 2 gap should breathe cleanly ($expectedGapRange dp), got $stopRow1ToRow2Gap",
            stopRow1ToRow2Gap in expectedGapRange,
        )
        val stopTotalHeaderHeight = stopMeta.bottom.value - stopClose.top.value
        assertTrue(
            "[$visualStyle] Stop total header height should stay compact (<= 66dp), got $stopTotalHeaderHeight",
            stopTotalHeaderHeight <= 66f,
        )
        val stopIconCenterY = (stopIcon.top.value + stopIcon.bottom.value) / 2f
        val stopHeaderCenterY = (stopClose.top.value + stopMeta.bottom.value) / 2f
        assertTrue(
            "[$visualStyle] Stop icon center ($stopIconCenterY) should align with header center ($stopHeaderCenterY)",
            kotlin.math.abs(stopIconCenterY - stopHeaderCenterY) <= 4f,
        )
        val stopTitleCenterY = (stopTitle.top.value + stopTitle.bottom.value) / 2f
        val stopCloseCenterY = (stopClose.top.value + stopClose.bottom.value) / 2f
        assertTrue(
            "[$visualStyle] Stop title center ($stopTitleCenterY) should align with close button ($stopCloseCenterY)",
            kotlin.math.abs(stopTitleCenterY - stopCloseCenterY) <= 3f,
        )
        val stopMetaCenterY = (stopMeta.top.value + stopMeta.bottom.value) / 2f
        val stopMapsCenterY = (stopMaps.top.value + stopMaps.bottom.value) / 2f
        assertTrue(
            "[$visualStyle] Stop maps pill ($stopMapsCenterY) should align with meta row ($stopMetaCenterY)",
            kotlin.math.abs(stopMapsCenterY - stopMetaCenterY) <= 2f,
        )
    }

    @Test
    fun settingsCreditsFooter_staysDiscreetLinkInMaterialExpressive() {
        var creditsClicked = false
        val expressiveUiState = ToBusUiState(
            settings = UserWidgetSettings(appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        com.tobus.ui.settings.SettingsAdvancedSections(
                            uiState = expressiveUiState,
                            onToggleRouteInWidget = {},
                            onToggleFavoriteStopsInWidget = {},
                            onToggleHideInactiveInWidget = {},
                            onSelectRefreshInterval = {},
                            onSelectDataSourceMode = {},
                            onSelectLivePollInterval = {},
                            onOpenHiddenDebugMenu = {},
                            onCheckUpdates = {},
                            onClearAppCaches = {},
                            onReportBug = {},
                            onOpenCredits = { creditsClicked = true },
                        )
                    }
                }
            }
        }

        // Discreet footer link is present and clickable; no card subtitle from the removed settings card exists.
        composeRule.onNodeWithTag("settings_credits_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(creditsClicked)
        composeRule.onNodeWithText("GTT, MaTO, OpenStreetMap, MapLibre e font open source").assertDoesNotExist()
        composeRule.onNodeWithText("GTT, MaTO, OpenStreetMap, MapLibre & open-source fonts").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_replay_onboarding_button").assertDoesNotExist()
        composeRule.onNodeWithText("Guida di benvenuto").assertDoesNotExist()
        composeRule.onNodeWithText("Welcome tour").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun expressiveMapControlChrome_darkAndLightBasemaps_remainOpaqueCrispAndAccessible() {
        verifyExpressiveMapChromeAcrossBasemaps(isDarkMode = true)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-notnight-xxhdpi")
    fun expressiveMapControlChrome_lightThemeBasemaps_remainOpaqueCrispAndAccessible() {
        verifyExpressiveMapChromeAcrossBasemaps(isDarkMode = false)
    }

    private fun verifyExpressiveMapChromeAcrossBasemaps(isDarkMode: Boolean) {
        val observedSpecs = mutableListOf<Triple<Boolean, ExpressiveMapChromeTone, Double>>()
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    val cs = MaterialTheme.colorScheme
                    val liveInk = ToBusThemeTokens.liveEmerald
                    for (isLightBasemap in listOf(false, true)) {
                        for (tone in ExpressiveMapChromeTone.entries) {
                            val spec = expressiveMapControlChrome(
                                tone = tone,
                                isLightBasemap = isLightBasemap,
                            )
                            assertEquals(
                                "Container must stay 100% opaque for $tone lightMap=$isLightBasemap",
                                1f,
                                spec.containerColor.alpha,
                                0.001f,
                            )
                            assertTrue(
                                "Border must remain visible (>= 0.25f) for $tone lightMap=$isLightBasemap",
                                spec.borderColor.alpha >= 0.25f,
                            )
                            assertTrue(
                                "Shadow elevation must be positive for $tone lightMap=$isLightBasemap",
                                spec.shadowElevation.value >= 4f,
                            )
                            val fgColor = when (tone) {
                                ExpressiveMapChromeTone.NEUTRAL -> cs.onSurface
                                ExpressiveMapChromeTone.MUTED_NEUTRAL -> cs.onSurfaceVariant
                                ExpressiveMapChromeTone.PRIMARY_TONAL -> cs.onPrimaryContainer
                                ExpressiveMapChromeTone.TERTIARY_TONAL -> cs.onTertiaryContainer
                                ExpressiveMapChromeTone.PRIMARY_SOLID -> cs.onPrimary
                                ExpressiveMapChromeTone.INSPECTOR_SURFACE -> cs.onSurface
                            }
                            observedSpecs += Triple(isLightBasemap, tone, wcagContrastRatio(fgColor, spec.containerColor))
                            if (tone == ExpressiveMapChromeTone.NEUTRAL) {
                                val liveContrast = wcagContrastRatio(liveInk, spec.containerColor)
                                assertTrue(
                                    "Live emerald contrast on NEUTRAL map pill too low (dark=$isDarkMode, lightMap=$isLightBasemap): $liveContrast",
                                    liveContrast >= 4.2,
                                )
                            }
                            if (tone == ExpressiveMapChromeTone.INSPECTOR_SURFACE) {
                                val innerLineCardSurface = if (isDarkMode) cs.surfaceContainerHigh else cs.surfaceContainerLow
                                assertTrue(
                                    "INSPECTOR_SURFACE must stay tonally distinct from inner StopArrivalLineCard surface (dark=$isDarkMode)",
                                    spec.containerColor != innerLineCardSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(ExpressiveMapChromeTone.entries.size * 2, observedSpecs.size)
        for ((lightMap, tone, contrast) in observedSpecs) {
            assertTrue(
                "WCAG AA contrast < 4.5 for $tone (dark=$isDarkMode, lightMap=$lightMap): $contrast",
                contrast >= 4.5,
            )
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun expressiveMapOverlayPills_renderAndInteractOverMapBasemaps() {
        var linePickerClicks = 0
        var directionClicks = 0
        var favClicks = 0
        var busClicks = 0
        var alertsClicks = 0
        var locationClicks = 0
        val bus = BusVehicle(
            entityId = "e9015",
            vehicleId = "9015",
            label = "9015",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 0,
            latitude = 45.062,
            longitude = 7.661,
            bearing = 0f,
            speedKmh = 21f,
            timestampSeconds = 1_700_000_000L,
            tripId = "T1",
            stopId = "1001",
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        val uiState = ToBusUiState(
            settings = UserWidgetSettings(
                appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
                selectedLine = "12",
                showServiceAlerts = true,
            ),
            favoriteStops = listOf(
                FavoriteStop(
                    stopId = "1001",
                    stopCode = "1001",
                    name = "Santa Rita",
                    lat = 45.05,
                    lon = 7.65,
                    lineCode = "12",
                    directionId = 0,
                ),
            ),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MapScreenTopBar(
                            uiState = uiState,
                            isForegroundActive = true,
                            isLightBasemap = false,
                            isWideScreen = true,
                            activeReliableCount = 4,
                            depotCount = 0,
                            offRouteCount = 0,
                            staleOrStuckCount = 0,
                            directionTermini = mapOf(0 to "Allo Stadium", 1 to "Vittorio Emanuele"),
                            focusedDirectionFilter = null,
                            onCycleDirectionFilter = { directionClicks++ },
                            onOpenLinePicker = { linePickerClicks++ },
                            onOpenAlertsDialog = { alertsClicks++ },
                            onUserLocationTap = { locationClicks++ },
                            onOpenFavoriteStop = { favClicks++ },
                        )
                        ActiveBusDirectionGlassPill(
                            bus = bus,
                            health = VehicleHealthAssessment(
                                depotName = null,
                                isStaleGps = false,
                                isStuck = false,
                                isOffRoute = false,
                                gpsAgeSeconds = 16L,
                                stationarySeconds = 0L,
                            ),
                            nowMillis = 1_700_000_016_000L,
                            directionAccent = AccentEmerald,
                            isSelected = false,
                            isLightBasemap = false,
                            onClick = { busClicks++ },
                        )
                        DynamicIslandMorphContainer(
                            isExpanded = false,
                            keepExpandedContentMounted = false,
                            accentTint = null,
                            isLightBasemap = false,
                            maxAvailableHeight = 600.dp,
                            onCollapseSettled = {},
                            dockContent = {
                                SettingsReturnToMapPillContent(
                                    onReturnToMap = {},
                                )
                            },
                            expandedContent = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("open_line_picker_pill").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("gtt_alerts_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("user_location_button").assertIsDisplayed().performClick()
        // 31/12/2026: the map updates by itself, the button did nothing one could see
        composeRule.onNodeWithTag("refresh_map_button").assertDoesNotExist()
        composeRule.onNodeWithTag("direction_focus_chip").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("favorite_stop_chip_1001").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("bus_chip_9015").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("nav_map_screen").assertIsDisplayed()

        assertEquals(1, linePickerClicks)
        assertEquals(1, alertsClicks)
        assertEquals(1, locationClicks)
        assertEquals(1, directionClicks)
        assertEquals(1, favClicks)
        assertEquals(1, busClicks)
    }

    @Test
    fun widgetThemeModeAndSettings_resolveCoherentlyAndPersistPerWidget() {
        val lightAppSettings = UserWidgetSettings(
            appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
            mapStyle = MapStyle.POSITRON,
            autoMapStyle = false,
        )
        // App stays Light (POSITRON), but default WidgetThemeMode.AUTO follows device OS theme.
        assertEquals(MapStyle.DARK, lightAppSettings.resolvedWidgetMapStyle(isSystemDark = true))
        assertEquals(MapStyle.VOYAGER, lightAppSettings.resolvedWidgetMapStyle(isSystemDark = false))

        // Explicit per-widget themes override OS dark/light mode.
        assertEquals(MapStyle.POSITRON, lightAppSettings.resolvedWidgetMapStyle(isSystemDark = true, WidgetThemeMode.LIGHT))
        assertEquals(MapStyle.VOYAGER, lightAppSettings.resolvedWidgetMapStyle(isSystemDark = true, WidgetThemeMode.CLASSIC))
        assertEquals(MapStyle.DARK, lightAppSettings.resolvedWidgetMapStyle(isSystemDark = false, WidgetThemeMode.DARK))
        assertEquals(MapStyle.SATELLITE, lightAppSettings.resolvedWidgetMapStyle(isSystemDark = false, WidgetThemeMode.SATELLITE))

        // Preferences persistence round-trip for every WidgetThemeMode + legacy default fallback
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ToBusPreferences.getInstance(ctx)
        val widgetId = 90124
        for (mode in WidgetThemeMode.entries) {
            val saved = WidgetMapConfig(
                lineCode = "4",
                directionFilter = WidgetDirectionFilter.DIR_1,
                cameraMode = WidgetCameraMode.AROUND_ME,
                framingRadius = WidgetFramingRadius.COMPACT,
                themeMode = mode,
            )
            prefs.setMapWidgetConfig(widgetId, saved)
            val restored = prefs.getMapWidgetConfig(widgetId)
            assertNotNull(restored)
            assertEquals(mode, restored!!.themeMode)
            assertEquals("4", restored.lineCode)
            assertEquals(WidgetDirectionFilter.DIR_1, restored.directionFilter)
        }
        prefs.clearMapWidgetPrefs(widgetId)
        // Legacy per-widget line-only fallback defaults to WidgetThemeMode.AUTO
        prefs.setMapWidgetLine(widgetId, "12")
        val legacyRestored = prefs.getMapWidgetConfig(widgetId)
        assertNotNull(legacyRestored)
        assertEquals(WidgetThemeMode.AUTO, legacyRestored!!.themeMode)
        prefs.clearMapWidgetPrefs(widgetId)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun settingsWidgetPreview_usesDeviceThemeWhileAppUsesLightTheme() {
        val uiState = ToBusUiState(
            settings = UserWidgetSettings(
                selectedLine = "12",
                appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
                mapStyle = MapStyle.POSITRON,
                autoMapStyle = false,
            ),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                // App UI explicitly overridden to Light theme even though device qualifier is -night
                ToBusTheme(
                    visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
                    darkThemeOverride = false,
                ) {
                    SettingsScreen(
                        uiState = uiState,
                        bottomNavClearance = 86.dp,
                        onOpenLinePicker = {},
                        onSelectMapStyle = {},
                        onToggleVehicleLabels = {},
                        onToggleRouteLine = {},
                        onToggleColorByDirection = {},
                        onToggleHideInactiveInWidget = {},
                        onSelectRefreshInterval = {},
                        onSelectPreviewSize = {},
                        onSyncWidgetNow = {},
                        onEnsurePreviewRendered = {},
                        onOpenFavoriteStop = {},
                        onRemoveFavoriteStop = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // On a phone the widgets have a page of their own, opened from their row
        composeRule.onNodeWithTag("widget_studio_scroll_list").performScrollToNode(hasTestTag("settings_open_widgets_row"))
        composeRule.onNodeWithTag("settings_open_widgets_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_live_preview_card").assertIsDisplayed()
        composeRule.onNodeWithText("12").assertIsDisplayed()
        composeRule.onNodeWithTag("widget_settings_page").performScrollToNode(hasTestTag("toggle_route_in_widget"))

        // Back to the settings, at the row it was opened from
        composeRule.onNodeWithTag("widget_settings_page").performScrollToNode(hasTestTag("widget_settings_back_button"))
        composeRule.onNodeWithTag("widget_settings_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_open_widgets_row").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun widgetConfigStep_showsLivePreviewAndPersistsSelectedWidgetTheme() {
        var confirmed: WidgetMapConfig? = null
        val appSettings = UserWidgetSettings(
            appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
            mapStyle = MapStyle.POSITRON,
            autoMapStyle = false,
            colorByDirection = true,
            routeColorPalette = RouteColorPalette.TURIN_GOLD,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(
                    palette = RouteColorPalette.TURIN_GOLD,
                    visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
                    darkThemeOverride = false,
                ) {
                    WidgetMapConfigStep(
                        widgetSizeBadge = "4×2",
                        initialConfig = WidgetMapConfig(lineCode = "12"),
                        favoriteStops = emptyList(),
                        colorByDirection = true,
                        palette = RouteColorPalette.TURIN_GOLD,
                        isReconfiguring = false,
                        canGoBackToLinePicker = true,
                        onChangeLine = {},
                        onConfirm = { confirmed = it },
                        onClose = {},
                        settings = appSettings,
                        isSquareWidget = false,
                        applyStatusBarPadding = false,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_config_preview_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("widget_config_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("widget_config_theme_auto_chip").assertIsDisplayed().assertIsOn()

        // Device qualifier is -night, so Auto initially reflects Dark (index 0)
        composeRule.onNodeWithTag("widget_config_theme_0").assertIsSelected()

        // Selecting Chiaro (index 1 = WidgetThemeMode.LIGHT) switches off Auto and selects index 1
        composeRule.onNodeWithTag("widget_config_theme_1").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_config_theme_auto_chip").assertIsOff()
        composeRule.onNodeWithTag("widget_config_theme_1").assertIsSelected()

        // Tapping Auto re-enables device-theme coherence (back to DARK on -night)
        composeRule.onNodeWithTag("widget_config_theme_auto_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_config_theme_auto_chip").assertIsOn()
        composeRule.onNodeWithTag("widget_config_theme_0").assertIsSelected()

        // Pick Satellite (index 3) and confirm widget config
        composeRule.onNodeWithTag("widget_config_theme_3").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_config_confirm_button").performClick()
        composeRule.waitForIdle()

        assertNotNull(confirmed)
        assertEquals("12", confirmed!!.lineCode)
        assertEquals(WidgetThemeMode.SATELLITE, confirmed.themeMode)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w840dp-h600dp-xxhdpi")
    fun widgetConfigStep_tabletWidth_keepsPreviewInsideStageWithoutOverlappingControls() {
        val appSettings = UserWidgetSettings(
            appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
            mapStyle = MapStyle.POSITRON,
            autoMapStyle = false,
            colorByDirection = true,
            routeColorPalette = RouteColorPalette.TURIN_GOLD,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(
                    palette = RouteColorPalette.TURIN_GOLD,
                    visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
                    darkThemeOverride = false,
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        WidgetMapConfigStep(
                            widgetSizeBadge = "4×2",
                            initialConfig = WidgetMapConfig(lineCode = "12"),
                            favoriteStops = emptyList(),
                            colorByDirection = true,
                            palette = RouteColorPalette.TURIN_GOLD,
                            isReconfiguring = false,
                            canGoBackToLinePicker = true,
                            onChangeLine = {},
                            onConfirm = {},
                            onClose = {},
                            settings = appSettings,
                            isSquareWidget = false,
                            applyStatusBarPadding = false,
                            modifier = Modifier.width(560.dp),
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val changeLineBounds = composeRule.onNodeWithTag("widget_config_change_line_button")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val stageBounds = composeRule.onNodeWithTag("widget_config_preview_stage")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val previewBounds = composeRule.onNodeWithTag("widget_config_preview_card")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val autoChipBounds = composeRule.onNodeWithTag("widget_config_theme_auto_chip")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Preview height (${previewBounds.height}) must fit cleanly within <= 160.dp on tablet",
            previewBounds.height <= 160.dp,
        )
        assertTrue(
            "Preview top (${previewBounds.top}) must sit inside stage top (${stageBounds.top})",
            previewBounds.top >= stageBounds.top,
        )
        assertTrue(
            "Preview bottom (${previewBounds.bottom}) must sit inside stage bottom (${stageBounds.bottom})",
            previewBounds.bottom <= stageBounds.bottom,
        )
        assertTrue(
            "Stage top (${stageBounds.top}) must not overlap line row bottom (${changeLineBounds.bottom})",
            stageBounds.top > changeLineBounds.bottom,
        )
        assertTrue(
            "Auto theme chip top (${autoChipBounds.top}) must sit below stage bottom (${stageBounds.bottom})",
            autoChipBounds.top >= stageBounds.bottom,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
    fun stopHeaderSpacing_expressiveSectionTitleWrap_andFavoriteStarDarkContrast() {
        var darkTertiaryContainer = Color.Unspecified
        var darkOnTertiaryContainer = Color.Unspecified
        val sampleStop = TransitStop(
            stopId = "gtt:317",
            stopCode = "317",
            name = "Santa Rita",
            lat = 45.048,
            lon = 7.642,
            directionId = 0,
            sequence = 1,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(
                    visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE,
                    darkThemeOverride = true,
                ) {
                    darkTertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer
                    darkOnTertiaryContainer = MaterialTheme.colorScheme.onTertiaryContainer
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ExpressiveSettingsSectionHeader(
                            title = "APP, BACKUP E SUPPORTO",
                            icon = Icons.Rounded.Notifications,
                            trailingBadge = "v1.0.3_beta_4",
                        )
                        SelectedStopArrivalsCard(
                            stop = sampleStop,
                            terminusName = "Vittorio Emanuele II Cap",
                            selectedLine = "12",
                            arrivals = emptyList(),
                            isLoading = false,
                            isFavorite = true,
                            isLightBasemap = false,
                            nowMillis = 1_700_000_000_000L,
                            colorByDirection = true,
                            onToggleFavorite = {},
                            onRefresh = {},
                            onArrivalTap = { _, _ -> },
                            onClose = {},
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("App, backup e supporto").assertIsDisplayed()

        val favBounds = composeRule.onNodeWithTag("favorite_stop_button")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val mapsBounds = composeRule.onNodeWithTag("open_stop_in_maps_button")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Stop header favorite star bottom (${favBounds.bottom}) must stay cleanly above Maps pill top (${mapsBounds.top})",
            mapsBounds.top - favBounds.bottom >= 6.dp,
        )

        val starContrast = wcagContrastRatio(darkOnTertiaryContainer, darkTertiaryContainer)
        assertTrue(
            "Dark theme favorite tile star contrast ($starContrast) must meet WCAG AA >= 4.5",
            starContrast >= 4.5,
        )
    }

    @Test
    fun selectedBusInspectorCard_removesDelayPill_andRendersSingleLineCrowdingBadgeAndMapProperty() {
        val nowSec = 1_764_200_000L
        val nowMillis = nowSec * 1000L
        val sampleBus = BusVehicle(
            entityId = "e2430",
            vehicleId = "2430",
            label = "2430",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = "trip_12",
            directionId = 0,
            latitude = 45.062,
            longitude = 7.678,
            bearing = 45f,
            speedKmh = 23.4f,
            timestampSeconds = nowSec - 5L,
            stopId = "317",
            status = VehicleStopStatus.IN_TRANSIT_TO,
            delaySeconds = 240, // +4 min delay that previously triggered "+4 min ritardo" pill
        )
        val health = com.tobus.data.model.fleet.GttFleetAnalyzer.assess(
            bus = sampleBus,
            routePatterns = emptyList(),
            nowMillis = nowMillis,
        )
        val activeCrowdAlert = com.tobus.data.model.servicealerts.ServiceAlertInfo(
            id = "crowd_2430",
            headerText = "Capacità posti disponibili non garantita sul mezzo 2430",
            descriptionText = "La capacità massima dei posti disponibili è stata raggiunta.",
            affectedLines = emptySet(),
            activePeriods = listOf(com.tobus.data.model.servicealerts.AlertTimeRange(nowSec - 60L, nowSec + 600L)),
        )

        // Verify MapLibre GeoJSON feature property isCrowded
        val fcCrowded = com.tobus.ui.map.maplibre.buildBusesFeatureCollection(
            vehicles = listOf(sampleBus),
            poseForBus = { Triple(it.latitude, it.longitude, it.bearing) },
            selectedVehicleId = "2430",
            busHealthById = mapOf("2430" to health),
            resolvedDirectionById = mapOf("2430" to 0),
            colorByDirection = true,
            showVehicleLabels = true,
            crowdedVehicleIds = setOf("2430"),
        )
        assertEquals(true, fcCrowded.features()?.firstOrNull()?.getBooleanProperty("isCrowded"))

        val fcNormal = com.tobus.ui.map.maplibre.buildBusesFeatureCollection(
            vehicles = listOf(sampleBus),
            poseForBus = { Triple(it.latitude, it.longitude, it.bearing) },
            selectedVehicleId = "2430",
            busHealthById = mapOf("2430" to health),
            resolvedDirectionById = mapOf("2430" to 0),
            colorByDirection = true,
            showVehicleLabels = true,
            crowdedVehicleIds = emptySet(),
        )
        assertEquals(false, fcNormal.features()?.firstOrNull()?.getBooleanProperty("isCrowded"))

        var crowdAlertState by mutableStateOf<com.tobus.data.model.servicealerts.ServiceAlertInfo?>(activeCrowdAlert)
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    SelectedBusInspectorCard(
                        bus = sampleBus,
                        isExternal = false,
                        isLightBasemap = true,
                        resolvedDirectionId = 0,
                        health = health,
                        terminusName = "Vittorio Emanuele II Cap",
                        currentStopName = "Peschiera",
                        crowdingAlert = crowdAlertState,
                        nowMillis = nowMillis,
                        colorByDirection = true,
                        onSwitchToLine = null,
                        onRecenterBus = {},
                        onClose = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Delay pill is completely removed even when bus.delaySeconds = 240
        composeRule.onNodeWithText("ritardo", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("In orario", substring = true).assertDoesNotExist()
        // Compact 1-line crowding badge is displayed
        val badgeBounds = composeRule.onNodeWithTag("bus_crowding_badge")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Crowding badge height (${badgeBounds.height}) must remain compact single-line (<= 34.dp)",
            badgeBounds.height <= 34.dp,
        )

        // When crowding alert clears, badge disappears immediately
        crowdAlertState = null
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bus_crowding_badge").assertDoesNotExist()
    }

    @Test
    fun selectedBusInspectorCard_deduplicatesCrowdingBadgeWhenBothOccupancyAndAlertActive() {
        val nowSec = 1_796_922_600L
        val nowMillis = nowSec * 1000L
        val baseBus = BusVehicle(
            entityId = "5026",
            vehicleId = "5026",
            label = "5026",
            lineCode = "15",
            rawRouteId = "15U",
            tripId = "trip_15",
            directionId = 0,
            latitude = 45.062,
            longitude = 7.678,
            bearing = 90f,
            speedKmh = 20f,
            timestampSeconds = nowSec - 3L,
            stopId = "317",
            status = VehicleStopStatus.IN_TRANSIT_TO,
            occupancyStatus = 5,
        )
        val health = com.tobus.data.model.fleet.GttFleetAnalyzer.assess(
            bus = baseBus,
            routePatterns = emptyList(),
            nowMillis = nowMillis,
        )
        val activeCrowdAlert = com.tobus.data.model.servicealerts.ServiceAlertInfo(
            id = "crowd_5026",
            headerText = "Capacità posti disponibili non garantita sul mezzo 5026",
            descriptionText = "La capacità massima dei posti disponibili è stata raggiunta.",
            affectedLines = setOf("15"),
            activePeriods = listOf(com.tobus.data.model.servicealerts.AlertTimeRange(nowSec - 60L, nowSec + 540L)),
            gtfsCause = 3,
            gtfsEffect = 2,
        )

        var busState by mutableStateOf(baseBus)
        var crowdAlertState by mutableStateOf<com.tobus.data.model.servicealerts.ServiceAlertInfo?>(activeCrowdAlert)

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    SelectedBusInspectorCard(
                        bus = busState,
                        isExternal = false,
                        isLightBasemap = false,
                        resolvedDirectionId = 0,
                        health = health,
                        terminusName = "Via Brissogne",
                        currentStopName = "Castello",
                        crowdingAlert = crowdAlertState,
                        nowMillis = nowMillis,
                        colorByDirection = true,
                        onSwitchToLine = null,
                        onRecenterBus = {},
                        onClose = {},
                    )
                }
            }
        }

        // Both occupancyStatus=5 AND crowdingAlert active -> strictly 1 badge, never duplicated
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("bus_crowding_badge").assertCountEquals(1)

        // Alert clears while occupancyStatus=5 stays -> still 1 badge
        crowdAlertState = null
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("bus_crowding_badge").assertCountEquals(1)

        // Both clear -> 0 badges
        busState = baseBus.copy(occupancyStatus = null)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("bus_crowding_badge").assertCountEquals(0)
    }
}


