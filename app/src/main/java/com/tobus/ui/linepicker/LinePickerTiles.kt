package com.tobus.ui.linepicker

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.core.LineCategory
import com.tobus.core.lineCategory
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.ui.expressive.rememberExpressivePressedShape
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassRim
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.IsoVehiclePalette
import com.tobus.ui.illustration.rememberMiniaturePalette
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** What a tile says. [runningCount] is null when nobody knows it: "0" would be a claim we cannot make. */
@Immutable
internal data class LineTileUi(
    val lineCode: String,
    val category: LineCategory,
    val runningCount: Int?,
    val isScheduleOnly: Boolean,
) {
    val name: String = lineDisplayName(lineCode)

    val runningLabel: String
        get() = when {
            isScheduleOnly -> tr("Orari stimati", "Scheduled")
            runningCount == null -> tr("Mezzi n.d.", "Count n/a")
            runningCount == 0 -> tr("Nessuno ora", "None now")
            else -> tr("$runningCount in giro", "$runningCount running")
        }

    val spokenDescription: String
        get() = tr("Linea $name", "Line $name") + ", " + category.singularLabel + ", " + runningLabel
}

internal fun lineTileUi(summary: LineSummary, areCountsUnavailable: Boolean): LineTileUi {
    val isScheduleOnly = summary.activeVehicleCount == 0 && GtfsRtProtobufParser.isNonLiveTrackedLine(summary.lineCode)
    return LineTileUi(
        lineCode = summary.lineCode,
        category = lineCategory(summary.lineCode),
        runningCount = summary.activeVehicleCount.takeUnless { isScheduleOnly || (it == 0 && areCountsUnavailable) },
        isScheduleOnly = isScheduleOnly,
    )
}

internal val LineCategory.singularLabel: String
    get() = when (this) {
        LineCategory.METRO -> "Metro"
        LineCategory.TRAM -> "Tram"
        LineCategory.BUS -> "Bus"
        LineCategory.NIGHT -> tr("Notturna", "Night bus")
        LineCategory.SUBURBAN -> tr("Extraurbana", "Suburban")
    }

internal val LineCategory.icon: ImageVector
    get() = when (this) {
        LineCategory.METRO -> ToBusIcons.Subway
        LineCategory.TRAM -> ToBusIcons.Tram
        else -> ToBusIcons.DirectionsBus
    }

internal enum class LineTileSize { MEDIUM, COMPACT }

/** A titled group of the list. Metro and trams share one: two headings for eleven tiles would be more frame than content. */
@Immutable
internal data class LineSection(
    val key: String,
    val title: String,
    val icon: ImageVector,
    val tileSize: LineTileSize,
    val tiles: List<LineTileUi>,
)

internal fun lineSections(tiles: List<LineTileUi>): List<LineSection> {
    val byCategory = tiles.groupBy { it.category }
    val metro = byCategory[LineCategory.METRO].orEmpty()
    val trams = byCategory[LineCategory.TRAM].orEmpty()
    return listOf(
        LineSection(
            key = "rail",
            title = when {
                trams.isEmpty() -> "Metro"
                metro.isEmpty() -> tr("Tram", "Trams")
                else -> tr("Metro e tram", "Metro and trams")
            },
            icon = if (trams.isEmpty()) ToBusIcons.Subway else ToBusIcons.Tram,
            tileSize = LineTileSize.MEDIUM,
            tiles = metro + trams,
        ),
        LineSection("bus", tr("Bus", "Buses"), ToBusIcons.DirectionsBus, LineTileSize.COMPACT, byCategory[LineCategory.BUS].orEmpty()),
        LineSection("night", tr("Notturne", "Night buses"), ToBusIcons.DirectionsBus, LineTileSize.COMPACT, byCategory[LineCategory.NIGHT].orEmpty()),
        LineSection("suburban", tr("Extraurbane", "Suburban"), ToBusIcons.DirectionsBus, LineTileSize.COMPACT, byCategory[LineCategory.SUBURBAN].orEmpty()),
    ).filter { it.tiles.isNotEmpty() }
}

