package com.tobus.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.preferences.ToBusConfigBackup
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.arrivalalerts.StopArrivalAlertsScreen
import com.tobus.ui.linepicker.LinePickerSheet
import com.tobus.data.model.arrivalalerts.QuickOneShotAlertRequest
import com.tobus.ui.servicealerts.AlertItemCard
import com.tobus.ui.servicealerts.LocalOpenAlerts
import com.tobus.ui.servicealerts.rememberOpenAlerts
import com.tobus.ui.settings.MAX_SAVED_BACKUP_JSON_BYTES
import com.tobus.ui.settings.PendingImportBackupSaver
import com.tobus.ui.state.QuickAlertRequestSaver
import com.tobus.ui.state.TimetableRequestSaver
import com.tobus.ui.stopsearch.StopHubAccordionCard
import com.tobus.ui.stopsearch.StopSearchGrouping
import com.tobus.ui.stopsearch.StopSearchTabContent
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.timetable.StopLineTimetableContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Turning the phone sent the stop search back to the empty list of lines and tomorrow's timetable back to today's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class OpenSheetsRotationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val stop = TransitStop("317", "317", "SANTA RITA", 45.0435, 7.6382, 0)

    @Test
    fun theStopSearchKeepsItsTabAndText() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4"), 8)),
                    stopSearchResults = emptyList(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = {},
                    onSearchStops = {},
                    onSelectStop = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("picker_tab_stops").performClick()
        composeRule.onNodeWithTag("stop_search_input").performTextInput("santa")

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("stop_search_input").assertTextContains("santa")
    }

    @Test
    fun theTimetableKeepsTheChosenDay() {
        // Without its dialog, which keeps its state in the activity, out of reach of the tester.
        // The day on screen is always the first one loaded
        val loadedDays = mutableListOf<Int>()
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                StopLineTimetableContent(
                    request = StopLineTimetableRequest(stop, "4"),
                    nowMillis = 1_798_200_000_000L,
                    existingOneShotRule = null,
                    isExistingOneShotLive = false,
                    getFastCachedTimetable = { null },
                    loadDayTimetable = { loadedDays += it; StopLineDayTimetable("317", "4", it, 20261225 + it, 6 + it, 25 + it, 11, emptyList()) },
                    onOpenQuickAlertForDeparture = {},
                    onClosePanel = {},
                )
            }
        }
        composeRule.onNodeWithTag("timetable_day_1").performClick()
        composeRule.waitForIdle()
        loadedDays.clear()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertEquals(1, loadedDays.first())
    }

    /** What opens the two sheets; the arrivals seen before are not kept, they could be old. */
    @Test
    fun theOpenTimetableAndQuickAlertAreKept() {
        val timetable = StopLineTimetableRequest(stop, "4", "Falchera")
        val alert = QuickOneShotAlertRequest(stop, "4", null, emptyList(), 1_798_200_600L, "13:10")
        var seen: List<Any?> = emptyList()
        var opened = false
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            val first = rememberSaveable(stateSaver = TimetableRequestSaver) { mutableStateOf(null) }
            val second = rememberSaveable(stateSaver = QuickAlertRequestSaver) { mutableStateOf(null) }
            LaunchedEffect(Unit) {
                if (!opened) {
                    opened = true
                    first.value = timetable
                    second.value = alert
                }
            }
            seen = listOf(first.value, second.value)
        }
        composeRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertEquals(listOf(timetable, alert), seen)
    }

    @Test
    fun thePendingDeleteArrivalRuleSurvivesRotation() {
        val rule = StopArrivalAlertRule(
            id = "rule-1",
            lineCode = "4",
            stopId = "317",
            stopCode = "317",
            stopName = "SANTA RITA",
            directionId = 0,
            lat = 45.0435,
            lon = 7.6382,
        )
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                StopArrivalAlertsScreen(
                    rules = listOf(rule),
                    activeLiveRuleIds = emptySet(),
                    allLines = emptyList(),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = { emptyList() },
                    onSaveRule = {},
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("arrival_rule_delete_rule-1").performClick()
        composeRule.onNodeWithTag("confirm_delete_arrival_rule_dialog").assertExists()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("confirm_delete_arrival_rule_dialog").assertExists()
    }

    @Test
    fun thePendingDeleteDialogClosesWhenRuleDisappears() {
        val rule1 = StopArrivalAlertRule(
            id = "rule-1",
            lineCode = "4",
            stopId = "317",
            stopCode = "317",
            stopName = "SANTA RITA",
            directionId = 0,
            lat = 45.0435,
            lon = 7.6382,
        )
        val rule2 = rule1.copy(id = "rule-2", lineCode = "15", stopId = "318", stopCode = "318")
        var rules by mutableStateOf(listOf(rule1, rule2))
        val deletedIds = mutableListOf<String>()
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                StopArrivalAlertsScreen(
                    rules = rules,
                    activeLiveRuleIds = emptySet(),
                    allLines = emptyList(),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = { emptyList() },
                    onSaveRule = {},
                    onToggleRule = { _, _ -> },
                    onDeleteRule = { deletedIds += it },
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("arrival_rule_delete_rule-1").performClick()
        composeRule.onNodeWithTag("confirm_delete_arrival_rule_dialog").assertExists()

        composeRule.runOnIdle { rules = listOf(rule2) }
        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("confirm_delete_arrival_rule_dialog").assertDoesNotExist()
        assertTrue(deletedIds.isEmpty())
    }

    @Test
    fun theExpandedStopHubSurvivesRotation() {
        val entries = listOf(
            StopSearchEntry("1001", "1001", "PORTA NUOVA", 45.0620, 7.6780, listOf("4"), listOf("Falchera")),
            StopSearchEntry("1002", "1002", "PORTA NUOVA", 45.0622, 7.6782, listOf("4"), listOf("Strada del Drosso")),
            StopSearchEntry("2001", "2001", "PORTA SUSA", 45.0720, 7.6650, listOf("10"), listOf("Settembrini")),
            StopSearchEntry("2002", "2002", "PORTA SUSA", 45.0722, 7.6652, listOf("10"), listOf("Massari")),
        )
        val hubs = StopSearchGrouping.groupStopsIntoHubs(
            entries = entries,
            query = "",
            selectedLine = "",
            favoriteLines = emptySet(),
            favoriteStopIds = emptySet(),
            filterMode = StopSearchFilterMode.ALL,
            userLat = null,
            userLon = null,
        )
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                StopSearchTabContent(
                    isLoadingStopIndex = false,
                    stopSearchResults = entries,
                    stopSearchUnfilteredCount = entries.size,
                    stopQuery = "",
                    activeFilter = StopSearchFilterMode.ALL,
                    selectedLine = "",
                    favoriteLines = emptyList(),
                    favoriteStops = emptyList(),
                    favoriteStopIds = emptySet(),
                    recentSearchedStops = emptyList(),
                    userLocation = null,
                    stopListState = rememberLazyListState(),
                    starPath = Path(),
                    starOutlineStroke = Stroke(width = 2f),
                    onSelectFilter = {},
                    onSelectStop = {},
                    onToggleFavoriteStop = {},
                    onClearRecentStops = {},
                    onDismiss = {},
                    precomputedHubs = hubs,
                )
            }
        }
        composeRule.onNodeWithText("Porta Susa").performClick()
        composeRule.onNodeWithText("2001", substring = true).assertIsDisplayed()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("2001", substring = true).assertIsDisplayed()
    }

    @Test
    fun theShowAllPolesToggleSurvivesRotation() {
        val entries = (1..6).map { i ->
            StopSearchEntry(
                stopId = "300$i",
                stopCode = "300$i",
                name = "CASTELLO",
                lat = 45.0708 + i * 0.0001,
                lon = 7.6857 + i * 0.0001,
                lines = listOf("15"),
                headsigns = listOf("Dir $i"),
            )
        }
        val hub = StopSearchGrouping.groupStopsIntoHubs(
            entries = entries,
            query = "",
            selectedLine = "",
            favoriteLines = emptySet(),
            favoriteStopIds = emptySet(),
            filterMode = StopSearchFilterMode.ALL,
            userLat = null,
            userLon = null,
        ).single()
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                StopHubAccordionCard(
                    hub = hub,
                    isExpanded = true,
                    highlightTokens = emptyList(),
                    starPath = Path(),
                    starOutlineStroke = Stroke(width = 2f),
                    onToggleExpand = {},
                    onSelectStop = {},
                    onToggleFavoriteStop = {},
                )
            }
        }
        composeRule.onNodeWithText("3006", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText(tr("Mostra altre 2 paline", "Show 2 more poles")).performClick()
        composeRule.onNodeWithText("3006", substring = true).assertExists()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("3006", substring = true).assertExists()
    }

    @Test
    fun theExpandedAlertCardSurvivesRotation() {
        val longDescription = (1..8).joinToString("\n") { "Dettaglio importante della deviazione linea 4 riga numero $it." }
        val alert = ServiceAlertInfo(
            id = "alert-1",
            headerText = "Deviazione linea 4",
            descriptionText = longDescription,
            affectedLines = setOf("4"),
        )
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                AlertItemCard(
                    alert = alert,
                    selectedLine = "4",
                    favoriteSet = emptySet(),
                    nowSec = 1_798_200_000L,
                    highlightForLine = true,
                )
            }
        }
        composeRule.onNodeWithText(tr("Leggi tutto", "Read more")).performClick()
        composeRule.onNodeWithText(tr("Riduci", "Less")).assertExists()

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText(tr("Riduci", "Less")).assertExists()
    }

    /** Seen on 26/12/2026: in landscape the card is off screen, and turning back it was closed. */
    @Test
    fun theExpandedAlertCardIsRememberedWhileOffScreen() {
        val alert = ServiceAlertInfo(
            id = "alert-1",
            headerText = "Deviazione linea 4",
            descriptionText = (1..8).joinToString("\n") { "Riga numero $it della deviazione." },
            affectedLines = setOf("4"),
        )
        var isOnScreen by mutableStateOf(true)
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                CompositionLocalProvider(LocalOpenAlerts provides rememberOpenAlerts()) {
                    if (isOnScreen) AlertItemCard(alert, "4", emptySet(), nowSec = 1_798_200_000L, highlightForLine = true)
                }
            }
        }
        composeRule.onNodeWithText(tr("Leggi tutto", "Read more")).performClick()
        isOnScreen = false
        composeRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        isOnScreen = true

        composeRule.onNodeWithText(tr("Riduci", "Less")).assertExists()
    }

    @Test
    fun thePendingImportBackupSurvivesRotation() {
        val backup = ToBusConfigBackup(
            schemaVersion = ToBusConfigBackupCodec.CURRENT_SCHEMA_VERSION,
            appVersion = "1.2.0",
            exportedAtMillis = 1_798_200_000_000L,
            settings = UserWidgetSettings(selectedLine = "4"),
            favoriteStops = listOf(FavoriteStop("317", "317", "SANTA RITA", 45.0435, 7.6382, "4", 0)),
            favoriteLines = listOf("4", "15"),
            stopArrivalAlertRules = emptyList(),
        )
        var restored: ToBusConfigBackup? = null
        var opened = false
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            val state = rememberSaveable(stateSaver = PendingImportBackupSaver) {
                mutableStateOf<ToBusConfigBackup?>(null)
            }
            LaunchedEffect(Unit) {
                if (!opened) {
                    opened = true
                    state.value = backup
                }
            }
            restored = state.value
        }
        composeRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertEquals(backup.summary, restored?.summary)
        assertEquals(backup.favoriteLines, restored?.favoriteLines)
        assertEquals(backup.favoriteStops, restored?.favoriteStops)
    }

    @Test
    fun oversizedImportBackupIsDroppedWithoutCrashing() {
        val hugeRules = (1..12).map { i ->
            StopArrivalAlertRule(
                id = "rule-$i",
                lineCode = "4",
                stopId = "$i",
                stopCode = "$i",
                stopName = "FERMATA ${"A".repeat(10_000)} $i",
                directionId = 0,
                lat = 45.05,
                lon = 7.68,
            )
        }
        val oversizedBackup = ToBusConfigBackup(
            schemaVersion = ToBusConfigBackupCodec.CURRENT_SCHEMA_VERSION,
            appVersion = "1.2.0",
            exportedAtMillis = 1_798_200_000_000L,
            settings = UserWidgetSettings(selectedLine = "4"),
            favoriteStops = emptyList(),
            favoriteLines = listOf("4"),
            stopArrivalAlertRules = hugeRules,
        )
        val encodedSize = ToBusConfigBackupCodec.encodeToJson(
            settings = oversizedBackup.settings,
            favoriteStops = oversizedBackup.favoriteStops,
            favoriteLines = oversizedBackup.favoriteLines,
            stopArrivalAlertRules = oversizedBackup.stopArrivalAlertRules,
            nowMillis = oversizedBackup.exportedAtMillis,
            appVersion = oversizedBackup.appVersion,
        ).toByteArray(Charsets.UTF_8).size
        assertTrue("Expected test backup JSON > 100 KB, was $encodedSize", encodedSize > MAX_SAVED_BACKUP_JSON_BYTES)

        var restored: ToBusConfigBackup? = oversizedBackup
        var opened = false
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            val state = rememberSaveable(stateSaver = PendingImportBackupSaver) {
                mutableStateOf<ToBusConfigBackup?>(null)
            }
            LaunchedEffect(Unit) {
                if (!opened) {
                    opened = true
                    state.value = oversizedBackup
                }
            }
            restored = state.value
        }
        composeRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertNull(restored)
    }
}
