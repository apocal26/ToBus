package com.tobus.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Star
import com.tobus.data.model.isTurinTramLine
import com.tobus.ui.icons.ToBusIcons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.LineSummary
import com.tobus.data.model.StopSearchEntry
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.glassTactileSpring
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.performLightHaptic
import androidx.compose.ui.platform.LocalView
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.GlassSliderTop
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.UserLocationState
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyListState

internal val PillShape = RoundedCornerShape(999.dp)
private val LineTileShape = RoundedCornerShape(14.dp)
private val StopRowShape = RoundedCornerShape(16.dp)
private val LineBadgeShape = RoundedCornerShape(8.dp)
internal val RegularTileFill = Color(0xFF171C28)
internal val RegularTileSelectedFill = Color(0xFF23293A)
private val InactiveTileFill = Color(0xFF121620)
private val RegularTileBorder = Color(0x22FFFFFF)
private val InactiveTileBorder = Color(0x16FFFFFF)
private val PickerSliderBrush = Brush.verticalGradient(
    colors = listOf(GlassSliderTop, GlassSliderMid, GlassSliderBottom),
)
private val PickerSliderRimBrush = liquidGlassRimBrush(
    topAlpha = 0.46f,
    midAlpha = 0.14f,
    bottomAlpha = 0.24f,
)

internal enum class PickerTab {
    LINES,
    STOPS,
    ;

    val label: String
        get() = when (this) {
            LINES -> tr("Linee", "Lines")
            STOPS -> tr("Fermate", "Stops")
        }
}

@androidx.compose.runtime.Immutable
internal data class LineRowItems(
    val key: String,
    val items: List<LineSummary>,
)

@androidx.compose.runtime.Immutable
private data class StopRowUiData(
    val entry: StopSearchEntry,
    val hasSelectedLine: Boolean,
    val visibleLines: List<String>,
    val overflowCount: Int,
    val distLabel: String?,
)

internal fun buildSharedStarPath(boxSizePx: Float, outerR: Float): Path {
    val cx = boxSizePx * 0.5f
    val cy = boxSizePx * 0.5f
    val innerR = outerR * 0.44f
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerR else innerR
        val angleRad = Math.toRadians(-90.0 + i * 36.0)
        val x = cx + (r * kotlin.math.cos(angleRad)).toFloat()
        val y = cy + (r * kotlin.math.sin(angleRad)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

@Composable
internal fun LinePickerStopsTab(
    isLoadingStopIndex: Boolean,
    stopSearchResults: List<StopSearchEntry>,
    stopQuery: String,
    selectedLine: String,
    userLocation: UserLocationState?,
    stopListState: LazyListState,
    onSelectStop: (StopSearchEntry) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val latestOnSelectStop by rememberUpdatedState(onSelectStop)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
when {
    isLoadingStopIndex && stopSearchResults.isEmpty() -> {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = ToBusThemeTokens.secondaryAccent,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = tr("Indicizzazione fermate GTT…", "Indexing GTT stops…"),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSubtitle,
            )
        }
    }

    stopSearchResults.isEmpty() -> {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (stopQuery.isBlank()) {
                    tr("Digita il nome o il numero di una palina", "Type a stop name or number")
                } else {
                    tr("Nessuna fermata trovata per \"${stopQuery.trim()}\"", "No stop found for \"${stopQuery.trim()}\"")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSubtitle,
            )
        }
    }

    else -> {
        val userLat = userLocation?.lat
        val userLon = userLocation?.lon
        val preparedStopRows = remember(stopSearchResults, selectedLine, userLat, userLon) {
            val selectedUpper = selectedLine.trim().uppercase()
            stopSearchResults.map { entry ->
                val hasSelected = selectedUpper.isNotEmpty() && entry.searchLinesUpper.contains(selectedUpper)
                val visibleLines = if (entry.lines.isEmpty()) {
                    emptyList()
                } else if (!hasSelected) {
                    if (entry.lines.size <= 8) entry.lines else entry.lines.subList(0, 8)
                } else {
                    val ordered = ArrayList<String>(minOf(8, entry.lines.size))
                    for (code in entry.lines) {
                        if (code.equals(selectedUpper, ignoreCase = true)) {
                            ordered.add(code)
                            break
                        }
                    }
                    for (code in entry.lines) {
                        if (ordered.size >= 8) break
                        if (!code.equals(selectedUpper, ignoreCase = true)) {
                            ordered.add(code)
                        }
                    }
                    ordered
                }
                val distLabel = if (userLat != null && userLon != null) {
                    val m = GttFleetAnalyzer.haversineMeters(userLat, userLon, entry.lat, entry.lon).roundToInt()
                    if (m < 1000) "$m m" else "${(m / 100) / 10.0} km".replace('.', ',')
                } else {
                    null
                }
                StopRowUiData(
                    entry = entry,
                    hasSelectedLine = hasSelected,
                    visibleLines = visibleLines,
                    overflowCount = (entry.lines.size - visibleLines.size).coerceAtLeast(0),
                    distLabel = distLabel,
                )
            }
        }
        val selectStopAndDismiss = remember(view) {
            { entry: StopSearchEntry ->
                performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                latestOnSelectStop(entry)
                latestOnDismiss()
            }
        }
        LazyColumn(
            state = stopListState,
            modifier = modifier
                .testTag("stop_search_results_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 20.dp),
        ) {
            items(
                items = preparedStopRows,
                key = { it.entry.stopId },
                contentType = { "stop_row" },
            ) { rowData ->
                GlassStopSearchRow(
                    row = rowData,
                    selectedLine = selectedLine,
                    onSelect = selectStopAndDismiss,
                )
            }
        }
    }
}
}

