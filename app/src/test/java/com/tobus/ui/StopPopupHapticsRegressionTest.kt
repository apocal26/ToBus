package com.tobus.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.tobus.core.AppLocale
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.lastLightHapticKind
import com.tobus.ui.foundation.lightHapticRequests
import com.tobus.ui.foundation.noteHapticRequest
import com.tobus.ui.stopcard.StopArrivalLineCard
import com.tobus.ui.theme.ToBusTheme
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ensures "Orari" (timetable) and "Campanella" (quick alert) buttons in the stop popup emit a single
 * crisp [LightHapticKind.SELECT_BUS] impulse in both Liquid Glass and Material Expressive styles,
 * with zero double vibrations.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class StopPopupHapticsRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleStop() = TransitStop(
        stopId = "s40",
        stopCode = "40",
        name = "Porta Nuova",
        lat = 45.0623,
        lon = 7.6780,
        directionId = 0,
    )

    private fun sampleArrivals(nowSec: Long) = listOf(
        StopArrival(
            lineCode = "4",
            headsign = "Falchera",
            arrivalEpochSeconds = nowSec + 180L,
            isRealtime = true,
            vehicleId = "9001",
            sourceLabel = "GTT Palina",
        ),
    )

    private fun assertPopupButtonHaptics(visualStyle: AppVisualStyle) {
        AppLocale.setTestLocaleOverride(true)
        try {
            val nowMillis = 1_798_443_600_000L
            val clock = SimpleDateFormat("HH:mm", Locale.ITALY)
            var alertClicks = 0
            var timetableClicks = 0
            composeRule.setContent {
                ToBusTheme(visualStyle = visualStyle) {
                    StopArrivalLineCard(
                        stop = sampleStop(),
                        lineCode = "4",
                        lineArrivals = sampleArrivals(nowMillis / 1000L),
                        selectedLine = "4",
                        shortTerminus = "Falchera",
                        badgeAccent = Color(0xFF3B82F6),
                        onBadgeAccent = Color.White,
                        nowMillis = nowMillis,
                        clockFormat = clock,
                        oneShotRules = emptyList(),
                        activeLiveRuleIds = emptySet(),
                        onQuickAlertLineClick = { _, _, _ -> alertClicks++ },
                        onOpenTimetableClick = { _, _, _ -> timetableClicks++ },
                        onArrivalTap = { _, _ -> },
                        playHaptics = true,
                    )
                }
            }
            composeRule.waitForIdle()

            val beforeAlert = lightHapticRequests
            composeRule.onNodeWithTag("quick_alert_line_4_button").performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
            assertEquals("Alert callback must fire once ($visualStyle)", 1, alertClicks)
            assertEquals("Alert bell must fire exactly one haptic ($visualStyle)", beforeAlert + 1, lightHapticRequests)
            assertEquals("Alert bell must use SELECT_BUS ($visualStyle)", LightHapticKind.SELECT_BUS, lastLightHapticKind)

            val beforeTimes = lightHapticRequests
            composeRule.onNodeWithTag("line_timetable_chip_4").performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
            assertEquals("Timetable callback must fire once ($visualStyle)", 1, timetableClicks)
            assertEquals("Timetable button must fire exactly one haptic ($visualStyle)", beforeTimes + 1, lightHapticRequests)
            assertEquals("Timetable button must use SELECT_BUS ($visualStyle)", LightHapticKind.SELECT_BUS, lastLightHapticKind)
        } finally {
            AppLocale.setTestLocaleOverride(null)
        }
    }

    @Test
    fun liquidGlass_timetableAndBellUseSingleSelectBusHaptic() =
        assertPopupButtonHaptics(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun materialExpressive_timetableAndBellUseSingleSelectBusHaptic() =
        assertPopupButtonHaptics(AppVisualStyle.MATERIAL_EXPRESSIVE)

    @Test
    fun playHapticsFalse_doesNotDoubleFireWhenCallerOwnsHaptics() {
        AppLocale.setTestLocaleOverride(true)
        try {
            val nowMillis = 1_798_443_600_000L
            composeRule.setContent {
                ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                    StopArrivalLineCard(
                        stop = sampleStop(),
                        lineCode = "4",
                        lineArrivals = sampleArrivals(nowMillis / 1000L),
                        selectedLine = "4",
                        shortTerminus = "Falchera",
                        badgeAccent = Color(0xFF3B82F6),
                        onBadgeAccent = Color.White,
                        nowMillis = nowMillis,
                        clockFormat = SimpleDateFormat("HH:mm", Locale.ITALY),
                        oneShotRules = emptyList(),
                        activeLiveRuleIds = emptySet(),
                        onQuickAlertLineClick = { _, _, _ -> noteHapticRequest() },
                        onOpenTimetableClick = { _, _, _ -> noteHapticRequest() },
                        onArrivalTap = { _, _ -> },
                        playHaptics = false,
                    )
                }
            }
            composeRule.waitForIdle()

            val beforeAlert = lightHapticRequests
            composeRule.onNodeWithTag("quick_alert_line_4_button").performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
            assertEquals(beforeAlert + 1, lightHapticRequests)

            val beforeTimes = lightHapticRequests
            composeRule.onNodeWithTag("line_timetable_chip_4").performSemanticsAction(SemanticsActions.OnClick)
            composeRule.waitForIdle()
            assertEquals(beforeTimes + 1, lightHapticRequests)
        } finally {
            AppLocale.setTestLocaleOverride(null)
        }
    }
}