/** One row of the lazy list, with the width in pixels of each button. */
@Immutable
internal data class LineTileRowUi(val key: String, val tiles: List<LineTileUi>, val widths: List<Int>)

/**
 * Fills the rows one button after the other, each as wide as its name asks through [widthOf]. A full row shares what is left
 * among its buttons, so both edges are straight; the last one keeps the natural widths.
 *
 * No table of columns: seventy equal squares looked like one, and starting a row at every ten left it full of holes.
 */
internal fun lineTileRows(
    sectionKey: String,
    tiles: List<LineTileUi>,
    availableWidth: Int,
    gap: Int,
    widthOf: (LineTileUi) -> Int,
): List<LineTileRowUi> {
    val rows = ArrayList<LineTileRowUi>()
    var row = ArrayList<LineTileUi>()
    var widths = ArrayList<Int>()
    var used = 0
    fun closeRow(isLast: Boolean) {
        if (row.isEmpty()) return
        if (!isLast) {
            val spare = (availableWidth - used).coerceAtLeast(0)
            for (i in widths.indices) widths[i] += spare / widths.size + if (i < spare % widths.size) 1 else 0
        }
        rows += LineTileRowUi("${sectionKey}_row_${row.first().lineCode}", row, widths)
        row = ArrayList()
        widths = ArrayList()
        used = 0
    }
    for (tile in tiles) {
        val width = widthOf(tile).coerceAtMost(availableWidth)
        if (row.isNotEmpty() && used + gap + width > availableWidth) closeRow(isLast = false)
        used += width + if (row.isEmpty()) 0 else gap
        row += tile
        widths += width
    }
    closeRow(isLast = true)
    return rows
}

/**
 * Width a button needs for its name. Measures each character once instead of two hundred names, which would be felt when the
 * pop-up opens.
 */
@Composable
internal fun rememberLineTileWidth(size: LineTileSize, style: LineTileStyle): (LineTileUi) -> Int {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val isMedium = size == LineTileSize.MEDIUM
    return remember(measurer, density, style, isMedium) {
        val textStyle = if (isMedium) style.mediumNumberStyle else style.compactNumberStyle
        val advances = HashMap<Char, Int>()
        with(density) {
            val padding = (if (isMedium) LineTileMediumPadding else LineTileCompactPadding).roundToPx() * 2
            val minimum = (if (isMedium) 58.dp else 48.dp).roundToPx()
            val icon = (LineTileIconSize + LineTileIconGap).roundToPx()
            val width: (LineTileUi) -> Int = { tile ->
                val text = tile.buttonText.sumOf { char ->
                    advances.getOrPut(char) { measurer.measure(char.toString(), textStyle, softWrap = false, maxLines = 1).size.width }
                }
                (text + padding + if (tile.category == LineCategory.METRO) icon else 0).coerceAtLeast(minimum)
            }
            width
        }
    }
}

private val LineTileUi.buttonText: String get() = if (category == LineCategory.METRO) "Metro" else name

private val LineTileMediumPadding = 18.dp
private val LineTileCompactPadding = 14.dp
private val LineTileIconSize = 22.dp
private val LineTileIconGap = 8.dp

/** How many columns of at least [minTileWidth] fit. The width grows with the text, so large text gets fewer, wider tiles. */
internal fun lineColumnCount(availableWidth: Dp, gap: Dp, minTileWidth: Dp, fontScale: Float, min: Int = 2): Int {
    val scaledMin = minTileWidth * (1f + (fontScale - 1f).coerceAtLeast(0f) * 0.75f)
    return ((availableWidth + gap) / (scaledMin + gap)).toInt().coerceAtLeast(min)
}