@Composable
internal fun PickerSegmentedToggle(
    selected: PickerTab,
    onSelect: (PickerTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = PickerTab.entries
    val selectedIdx = tabs.indexOf(selected).coerceAtLeast(0)
    Surface(
        modifier = modifier.height(48.dp),
        shape = PillShape,
        color = RegularTileFill,
        border = BorderStroke(1.dp, RegularTileBorder),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val slotW = maxWidth / tabs.size
            val indicatorX by animateDpAsState(
                targetValue = slotW * selectedIdx,
                animationSpec = glassSpring(),
                label = "picker_tab_slider_x",
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorX)
                    .width(slotW)
                    .fillMaxHeight()
                    .background(
                        brush = PickerSliderBrush,
                        shape = PillShape,
                    )
                    .border(
                        width = 1.dp,
                        brush = PickerSliderRimBrush,
                        shape = PillShape,
                    ),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEach { tab ->
                    val isSelected = tab == selected
                    val interaction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .glassInteractive(
                                interactionSource = interaction,
                                hapticKind = if (!isSelected) LightHapticKind.TAP_SOFT else null,
                            ) { onSelect(tab) }
                            .testTag("picker_tab_${tab.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (tab == PickerTab.LINES) {
                                ToBusIcons.DirectionsBus
                            } else {
                                Icons.Rounded.Place
                            },
                            contentDescription = null,
                            tint = if (isSelected) {
                                if (tab == PickerTab.LINES) ToBusThemeTokens.primaryAccent else ToBusThemeTokens.secondaryAccent
                            } else {
                                TextSubtitle
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isSelected) TextPrimary else TextSubtitle,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlassStopSearchRow(
    row: StopRowUiData,
    selectedLine: String,
    onSelect: (StopSearchEntry) -> Unit,
) {
    val entry = row.entry
    val hasSelectedLine = row.hasSelectedLine
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val fillColor = if (hasSelectedLine) RegularTileSelectedFill else RegularTileFill
    val borderColor = if (hasSelectedLine) primaryAccent.copy(alpha = 0.45f) else RegularTileBorder

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind {
                val radius = 16.dp.toPx()
                val cr = CornerRadius(radius, radius)
                drawRoundRect(color = fillColor, cornerRadius = cr)
                drawRoundRect(color = borderColor, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
            }
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = { onSelect(entry) },
            )
            .padding(horizontal = 13.dp, vertical = 10.dp)
            .testTag("stop_search_item_${entry.stopId}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = entry.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "#${entry.stopCode}",
                style = MaterialTheme.typography.labelSmall,
                color = TextBody,
                modifier = Modifier
                    .drawBehind {
                        val cr = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                        drawRoundRect(color = Color(0x22FFFFFF), cornerRadius = cr)
                        drawRoundRect(color = RegularTileBorder, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
                    }
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
            if (row.distLabel != null) {
                Text(
                    text = row.distLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryAccent,
                )
            }
        }

        if (entry.headsignSummary != null) {
            Text(
                text = "→ ${entry.headsignSummary}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (row.visibleLines.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                for (lineCode in row.visibleLines) {
                    val isActiveLine = lineCode.equals(selectedLine, ignoreCase = true)
                    val badgeFill = if (isActiveLine) primaryAccent else Color(0x1EFFFFFF)
                    val badgeBorder = if (isActiveLine) primaryAccent else RegularTileBorder
                    Text(
                        text = lineCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActiveLine) onPrimaryAccent else TextPrimary,
                        modifier = Modifier
                            .drawBehind {
                                val r = 8.dp.toPx()
                                val cr = CornerRadius(r, r)
                                drawRoundRect(color = badgeFill, cornerRadius = cr)
                                drawRoundRect(color = badgeBorder, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
                            }
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (row.overflowCount > 0) {
                    Text(
                        text = "+${row.overflowCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSubtitle,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LineSectionHeader(
    title: String,
    count: Int,
    isFavoriteHeader: Boolean,
    trailingHint: String? = null,
    isReorderMode: Boolean = false,
    onDoneReorder: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isFavoriteHeader) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = primaryAccent,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (isFavoriteHeader) primaryAccent else TextSubtitle,
        )
        Box(
            modifier = Modifier
                .background(if (isFavoriteHeader) primaryAccent.copy(alpha = 0.14f) else Color(0x18FFFFFF), PillShape)
                .border(
                    width = 0.8.dp,
                    color = if (isFavoriteHeader) primaryAccent.copy(alpha = 0.55f) else RegularTileBorder,
                    shape = PillShape,
                )
                .padding(horizontal = 7.dp, vertical = 1.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = if (isFavoriteHeader) primaryAccent else TextSubtitle,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (isReorderMode && onDoneReorder != null) {
            val doneInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .glassInteractive(doneInteraction, hapticKind = LightHapticKind.TAP_SOFT, onClick = onDoneReorder)
                    .background(primaryAccent, PillShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("done_reorder_favorites_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = onPrimaryAccent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = tr("Fine", "Done"),
                    style = MaterialTheme.typography.labelSmall,
                    color = onPrimaryAccent,
                )
            }
        } else if (!trailingHint.isNullOrBlank()) {
            Text(
                text = trailingHint,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary.copy(alpha = 0.80f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun FavoriteLineReorderBar(
    lineCode: String,
    currentIndex: Int,
    totalCount: Int,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val canMoveLeft = currentIndex > 0
    val canMoveRight = currentIndex in 0 until (totalCount - 1)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(primaryAccent.copy(alpha = 0.10f), LineTileShape)
            .border(1.dp, primaryAccent.copy(alpha = 0.36f), LineTileShape)
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .background(primaryAccent, PillShape)
                .padding(horizontal = 9.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = lineCode,
                style = MaterialTheme.typography.labelMedium,
                color = onPrimaryAccent,
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tr(
                    "Posizione ${currentIndex + 1} di $totalCount",
                    "Position ${currentIndex + 1} of $totalCount",
                ),
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = tr("Tocca un'altra linea o usa le frecce", "Tap another line or use arrows"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSubtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ReorderStepCircleButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            contentDescription = tr("Sposta linea $lineCode prima", "Move line $lineCode earlier"),
            enabled = canMoveLeft,
            onClick = onMoveLeft,
            modifier = Modifier.testTag("move_favorite_left_button"),
        )
        ReorderStepCircleButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = tr("Sposta linea $lineCode dopo", "Move line $lineCode later"),
            enabled = canMoveRight,
            onClick = onMoveRight,
            modifier = Modifier.testTag("move_favorite_right_button"),
        )
    }
}

@Composable
private fun ReorderStepCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val activeModifier = if (enabled) {
        Modifier.glassInteractive(
            interactionSource = interactionSource,
            hapticKind = LightHapticKind.SWITCH_STOP,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .then(activeModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .background(
                    color = if (enabled) Color(0x1EFFFFFF) else Color(0x0AFFFFFF),
                    shape = CircleShape,
                )
                .border(
                    width = 0.75.dp,
                    color = if (enabled) Color(0x30FFFFFF) else Color(0x12FFFFFF),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) TextPrimary else TextTertiary.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun InactiveLinesSectionHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = glassTactileSpring(),
        label = "inactive_lines_chevron",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .drawBehind {
                val r = 14.dp.toPx()
                val cr = CornerRadius(r, r)
                drawRoundRect(color = InactiveTileFill, cornerRadius = cr)
                drawRoundRect(color = InactiveTileBorder, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
            }
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onToggle,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = tr("Linee senza mezzi ora", "Lines with no vehicles now"),
            style = MaterialTheme.typography.labelLarge,
            color = TextSubtitle,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .background(Color(0x14FFFFFF), PillShape)
                .border(0.8.dp, InactiveTileBorder, PillShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
            )
        }
        Text(
            text = if (expanded) tr("Nascondi", "Hide") else tr("Mostra", "Show"),
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (expanded) tr("Nascondi linee senza mezzi", "Hide inactive lines") else tr("Mostra linee senza mezzi", "Show inactive lines"),
            tint = TextSubtitle,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = chevronRotation },
        )
    }
}

@Composable
internal fun UpstreamGlobalCountsNoticeBanner(
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(RegularTileFill, LineTileShape)
            .border(1.dp, RegularTileBorder, LineTileShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = TextSubtitle,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = tr(
                "Conteggi linee non disponibili dai server GTT in questo momento. Tocca una linea per vedere i mezzi live su mappa.",
                "Line vehicle counts are temporarily unavailable from GTT servers. Tap any line to view live vehicles on the map.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun LineTileRow(
    row: LineRowItems,
    columnCount: Int,
    selectedLine: String,
    isFavoriteRow: Boolean,
    isInactiveRow: Boolean,
    isGlobalCountsUnavailable: Boolean = false,
    isReorderMode: Boolean = false,
    reorderingLineCode: String? = null,
    favoriteOrderMap: Map<String, Int> = emptyMap(),
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelectLine: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLongPressFavorite: ((String) -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val items = row.items
        for (idx in 0 until columnCount) {
            val item = items.getOrNull(idx)
            if (item != null) {
                val isSelected = item.lineCode.equals(selectedLine, ignoreCase = true)
                val isBeingReordered = isFavoriteRow &&
                    isReorderMode &&
                    reorderingLineCode != null &&
                    item.lineCode.equals(reorderingLineCode, ignoreCase = true)
                val orderNumber = if (isFavoriteRow && isReorderMode) {
                    favoriteOrderMap[item.lineCode.uppercase()]?.plus(1)
                } else {
                    null
                }
                GlassLineTile(
                    summary = item,
                    isSelected = isSelected,
                    isFavorite = isFavoriteRow,
                    highlightedFavorite = isFavoriteRow,
                    isInactive = isInactiveRow,
                    isGlobalCountsUnavailable = isGlobalCountsUnavailable,
                    isReorderMode = isFavoriteRow && isReorderMode,
                    isBeingReordered = isBeingReordered,
                    reorderPositionNumber = orderNumber,
                    starPath = starPath,
                    starOutlineStroke = starOutlineStroke,
                    onToggleFavorite = onToggleFavorite,
                    onSelectLine = onSelectLine,
                    onLongPressFavorite = if (isFavoriteRow) onLongPressFavorite else null,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Ultra-lightweight line tile engineered for locked 90/120fps first-pass scrolling:
 * - Zero `.clip()` hardware outline masks.
 * - Zero `Icon` / `VectorPainter` allocations (shared pre-built star Path & live status dot rendered directly via Canvas).
 * - Zero `MutableInteractionSource` or Material Ripple allocations during flings.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassLineTile(
    summary: LineSummary,
    isSelected: Boolean,
    isFavorite: Boolean,
    highlightedFavorite: Boolean,
    isInactive: Boolean,
    isGlobalCountsUnavailable: Boolean,
    isReorderMode: Boolean,
    isBeingReordered: Boolean,
    reorderPositionNumber: Int?,
    starPath: Path,
    starOutlineStroke: Stroke,
    onToggleFavorite: (String) -> Unit,
    onSelectLine: (String) -> Unit,
    onLongPressFavorite: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isNonLiveLine = GtfsRtProtobufParser.isNonLiveTrackedLine(summary.lineCode) &&
        summary.activeVehicleCount == 0
    val isTramLine = isTurinTramLine(summary.lineCode)
    val countLabel = when {
        isNonLiveLine -> tr("Orari stimati", "Scheduled")
        summary.activeVehicleCount == 0 && isGlobalCountsUnavailable -> tr("N/D · MaTO", "N/A · MaTO")
        isTramLine && summary.activeVehicleCount == 0 -> tr("0 tram", "0 trams")
        isTramLine && summary.activeVehicleCount == 1 -> tr("1 tram", "1 tram")
        isTramLine -> "${summary.activeVehicleCount} ${tr("tram", "trams")}"
        summary.activeVehicleCount == 0 -> tr("0 mezzi", "0 buses")
        summary.activeVehicleCount == 1 -> tr("1 mezzo", "1 bus")
        else -> "${summary.activeVehicleCount} ${tr("mezzi", "buses")}"
    }
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val fillColor = when {
        isBeingReordered -> primaryAccent.copy(alpha = 0.28f)
        isReorderMode -> primaryAccent.copy(alpha = 0.08f)
        highlightedFavorite && isSelected -> primaryAccent.copy(alpha = 0.22f)
        highlightedFavorite -> primaryAccent.copy(alpha = 0.12f)
        isSelected -> RegularTileSelectedFill
        isInactive -> InactiveTileFill
        else -> RegularTileFill
    }
    val borderColor = when {
        isBeingReordered -> primaryAccent
        isReorderMode -> primaryAccent.copy(alpha = 0.34f)
        isSelected -> primaryAccent.copy(alpha = 0.72f)
        highlightedFavorite -> primaryAccent.copy(alpha = 0.55f)
        isInactive -> InactiveTileBorder
        else -> RegularTileBorder
    }
    val borderWidthDp = when {
        isBeingReordered -> 1.8.dp
        isSelected || highlightedFavorite -> 1.2.dp
        else -> 1.dp
    }
    val dotColor = when {
        summary.activeVehicleCount > 0 -> AccentEmerald
        isNonLiveLine -> secondaryAccent
        else -> TextTertiary
    }
    val titleText = if (isSelected && !isReorderMode) "${summary.lineCode} ✓" else summary.lineCode
    val titleColor = when {
        isBeingReordered || isSelected || highlightedFavorite -> primaryAccent
        isInactive -> TextBody
        else -> TextPrimary
    }
    val starContentDesc = if (isFavorite) {
        tr("Rimuovi linea ${summary.lineCode} dalle preferite", "Remove line ${summary.lineCode} from favorites")
    } else {
        tr("Aggiungi linea ${summary.lineCode} alle preferite", "Add line ${summary.lineCode} to favorites")
    }
    val reorderScale by animateFloatAsState(
        targetValue = if (isBeingReordered) 1.035f else 1f,
        animationSpec = glassTactileSpring(),
        label = "favorite_tile_reorder_scale_${summary.lineCode}",
    )
    val tileInteractionModifier = if (onLongPressFavorite != null) {
        Modifier.combinedClickable(
            interactionSource = null,
            indication = null,
            role = Role.Button,
            onClick = {
                if (isReorderMode) {
                    onLongPressFavorite(summary.lineCode)
                } else {
                    onSelectLine(summary.lineCode)
                }
            },
            onLongClick = { onLongPressFavorite(summary.lineCode) },
        )
    } else {
        Modifier.clickable(
            interactionSource = null,
            indication = null,
            role = Role.Button,
            onClick = { onSelectLine(summary.lineCode) },
        )
    }

    Box(
        modifier = modifier
            .heightIn(min = 74.dp)
            .graphicsLayer {
                scaleX = reorderScale
                scaleY = reorderScale
                alpha = if (isReorderMode && !isBeingReordered) 0.76f else 1f
            }
            .drawWithCache {
                val radiusPx = 14.dp.toPx()
                val corner = CornerRadius(radiusPx, radiusPx)
                val stroke = Stroke(width = borderWidthDp.toPx())
                onDrawBehind {
                    drawRoundRect(color = fillColor, cornerRadius = corner)
                    drawRoundRect(color = borderColor, cornerRadius = corner, style = stroke)
                }
            }
            .then(tileInteractionModifier)
            .testTag("line_tile_${summary.lineCode}"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleLarge,
                color = titleColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = countLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (summary.activeVehicleCount > 0) TextSubtitle else TextTertiary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .drawBehind {
                        drawCircle(
                            color = dotColor,
                            radius = 3.dp.toPx(),
                            center = Offset(3.dp.toPx(), size.height * 0.5f),
                        )
                    }
                    .padding(start = 10.dp),
            )
        }

        if (isReorderMode && reorderPositionNumber != null) {
            // During reorder mode, replace the star toggle with a calm ordinal badge so users
            // can see exact order at a glance and never accidentally unfavorite a line.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .background(
                        color = if (isBeingReordered) primaryAccent else Color(0x22FFFFFF),
                        shape = PillShape,
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp)
                    .testTag("favorite_order_badge_${summary.lineCode}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = reorderPositionNumber.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isBeingReordered) ToBusThemeTokens.onPrimaryAccent else TextSubtitle,
                )
            }
        } else {
            // Top-right favorite star toggle — crisp 32dp corner hit target matching sharedStarPath
            // so it never overlaps the centered line number or steals line-selection taps.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(32.dp)
                    .semantics { contentDescription = starContentDesc }
                    .drawBehind {
                        if (isFavorite) {
                            drawPath(path = starPath, color = primaryAccent)
                        } else {
                            drawPath(path = starPath, color = TextTertiary, style = starOutlineStroke)
                        }
                    }
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Button,
                        onClick = { onToggleFavorite(summary.lineCode) },
                    )
                    .testTag("favorite_line_toggle_${summary.lineCode}"),
            )
        }
    }
}
