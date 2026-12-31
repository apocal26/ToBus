package com.tobus.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.servicealerts.TimetableServiceNotice
import com.tobus.ui.servicealerts.timetableNotices
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Suspensions and detours told above the timetable of a line, with notices of the GTT feed of 25/12/2026. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimetableServiceNoticeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val now = 1_798_204_000L // 25/12/2026 14:06 in Turin
    private val midnight = 1_798_239_600L // 26/12/2026 00:00 in Turin

    private fun notice(header: String, text: String, line: String, start: Long?, end: Long?) =
        ServiceAlertInfo(header, header, text, setOf(line), listOf(AlertTimeRange(start, end)), gtfsCause = 2, gtfsEffect = 7)

    private val runs = notice("Linea 1085 corse sospese", "Le seguenti corse saranno temporaneamente sospese: Corsa 1171", "1085", now - 86_400, midnight + 6 * 86_400)
    private val suspended = notice("Linea 4154 temporaneamente sospesa", "Il giorno 25 dicembre 2026.", "4154", now - 50_000, midnight - 1)
    private val runsMade = notice("Linea 1511 Torino - Giaveno corse effettuate", "Il giorno 25 dicembre 2026", "1511", now - 50_000, midnight - 1)
    private val tomorrow = notice("Linea 35 deviata", "Causa mercato.", "35", midnight + 3600, midnight + 7200)
    private val over = notice("Linea 35 corsa sospesa", "Stamattina.", "35", now - 20_000, now - 600)
    private val all = listOf(runs, suspended, runsMade, tomorrow, over)

    private fun told(line: String, day: Int) = timetableNotices(all, line, day, now * 1000).map { it.headerText }

    @Test
    fun eachDayTellsOnlyWhatIsInForceThen() {
        assertEquals(listOf("Linea 4154 temporaneamente sospesa"), told("4154", 0))
        assertEquals(emptyList<String>(), told("4154", 1))
        assertEquals(emptyList<String>(), told("35", 0))
        assertEquals(listOf("Linea 35 deviata"), told("35", 1))
        assertEquals(listOf("Linea 1085 corse sospese"), told("1085", 0))
    }

    @Test
    fun otherLinesAndPlainInfoStaySilent() {
        assertEquals(emptyList<String>(), told("9", 0))
        assertEquals(emptyList<String>(), told("1511", 0))
        assertEquals(emptyList<String>(), told("108", 0))
    }

    @Test
    fun theWorstComesFirst() {
        val both = listOf(runs.copy(affectedLines = setOf("4154")), suspended)
        assertEquals(suspended, timetableNotices(both, "4154", 0, now * 1000).first())
    }

    @Test
    fun aTapOpensTheTextInPlace() {
        composeRule.setContent { ToBusTheme { TimetableServiceNotice(listOf(suspended), now, isShortWindow = false) } }
        composeRule.onNodeWithText("Il giorno 25 dicembre 2026.", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("timetable_service_notice").performClick()
        composeRule.onNodeWithText("Il giorno 25 dicembre 2026.", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("timetable_service_notice").performClick()
        composeRule.onNodeWithText("Il giorno 25 dicembre 2026.", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theStopCardMarksOnlyTheLineWithANoticeAndTheMarkOpensItsTimetable() {
        val opened = mutableListOf<String>()
        fun run(line: String) = StopArrival(line, "Capolinea", now + 600, isRealtime = false)
        composeRule.setContent {
            ToBusTheme {
                SelectedStopArrivalsCard(
                    stop = TransitStop("1093", "1093", "Largo delle Alpi", 45.0, 7.6, directionId = 0),
                    terminusName = null, selectedLine = "9", arrivals = listOf(run("4154"), run("9")), isLoading = false,
                    isFavorite = false, isLightBasemap = false, nowMillis = now * 1000, colorByDirection = false,
                    serviceAlerts = all, onOpenLineTimetableClick = { line, _, _ -> opened += line },
                    onToggleFavorite = {}, onRefresh = {}, onArrivalTap = { _, _ -> }, onClose = {},
                )
            }
        }
        composeRule.onNodeWithTag("line_notice_mark_9").assertDoesNotExist()
        composeRule.onNodeWithTag("line_notice_mark_4154").performClick()
        assertEquals(listOf("4154"), opened)
    }

    /** Line 68 on 25/12/2026: a detour open since September comes after the fresh ones and says it may be over. */
    @Test
    fun anOldDetourComesLastAndSaysItMayBeOver() {
        val old = notice(
            "Linea 68 deviata in entrambe le direzioni.",
            "Da mercoledi' 16 settembre 2026 dalle ore 10 e sino a nuove comunicazioni.", "68", now - 100 * 86_400L, null,
        )
        val fresh = notice("Linea 68 deviata", "Causa mercato.", "68", now - 3600, midnight)
        val shown = timetableNotices(listOf(fresh), "68", 0, now * 1000, older = listOf(old, tomorrow))
        assertEquals(listOf(fresh.headerText, old.headerText), shown.map { it.headerText })

        composeRule.setContent { ToBusTheme { TimetableServiceNotice(listOf(old), now, isShortWindow = false) } }
        composeRule.onNodeWithText("16/09/2026", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }
}
