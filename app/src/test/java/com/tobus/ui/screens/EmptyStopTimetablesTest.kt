package com.tobus.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.linesCallingAt
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.stopcard.timetableLinesForEmptyStop
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Stop 1142 (lines 34 and 38) at 05:10 on 25/12/2026: no departure listed and no way to open a timetable. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class EmptyStopTimetablesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val morandi = TransitStop("1142X", "1142", "Morandi", 45.01, 7.62, directionId = 0)

    @Test
    fun everyLineOfAStopWithoutDeparturesOpensItsTimetable() {
        val opened = ArrayList<Pair<String, String?>>()
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    SelectedStopArrivalsCard(
                        stop = morandi,
                        terminusName = "D'Azeglio Cap",
                        selectedLine = "9",
                        arrivals = emptyList(),
                        isLoading = false,
                        isFavorite = false,
                        isLightBasemap = false,
                        nowMillis = 1_798_171_800_000L,
                        colorByDirection = true,
                        onOpenLineTimetableClick = { line, headsign, _ -> opened += line to headsign },
                        onToggleFavorite = {},
                        onRefresh = {},
                        onArrivalTap = { _, _ -> },
                        onClose = {},
                        isStopOnTrackedLine = false,
                        stopLines = listOf("34", "38"),
                    )
                }
            }
        }
        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            style = s
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("line_timetable_chip_34").assertHeightIsAtLeast(48.dp).performClick()
            composeRule.onNodeWithTag("line_timetable_chip_38").assertHeightIsAtLeast(48.dp).performClick()
        }
        // The destination on screen belongs to line 9: it must not be passed on to the others
        assertEquals(listOf("34" to null, "38" to null, "34" to null, "38" to null), opened)
    }

    @Test
    fun theLineOnScreenComesFirstAndTheMetroOnlyOnce() {
        assertEquals(listOf("38", "34"), timetableLinesForEmptyStop("38", listOf("34", "38")))
        assertEquals(listOf("METRO"), timetableLinesForEmptyStop("METRO", listOf("M1")))
        assertEquals(emptyList<String>(), timetableLinesForEmptyStop("", emptyList()))
    }

    @Test
    fun linesAreReadByPublicCodeNotByInternalId() {
        // GTT: 253 is the id of Pastrengo and the code of Porta Nuova
        val index = listOf(
            StopSearchEntry("253", "900", "Pastrengo", 45.0, 7.6, lines = listOf("58")),
            StopSearchEntry("40", "253", "Porta Nuova", 45.0, 7.6, lines = listOf("4", "9")),
        )
        assertEquals(listOf("4", "9"), index.linesCallingAt(TransitStop("40", "253", "Porta Nuova", 45.0, 7.6, 0)))
        assertEquals(listOf("58"), index.linesCallingAt(TransitStop("gtt:253", "", "Pastrengo", 45.0, 7.6, 0)))
        assertEquals(emptyList<String>(), index.linesCallingAt(morandi))
    }
}