/** Colours, brushes and text styles read once above the list: a tile scrolled into view allocates and looks up nothing. */
@Immutable
internal class LineTileStyle(
    val isExpressive: Boolean,
    val cardShape: Shape,
    val tileShape: Shape,
    val cardFill: Brush,
    val cardFillSelected: Brush,
    val cardRim: BorderStroke?,
    val cardRimSelected: BorderStroke?,
    val cardTitle: Color,
    val cardTitleSelected: Color,
    val cardSubtitle: Color,
    val cardSubtitleSelected: Color,
    val discTextSelected: Color,
    /** One surface for every line, tram or bus: the groups differ in size and heading, not in material. */
    val tileFill: Brush,
    val tileFillResting: Brush,
    val tileRim: BorderStroke?,
    val tileFillSelected: Brush,
    /** A favourite while the stars are on: the star alone, 14 dp in a corner, was not seen (video of 31/12/2026). */
    val tileFillPicked: Brush,
    val tileRimPicked: BorderStroke?,
    val numberPicked: Color,
    val starPicked: Color,
    val number: Color,
    val numberResting: Color,
    val count: Color,
    val icon: Color,
    val dotLive: Color,
    val dotLiveSelected: Color,
    val dotSchedule: Color,
    val dotNone: Color,
    val star: Color,
    val starSelected: Color,
    val starOff: Color,
    val sheen: Brush?,
    val scene: LineSceneColors,
    val sceneSelected: LineSceneColors,
    val vehicle: IsoVehiclePalette,
    val stageNumberStyle: TextStyle,
    val mediumNumberStyle: TextStyle,
    val compactNumberStyle: TextStyle,
    val countStyle: TextStyle,
)

@Composable
internal fun rememberLineTileStyle(): LineTileStyle {
    val isExpressive = ToBusThemeTokens.isExpressive
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val accent = ToBusThemeTokens.primaryAccent
    val onAccent = ToBusThemeTokens.onPrimaryAccent
    val secondary = ToBusThemeTokens.secondaryAccent
    val live = ToBusThemeTokens.liveEmerald
    val text = TextPrimary
    val subtitle = TextSubtitle
    val tertiary = TextTertiary
    val isDark = ToBusThemeTokens.isDarkSurface
    val vehicle = rememberMiniaturePalette(accent)
    return remember(isExpressive, isDark, scheme, type, accent, onAccent, secondary, live, text, subtitle, tertiary, vehicle) {
        fun rim(lit: Color, side: Color, width: Dp = 1.dp) = BorderStroke(width, glassRim(lit = lit, side = side, thrown = side))
        val white = Color.White
        val selectedRim = if (isExpressive) null else rim(white.copy(alpha = 0.60f), accent.copy(alpha = 0.78f), 1.2.dp)
        LineTileStyle(
            isExpressive = isExpressive,
            cardShape = RoundedCornerShape(if (isExpressive) 24.dp else 17.dp),
            tileShape = CircleShape,
            // The same smoked glass, or the same tonal block, as the favourite stops in the other tab
            cardFill = if (isExpressive) SolidColor(scheme.primaryContainer) else SolidColor(Color(0xFF192030)),
            cardFillSelected = SolidColor(if (isExpressive) scheme.primary else lerp(Color(0xFF0B0D12), accent, 0.30f)),
            cardRim = if (isExpressive) null else rim(white.copy(alpha = 0.34f), accent.copy(alpha = 0.26f)),
            cardRimSelected = selectedRim,
            cardTitle = if (isExpressive) scheme.onPrimaryContainer else text,
            cardTitleSelected = if (isExpressive) scheme.onPrimary else text,
            cardSubtitle = if (isExpressive) scheme.onPrimaryContainer.copy(alpha = 0.80f) else subtitle,
            cardSubtitleSelected = if (isExpressive) scheme.onPrimary.copy(alpha = 0.86f) else subtitle,
            discTextSelected = if (isExpressive) scheme.onPrimary else onAccent,
            tileFill = if (isExpressive) SolidColor(scheme.surfaceContainerHigh) else LiquidGlassBrushes.SubtleRowSurfaceBrush,
            tileFillResting = SolidColor(if (isExpressive) scheme.surfaceContainer else white.copy(alpha = 0.04f)),
            tileRim = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.SubtleRowRimBrush),
            tileFillSelected = SolidColor(if (isExpressive) scheme.primary else accent),
            tileFillPicked = SolidColor(if (isExpressive) scheme.primaryContainer else accent.copy(alpha = 0.24f)),
            tileRimPicked = if (isExpressive) null else BorderStroke(1.4.dp, accent.copy(alpha = 0.90f)),
            numberPicked = if (isExpressive) scheme.onPrimaryContainer else text,
            starPicked = if (isExpressive) scheme.onPrimaryContainer else accent,
            number = if (isExpressive) scheme.onSurface else text,
            numberResting = subtitle,
            count = subtitle,
            icon = if (isExpressive) scheme.onSurfaceVariant else subtitle,
            dotLive = live,
            dotLiveSelected = if (isExpressive) scheme.onPrimary else live,
            dotSchedule = secondary,
            dotNone = tertiary,
            star = if (isExpressive) scheme.primary else accent,
            starSelected = if (isExpressive) scheme.onPrimary else accent,
            starOff = if (isExpressive) scheme.onSurfaceVariant else subtitle,
            sheen = if (isExpressive) null else LiquidGlassBrushes.CardTopSheenBrush,
            scene = LineSceneColors(
                road = if (isExpressive) scheme.onPrimaryContainer.copy(alpha = 0.10f) else white.copy(alpha = 0.05f),
                rail = if (isExpressive) scheme.onPrimaryContainer.copy(alpha = 0.28f) else white.copy(alpha = 0.28f),
                wire = if (isExpressive) scheme.onPrimaryContainer.copy(alpha = 0.30f) else white.copy(alpha = 0.24f),
                beam = Color.Transparent,
                isLightFlat = isExpressive,
            ),
            sceneSelected = LineSceneColors(
                road = if (isExpressive) scheme.onPrimary.copy(alpha = 0.14f) else white.copy(alpha = 0.08f),
                rail = if (isExpressive) scheme.onPrimary.copy(alpha = 0.42f) else white.copy(alpha = 0.42f),
                wire = if (isExpressive) scheme.onPrimary.copy(alpha = 0.42f) else white.copy(alpha = 0.34f),
                beam = if (isExpressive) scheme.onPrimary.copy(alpha = 0.20f) else Color(0xFFFFF1C2).copy(alpha = 0.50f),
                isLightFlat = isExpressive,
            ),
            vehicle = vehicle,
            stageNumberStyle = type.titleLarge.copy(fontWeight = FontWeight.Bold),
            mediumNumberStyle = type.titleLarge,
            compactNumberStyle = type.titleMedium,
            countStyle = type.labelSmall,
        )
    }
}

