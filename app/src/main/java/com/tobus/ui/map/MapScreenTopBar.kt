package com.tobus.ui.map

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.model.servicealerts.highestAlertCategory
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.realGlass
import com.tobus.ui.illustration.InteractiveVehicleBadge
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.update.UpdateAvailableBanner

internal data class AlertsBellUiState(
    val lineAlertCategory: ServiceAlertCategory?,
    val unreadLineAlertCount: Int,
    val unreadGeneralAlertCount: Int,
    val badgeCount: Int,
    val isLineAlertBadge: Boolean,
)

/**
 * Resolves the top-bar GTT alerts bell visual state:
 * - Numeric badge reflects strictly UNREAD alerts (disappears once the user opens the Alerts sheet).
 * - Without notices on the selected line it counts those on the favourites and on the whole network. Those on other lines
 *   stay in the sheet: they turned "1" into "9+" on every change of line.
 * - [lineAlertCategory] remains active whenever alerts affect the selected line so the bell stays
 *   colored even after the user has read them.
 */
internal fun computeAlertsBellUiState(
    lineAlerts: List<ServiceAlertInfo>,
    allAlerts: List<ServiceAlertInfo>,
    readAlertFingerprints: Set<String>,
    favoriteLines: List<String>,
): AlertsBellUiState {
    fun isUnread(alert: ServiceAlertInfo): Boolean {
        if (readAlertFingerprints.isEmpty()) return true
        val fps = FavoriteAlertNotifier.computeAlertFingerprints(alert)
        return fps.none { it in readAlertFingerprints }
    }
    val lineAlertCategory = lineAlerts.highestAlertCategory()
    val unreadLine = lineAlerts.count(::isUnread)
    val favorites = favoriteLines.map { it.trim() }.filter { it.isNotEmpty() }
    val unreadGeneral = allAlerts.count { alert ->
        isUnread(alert) &&
            (ServiceAlertOrganizer.isNetworkWide(alert) || favorites.any { ServiceAlertOrganizer.matchesLine(alert, it) })
    }
    val badgeCount = when {
        unreadLine > 0 -> unreadLine
        unreadGeneral > 0 -> unreadGeneral
        else -> 0
    }
    return AlertsBellUiState(
        lineAlertCategory = lineAlertCategory,
        unreadLineAlertCount = unreadLine,
        unreadGeneralAlertCount = unreadGeneral,
        badgeCount = badgeCount,
        isLineAlertBadge = unreadLine > 0,
    )
}

