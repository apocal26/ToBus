package com.tobus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.TimeWindow
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.tr
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

internal data class ActiveTimePickerRequest(
    val title: String,
    val initialMinute: Int,
    val onApply: (Int) -> Unit,
)

private fun buildClampedWindowFromStart(rawStart: Int, desiredDuration: Int): TimeWindow {
    val maxStart = 1440 - TimeWindow.MIN_DURATION_MINUTES
    val safeStart = rawStart.coerceIn(0, maxStart)
    val safeEnd = (safeStart + desiredDuration.coerceAtLeast(TimeWindow.MIN_DURATION_MINUTES))
        .coerceIn(safeStart + TimeWindow.MIN_DURATION_MINUTES, 1440)
    return TimeWindow(safeStart, safeEnd)
}

private fun buildClampedWindowFromEnd(currentStart: Int, rawEnd: Int): TimeWindow {
    val maxStart = 1440 - TimeWindow.MIN_DURATION_MINUTES
    val safeEnd = rawEnd.coerceIn(TimeWindow.MIN_DURATION_MINUTES, 1440)
    val safeStart = currentStart.coerceIn(0, (safeEnd - TimeWindow.MIN_DURATION_MINUTES).coerceAtMost(maxStart))
    return TimeWindow(safeStart, safeEnd)
}