private fun LineTileStyle.dotColor(tile: LineTileUi, isSelected: Boolean): Color = when {
    tile.isScheduleOnly -> if (isSelected && isExpressive) dotLiveSelected else dotSchedule
    (tile.runningCount ?: 0) > 0 -> if (isSelected) dotLiveSelected else dotLive
    else -> if (isSelected && isExpressive) cardSubtitleSelected else dotNone
}

private fun Modifier.leadingDot(color: Color): Modifier = this
    .drawBehind {
        val radius = 3.dp.toPx()
        val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - radius else radius
        drawCircle(color = color, radius = radius, center = Offset(x, size.height * 0.5f))
    }
    .padding(start = 10.dp)

private fun Modifier.tileSurface(fill: Color, rim: BorderStroke?, shape: Shape): Modifier = this
    .background(fill, shape)
    .then(if (rim != null) Modifier.border(rim, shape) else Modifier)

/** Tap and long press of any tile, with the words a screen reader gives to the long press. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.tilePress(scale: Float, onLongClickLabel: String?, onLongClick: (() -> Unit)?, onClick: () -> Unit): Modifier =
    combinedClickable(
        interactionSource = null,
        indication = pressSquish(scale),
        role = Role.Button,
        onLongClickLabel = onLongClickLabel,
        onLongClick = onLongClick,
        onClick = onClick,
    )

/** The pop-up takes about this long to open. */
private const val ARRIVAL_DELAY_MILLIS = 340L

