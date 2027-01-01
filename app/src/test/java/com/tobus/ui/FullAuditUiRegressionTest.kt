package com.tobus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.arrivalalerts.GlassTimePickerDialog
import com.tobus.ui.arrivalalerts.StopArrivalAlertsScreen
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.map.MapInspectorTarget
import com.tobus.ui.map.WideInspectorCardSlot
import com.tobus.ui.servicealerts.GttAlertsDialog
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.widgetconfig.WidgetLinePickerSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class FullAuditUiRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun glassModalDialog_mergedSemanticsTree_innerButtonFiresWithoutDismissing_andScrimDismisses() {
        var innerClicks = 0
        var dismissCount = 0
        var firstVisible = 0
        val rows = (1..25).map { "Row #$it" }

        composeRule.setContent {
            ToBusTheme {
                GlassModalDialog(
                    onDismissRequest = { dismissCount++ },
                    fillMaxHeight = true,
                ) {
                    Button(
                        onClick = { innerClicks++ },
                        modifier = Modifier.testTag("modal_inner_action"),
                    ) {
                        Text("Action")
                    }
                    val listState = rememberLazyListState()
                    firstVisible = listState.firstVisibleItemIndex
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("modal_merged_list"),
                    ) {
                        items(rows) { label ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp),
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        // Query in the NORMAL merged semantics tree (verifies scrim no longer swallows descendant semantics!)
        composeRule.onNodeWithTag("modal_inner_action").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("Inner button click must fire cleanly in merged semantics tree", 1, innerClicks)
        assertEquals("Clicking inner button must not dismiss modal", 0, dismissCount)

        composeRule.onNodeWithTag("modal_merged_list").performTouchInput {
            swipeUp(startY = bottom * 0.8f, endY = top + 40f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        assertTrue("Inner modal list must scroll (firstVisible=$firstVisible)", firstVisible > 0)

        // Tapping the exposed scrim corner outside the card must trigger animated dismiss
        composeRule.onNodeWithTag("glass_modal_scrim").performTouchInput {
            click(Offset(4f, 4f))
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertEquals("Tapping scrim must dismiss modal once", 1, dismissCount)
    }

    @Test
    fun widgetLinePickerSheet_mergedSemanticsTree_selectsLineAndConfirmsConfig() {
        val lines = listOf(
            LineSummary(lineCode = "4", rawRouteIds = setOf("4"), activeVehicleCount = 5),
            LineSummary(lineCode = "12", rawRouteIds = setOf("12"), activeVehicleCount = 3),
            LineSummary(lineCode = "15", rawRouteIds = setOf("15"), activeVehicleCount = 4),
        )
        var confirmed: WidgetMapConfig? = null

        composeRule.setContent {
            ToBusTheme {
                WidgetLinePickerSheet(
                    widgetSizeBadge = "Widget Mappa",
                    appSelectedLine = "4",
                    activeLines = lines,
                    favoriteLines = listOf("4"),
                    isLoadingLines = false,
                    onConfirmConfig = { confirmed = it },
                    onDismiss = {},
                )
            }
        }

        composeRule.waitForIdle()
        // Merged semantics tree: tapping line 12 must advance to Step 2 (WidgetMapConfigStep)
        composeRule.onNodeWithTag("widget_picker_line_12").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("widget_config_confirm_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertNotNull("Confirming Step 2 must emit a WidgetMapConfig", confirmed)
        assertEquals("12", confirmed?.lineCode)
    }

    @Test
    fun glassTimePickerDialog_selectsMinutePresetAndConfirmsExpectedTime() {
        var confirmedMinuteOfDay: Int? = null
        var dismissed = false

        composeRule.setContent {
            ToBusTheme {
                GlassTimePickerDialog(
                    title = "Orario di prova",
                    initialMinuteOfDay = 8 * 60 + 10,
                    onConfirm = { confirmedMinuteOfDay = it },
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("time_preset_min_30").performClick()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("time_picker_confirm").performClick()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()

        assertEquals(8 * 60 + 30, confirmedMinuteOfDay)
        assertFalse("Confirm path should call onConfirm, not onDismiss directly", dismissed)
    }

    @Test
    fun gttAlertsDialog_switchesScopeAndClosesCleanly() {
        val nowSec = System.currentTimeMillis() / 1000L
        val activePeriod = listOf(AlertTimeRange(startEpochSeconds = nowSec - 3600L, endEpochSeconds = nowSec + 7200L))
        val alerts = listOf(
            ServiceAlertInfo(
                id = "a1",
                headerText = "Deviazione linea 4",
                descriptionText = "Lavori in Corso Giulio Cesare per la linea 4.",
                affectedLines = setOf("4"),
                activePeriods = activePeriod,
            ),
            ServiceAlertInfo(
                id = "a2",
                headerText = "Deviazione linea 15",
                descriptionText = "Manifestazione in centro per la linea 15.",
                affectedLines = setOf("15"),
                activePeriods = activePeriod,
            ),
        )
        var dismissed = false

        composeRule.setContent {
            ToBusTheme {
                GttAlertsDialog(
                    selectedLine = "4",
                    favoriteLines = listOf("4"),
                    lineAlerts = alerts.take(1),
                    allAlerts = alerts,
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.waitForIdle()
        // It opens on what the bell counts; the notices of the other lines are in the second tab
        composeRule.onNodeWithText("Manifestazione", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("alerts_scope_all").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Manifestazione", substring = true).assertExists()

        composeRule.onNodeWithTag("close_alerts_dialog_button").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertTrue("Closing alerts dialog must invoke onDismiss cleanly", dismissed)
    }

    @Test
    fun gttAlertsDialog_foldsLongRunningNoticesAndLimitsThemToTheSelectedLine() {
        val nowSec = System.currentTimeMillis() / 1000L
        fun old(line: String) = ServiceAlertInfo(
            id = "old$line",
            headerText = "Linea $line deviata",
            descriptionText = "Sino a nuove comunicazioni.",
            affectedLines = setOf(line),
            activePeriods = listOf(AlertTimeRange(nowSec - 100L * 86_400L, nowSec + 200L * 86_400L)),
        )
        val recentOther = ServiceAlertInfo(
            id = "recent15",
            headerText = "Deviazione linea 15",
            descriptionText = "Manifestazione in centro.",
            affectedLines = setOf("15"),
            activePeriods = listOf(AlertTimeRange(nowSec - 3600L, nowSec + 7200L)),
        )

        composeRule.setContent {
            ToBusTheme {
                GttAlertsDialog(
                    selectedLine = "68",
                    favoriteLines = emptyList(),
                    lineAlerts = emptyList(),
                    allAlerts = listOf(recentOther),
                    longRunningAlerts = listOf(old("68"), old("6")),
                    onDismiss = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("alerts_long_running_toggle").assertIsDisplayed()
        composeRule.onNodeWithText("Linea 68 deviata").assertDoesNotExist()
        composeRule.onNodeWithText("Linea 6 deviata").assertDoesNotExist()

        composeRule.onNodeWithTag("alerts_long_running_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Linea 68 deviata").assertIsDisplayed()
        composeRule.onNodeWithTag("alerts_long_running_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Linea 68 deviata").assertDoesNotExist()
    }

    @Test
    fun stopArrivalAlertsScreen_togglesRuleAndConfirmsDeleteDialog() {
        val rule = StopArrivalAlertRule(
            id = "rule_1",
            enabled = true,
            lineCode = "4",
            stopId = "1001",
            stopCode = "1001",
            stopName = "Porta Nuova",
            directionId = 0,
            terminusName = "Falchera",
            lat = 45.062,
            lon = 7.678,
        )
        var toggledPair: Pair<String, Boolean>? = null
        var deletedId: String? = null

        composeRule.setContent {
            ToBusTheme {
                StopArrivalAlertsScreen(
                    rules = listOf(rule),
                    activeLiveRuleIds = emptySet(),
                    allLines = listOf(LineSummary("4", setOf("4"), 6)),
                    favoriteLines = listOf("4"),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = { emptyList() },
                    onSaveRule = {},
                    onToggleRule = { id, enabled -> toggledPair = id to enabled },
                    onDeleteRule = { deletedId = it },
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("arrival_rule_switch_rule_1").performClick()
        composeRule.waitForIdle()
        assertEquals("rule_1" to false, toggledPair)

        composeRule.onNodeWithTag("arrival_rule_delete_rule_1").performClick()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_delete_rule_confirm").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(350L)
        composeRule.waitForIdle()
        assertEquals("rule_1", deletedId)
    }

    @Test
    fun dynamicIslandStopArrivalsCard_opensAndCollapsesBackToDockCleanly() {
        var isExpanded by mutableStateOf(true)
        var keepMounted by mutableStateOf(true)
        var collapseSettledCalls = 0
        val nowMillis = System.currentTimeMillis()
        val stop = TransitStop(
            stopId = "470",
            stopCode = "470",
            name = "Politecnico",
            lat = 45.0625,
            lon = 7.6612,
            directionId = 0,
        )
        val arrivals = (1..8).map { idx ->
            StopArrival(
                lineCode = if (idx % 2 == 0) "12" else "33",
                headsign = "Capolinea $idx",
                arrivalEpochSeconds = (nowMillis / 1000L) + idx * 180L,
                isRealtime = true,
            )
        }

        composeRule.setContent {
            ToBusTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    DynamicIslandMorphContainer(
                        isExpanded = isExpanded,
                        keepExpandedContentMounted = keepMounted,
                        accentTint = null,
                        isLightBasemap = false,
                        maxAvailableHeight = 760.dp,
                        onCollapseSettled = {
                            collapseSettledCalls++
                            keepMounted = false
                        },
                        dockContent = { interactive ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable(enabled = interactive) {}
                                    .testTag("test_dock_content"),
                            ) {
                                Text("Mappa")
                            }
                        },
                        expandedContent = {
                            SelectedStopArrivalsCard(
                                stop = stop,
                                terminusName = "Santa Rita",
                                selectedLine = "12",
                                arrivals = arrivals,
                                isLoading = false,
                                isFavorite = false,
                                isLightBasemap = false,
                                nowMillis = nowMillis,
                                colorByDirection = true,
                                onToggleFavorite = {},
                                onRefresh = {},
                                onArrivalTap = { _, _ -> },
                                onClose = { isExpanded = false },
                                drawContainerSurface = false,
                                animateBodySize = false,
                            )
                        },
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("close_stop_card_button").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(900L)
        composeRule.waitForIdle()

        assertFalse("Closing stop card must collapse expanded state", isExpanded)
        assertEquals("Dynamic Island must settle cleanly back to dock (never stuck open)", 1, collapseSettledCalls)
        assertFalse("Expanded content must unmount after collapse settles", keepMounted)
        composeRule.onNodeWithTag("test_dock_content").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-xhdpi")
    fun wideInspectorCardSlot_drillsIntoInlineTimetableWithoutModalScrimAndStepsBackSmoothly() {
        val nowMillis = 1_765_020_000_000L
        val nowSec = nowMillis / 1000L
        val stop = TransitStop(
            stopId = "317",
            stopCode = "317",
            name = "Santa Rita",
            lat = 45.0410,
            lon = 7.6380,
            directionId = 0,
        )
        val arrivals = listOf(
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova, C. Vittorio Emanuele II",
                arrivalEpochSeconds = nowSec + 420L,
                isRealtime = true,
            ),
        )
        val sampleDayTimetable = StopLineDayTimetable(
            stopId = stop.stopId,
            lineCode = "12",
            dayOffset = 0,
            dateYyyymmdd = 20261206,
            dayOfWeekCalendar = 1,
            dayOfMonth = 6,
            monthZeroBased = 11,
            departures = listOf(
                ScheduledStopDeparture(
                    epochSeconds = nowSec + 420L,
                    hourOfDay = 11,
                    minuteOfHour = 34,
                    isPostMidnight = false,
                    headsign = "Porta Nuova",
                    tripId = "T1",
                ),
            ),
            primaryHeadsign = "Porta Nuova",
            sourceAvailable = true,
            isCalendarExpired = false,
        )

        var selectedStop by mutableStateOf<TransitStop?>(stop)
        var timetableRequest by mutableStateOf<StopLineTimetableRequest?>(null)

        composeRule.setContent {
            ToBusTheme {
                val target = when {
                    selectedStop != null && timetableRequest != null ->
                        MapInspectorTarget.StopTimetable(stop = selectedStop!!, request = timetableRequest!!)
                    selectedStop != null ->
                        MapInspectorTarget.Stop(
                            stop = selectedStop!!,
                            terminusName = "Porta Nuova",
                            arrivals = arrivals,
                            isLoading = false,
                            isFavorite = false,
                        )
                    else -> MapInspectorTarget.None
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    WideInspectorCardSlot(
                        wideInspectorTarget = target,
                        uiState = ToBusUiState(
                            selectedStop = selectedStop,
                            stopArrivals = arrivals,
                            nowMillis = nowMillis,
                        ),
                        isLightBasemap = false,
                        maxViewportHeight = 800.dp,
                        isFollowingSelectedBus = false,
                        onSelectLine = {},
                        onSelectVehicle = {},
                        onSelectStop = { selectedStop = it },
                        onToggleFavoriteStop = {},
                        onRefreshStopArrivals = {},
                        onFocusArrivalBus = { _, _ -> },
                        onOpenQuickAlert = {},
                        onOpenLineTimetable = { timetableRequest = it },
                        onDismissTimetable = { timetableRequest = null },
                        getFastCachedTimetable = { _, _ -> sampleDayTimetable },
                        loadDayTimetable = { _, _ -> sampleDayTimetable },
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()

        // 1. Open timetable from Stop card
        composeRule.onNodeWithTag("line_timetable_chip_12").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(550L)
        composeRule.waitForIdle()

        // Must render inline without any separate GlassModalDialog scrim overlay
        assertNotNull(timetableRequest)
        composeRule.onNodeWithTag("stop_line_timetable_dialog", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("glass_modal_scrim").let { nodes ->
            assertEquals("Inline tablet timetable must not spawn a modal scrim", 0, nodes.fetchSemanticsNodes().size)
        }
        composeRule.onNodeWithText("11:34").assertIsDisplayed()

        // 2. Tap Back arrow -> smoothly returns to the Stop Arrivals view inside the same panel
        composeRule.onNodeWithTag("timetable_back_button").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(550L)
        composeRule.waitForIdle()

        assertNull("Tapping Back must clear timetableRequest back to Stop Arrivals", timetableRequest)
        assertNotNull("Stop inspector must remain open after stepping back", selectedStop)
        composeRule.onNodeWithTag("sheet_handle_close").assertIsDisplayed()

        // 3. Re-open timetable and tap the handle (there is no ✕ where there is a handle) -> closes the whole inspector cleanly
        composeRule.onNodeWithTag("line_timetable_chip_12").performClick()
        composeRule.mainClock.advanceTimeBy(550L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sheet_handle_close").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(550L)
        composeRule.waitForIdle()

        assertNull(timetableRequest)
        assertNull("Tapping Close from inline timetable should close the inspector", selectedStop)
    }

    /** 24/12/2026: with the GTT server blocked the window said there were no detours, line 35 had one. */
    @Test
    fun alertsWindowNeverClaimsNoDetoursWhenGttDidNotAnswer() {
        com.tobus.core.AppLocale.setTestLocaleOverride(true)
        try {
            var known by androidx.compose.runtime.mutableStateOf(false)
            composeRule.setContent {
                ToBusTheme {
                    GttAlertsDialog(
                        selectedLine = "35",
                        favoriteLines = emptyList(),
                        lineAlerts = emptyList(),
                        allAlerts = emptyList(),
                        alertsKnown = known,
                        onDismiss = {},
                    )
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Avvisi non disponibili").assertIsDisplayed()
            composeRule.onNodeWithText("Nessuna deviazione", substring = true).assertDoesNotExist()

            known = true
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Nessuna deviazione", substring = true).assertIsDisplayed()
        } finally {
            com.tobus.core.AppLocale.setTestLocaleOverride(null)
        }
    }

    /** Buttons without a feeling of their own were mute; those that have one must not vibrate twice. */
    @Test
    fun everyTapVibratesExactlyOnce() {
        composeRule.setContent {
            ToBusTheme {
                val view = androidx.compose.ui.platform.LocalView.current
                androidx.compose.foundation.layout.Column {
                    TapBox("mute") {}
                    TapBox("own") {
                        com.tobus.ui.foundation.performLightHaptic(view, com.tobus.ui.foundation.LightHapticKind.TOGGLE_ON)
                    }
                }
                com.tobus.ui.update.UpdateAvailableDialog(
                    update = com.tobus.data.update.AppUpdateInfo("v9.9.9", "ToBus", "", "https://example.org", null),
                    installState = com.tobus.data.update.UpdateInstallState.Idle,
                    onDownloadClick = {},
                    onCancelDownload = {},
                    onOpenInstallPermission = {},
                    onInstallNow = {},
                    onOpenBrowserFallback = {},
                    onDismissLater = {},
                    onIgnoreVersion = {},
                )
            }
        }
        for (tag in listOf("mute", "own", "update_later_button")) {
            val before = com.tobus.ui.foundation.lightHapticRequests
            composeRule.onNodeWithTag(tag).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            composeRule.waitForIdle()
            org.junit.Assert.assertEquals(tag, before + 1, com.tobus.ui.foundation.lightHapticRequests)
        }
    }

    @androidx.compose.runtime.Composable
    private fun TapBox(tag: String, onClick: () -> Unit) {
        val interaction = androidx.compose.runtime.remember {
            androidx.compose.foundation.interaction.MutableInteractionSource()
        }
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.glassInteractive(interaction, onClick = onClick).testTag(tag),
        )
    }
}
