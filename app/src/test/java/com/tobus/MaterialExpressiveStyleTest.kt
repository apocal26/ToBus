package com.tobus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.LineSummary
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.TransitStop
import com.tobus.data.model.UserWidgetSettings
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.data.model.VehicleStopStatus
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.ui.components.LineRowItems
import com.tobus.ui.components.LineSectionHeader
import com.tobus.ui.components.LineTileRow
import com.tobus.ui.components.buildSharedStarPath
import com.tobus.ui.expressive.ExpressiveActionCard
import com.tobus.ui.expressive.ExpressiveLoadingCard
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.expressive.ExpressiveSettingsHeroHeader
import com.tobus.ui.expressive.ExpressiveSettingsSectionHeader
import com.tobus.ui.expressive.ExpressiveStatusPill
import com.tobus.ui.expressive.ExpressiveToggleCard
import com.tobus.ui.expressive.ExpressiveWavyProgressBar
import com.tobus.ui.expressive.ExpressiveWavyRingProgress
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.expressive.expressiveSectionStyleForKey
import com.tobus.ui.expressive.formatExpressiveSectionTitle
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.screens.AppVisualStylePickerSection
import com.tobus.ui.screens.GttAlertsGlassButton
import com.tobus.ui.screens.SelectedBusInspectorCard
import com.tobus.ui.screens.SelectedStopArrivalsCard
import com.tobus.ui.screens.WidgetStudioScreen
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
import com.tobus.ui.viewmodel.ToBusUiState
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
import kotlin.math.max
import kotlin.math.min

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
                        FloatingGlassBottomBarContent(
                            selected = selectedDest,
                            onSelect = { selectedDest = it },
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

        // Canonical Settings sections never repeat adjacent medallion shapes or tonal roles
        val italianSections = listOf(
            "ASPETTO E MAPPA",
            "NOTIFICHE E AVVISI",
            "LINEA E PREFERITI",
            "WIDGET HOME",
            "AVANZATE",
            "APP, BACKUP E SUPPORTO",
        )
        val englishSections = listOf(
            "APPEARANCE & MAP",
            "NOTIFICATIONS & ALERTS",
            "LINE & FAVORITES",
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
                    WidgetStudioScreen(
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
        val favoritesRow = LineRowItems(
            key = "fav_row_0",
            items = listOf(
                LineSummary(lineCode = "4", rawRouteIds = setOf("4U"), activeVehicleCount = 6),
                LineSummary(lineCode = "15", rawRouteIds = setOf("15U"), activeVehicleCount = 4),
            ),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    val starPath = buildSharedStarPath(32f, 6.8f)
                    val starStroke = Stroke(width = 1.25f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LineSectionHeader(
                            title = "Preferite",
                            count = 2,
                            isFavoriteHeader = true,
                            isReorderMode = true,
                            onDoneReorder = { doneClicked = true },
                        )
                        LineTileRow(
                            row = favoritesRow,
                            columnCount = 2,
                            selectedLine = "4",
                            isFavoriteRow = true,
                            isInactiveRow = false,
                            isReorderMode = true,
                            reorderingLineCode = "4",
                            favoriteOrderMap = mapOf("4" to 0, "15" to 1),
                            starPath = starPath,
                            starOutlineStroke = starStroke,
                            onSelectLine = {},
                            onToggleFavorite = {},
                        )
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
            .onNodeWithTag("selected_bus_title")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val lineBadgeBounds = composeRule
            .onNodeWithTag("selected_bus_line_badge")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleCenterY = (busTitleBounds.top.value + busTitleBounds.bottom.value) / 2f
        val badgeCenterY = (lineBadgeBounds.top.value + lineBadgeBounds.bottom.value) / 2f
        assertTrue(
            "Expected bus title and line badge to sit on the same row, got titleCenterY=$titleCenterY vs badgeCenterY=$badgeCenterY",
            kotlin.math.abs(titleCenterY - badgeCenterY) <= 4f,
        )
        assertTrue(
            "Expected line badge to sit to the right of bus title, got titleRight=${busTitleBounds.right}, badgeLeft=${lineBadgeBounds.left}",
            lineBadgeBounds.left >= busTitleBounds.right,
        )
        composeRule.onNodeWithTag("selected_bus_direction_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("selected_stop_title").assertIsDisplayed()
    }
}