/** Under this the words of a card are cut: see LineTileMetroNarrowTest. */
internal val FavoriteLineCardMinWidth = 146.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FavoriteLineCard(
    tile: LineTileUi,
    isSelected: Boolean,
    isFavorite: Boolean,
    isEditing: Boolean,
    isBeingMoved: Boolean,
    orderNumber: Int?,
    style: LineTileStyle,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "line_tile_${tile.lineCode}",
) {
    // While ordering, the strong look goes to the line being moved: two highlighted cards would not say which one moves
    val isStrong = if (isEditing) isBeingMoved else isSelected
    val spoken = tile.spokenDescription
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    // Only the vehicle of the chosen line arrives, once per opening and after the pop-up has settled: several moving together
    // with the pop-up would be heavy, and would tell nothing. The others are drawn once and stay there.
    var hasArrived by rememberSaveable(tile.lineCode) { mutableStateOf(!isSelected) }
    val motion = remember(tile.lineCode) { LineVehicleMotion(startsAway = !hasArrived && !isReducedMotion) }
    LaunchedEffect(motion) {
        if (!hasArrived && !isReducedMotion) {
            delay(ARRIVAL_DELAY_MILLIS)
            hasArrived = true
            motion.rollIn()
        }
        hasArrived = true
    }
    LaunchedEffect(interaction, motion) {
        interaction.interactions.collectLatest { event ->
            val isDown = event is PressInteraction.Press
            motion.press.animateTo(if (isDown) 1f else 0f, spring(dampingRatio = if (isDown) 0.7f else 0.32f, stiffness = 420f))
        }
    }
    val isDown by interaction.collectIsPressedAsState()
    // Material answers with its corners, glass with the light under the finger
    val shape = if (style.isExpressive) rememberExpressivePressedShape(style.cardShape, isDown, isReducedMotion) else style.cardShape
    val hasStar = isEditing || !isFavorite
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = interaction,
                    indication = if (style.isExpressive) null else pressSquish(PressScale.ROW),
                    role = Role.Button,
                    onLongClickLabel = tr("Ordina le preferite", "Reorder favorites").takeIf { onLongClick != null },
                    onLongClick = onLongClick,
                    onClick = onClick,
                )
                .heightIn(min = 66.dp)
                .clip(shape)
                .background(if (isStrong) style.cardFillSelected else style.cardFill)
                .then(if (style.sheen != null) Modifier.background(style.sheen) else Modifier)
                .liquidGlassSpecularPress(interactionSource = interaction, tint = ToBusThemeTokens.primaryAccent, pressAlpha = 0.18f)
                .then((if (isStrong) style.cardRimSelected else style.cardRim)?.let { Modifier.border(it, shape) } ?: Modifier)
                .semantics { contentDescription = spoken }
                .selectedForAccessibility(isSelected, longList = true)
                .testTag(testTag),
        ) {
            // While editing the star needs the room, and what counts is which lines are here, not their vehicles
            if (!isEditing) {
                LineVehicleScene(
                    tile = tile,
                    isLit = isStrong,
                    palette = style.vehicle,
                    colors = if (isStrong) style.sceneSelected else style.scene,
                    motion = motion,
                    endInset = if (hasStar) 44.dp else 0.dp,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Row(modifier = Modifier.fillMaxWidth().align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
                ) {
                    // The vehicle says whether it is a bus or a tram: here only the name, as big as on its front
                    Text(
                        text = if (tile.category == LineCategory.METRO) "Metro" else tile.name,
                        style = style.stageNumberStyle,
                        color = if (isStrong) style.cardTitleSelected else style.cardTitle,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.shrinkToWidth(),
                    )
                    Text(
                        text = tile.runningLabel,
                        style = style.countStyle,
                        color = if (isStrong) style.cardSubtitleSelected else style.cardSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.leadingDot(style.dotColor(tile, isStrong)),
                    )
                }
                if (hasStar) {
                    FavoriteStarButton(
                        lineCode = tile.lineCode,
                        name = tile.name,
                        isFavorite = isFavorite,
                        tint = if (isStrong) style.starSelected else if (isFavorite) style.star else style.starOff,
                        onClick = onToggleFavorite,
                    )
                }
            }
        }
        if (isEditing && orderNumber != null) {
            Text(
                text = orderNumber.toString(),
                style = style.countStyle,
                color = if (style.isExpressive) MaterialTheme.colorScheme.onTertiaryContainer else ToBusThemeTokens.onPrimaryAccent,
                modifier = Modifier
                    .offset(x = (-3).dp, y = (-8).dp)
                    .background(
                        if (style.isExpressive) MaterialTheme.colorScheme.tertiaryContainer else ToBusThemeTokens.primaryAccent,
                        PillShape,
                    )
                    .padding(horizontal = 7.dp, vertical = 1.dp)
                    .testTag("favorite_order_badge_${tile.lineCode}"),
            )
        }
    }
}