@Composable
internal fun MapScreenTopBar(
    uiState: ToBusUiState,
    isForegroundActive: Boolean,
    isLightBasemap: Boolean,
    isWideScreen: Boolean = false,
    isInspectingCard: Boolean = false,
    activeReliableCount: Int,
    depotCount: Int,
    offRouteCount: Int,
    staleOrStuckCount: Int,
    directionTermini: Map<Int, String>,
    focusedDirectionFilter: Int?,
    onCycleDirectionFilter: () -> Unit,
    onOpenLinePicker: () -> Unit,
    onOpenStopSearch: () -> Unit = {},
    /** Vehicles and stops can be tapped: said once, to who has just finished the introduction. */
    showMapHint: Boolean = false,
    onDismissMapHint: () -> Unit = {},
    /** From the debug menu: how many services answer, instead of the plain words. */
    showSourceCount: Boolean = false,
    onSelectLine: (String) -> Unit = {},
    onOpenAlertsDialog: () -> Unit,
    onUserLocationTap: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    onOpenUpdateDialog: () -> Unit = {},
    onDismissUpdateBanner: () -> Unit = {},
    topToastSlot: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val fleetSummary = remember(activeReliableCount, depotCount, offRouteCount, staleOrStuckCount) {
        LineFleetSummary(
            activeReliableCount = activeReliableCount,
            depotCount = depotCount,
            offRouteCount = offRouteCount,
            staleOrStuckCount = staleOrStuckCount,
        )
    }
    val hasTwoDirections = directionTermini.size >= 2 && uiState.settings.showRouteLine
    val showInspectorLineBadge = !isWideScreen && isInspectingCard && uiState.settings.hasSelectedLine

    val actionButtons: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Glowing Glass GTT Alerts Button (optional via Settings)
            if (uiState.settings.showServiceAlerts) {
                val bellState = remember(uiState.lineAlerts, uiState.allAlerts, uiState.readAlertFingerprints, uiState.favoriteLines) {
                    computeAlertsBellUiState(
                        lineAlerts = uiState.lineAlerts,
                        allAlerts = uiState.allAlerts,
                        readAlertFingerprints = uiState.readAlertFingerprints,
                        favoriteLines = uiState.favoriteLines,
                    )
                }
                GttAlertsGlassButton(
                    lineAlertCategory = bellState.lineAlertCategory,
                    hasUnreadGeneralAlerts = bellState.unreadGeneralAlertCount > 0,
                    badgeCount = bellState.badgeCount,
                    isLineAlertBadge = bellState.isLineAlertBadge,
                    isLightBasemap = isLightBasemap,
                    onClick = onOpenAlertsDialog,
                )
            }

            // No refresh button: the vehicles update by themselves, and "Riprova" appears when the data do not arrive
            if (isWideScreen) {
                UserLocationGlassButton(
                    isEnabled = uiState.isUserLocationEnabled,
                    isLocating = uiState.isLocatingUser && isForegroundActive,
                    isLightBasemap = isLightBasemap,
                    onClick = onUserLocationTap,
                )
            } else {
                MapSettingsGlassButton(isLightBasemap = isLightBasemap, onClick = onOpenSettings)
            }
        }
    }

    val chipRow: @Composable (
        showStopSearchChip: Boolean,
        includeControls: Boolean,
        includeFavoriteStops: Boolean,
        contentPadding: PaddingValues,
        enableTrailingFade: Boolean,
        rowModifier: Modifier,
    ) -> Unit = { showStopSearchChip, includeControls, includeFavoriteStops, contentPadding, enableTrailingFade, rowModifier ->
        val chipBarListState = rememberLazyListState()
        // When route patterns finish loading or the inspector line badge appears at index 0,
        // keep scroll anchored at index 0 unless the user intentionally scrolled right.
        LaunchedEffect(includeControls, showInspectorLineBadge, hasTwoDirections, uiState.settings.selectedLine) {
            if (includeControls &&
                (showInspectorLineBadge || hasTwoDirections) &&
                chipBarListState.firstVisibleItemIndex <= 1 &&
                chipBarListState.firstVisibleItemScrollOffset == 0
            ) {
                chipBarListState.scrollToItem(0)
                androidx.compose.runtime.withFrameNanos {}
                if (chipBarListState.firstVisibleItemIndex == 1 &&
                    chipBarListState.firstVisibleItemScrollOffset == 0
                ) {
                    chipBarListState.scrollToItem(0)
                }
            }
        }
        val isExpressiveChips = ToBusThemeTokens.isExpressive
        val isChipsReducedMotion = LocalToBusReducedMotion.current
        val chipColorScheme = MaterialTheme.colorScheme
        val neutralPillRim = remember {
            liquidGlassRimBrush(topAlpha = 0.46f, midAlpha = 0.14f, bottomAlpha = 0.24f)
        }
        val neutralPillFillBrush = remember {
            Brush.verticalGradient(listOf(Color(0x16FFFFFF), Color.Transparent))
        }
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val canScrollForward by remember(chipBarListState, enableTrailingFade) {
            derivedStateOf { enableTrailingFade && chipBarListState.canScrollForward }
        }
        val fadeModifier = if (canScrollForward) {
            Modifier
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithCache {
                    val fadePx = 22.dp.toPx()
                    val brush = if (isRtl) {
                        Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startX = 0f,
                            endX = fadePx,
                        )
                    } else {
                        Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startX = (size.width - fadePx).coerceAtLeast(0f),
                            endX = size.width,
                        )
                    }
                    onDrawWithContent {
                        drawContent()
                        if (size.width > fadePx) {
                            drawRect(
                                brush = brush,
                                topLeft = if (isRtl) Offset.Zero else Offset(size.width - fadePx, 0f),
                                size = Size(fadePx, size.height),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                }
        } else {
            Modifier
        }
        LazyRow(
            state = chipBarListState,
            modifier = rowModifier
                .then(fadeModifier)
                .then(if (includeFavoriteStops) Modifier.testTag("favorite_stops_bar") else Modifier),
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (includeControls && showInspectorLineBadge) {
                item(key = "inspector_active_line_badge") {
                    InspectorActiveLineBadge(
                        lineCode = uiState.settings.selectedLine,
                        isLightBasemap = isLightBasemap,
                        onClick = onOpenLinePicker,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (includeControls && showStopSearchChip) {
                item(key = "stop_search_chip") {
                    StopSearchChip(isLightBasemap = isLightBasemap, rim = neutralPillRim, fill = neutralPillFillBrush, onClick = onOpenStopSearch)
                }
            }
            if (includeControls && hasTwoDirections) {
                item(key = "direction_filter_chip") {
                    val palettePrimary = Color(uiState.settings.routeColorPalette.primaryArgb)
                    val paletteSecondary = Color(uiState.settings.routeColorPalette.secondaryArgb)
                    val dir0Name = directionTermini[0] ?: tr("Andata", "Outbound")
                    val dir1Name = directionTermini[1] ?: tr("Ritorno", "Inbound")
                    // The dots match the line drawn on the map; the texts keep the tone readable on the pill
                    val outboundDot = Color(uiState.settings.routeColorPalette.lineArgb(0, isDarkBasemap = !isLightBasemap))
                    val inboundDot = Color(uiState.settings.routeColorPalette.lineArgb(1, isDarkBasemap = !isLightBasemap))
                    val activeAccent = when (focusedDirectionFilter) {
                        0 -> palettePrimary
                        1 -> if (uiState.settings.colorByDirection) paletteSecondary else palettePrimary
                        else -> TextPrimary
                    }
                    val isFiltered = focusedDirectionFilter != null
                    val dirInteraction = remember { MutableInteractionSource() }
                    val chipShape = if (isExpressiveChips) {
                        val expressiveDirCorner by animateDpAsState(
                            targetValue = if (isFiltered) 11.dp else 20.dp,
                            animationSpec = if (isChipsReducedMotion) snap() else expressiveFastSpatial(),
                            label = "exp_dir_chip_corner",
                        )
                        RoundedCornerShape(expressiveDirCorner)
                    } else {
                        RoundedCornerShape(999.dp)
                    }
                    val expressiveDirChrome = if (isExpressiveChips) {
                        expressiveMapControlChrome(
                            tone = if (isFiltered) {
                                ExpressiveMapChromeTone.TERTIARY_TONAL
                            } else {
                                ExpressiveMapChromeTone.NEUTRAL
                            },
                            isLightBasemap = isLightBasemap,
                            shadowElevationOverride = 7.dp,
                        )
                    } else {
                        null
                    }
                    val pillBaseFill = if (expressiveDirChrome != null) {
                        expressiveDirChrome.containerColor
                    } else {
                        val animatedGlassFill by animateColorAsState(
                            targetValue = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill,
                            animationSpec = liquidGlassEffectsSpec(),
                            label = "glass_dir_chip_fill",
                        )
                        animatedGlassFill
                    }
                    val dirBorderStroke = if (expressiveDirChrome != null) {
                        BorderStroke(expressiveDirChrome.borderWidth, expressiveDirChrome.borderColor)
                    } else {
                        val dirBorderBrush = remember(isFiltered, activeAccent) {
                            if (isFiltered) {
                                liquidGlassTintedRimBrush(
                                    accent = activeAccent,
                                    topWhiteAlpha = 0.64f,
                                    midAccentAlpha = 0.42f,
                                    bottomAccentAlpha = 0.76f,
                                )
                            } else {
                                neutralPillRim
                            }
                        }
                        BorderStroke(
                            width = if (isFiltered) 1.3.dp else 1.dp,
                            brush = dirBorderBrush,
                        )
                    }
                    val dirFillModifier = if (isExpressiveChips) {
                        Modifier
                    } else {
                        val dirFillBrush = remember(isFiltered, activeAccent) {
                            if (isFiltered) {
                                Brush.verticalGradient(
                                    listOf(activeAccent.copy(alpha = 0.24f), activeAccent.copy(alpha = 0.06f)),
                                )
                            } else {
                                neutralPillFillBrush
                            }
                        }
                        Modifier
                            .then(if (isRealGlass()) Modifier.realGlass({ 99.dp }) else Modifier)
                            .background(dirFillBrush)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(
                                interactionSource = dirInteraction,
                                tint = if (isFiltered) activeAccent else Color.White,
                            )
                    }
                    Surface(
                        modifier = Modifier
                            .animateItem()
                            .height(if (isExpressiveChips) 36.dp else 32.dp)
                            .glassInteractive(
                                interactionSource = dirInteraction,
                                hapticKind = LightHapticKind.TAP_SOFT,
                            ) {
                                onCycleDirectionFilter()
                            }
                            .testTag("direction_focus_chip"),
                        shape = chipShape,
                        color = if (isRealGlass()) Color.Transparent else pillBaseFill,
                        shadowElevation = expressiveDirChrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
                        border = if (isRealGlass() && !isFiltered) null else dirBorderStroke,
                    ) {
                        Box(
                            modifier = dirFillModifier,
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedContent(
                                targetState = focusedDirectionFilter,
                                transitionSpec = {
                                    if (isChipsReducedMotion) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        (fadeIn(tween(150)) + slideInVertically(tween(170)) { -it / 4 })
                                            .togetherWith(fadeOut(tween(100)))
                                            .using(SizeTransform(clip = false))
                                    }
                                },
                                label = "direction_chip_transition",
                            ) { dirFilter ->
                                Row(
                                    modifier = Modifier.padding(horizontal = if (isExpressiveChips) 12.dp else 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val lightDotBorder = if (isExpressiveChips && !ToBusThemeTokens.isDarkSurface) {
                                        Modifier.border(0.75.dp, chipColorScheme.outline.copy(alpha = 0.55f), CircleShape)
                                    } else {
                                        Modifier
                                    }
                                    if (dirFilter == null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(if (isExpressiveChips) 7.5.dp else 7.dp)
                                                    .background(outboundDot, CircleShape)
                                                    .then(lightDotBorder),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(if (isExpressiveChips) 7.5.dp else 7.dp)
                                                    .background(
                                                        color = if (uiState.settings.colorByDirection) {
                                                            inboundDot
                                                        } else {
                                                            outboundDot
                                                        },
                                                        shape = CircleShape,
                                                    )
                                                    .then(lightDotBorder),
                                            )
                                        }
                                        Text(
                                            text = tr("2 direzioni", "2 directions"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isExpressiveChips) chipColorScheme.onSurface else TextPrimary,
                                            maxLines = 1,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(if (isExpressiveChips) 8.dp else 7.dp)
                                                .background(activeAccent, CircleShape)
                                                .then(lightDotBorder),
                                        )
                                        Text(
                                            text = "→ ${if (dirFilter == 0) dir0Name else dir1Name}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isExpressiveChips) chipColorScheme.onTertiaryContainer else activeAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 280.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (includeFavoriteStops) {
                items(uiState.favoriteStops, key = { it.stopId }) { fav ->
                val favPrimary = ToBusThemeTokens.primaryAccent
                val isSelectedFav = uiState.selectedStop?.stopId.equals(fav.stopId, ignoreCase = true)
                val favInteraction = remember { MutableInteractionSource() }
                val favLabel = remember(fav.name) { shortTurinPlaceName(fav.name) }
                val favShape = if (isExpressiveChips) {
                    val expressiveFavCorner by animateDpAsState(
                        targetValue = if (isSelectedFav) 11.dp else 20.dp,
                        animationSpec = if (isChipsReducedMotion) snap() else expressiveFastSpatial(),
                        label = "exp_fav_chip_corner_${fav.stopId}",
                    )
                    RoundedCornerShape(expressiveFavCorner)
                } else {
                    RoundedCornerShape(999.dp)
                }
                val expressiveFavChrome = if (isExpressiveChips) {
                    expressiveMapControlChrome(
                        tone = if (isSelectedFav) {
                            ExpressiveMapChromeTone.PRIMARY_SOLID
                        } else {
                            ExpressiveMapChromeTone.NEUTRAL
                        },
                        isLightBasemap = isLightBasemap,
                        shadowElevationOverride = if (isSelectedFav) 8.dp else 7.dp,
                    )
                } else {
                    null
                }
                val favBorderStroke = if (expressiveFavChrome != null) {
                    BorderStroke(expressiveFavChrome.borderWidth, expressiveFavChrome.borderColor)
                } else {
                    val favBorderBrush = remember(isSelectedFav, favPrimary) {
                        if (isSelectedFav) {
                            liquidGlassTintedRimBrush(
                                accent = favPrimary,
                                topWhiteAlpha = 0.66f,
                                midAccentAlpha = 0.44f,
                                bottomAccentAlpha = 0.78f,
                            )
                        } else {
                            neutralPillRim
                        }
                    }
                    BorderStroke(
                        width = if (isSelectedFav) 1.25.dp else 1.dp,
                        brush = favBorderBrush,
                    )
                }
                val favFillModifier = if (isExpressiveChips) {
                    Modifier
                } else {
                    val favFillBrush = remember(isSelectedFav, favPrimary) {
                        if (isSelectedFav) {
                            Brush.verticalGradient(
                                listOf(favPrimary.copy(alpha = 0.26f), favPrimary.copy(alpha = 0.06f)),
                            )
                        } else {
                            neutralPillFillBrush
                        }
                    }
                    Modifier
                        .then(if (isRealGlass()) Modifier.realGlass({ 99.dp }) else Modifier)
                        .background(favFillBrush)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                        .liquidGlassSpecularPress(
                            interactionSource = favInteraction,
                            tint = if (isSelectedFav) favPrimary else Color.White,
                        )
                }
                val favBaseFill = if (expressiveFavChrome != null) {
                    expressiveFavChrome.containerColor
                } else {
                    val animatedGlassFavFill by animateColorAsState(
                        targetValue = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill,
                        animationSpec = liquidGlassEffectsSpec(),
                        label = "glass_fav_chip_fill_${fav.stopId}",
                    )
                    animatedGlassFavFill
                }
                Surface(
                    modifier = Modifier
                        .animateItem()
                        .height(if (isExpressiveChips) 36.dp else 32.dp)
                        .glassInteractive(
                            interactionSource = favInteraction,
                            hapticKind = LightHapticKind.SWITCH_STOP,
                        ) { onOpenFavoriteStop(fav) }
                        .testTag("favorite_stop_chip_${fav.stopId}"),
                    shape = favShape,
                    color = if (isRealGlass()) Color.Transparent else favBaseFill,
                    shadowElevation = expressiveFavChrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
                    border = if (isRealGlass() && !isSelectedFav) null else favBorderStroke,
                ) {
                    Box(
                        modifier = favFillModifier,
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (isExpressiveChips) 11.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = if (isExpressiveChips && isSelectedFav) chipColorScheme.onPrimary else favPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = favLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isExpressiveChips && isSelectedFav) chipColorScheme.onPrimary else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 128.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .background(
                                        color = if (isExpressiveChips) {
                                            if (isSelectedFav) chipColorScheme.onPrimary.copy(alpha = 0.22f) else chipColorScheme.secondaryContainer
                                        } else {
                                            favPrimary.copy(alpha = 0.20f)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = lineDisplayName(fav.lineCode),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isExpressiveChips) {
                                        if (isSelectedFav) chipColorScheme.onPrimary else chipColorScheme.onSecondaryContainer
                                    } else {
                                        favPrimary
                                    },
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }

Column(
    modifier = modifier
        .fillMaxWidth()
        .statusBarsPadding()
        // Keep top-bar controls clear of side camera cutouts and 3-button nav bars in landscape.
        .windowInsetsPadding(
            WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
        )
        .padding(vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    if (isWideScreen) {
        // Tablet / Open Foldable: preserve wide-screen two-row header (line pill + actions, then stop search + chips)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MapLineSelectorPill(
                uiState = uiState,
                fleetSummary = fleetSummary,
                isLightBasemap = isLightBasemap,
                showSourceCount = showSourceCount,
                visibleOutage = uiState.gttDataOutage?.takeUnless { uiState.isGttOutageDismissed },
                onOpenLinePicker = onOpenLinePicker,
                onSelectLine = onSelectLine,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(8.dp))
            actionButtons()
        }
        chipRow(true, true, true, PaddingValues(horizontal = 16.dp), false, Modifier.fillMaxWidth())
    } else {
        // Smartphone Compact: Row 1 keeps direction + inspector line badge clean beside the 3 action buttons.
        // Row 2 appears ONLY when favorite stops exist, giving them the full screen width with zero crowding.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The margin is inside the list: it cuts at its edge, and a pressed pill grows past it
            chipRow(false, true, false, PaddingValues(start = 16.dp, end = 6.dp), true, Modifier.weight(1f))
            actionButtons()
        }
        if (uiState.favoriteStops.isNotEmpty()) {
            chipRow(false, false, true, PaddingValues(horizontal = 16.dp), false, Modifier.fillMaxWidth())
        }
    }

    val pendingUpdate = uiState.availableUpdate
    val showUpdateBanner = pendingUpdate != null &&
        !showMapHint &&
        !uiState.isUpdateDialogOpen &&
        uiState.selectedVehicle == null &&
        uiState.selectedStop == null
    val isBannerReducedMotion = LocalToBusReducedMotion.current
    AnimatedVisibility(
        visible = showMapHint,
        // The first thing a new user meets on the map: it comes down on a spring, like the cards
        enter = if (isBannerReducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(tween(160)) +
                slideInVertically(spring(dampingRatio = 0.62f, stiffness = 320f)) { -it / 2 } +
                scaleIn(spring(dampingRatio = 0.62f, stiffness = 320f), initialScale = 0.90f, transformOrigin = TransformOrigin(0.5f, 0f))
        },
        exit = if (isBannerReducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 2 } +
                scaleOut(tween(180), targetScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            MapHintBanner(
                isTram = isTurinTramLine(uiState.settings.selectedLine),
                isLightBasemap = isLightBasemap,
                onDismiss = onDismissMapHint,
                modifier = Modifier.widthIn(max = 460.dp),
            )
        }
    }
    AnimatedVisibility(
        visible = showUpdateBanner,
        enter = if (isBannerReducedMotion) EnterTransition.None else fadeIn(tween(220)) + slideInVertically(tween(240)) { -it / 2 },
        exit = if (isBannerReducedMotion) ExitTransition.None else fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 2 },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        if (pendingUpdate != null) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                UpdateAvailableBanner(
                    update = pendingUpdate,
                    isLightBasemap = isLightBasemap,
                    onOpenDialog = onOpenUpdateDialog,
                    onDismiss = onDismissUpdateBanner,
                    modifier = Modifier.widthIn(max = 460.dp),
                )
            }
        }
    }

    if (topToastSlot != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            topToastSlot()
        }
    }
}
}

/**
 * Subtle active-line context badge shown at top-left on compact phones ONLY while a Stop/Bus
 * inspector card has expanded over the bottom line pill, so multi-line stops never lose context.
 */
@Composable
private fun InspectorActiveLineBadge(
    lineCode: String,
    isLightBasemap: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val displayCode = remember(lineCode) { lineDisplayName(lineCode) }
    val interaction = remember { MutableInteractionSource() }
    val description = tr(
        "Linea attiva $displayCode, tocca per cambiare",
        "Active line $displayCode, tap to change",
    )

    if (isExpressive) {
        val chrome = expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_SOLID,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 7.dp,
        )
        Surface(
            modifier = modifier
                .height(36.dp)
                .defaultMinSize(minWidth = 40.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = description
                }
                .glassInteractive(
                    interactionSource = interaction,
                    hapticKind = LightHapticKind.SHEET_OPEN,
                    onClick = onClick,
                )
                .testTag("inspector_active_line_badge"),
            shape = RoundedCornerShape(18.dp),
            color = chrome.containerColor,
            shadowElevation = chrome.shadowElevation,
            border = BorderStroke(chrome.borderWidth, chrome.borderColor),
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = displayCode,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        return
    }

    val rim = remember(primaryAccent) {
        liquidGlassTintedRimBrush(
            accent = primaryAccent,
            topWhiteAlpha = 0.64f,
            midAccentAlpha = 0.42f,
            bottomAccentAlpha = 0.72f,
        )
    }
    Surface(
        modifier = modifier
            .height(32.dp)
            .defaultMinSize(minWidth = 38.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
            }
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = LightHapticKind.SHEET_OPEN,
                onClick = onClick,
            )
            .testTag("inspector_active_line_badge"),
        shape = RoundedCornerShape(999.dp),
        color = primaryAccent,
        shadowElevation = LiquidGlassElevation.MapChip,
        border = BorderStroke(1.dp, rim),
    ) {
        Box(
            modifier = Modifier
                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                .liquidGlassSpecularPress(interactionSource = interaction, tint = Color.White)
                .padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = displayCode,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = onPrimaryAccent,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** The search of stops had no sign of its own on the map: it was one more tab behind the name of the line. */
@Composable
private fun StopSearchChip(isLightBasemap: Boolean, rim: Brush, fill: Brush, onClick: () -> Unit) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val interaction = remember { MutableInteractionSource() }
    val chrome = if (isExpressive) {
        expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.NEUTRAL,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 7.dp,
        )
    } else {
        null
    }
    val ink = if (isExpressive) MaterialTheme.colorScheme.onSurface else TextPrimary
    Surface(
        modifier = Modifier
            .height(if (isExpressive) 36.dp else 32.dp)
            .glassInteractive(interactionSource = interaction, hapticKind = null, onClick = onClick)
            .testTag("stop_search_chip"),
        shape = RoundedCornerShape(if (isExpressive) 20.dp else 999.dp),
        color = when {
            isRealGlass() -> Color.Transparent
            chrome != null -> chrome.containerColor
            isLightBasemap -> OverlayPillLightMapFill
            else -> OverlayPillFill
        },
        shadowElevation = chrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
        border = when {
            chrome != null -> BorderStroke(chrome.borderWidth, chrome.borderColor)
            isRealGlass() -> null
            else -> BorderStroke(1.dp, rim)
        },
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .then(if (isRealGlass()) Modifier.realGlass({ 99.dp }) else Modifier)
                            .background(fill)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(interactionSource = interaction, tint = Color.White)
                    },
                )
                .padding(horizontal = if (isExpressive) 12.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = ink, modifier = Modifier.size(15.dp))
            Text(
                text = tr("Cerca fermata", "Find a stop"),
                style = MaterialTheme.typography.labelSmall,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

/** Stays until the first vehicle or stop is opened, or until it is closed: then it never comes back. */
@Composable
private fun MapHintBanner(isTram: Boolean, isLightBasemap: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val chrome = if (isExpressive) {
        expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_TONAL,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 8.dp,
        )
    } else {
        null
    }
    val ink = if (isExpressive) colorScheme.onPrimaryContainer else TextPrimary
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier.testTag("map_hint_banner"),
        shape = RoundedCornerShape(24.dp),
        color = when {
            chrome != null -> chrome.containerColor
            isRealGlass() -> Color.Transparent
            isLightBasemap -> OverlayPillLightMapFill
            else -> Color(0xEB111622)
        },
        shadowElevation = chrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
        border = if (chrome != null) {
            BorderStroke(chrome.borderWidth, chrome.borderColor)
        } else {
            BorderStroke(1.dp, liquidGlassTintedRimBrush(ToBusThemeTokens.primaryAccent))
        },
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .then(if (isRealGlass()) Modifier.realGlass({ 24.dp }) else Modifier)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                    },
                )
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The same vehicle the card will show once one is tapped: the hint already shows what it speaks of
            InteractiveVehicleBadge(
                isTram = isTram,
                badgeAccent = ToBusThemeTokens.primaryAccent,
                isMoving = true,
                speedKmh = null,
                isAtTerminus = false,
                isInDepot = false,
                hasWarning = false,
                isCrowded = false,
                vehicleKey = "map_hint",
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = tr(
                    "Tocca un mezzo per seguirlo. Da vicino, tocca una fermata per gli arrivi.",
                    "Tap a vehicle to follow it. Zoom in and tap a stop to see its arrivals.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = ink,
                modifier = Modifier.weight(1f, fill = false),
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .glassInteractive(interactionSource = interaction, hapticKind = LightHapticKind.TAP_SOFT, onClick = onDismiss)
                    .testTag("map_hint_dismiss"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi suggerimento", "Dismiss hint"),
                    tint = ink,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
