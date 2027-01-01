package com.tobus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.AppLocale
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.GttDataOutageReport
import com.tobus.data.model.settings.GttOutageKind
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.arrivalalerts.StopArrivalAlertsScreen
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.map.MapErrorBanner
import com.tobus.ui.map.MapOutageBanner
import com.tobus.ui.onboarding.PassCuriosity
import com.tobus.ui.onboarding.PassCuriositySlip
import com.tobus.ui.onboarding.SecretCommuterPassCard
import com.tobus.ui.servicealerts.GttAlertsDialog
import com.tobus.ui.settings.AppearanceSettingsSection
import com.tobus.ui.settings.MapSettingsSection
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.widgetconfig.WidgetLinePickerContent
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Checks the screens listed in Compito 2 under English / Italian locale, 1.5x text scale,
 * and phone (360dp) / tablet (1050dp) widths in both Liquid Glass and Material Expressive.
 * NATIVE graphics mode provides real text metrics for overflow/ellipsis detection.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Compito2LargeTextTabletTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        AppLocale.setTestLocaleOverride(null)
    }

    // -----------------------------------------------------------------------------------------
    // 1. Secret commuter pass (English, 1.5x text, phone + tablet)
    // -----------------------------------------------------------------------------------------

    @Test
    fun `secret pass back face labels fit in English 1_5x Liquid Glass`() =
        assertSecretPassBackFits(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun `secret pass back face labels fit in English 1_5x Expressive`() =
        assertSecretPassBackFits(AppVisualStyle.MATERIAL_EXPRESSIVE)

    private fun assertSecretPassBackFits(style: AppVisualStyle) {
        AppLocale.setTestLocaleOverride(false)
        var flipSeq by mutableIntStateOf(0)
        setTestContent(style = style, fontScale = 1.5f) {
            Box(Modifier.widthIn(max = 408.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                SecretCommuterPassCard(
                    topLines = listOf("4", "15", "M1"),
                    topStopName = "Porta Nuova FS",
                    daysUsed = 42,
                    historicTramLabels = listOf("2847", "2852"),
                    memberSinceLabel = "Dec 2026",
                    flipTriggerSeq = flipSeq,
                    haptics = null,
                    onFlipSideChanged = {},
                )
            }
        }
        composeRule.runOnIdle { flipSeq = 1 }
        composeRule.waitForIdle()
        assertNotEllipsized("HISTORIC TRAMS")
        assertNotEllipsized("YOUR STOP")
        assertNotEllipsized("DAYS")
        assertNotEllipsized("Not a travel ticket")
    }

    @Test
    fun `secret pass front face labels fit in English 1_5x Liquid Glass`() =
        assertSecretPassFrontFits(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun `secret pass front face labels fit in English 1_5x Expressive`() =
        assertSecretPassFrontFits(AppVisualStyle.MATERIAL_EXPRESSIVE)

    private fun assertSecretPassFrontFits(style: AppVisualStyle) {
        AppLocale.setTestLocaleOverride(false)
        setTestContent(style = style, fontScale = 1.5f) {
            Box(Modifier.widthIn(max = 408.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                SecretCommuterPassCard(
                    topLines = listOf("4", "15", "M1"),
                    topStopName = "Porta Nuova FS",
                    daysUsed = 42,
                    historicTramLabels = listOf("2847"),
                    memberSinceLabel = "Dec 2026",
                    flipTriggerSeq = 0,
                    haptics = null,
                    onFlipSideChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertNotEllipsized("TOP LINES")
        assertNotEllipsized("SINCE")
        assertNotEllipsized("45.07°N · 7.69°E")
    }

    @Test
    fun `secret pass curiosity slip fits without overflow in English 1_5x`() {
        AppLocale.setTestLocaleOverride(false)
        setTestContent(style = AppVisualStyle.LIQUID_GLASS, fontScale = 1.5f) {
            Box(Modifier.width(320.dp)) {
                PassCuriositySlip(
                    curiosities = listOf(
                        PassCuriosity(
                            title = "LINE 4",
                            text = "The longest tramway line in Turin stretches from Falchera to Strada del Drosso across the whole city.",
                        ),
                    ),
                    haptics = null,
                )
            }
        }
        composeRule.waitForIdle()
        assertNotEllipsized("LINE 4")
    }

    // -----------------------------------------------------------------------------------------
    // 2. Settings Appearance & Map sections (1.5x text, Italian & English, phone)
    // -----------------------------------------------------------------------------------------

    @Test
    fun `settings appearance palette labels fit in Italian 1_5x Liquid Glass`() =
        assertAppearanceFits(AppVisualStyle.LIQUID_GLASS, isItalian = true)

    @Test
    fun `settings appearance palette labels fit in Italian 1_5x Expressive`() =
        assertAppearanceFits(AppVisualStyle.MATERIAL_EXPRESSIVE, isItalian = true)

    @Test
    fun `settings appearance palette labels fit in English 1_5x Liquid Glass`() =
        assertAppearanceFits(AppVisualStyle.LIQUID_GLASS, isItalian = false)

    @Test
    fun `settings appearance palette labels fit in English 1_5x Expressive`() =
        assertAppearanceFits(AppVisualStyle.MATERIAL_EXPRESSIVE, isItalian = false)

    private fun assertAppearanceFits(style: AppVisualStyle, isItalian: Boolean) {
        AppLocale.setTestLocaleOverride(isItalian)
        setTestContent(style = style, fontScale = 1.5f) {
            Column(Modifier.width(360.dp).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
                AppearanceSettingsSection(
                    uiState = ToBusUiState(),
                    onSelectAppVisualStyle = {},
                    onSelectRouteColorPalette = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertNotEllipsized("Liquid Glass")
        assertNotEllipsized("Material Expressive")
        if (isItalian) {
            assertNotEllipsized("Classico")
            assertNotEllipsized("Smeraldo")
        } else {
            assertNotEllipsized("Classic")
            assertNotEllipsized("Emerald")
        }
    }

    @Test
    fun `settings map style header fits in Italian 1_5x Liquid Glass`() =
        assertMapSectionHeaderFits(AppVisualStyle.LIQUID_GLASS, isItalian = true)

    @Test
    fun `settings map style header fits in Italian 1_5x Expressive`() =
        assertMapSectionHeaderFits(AppVisualStyle.MATERIAL_EXPRESSIVE, isItalian = true)

    @Test
    fun `settings map style header fits in English 1_5x Liquid Glass`() =
        assertMapSectionHeaderFits(AppVisualStyle.LIQUID_GLASS, isItalian = false)

    @Test
    fun `settings map style header fits in English 1_5x Expressive`() =
        assertMapSectionHeaderFits(AppVisualStyle.MATERIAL_EXPRESSIVE, isItalian = false)

    private fun assertMapSectionHeaderFits(style: AppVisualStyle, isItalian: Boolean) {
        AppLocale.setTestLocaleOverride(isItalian)
        setTestContent(style = style, fontScale = 1.5f) {
            Column(Modifier.width(360.dp).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
                MapSettingsSection(
                    uiState = ToBusUiState(),
                    onSelectMapStyle = {},
                    onToggleAutoMapStyle = {},
                    onToggleColorByDirection = {},
                    onToggleRouteLine = {},
                    onToggleStopsOnMap = {},
                    onToggleVehicleLabels = {},
                    onToggleHideInactiveOnMap = {},
                    onToggleDepotsOnMap = {},
                    onToggleKeepScreenOn = {},
                )
            }
        }
        composeRule.waitForIdle()
        if (isItalian) {
            assertNotEllipsized("Stile mappa")
            assertNotEllipsized("Tema di sistema")
        } else {
            assertNotEllipsized("Map style")
            assertNotEllipsized("System theme")
        }
    }

    // -----------------------------------------------------------------------------------------
    // 3. Suspended/moved stop notice in stop arrivals card (English, 1.5x text)
    // -----------------------------------------------------------------------------------------

    @Test
    fun `stop card suspended notice fits in English 1_5x Liquid Glass`() =
        assertStopNoticeFits(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun `stop card suspended notice fits in English 1_5x Expressive`() =
        assertStopNoticeFits(AppVisualStyle.MATERIAL_EXPRESSIVE)

    private fun assertStopNoticeFits(style: AppVisualStyle) {
        AppLocale.setTestLocaleOverride(false)
        val stop = TransitStop(
            stopId = "S1",
            stopCode = "3244",
            name = "PORTA NUOVA FS",
            lat = 45.062,
            lon = 7.678,
            directionId = 0,
        )
        val notice = ServiceAlertInfo(
            id = "alert_3244",
            headerText = "Fermata n. 3244 temporaneamente sospesa per lavori",
            descriptionText = "I bus effettuano fermata provvisoria 50 metri più avanti in corso Vittorio Emanuele II.",
            affectedLines = setOf("4"),
            affectedStopIds = setOf("3244"),
        )
        setTestContent(style = style, fontScale = 1.5f) {
            Box(Modifier.width(360.dp).padding(12.dp)) {
                SelectedStopArrivalsCard(
                    stop = stop,
                    terminusName = "Falchera",
                    selectedLine = "4",
                    arrivals = emptyList(),
                    isLoading = false,
                    isFavorite = false,
                    isLightBasemap = false,
                    nowMillis = System.currentTimeMillis(),
                    colorByDirection = false,
                    stopLines = listOf("4"),
                    serviceAlerts = listOf(notice),
                    onToggleFavorite = {},
                    onRefresh = {},
                    onArrivalTap = { _, _ -> },
                    onClose = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertNotEllipsized(notice.headerText)
        composeRule.onNodeWithTag("timetable_service_notice", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertNotEllipsized(notice.descriptionText)
    }

    // -----------------------------------------------------------------------------------------
    // 4. Empty stop arrivals card with shelter (1.5x text, Italian & English)
    // -----------------------------------------------------------------------------------------

    @Test
    fun `empty stop single line timetable button fits in Italian 1_5x Liquid Glass`() =
        assertEmptyStopCardFits(AppVisualStyle.LIQUID_GLASS, isItalian = true)

    @Test
    fun `empty stop single line timetable button fits in Italian 1_5x Expressive`() =
        assertEmptyStopCardFits(AppVisualStyle.MATERIAL_EXPRESSIVE, isItalian = true)

    @Test
    fun `empty stop single line timetable button fits in English 1_5x Liquid Glass`() =
        assertEmptyStopCardFits(AppVisualStyle.LIQUID_GLASS, isItalian = false)

    @Test
    fun `empty stop single line timetable button fits in English 1_5x Expressive`() =
        assertEmptyStopCardFits(AppVisualStyle.MATERIAL_EXPRESSIVE, isItalian = false)

    private fun assertEmptyStopCardFits(style: AppVisualStyle, isItalian: Boolean) {
        AppLocale.setTestLocaleOverride(isItalian)
        val stop = TransitStop(
            stopId = "S2",
            stopCode = "1142",
            name = "CASTELLO",
            lat = 45.070,
            lon = 7.686,
            directionId = 0,
        )
        setTestContent(style = style, fontScale = 1.5f) {
            Box(Modifier.width(360.dp).padding(12.dp)) {
                SelectedStopArrivalsCard(
                    stop = stop,
                    terminusName = "Strada del Drosso",
                    selectedLine = "4",
                    arrivals = emptyList(),
                    isLoading = false,
                    isFavorite = false,
                    isLightBasemap = false,
                    nowMillis = System.currentTimeMillis(),
                    colorByDirection = false,
                    stopLines = listOf("4"),
                    areFeedsUnreachable = true,
                    onToggleFavorite = {},
                    onRefresh = {},
                    onArrivalTap = { _, _ -> },
                    onClose = {},
                )
            }
        }
        composeRule.waitForIdle()
        val expectedLabel = if (isItalian) {
            "Orari programmati · Linea 4"
        } else {
            "Scheduled timetable · Line 4"
        }
        assertNotEllipsized(expectedLabel)
        val emptyMsg = if (isItalian) {
            "Dati in tempo reale non raggiungibili: potrebbero esserci passaggi non mostrati."
        } else {
            "Live data unavailable: some departures may not be shown."
        }
        assertNotEllipsized(emptyMsg)
    }

    // -----------------------------------------------------------------------------------------
    // 5. Saved arrival alerts with a suspended stop (tablet 1050dp & phone 360dp, 1.5x text)
    // -----------------------------------------------------------------------------------------

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `saved alerts with suspended stop fit on tablet 1_5x Liquid Glass`() =
        assertSavedAlertsFit(AppVisualStyle.LIQUID_GLASS, viewportWidth = 1050.dp)

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `saved alerts with suspended stop fit on tablet 1_5x Expressive`() =
        assertSavedAlertsFit(AppVisualStyle.MATERIAL_EXPRESSIVE, viewportWidth = 1050.dp)

    @Test
    fun `saved alerts with suspended stop fit on phone 1_5x Liquid Glass`() =
        assertSavedAlertsFit(AppVisualStyle.LIQUID_GLASS, viewportWidth = 360.dp)

    @Test
    fun `saved alerts with suspended stop fit on phone 1_5x Expressive`() =
        assertSavedAlertsFit(AppVisualStyle.MATERIAL_EXPRESSIVE, viewportWidth = 360.dp)

    private fun assertSavedAlertsFit(style: AppVisualStyle, viewportWidth: Dp) {
        AppLocale.setTestLocaleOverride(true)
        val rule = StopArrivalAlertRule(
            id = "rule_1",
            enabled = true,
            lineCode = "10N",
            stopId = "S3244",
            stopCode = "3244",
            stopName = "PORTA NUOVA FS",
            directionId = 0,
            terminusName = "Settimo",
            lat = 45.062,
            lon = 7.678,
            daysOfWeek = setOf(1, 2, 3, 4, 5),
            defaultWindow = TimeWindow(startMinuteOfDay = 7 * 60 + 30, endMinuteOfDay = 8 * 60 + 15),
            leadMinutes = 10,
            notifyAllBusesInWindow = true,
        )
        val notice = ServiceAlertInfo(
            id = "stop_3244",
            headerText = "Fermata n. 3244 sospesa per lavori",
            descriptionText = "I bus effettuano fermata provvisoria 50 metri più avanti.",
            affectedLines = setOf("10N"),
            affectedStopIds = setOf("3244"),
        )
        setTestContent(style = style, fontScale = 1.5f) {
            Box(Modifier.width(viewportWidth).height(656.dp)) {
                StopArrivalAlertsScreen(
                    rules = listOf(rule),
                    activeLiveRuleIds = setOf("rule_1"),
                    allLines = emptyList(),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = { emptyList() },
                    noticesAtStop = { code -> if (code == "3244") listOf(notice) else emptyList() },
                    onSaveRule = {},
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertNotEllipsized("Avvisi di arrivo")
        assertNotEllipsized("Nuovo")
        assertNotEllipsized(notice.headerText)
        assertNotEllipsized("Tutti i bus")
        assertNotEllipsized("≤ 10 min")
        assertNotEllipsized("Ferma Live")
    }

    // -----------------------------------------------------------------------------------------
    // 6. Missing-data messages with traffic light (English, tablet 1050dp, both styles)
    // -----------------------------------------------------------------------------------------

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `map outage banner fits in English 1_5x on tablet Liquid Glass`() =
        assertOutageBannerFits(AppVisualStyle.LIQUID_GLASS)

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `map outage banner fits in English 1_5x on tablet Expressive`() =
        assertOutageBannerFits(AppVisualStyle.MATERIAL_EXPRESSIVE)

    private fun assertOutageBannerFits(style: AppVisualStyle) {
        AppLocale.setTestLocaleOverride(false)
        val report = GttDataOutageReport(
            kind = GttOutageKind.SERVERS_UNREACHABLE,
            title = "GTT servers unreachable",
            detail = "We cannot load live vehicle positions right now. Scheduled arrivals may still be available.",
            detectedAtMillis = System.currentTimeMillis(),
        )
        setTestContent(style = style, fontScale = 1.5f) {
            Box(Modifier.width(420.dp)) {
                MapOutageBanner(
                    visibleOutage = report,
                    isWideScreen = true,
                    isLightBasemap = false,
                    onDismissGttOutage = {},
                    onRefresh = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertNotEllipsized("GTT DATA · NOT AN APP ISSUE")
        assertNotEllipsized(report.title)
        assertNotEllipsized("Usually recovers in a few minutes · network OK")
        assertNotEllipsized("Retry")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `map error banner fits in English 1_5x on tablet Liquid Glass`() =
        assertMapErrorBannerFits(AppVisualStyle.LIQUID_GLASS)

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `map error banner fits in English 1_5x on tablet Expressive`() =
        assertMapErrorBannerFits(AppVisualStyle.MATERIAL_EXPRESSIVE)

    private fun assertMapErrorBannerFits(style: AppVisualStyle) {
        AppLocale.setTestLocaleOverride(false)
        setTestContent(style = style, fontScale = 1.5f) {
            Box(Modifier.width(420.dp)) {
                MapErrorBanner(
                    errorMessage = "Live data unavailable. Check your connection or try again.",
                    hasVisibleOutage = false,
                    isWideScreen = true,
                    isLightBasemap = false,
                    onRefresh = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertNotEllipsized("Live data unavailable")
        assertNotEllipsized("Check your connection or try again.")
        assertNotEllipsized("Retry")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `alerts dialog unknown state fits in English 1_5x on tablet Liquid Glass`() =
        assertAlertsDialogUnknownFits(AppVisualStyle.LIQUID_GLASS)

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `alerts dialog unknown state fits in English 1_5x on tablet Expressive`() =
        assertAlertsDialogUnknownFits(AppVisualStyle.MATERIAL_EXPRESSIVE)

    private fun assertAlertsDialogUnknownFits(style: AppVisualStyle) {
        AppLocale.setTestLocaleOverride(false)
        setTestContent(style = style, fontScale = 1.5f) {
            GttAlertsDialog(
                selectedLine = "4",
                favoriteLines = listOf("4"),
                lineAlerts = emptyList(),
                allAlerts = emptyList(),
                alertsKnown = false,
                isRefreshing = false,
                onRefresh = {},
                onDismiss = {},
            )
        }
        composeRule.waitForIdle()
        assertNotEllipsized("Unable to read GTT alerts: there may be diversions in progress.")
        assertNotEllipsized("Retry")
    }

    // -----------------------------------------------------------------------------------------
    // 7. Add widget from Settings (English, 1.5x text, phone + tablet, both styles)
    // -----------------------------------------------------------------------------------------

    @Test
    fun `widget line picker fits in English 1_5x on phone Liquid Glass`() =
        assertWidgetLinePickerFits(AppVisualStyle.LIQUID_GLASS, width = 360.dp)

    @Test
    fun `widget line picker fits in English 1_5x on phone Expressive`() =
        assertWidgetLinePickerFits(AppVisualStyle.MATERIAL_EXPRESSIVE, width = 360.dp)

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `widget line picker fits in English 1_5x on tablet Liquid Glass`() =
        assertWidgetLinePickerFits(AppVisualStyle.LIQUID_GLASS, width = 760.dp)

    @Test
    @Config(sdk = [34], qualifiers = "w1050dp-h656dp-xhdpi")
    fun `widget line picker fits in English 1_5x on tablet Expressive`() =
        assertWidgetLinePickerFits(AppVisualStyle.MATERIAL_EXPRESSIVE, width = 760.dp)

    private fun assertWidgetLinePickerFits(style: AppVisualStyle, width: Dp) {
        AppLocale.setTestLocaleOverride(false)
        val lines = listOf(
            LineSummary("4", setOf("4U"), activeVehicleCount = 12),
            LineSummary("15", setOf("15U"), activeVehicleCount = 8),
            LineSummary("55", setOf("55U"), activeVehicleCount = 3),
            LineSummary("M1", setOf("M1U"), activeVehicleCount = 6),
            LineSummary("99", setOf("99U"), activeVehicleCount = 0),
        )
        setTestContent(style = style, fontScale = 1.5f) {
            Box(Modifier.width(width).height(640.dp)) {
                WidgetLinePickerContent(
                    widgetSizeBadge = "2×2 Map Widget",
                    currentWidgetLine = "4",
                    appSelectedLine = "15",
                    activeLines = lines,
                    favoriteLines = listOf("4"),
                    isLoadingLines = false,
                    onSelectLine = {},
                    onClose = {},
                    applyStatusBarPadding = false,
                )
            }
        }
        composeRule.waitForIdle()
        assertNotEllipsized("2×2 Map Widget")
        assertNotEllipsized("Current")
        assertNotEllipsized("In app")
        assertNotEllipsized("Other Turin lines (1)")
        val closeBounds = composeRule.onNodeWithTag("widget_picker_close_button", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue("close button clipped off right edge: $closeBounds", closeBounds.right <= width + 1.dp)
    }

    // -----------------------------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------------------------

    private fun assertNotEllipsized(text: String) {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val action = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
        assertTrue("No TextLayoutResult for \"$text\"", action != null)
        action!!.invoke(results)
        val layout = results.single()
        val lastLine = (layout.lineCount - 1).coerceAtLeast(0)
        assertFalse(
            "\"$text\" is ellipsized (lines=${layout.lineCount}, maxLines=${layout.layoutInput.maxLines})",
            layout.isLineEllipsized(lastLine),
        )
    }

    private fun setTestContent(style: AppVisualStyle, fontScale: Float, content: @Composable () -> Unit) {
        composeRule.setContent {
            ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(
                    LocalDensity provides Density(density, fontScale = fontScale),
                    LocalToBusReducedMotion provides true,
                    content = content,
                )
            }
        }
    }
}