@Composable
private fun FavoriteStarButton(lineCode: String, name: String, isFavorite: Boolean, tint: Color, onClick: () -> Unit) {
    val spoken = favoriteActionLabel(name, isFavorite)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(interactionSource = null, indication = pressSquish(PressScale.ICON), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = spoken }
            .testTag("favorite_line_toggle_$lineCode"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Rounded.Star else ToBusIcons.StarOutline,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun favoriteActionLabel(name: String, isFavorite: Boolean): String = if (isFavorite) {
    tr("Rimuovi linea $name dalle preferite", "Remove line $name from favorites")
} else {
    tr("Aggiungi linea $name alle preferite", "Add line $name to favorites")
}

/**
 * A line of the full list. With [isEditing] the whole tile adds it to the favourites or takes it away, because a star alone
 * would be too small to hit; the favourites are in the list too then, so that a tap is seen to fill its star.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LineTile(
    tile: LineTileUi,
    size: LineTileSize,
    isSelected: Boolean,
    isFavorite: Boolean,
    isEditing: Boolean,
    isResting: Boolean,
    style: LineTileStyle,
    onSelectLine: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isMedium = size == LineTileSize.MEDIUM
    val addLabel = favoriteActionLabel(tile.name, isFavorite)
    val spoken = if (isEditing) addLabel else tile.spokenDescription
    val isPicked = isEditing && isFavorite && !isSelected
    val numberColor = when {
        isSelected -> style.discTextSelected
        isPicked -> style.numberPicked
        isResting -> style.numberResting
        else -> style.number
    }
    Box(
        modifier = modifier
            .heightIn(min = if (isMedium) 52.dp else 48.dp)
            .combinedClickable(
                interactionSource = null,
                indication = pressSquish(PressScale.TILE),
                role = Role.Button,
                onLongClickLabel = addLabel,
                onLongClick = { onToggleFavorite(tile.lineCode) },
                onClick = { if (isEditing) onToggleFavorite(tile.lineCode) else onSelectLine(tile.lineCode) },
            )
            .background(
                when {
                    isSelected -> style.tileFillSelected
                    isPicked -> style.tileFillPicked
                    isResting -> style.tileFillResting
                    else -> style.tileFill
                },
                style.tileShape,
            )
            .then(
                when {
                    isSelected -> style.cardRimSelected
                    isPicked -> style.tileRimPicked
                    isResting -> null
                    else -> style.tileRim
                }?.let { Modifier.border(it, style.tileShape) } ?: Modifier,
            )
            .semantics { contentDescription = spoken }
            .selectedForAccessibility(isSelected, longList = true)
            // A favourite is on screen twice while editing: its card and this
            .testTag(if (isFavorite) "listed_favorite_${tile.lineCode}" else "line_tile_${tile.lineCode}"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LineTileIconGap),
        ) {
            if (tile.category == LineCategory.METRO) {
                Icon(
                    imageVector = tile.category.icon,
                    contentDescription = null,
                    tint = if (isSelected) style.discTextSelected else style.icon,
                    modifier = Modifier.size(LineTileIconSize),
                )
            }
            // No count under the number: a number below a number was not understood. It is written out on the favourites.
            Text(
                text = tile.buttonText,
                style = if (isMedium) style.mediumNumberStyle else style.compactNumberStyle,
                color = numberColor,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (isEditing) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Star else ToBusIcons.StarOutline,
                contentDescription = null,
                tint = if (isSelected) style.discTextSelected else if (isFavorite) style.starPicked else style.starOff,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 8.dp)
                    .size(if (isFavorite) 14.dp else 11.dp)
                    .testTag(if (isFavorite) "listed_favorite_star_${tile.lineCode}" else "favorite_line_toggle_${tile.lineCode}"),
            )
        }
    }
}

@Composable
internal fun LineTilesRow(
    row: LineTileRowUi,
    size: LineTileSize,
    selectedLine: String,
    favoriteCodes: Set<String>,
    isEditing: Boolean,
    isResting: Boolean,
    style: LineTileStyle,
    onSelectLine: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    Layout(
        content = {
            row.tiles.forEach { tile ->
                LineTile(
                    tile = tile,
                    size = size,
                    isSelected = tile.lineCode.equals(selectedLine, ignoreCase = true),
                    isFavorite = tile.lineCode.uppercase() in favoriteCodes,
                    isEditing = isEditing,
                    isResting = isResting,
                    style = style,
                    onSelectLine = onSelectLine,
                    onToggleFavorite = onToggleFavorite,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val gap = LineTileGap.roundToPx()
        val placeables = measurables.mapIndexed { index, measurable -> measurable.measure(Constraints.fixedWidth(row.widths[index])) }
        layout(constraints.maxWidth, placeables.maxOfOrNull { it.height } ?: 0) {
            var x = 0
            for (placeable in placeables) {
                placeable.placeRelative(x, 0)
                x += placeable.width + gap
            }
        }
    }
}

internal val LineTileGap = 8.dp

/** Heading of a group. The favourites have the star; [trailing] is the legend of the dots, or the edit button. */
@Composable
internal fun LineGroupHeader(
    title: String,
    icon: ImageVector,
    detail: String?,
    isFavorites: Boolean,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    isFavorites -> ToBusThemeTokens.primaryAccent
                    isExpressive -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> TextSubtitle
                },
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(start = 8.dp),
            )
            if (detail != null) {
                Text(
                    text = detail,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextTertiary,
                    modifier = Modifier.padding(start = 7.dp),
                )
            }
        }
        trailing()
    }
}

