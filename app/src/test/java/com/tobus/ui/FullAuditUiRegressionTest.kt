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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.tobus.data.model.AlertTimeRange
import com.tobus.data.model.LineSummary
import com.tobus.data.model.ServiceAlertInfo
import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.TransitStop
import com.tobus.data.model.WidgetMapConfig
import com.tobus.ui.components.WidgetLinePickerSheet
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.screens.GlassTimePickerDialog
import com.tobus.ui.screens.GttAlertsDialog
import com.tobus.ui.screens.SelectedStopArrivalsCard
import com.tobus.ui.screens.StopArrivalAlertsScreen
import com.tobus.ui.theme.ToBusTheme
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
                    favoriteLines = listOf("4", "15"),
                    lineAlerts = alerts.take(1),
                    allAlerts = alerts,
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("alerts_scope_active_line").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("close_alerts_dialog_button").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertTrue("Closing alerts dialog must invoke onDismiss cleanly", dismissed)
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
}