@Composable
internal fun AlertScheduleAndLeadSections(
    selectedLine: String,
    selectedDays: Set<Int>,
    onSelectDays: (Set<Int>) -> Unit,
    defaultWindow: TimeWindow,
    onUpdateDefaultWindow: (TimeWindow) -> Unit,
    usePerDayWindows: Boolean,
    onToggleUsePerDayWindows: (Boolean) -> Unit,
    perDayWindows: MutableMap<Int, TimeWindow>,
    leadMinutes: Int,
    onSelectLeadMinutes: (Int) -> Unit,
    notifyAllBusesInWindow: Boolean,
    onSelectNotifyAllBusesInWindow: (Boolean) -> Unit,
    primaryAccent: Color,
    secondaryAccent: Color,
    onPrimaryAccent: Color,
    onRequestTimePicker: (ActiveTimePickerRequest) -> Unit,
    onClearValidationError: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme

    // ═════════════════════════════════════════════════════════════════
    // BLOCCO 2: GIORNI E FASCE ORARIE
    // ═════════════════════════════════════════════════════════════════
    GlassBand(contentPadding = 16.dp) {
        SectionStepHeader(
            stepNumber = "2",
            title = tr("Giorni e fascia oraria", "Days & time window"),
            accent = secondaryAccent,
        )
        Spacer(modifier = Modifier.height(12.dp))

        val secondaryRimBrush = remember(secondaryAccent) { liquidGlassTintedRimBrush(secondaryAccent) }
        // Animated circular weekday chips (L M M G V S D)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            StopArrivalAlertRule.ALL_ISO_DAYS.forEach { isoDay ->
                val isActive = isoDay in selectedDays
                val scale by animateFloatAsState(
                    targetValue = if (isActive) 1.04f else 0.96f,
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressive -> expressiveFastSpatial()
                        else -> LiquidGlassMotion.silkyFast()
                    },
                    label = "day_chip_scale",
                )
                val fill by animateColorAsState(
                    targetValue = if (isExpressive) {
                        if (isActive) cs.secondaryContainer else cs.surfaceContainerLowest
                    } else {
                        if (isActive) secondaryAccent.copy(alpha = 0.28f) else GlassRowFill
                    },
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressive -> expressiveDefaultEffects()
                        else -> LiquidGlassMotion.silkyEffects(190)
                    },
                    label = "day_chip_fill",
                )
                val dayInt = remember(isoDay) { MutableInteractionSource() }
                val dayFullLabel = StopArrivalAlertRule.isoDayFullLabel(isoDay)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = dayFullLabel
                            selected = isActive
                        }
                        .glassInteractive(
                            interactionSource = dayInt,
                            hapticKind = if (isActive) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON,
                        ) {
                            val nextDays = if (isActive) {
                                selectedDays - isoDay
                            } else {
                                if (usePerDayWindows && isoDay !in perDayWindows) {
                                    perDayWindows[isoDay] = defaultWindow
                                }
                                selectedDays + isoDay
                            }
                            onSelectDays(nextDays)
                            onClearValidationError()
                        }
                        .testTag("editor_day_$isoDay"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .sizeIn(maxWidth = 44.dp, maxHeight = 44.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(CircleShape)
                            .background(fill, CircleShape)
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .then(if (isActive) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape) else Modifier)
                                        .border(
                                            width = if (isActive) 1.2.dp else 0.95.dp,
                                            brush = if (isActive) secondaryRimBrush else LiquidGlassBrushes.SubtleCircleRimBrush,
                                            shape = CircleShape,
                                        )
                                        .liquidGlassSpecularPress(dayInt, tint = secondaryAccent)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = StopArrivalAlertRule.isoDayInitial(isoDay),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (isExpressive) {
                                if (isActive) cs.onSecondaryContainer else cs.onSurfaceVariant
                            } else {
                                if (isActive) TextPrimary else TextSubtitle
                            },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Quick weekday presets
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickPillChip(
                label = tr("Lun – Ven", "Mon – Fri"),
                selected = selectedDays == setOf(1, 2, 3, 4, 5),
                accentColor = secondaryAccent,
                onClick = {
                    onSelectDays(setOf(1, 2, 3, 4, 5))
                    onClearValidationError()
                },
                testTag = "editor_days_weekdays",
            )
            QuickPillChip(
                label = tr("Tutti i giorni", "Every day"),
                selected = selectedDays.size == 7,
                accentColor = secondaryAccent,
                onClick = {
                    onSelectDays(setOf(1, 2, 3, 4, 5, 6, 7))
                    onClearValidationError()
                },
                testTag = "editor_days_all",
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Default (quick single) time range pills
        if (!usePerDayWindows) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AlertWindowClock(window = defaultWindow, onMove = onUpdateDefaultWindow, accent = primaryAccent)
                Box(modifier = Modifier.weight(1f)) {
                    TimeWindowRangeRow(
                        window = defaultWindow,
                        accentColor = primaryAccent,
                        onPickStart = {
                            onRequestTimePicker(ActiveTimePickerRequest(
                                title = tr("Inizio fascia", "Window start"),
                                initialMinute = defaultWindow.startMinuteOfDay,
                            ) { newStart ->
                                val dur = defaultWindow.durationMinutes().coerceAtLeast(15)
                                onUpdateDefaultWindow(buildClampedWindowFromStart(newStart, dur))
                            })
                        },
                        onPickEnd = {
                            onRequestTimePicker(ActiveTimePickerRequest(
                                title = tr("Fine fascia", "Window end"),
                                initialMinute = defaultWindow.endMinuteOfDay,
                            ) { newEnd ->
                                onUpdateDefaultWindow(buildClampedWindowFromEnd(defaultWindow.startMinuteOfDay, newEnd))
                            })
                        },
                        tagPrefix = "editor_default_time",
                        isStacked = true,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            // Quick duration presets (15m / 20m / 30m)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 20, 30).forEach { durMin ->
                    QuickPillChip(
                        label = "$durMin min",
                        selected = defaultWindow.durationMinutes() == durMin,
                        accentColor = secondaryAccent,
                        onClick = {
                            onUpdateDefaultWindow(buildClampedWindowFromStart(defaultWindow.startMinuteOfDay, durMin))
                        },
                        testTag = "editor_duration_$durMin",
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Optional toggle: "Orari diversi per giorno"
        val perDayToggleShape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isExpressive) {
                        Modifier.background(cs.surfaceContainerLowest, perDayToggleShape)
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, perDayToggleShape)
                            .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, perDayToggleShape)
                    },
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Orari diversi per giorno", "Different hours per day"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                Text(
                    text = tr(
                        "Imposta una fascia dedicata per ciascun giorno selezionato",
                        "Set a custom time range for each selected weekday",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            LiquidGlassSwitch(
                checked = usePerDayWindows,
                onCheckedChange = { enabled ->
                    onToggleUsePerDayWindows(enabled)
                    if (enabled) {
                        selectedDays.forEach { d ->
                            if (d !in perDayWindows) perDayWindows[d] = defaultWindow
                        }
                    }
                },
                accentColor = secondaryAccent,
                modifier = Modifier.testTag("editor_per_day_switch"),
            )
        }

        AnimatedVisibility(
            visible = usePerDayWindows && selectedDays.isNotEmpty(),
            enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
            exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
        ) {
            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val perDayCardShape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
                selectedDays.sorted().forEach { isoDay ->
                    val dayWin = perDayWindows[isoDay] ?: defaultWindow
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isExpressive) {
                                    Modifier.background(cs.surfaceContainer, perDayCardShape)
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, perDayCardShape)
                                        .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, perDayCardShape)
                                },
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = StopArrivalAlertRule.isoDayFullLabel(isoDay),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isExpressive) cs.primary else secondaryAccent,
                        )
                        TimeWindowRangeRow(
                            window = dayWin,
                            accentColor = primaryAccent,
                            onPickStart = {
                                onRequestTimePicker(ActiveTimePickerRequest(
                                    title = "${StopArrivalAlertRule.isoDayFullLabel(isoDay)} · ${tr("Dalle", "From")}",
                                    initialMinute = dayWin.startMinuteOfDay,
                                ) { newStart ->
                                    val dur = dayWin.durationMinutes().coerceAtLeast(15)
                                    perDayWindows[isoDay] = buildClampedWindowFromStart(newStart, dur)
                                })
                            },
                            onPickEnd = {
                                onRequestTimePicker(ActiveTimePickerRequest(
                                    title = "${StopArrivalAlertRule.isoDayFullLabel(isoDay)} · ${tr("Alle", "Until")}",
                                    initialMinute = dayWin.endMinuteOfDay,
                                ) { newEnd ->
                                    perDayWindows[isoDay] = buildClampedWindowFromEnd(dayWin.startMinuteOfDay, newEnd)
                                })
                            },
                            tagPrefix = "editor_day_${isoDay}_time",
                        )
                    }
                }
            }
        }
    }

    // ═════════════════════════════════════════════════════════════════
    // BLOCCO 3: SOGLIA DI ANTICIPO E MODALITÀ NELLA FASCIA
    // ═════════════════════════════════════════════════════════════════
    GlassBand(contentPadding = 16.dp) {
        SectionStepHeader(
            stepNumber = "3",
            title = tr("Anticipo e modalità avvisi", "Lead time & alert mode"),
            accent = primaryAccent,
        )
        val isSelectedTram = isTurinTramLine(selectedLine)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isSelectedTram) {
                tr(
                    "Avvia la notifica live quando il tram GPS è entro:",
                    "Start the Live Update when the live GPS tram is within:",
                )
            } else {
                tr(
                    "Avvia la notifica live quando il bus GPS è entro:",
                    "Start the Live Update when the live GPS bus is within:",
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(6.dp))
        AlertLeadRoad(
            options = StopArrivalAlertRule.LEAD_MINUTE_OPTIONS,
            selected = leadMinutes,
            onSelect = onSelectLeadMinutes,
            lineCode = selectedLine,
            isTram = isSelectedTram,
            accent = primaryAccent,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LEAD_BUTTON_GAP),
        ) {
            StopArrivalAlertRule.LEAD_MINUTE_OPTIONS.forEach { mins ->
                val isSelected = leadMinutes == mins
                val chipInt = remember(mins) { MutableInteractionSource() }
                val leadCorner by animateDpAsState(
                    targetValue = if (isExpressive) (if (isSelected) 22.dp else 14.dp) else 14.dp,
                    animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                    label = "editor_lead_corner_$mins",
                )
                val leadBg by animateColorAsState(
                    targetValue = if (isExpressive) {
                        if (isSelected) cs.primary else cs.surfaceContainerLowest
                    } else {
                        if (isSelected) primaryAccent else GlassRowFill
                    },
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressive -> expressiveDefaultEffects()
                        else -> LiquidGlassMotion.silkyEffects(200)
                    },
                    label = "editor_lead_bg_$mins",
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .glassInteractive(chipInt, hapticKind = LightHapticKind.SWITCH_STOP) { onSelectLeadMinutes(mins) }
                        .selectedForAccessibility(isSelected)
                        .testTag("editor_lead_$mins"),
                    shape = RoundedCornerShape(leadCorner),
                    color = leadBg,
                    border = if (isExpressive) {
                        null
                    } else {
                        BorderStroke(
                            1.dp,
                            if (isSelected) LiquidGlassBrushes.HighContrastCircleRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                        )
                    },
                ) {
                    Box(
                        modifier = if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .then(if (isSelected) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                .liquidGlassSpecularPress(chipInt, tint = if (isSelected) Color.White else primaryAccent)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$mins min",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (isExpressive) {
                                if (isSelected) cs.onPrimary else cs.onSurface
                            } else {
                                if (isSelected) onPrimaryAccent else TextPrimary
                            },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = if (isSelectedTram) {
                tr(
                    "Quanti tram vuoi monitorare nella fascia oraria?",
                    "How many trams should be tracked in the time window?",
                )
            } else {
                tr(
                    "Quanti bus vuoi monitorare nella fascia oraria?",
                    "How many buses should be tracked in the time window?",
                )
            },
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))

        // Option A: First vehicle only (default)
        WindowNotifyModeOptionCard(
            title = if (isSelectedTram) {
                tr("Solo il primo tram (chiudi fascia all'arrivo)", "First tram only (close window on arrival)")
            } else {
                tr("Solo il primo bus (chiudi fascia all'arrivo)", "First bus only (close window on arrival)")
            },
            description = if (isSelectedTram) {
                tr(
                    "Trova il primo tram nella fascia che rispetta l'anticipo, invia la notifica Live e, appena arriva alla fermata, chiude gli avvisi per il resto della fascia.",
                    "Finds the first tram in the window matching your lead time, sends its Live Update, and once it arrives at the stop, closes alerts for the rest of the window.",
                )
            } else {
                tr(
                    "Trova il primo bus nella fascia che rispetta l'anticipo, invia la notifica Live e, appena arriva alla fermata, chiude gli avvisi per il resto della fascia.",
                    "Finds the first bus in the window matching your lead time, sends its Live Update, and once it arrives at the stop, closes alerts for the rest of the window.",
                )
            },
            selected = !notifyAllBusesInWindow,
            accentColor = primaryAccent,
            onAccentColor = onPrimaryAccent,
            onClick = { onSelectNotifyAllBusesInWindow(false) },
            testTag = "editor_mode_first_bus",
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Option B: All vehicles passing during the window
        WindowNotifyModeOptionCard(
            title = if (isSelectedTram) {
                tr("Tutti i tram nella fascia oraria", "All trams in the time window")
            } else {
                tr("Tutti i bus nella fascia oraria", "All buses in the time window")
            },
            description = if (isSelectedTram) {
                tr(
                    "Traccia tutti i tram che rispettano le condizioni durante la fascia scelta: se ad esempio passano 4 tram in quella fascia, riceverai la notifica Live per tutti e 4 fino al termine dell'orario.",
                    "Tracks every tram matching your criteria during the chosen window: e.g. if 4 trams pass in that window, you receive a Live Update for all 4 until the window ends.",
                )
            } else {
                tr(
                    "Traccia tutti i bus che rispettano le condizioni durante la fascia scelta: se ad esempio passano 4 bus in quella fascia, riceverai la notifica Live per tutti e 4 fino al termine dell'orario.",
                    "Tracks every bus matching your criteria during the chosen window: e.g. if 4 buses pass in that window, you receive a Live Update for all 4 until the window ends.",
                )
            },
            selected = notifyAllBusesInWindow,
            accentColor = primaryAccent,
            onAccentColor = onPrimaryAccent,
            onClick = { onSelectNotifyAllBusesInWindow(true) },
            testTag = "editor_mode_all_buses",
        )
    }
}