/**
 * How many lines of a group are running. [isRest] when others of the same kind are above, among the favourites.
 * Nothing when the city counts are missing: with GTT's feed down it said "1 line running" for the trams (30/12), only the open one.
 */
internal fun runningLinesLabel(count: Int, isRest: Boolean, areCountsUnavailable: Boolean = false): String? = when {
    count <= 0 || areCountsUnavailable -> null
    count == 1 && isRest -> tr("un'altra linea in servizio", "one more line running")
    count == 1 -> tr("1 linea in servizio", "1 line running")
    isRest -> tr("altre $count linee in servizio", "$count more lines running")
    else -> tr("$count linee in servizio", "$count lines running")
}

/**
 * The visible way to add the first favourite: before it there was only the long press, which nobody could guess. From then on
 * [EditLinesButton] adds, moves and removes.
 */
@Composable
internal fun AddFavoriteLineButton(style: LineTileStyle, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(interactionSource = null, indication = pressSquish(PressScale.ROW), role = Role.Button, onClick = onClick)
            .background(style.tileFillResting, style.cardShape)
            .then(style.tileRim?.let { Modifier.border(it, style.cardShape) } ?: Modifier)
            .testTag("add_favorite_line_button")
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(imageVector = ToBusIcons.StarOutline, contentDescription = null, tint = style.star, modifier = Modifier.size(20.dp))
        Text(text = tr("Aggiungi linea", "Add a line"), style = MaterialTheme.typography.labelLarge, color = style.number)
    }
}

/** "Modifica" / "Fine": shows the stars on every line and lets the favourites be moved. */
@Composable
internal fun EditLinesButton(isEditing: Boolean, onClick: () -> Unit) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val scheme = MaterialTheme.colorScheme
    val fill = when {
        isEditing -> ToBusThemeTokens.primaryAccent
        isExpressive -> scheme.surfaceContainerHighest
        else -> Color.White.copy(alpha = 0.08f)
    }
    val content = when {
        isEditing -> ToBusThemeTokens.onPrimaryAccent
        isExpressive -> scheme.onSurfaceVariant
        else -> TextSubtitle
    }
    // The touch area is the 48 dp of the outer box, the visible chip is smaller
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(interactionSource = null, indication = pressSquish(PressScale.TILE), role = Role.Button, onClick = onClick)
            .testTag(if (isEditing) "done_reorder_favorites_button" else "edit_lines_button"),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            text = if (isEditing) tr("Fine", "Done") else tr("Modifica", "Edit"),
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
            modifier = Modifier
                .background(fill, PillShape)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

/**
 * Fixed under the search field, so that "Fine" and what a tap does are in sight however far the list is scrolled. Says also why a
 * line was not added ([refusedLineCode]), even when it was tried with a long press outside the editing, or a stop ([refusedStopName]).
 */
@Composable
internal fun FavoriteEditingBar(
    isEditing: Boolean,
    refusedLineCode: String?,
    isReducedMotion: Boolean,
    onDone: () -> Unit,
    refusedStopName: String? = null,
) {
    val limit = ToBusPreferences.MAX_FAVORITE_LINES
    val message = if (refusedLineCode != null) {
        val name = lineDisplayName(refusedLineCode)
        tr(
            "Hai già $limit linee, il massimo. Per aggiungere la $name togline una.",
            "You already have $limit lines, the maximum. Remove one to add $name.",
        )
    } else if (refusedStopName != null) {
        val stopLimit = ToBusPreferences.MAX_FAVORITES
        tr(
            "Hai già $stopLimit fermate preferite, il massimo. Per aggiungere $refusedStopName togline una.",
            "You already have $stopLimit favorite stops, the maximum. Remove one to add $refusedStopName.",
        )
    } else {
        tr("Tocca le linee da tenere in cima", "Tap the lines to keep at the top")
    }
    val isVisible = isEditing || refusedLineCode != null || refusedStopName != null
    // Keeps its words and its button while it closes
    var shownMessage by remember { mutableStateOf(message) }
    var hasDone by remember { mutableStateOf(isEditing) }
    if (isVisible) {
        shownMessage = message
        hasDone = isEditing
    }
    AnimatedVisibility(
        visible = isVisible,
        enter = if (isReducedMotion) EnterTransition.None else expandVertically() + fadeIn(),
        exit = if (isReducedMotion) ExitTransition.None else shrinkVertically() + fadeOut(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .heightIn(min = 48.dp)
                .background(ToBusThemeTokens.primaryAccent.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                .padding(start = 16.dp, end = if (hasDone) 10.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = shownMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("favorite_editing_message"),
            )
            if (hasDone) EditLinesButton(isEditing = true, onClick = onDone)
        }
    }
}

/** One quiet line that explains a gesture, in the place where its result will appear. */
@Composable
internal fun LinesHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = TextSubtitle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 25.dp, end = 8.dp, bottom = 2.dp),
    )
}

/** Follows a line that is not in the list, by the code just typed. */
@Composable
internal fun TrackTypedLineButton(lineCode: String, isProminent: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val name = lineDisplayName(lineCode)
    val content = when {
        isProminent -> ToBusThemeTokens.onPrimaryAccent
        isExpressive -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> TextSubtitle
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(interactionSource = null, indication = pressSquish(PressScale.ROW), role = Role.Button, onClick = onClick)
            .then(if (isProminent) Modifier.background(ToBusThemeTokens.primaryAccent, PillShape) else Modifier)
            .testTag("select_custom_line_button")
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            imageVector = ToBusIcons.vehicleForLine(lineCode),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = if (isProminent) {
                tr("Segui la linea $name", "Track line $name")
            } else {
                tr("Non è qui? Segui la linea $name", "Not here? Track line $name")
            },
            style = MaterialTheme.typography.labelLarge,
            color = content,
        )
    }
}

/** Draws the content smaller when it is wider than its place, keeping its left edge. */
private fun Modifier.shrinkToWidth(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val width = placeable.width.coerceAtMost(constraints.maxWidth)
    val scale = if (placeable.width > width) width.toFloat() / placeable.width else 1f
    layout(width, placeable.height) {
        if (scale == 1f) {
            placeable.placeRelative(0, 0)
        } else {
            val isRtl = layoutDirection == LayoutDirection.Rtl
            placeable.placeRelativeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0.5f)
            }
        }
    }
}
