package com.tobus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.highestAlertCategory
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.ui.glass.HeroEntranceText
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.MapOverlayGlassPill
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun MapScreenTopBar(
    uiState: ToBusUiState,
    pollProgressFlow: StateFlow<Float>,
    isForegroundActive: Boolean,
    isLightBasemap: Boolean,
    activeReliableCount: Int,
    depotCount: Int,
    offRouteCount: Int,
    staleOrStuckCount: Int,
    directionTermini: Map<Int, String>,
    focusedDirectionFilter: Int?,
    onCycleDirectionFilter: () -> Unit,
    onOpenLinePicker: () -> Unit,
    onOpenAlertsDialog: () -> Unit,
    onUserLocationTap: () -> Unit,
    onRefresh: () -> Unit,
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    topToastSlot: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
Column(
    modifier = modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // High-contrast Liquid Glass Line Selector Pill
        MapOverlayGlassPill(
            onClick = onOpenLinePicker,
            isLightBasemap = isLightBasemap,
            modifier = Modifier
                .weight(1f, fill = false)
                .widthIn(max = 360.dp)
                .testTag("open_line_picker_pill"),
        ) {
            Row(
                modifier = Modifier.padding(start = 6.dp, top = 5.dp, end = 12.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val primaryAccent = ToBusThemeTokens.primaryAccent
                val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
                val isSelectedNonLiveLine = com.tobus.data.network.GtfsRtProtobufParser.isNonLiveTrackedLine(
                    uiState.settings.selectedLine,
                )
                val animatedStatusDotColor by animateColorAsState(
                    targetValue = when {
                        uiState.errorMessage != null -> AccentRed
                        !uiState.settings.hasSelectedLine -> primaryAccent
                        isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() -> ToBusThemeTokens.secondaryAccent
                        activeReliableCount == 0 -> AccentGold
                        else -> AccentEmerald
                    },
                    animationSpec = tween(durationMillis = 220),
                    label = "top_pill_status_dot",
                )
                val animatedLineBadgeBg by animateColorAsState(
                    targetValue = primaryAccent,
                    animationSpec = tween(durationMillis = 240),
                    label = "top_pill_line_badge_bg",
                )
                val animatedLineBadgeFg by animateColorAsState(
                    targetValue = onPrimaryAccent,
                    animationSpec = tween(durationMillis = 240),
                    label = "top_pill_line_badge_fg",
                )
                Box(
                    modifier = Modifier
                        .background(animatedLineBadgeBg, RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = uiState.settings.selectedLine.ifBlank { "—" },
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(
                                initialScale = 0.84f,
                                animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
                            ))
                                .togetherWith(fadeOut(tween(100)))
                                .using(SizeTransform(clip = false))
                        },
                        label = "top_pill_line_code",
                    ) { lineLabel ->
                        Text(
                            text = lineLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = animatedLineBadgeFg,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(
                                    color = animatedStatusDotColor,
                                    shape = CircleShape,
                                ),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        val isSelectedTramLine = isTurinTramLine(uiState.settings.selectedLine)
                        HeroEntranceText(
                            text = when {
                                !uiState.settings.hasSelectedLine -> tr("Scegli una linea", "Select a line")
                                uiState.isLoadingFeed -> tr("Connessione…", "Connecting…")
                                isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() ->
                                    tr("Orari stimati", "Scheduled")
                                uiState.lineVehicles.isEmpty() ->
                                    if (isSelectedTramLine) tr("Nessun tram", "No trams") else tr("Nessun mezzo", "No buses")
                                activeReliableCount == 0 && depotCount > 0 -> tr("$depotCount in deposito", "$depotCount in depot")
                                activeReliableCount == 0 && offRouteCount > 0 -> tr("$offRouteCount fuori linea", "$offRouteCount off-route")
                                activeReliableCount == 1 ->
                                    if (isSelectedTramLine) tr("1 tram attivo", "1 active tram") else tr("1 bus attivo", "1 active bus")
                                else ->
                                    if (isSelectedTramLine) {
                                        tr("$activeReliableCount tram attivi", "$activeReliableCount active trams")
                                    } else {
                                        tr("$activeReliableCount bus attivi", "$activeReliableCount active buses")
                                    }
                            },
                            key = "${uiState.settings.selectedLine}_${activeReliableCount}_${depotCount}_$offRouteCount",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                    }
                    Text(
                        text = when {
                            !uiState.settings.hasSelectedLine ->
                                tr("Tocca per scegliere", "Tap to choose line")
                            isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() ->
                                tr("Stazioni e orari", "Stations & schedule")
                            uiState.settings.dataSourceMode.isFixed ->
                                tr("Solo ${uiState.settings.dataSourceMode.labelIt}", "${uiState.settings.dataSourceMode.labelIt} only")
                            depotCount > 0 && staleOrStuckCount > 0 ->
                                tr("$depotCount dep. · $staleOrStuckCount fermi", "$depotCount depot · $staleOrStuckCount stalled")
                            depotCount > 0 && activeReliableCount > 0 ->
                                tr("+$depotCount in deposito", "+$depotCount in depot")
                            offRouteCount > 0 && activeReliableCount > 0 ->
                                tr("+$offRouteCount fuori linea", "+$offRouteCount off-route")
                            staleOrStuckCount == 1 ->
                                tr("1 non aggiornato", "1 outdated")
                            staleOrStuckCount > 1 ->
                                tr("$staleOrStuckCount non aggiornati", "$staleOrStuckCount outdated")
                            uiState.onlineSourcesCount == 1 ->
                                tr("1 fonte live", "1 live feed")
                            uiState.onlineSourcesCount > 1 ->
                                tr("${uiState.onlineSourcesCount} fonti live", "${uiState.onlineSourcesCount} live feeds")
                            else -> tr("Linee e fermate", "Lines & stops")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.settings.dataSourceMode.isFixed) primaryAccent else TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.cd_select_line),
                    tint = TextSubtitle,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Glowing Glass GTT Alerts Button (optional via Settings)
            if (uiState.settings.showServiceAlerts) {
                val highestLineAlertCategory = remember(uiState.lineAlerts) {
                    uiState.lineAlerts.highestAlertCategory()
                }
                GttAlertsGlassButton(
                    lineAlertCategory = highestLineAlertCategory,
                    hasGeneralAlerts = uiState.allAlerts.isNotEmpty(),
                    badgeCount = if (uiState.lineAlerts.isNotEmpty()) {
                        uiState.lineAlerts.size
                    } else {
                        uiState.allAlerts.size
                    },
                    isLightBasemap = isLightBasemap,
                    onClick = {
                        performLightHaptic(view, LightHapticKind.SHEET_OPEN)
                        onOpenAlertsDialog()
                    },
                )
            }

            // Discreet optional GPS Location button right beside Refresh
            UserLocationGlassButton(
                isEnabled = uiState.isUserLocationEnabled,
                isLocating = uiState.isLocatingUser && isForegroundActive,
                isLightBasemap = isLightBasemap,
                onClick = {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onUserLocationTap()
                },
            )

            // Refresh button with integrated circular live-countdown progress ring
            RefreshProgressGlassButton(
                pollProgressFlow = pollProgressFlow,
                isRefreshing = uiState.isRefreshing && isForegroundActive,
                isForegroundActive = isForegroundActive,
                isLightBasemap = isLightBasemap,
                onClick = {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onRefresh()
                },
                modifier = Modifier.testTag("refresh_map_button"),
            )
        }
    }

    // Unobtrusive Direction Filter + Favorite Stops micro-pills bar
    val hasTwoDirections = directionTermini.size >= 2 && uiState.settings.showRouteLine
    if (hasTwoDirections || uiState.favoriteStops.isNotEmpty()) {
        val neutralPillRim = remember {
            liquidGlassRimBrush(topAlpha = 0.46f, midAlpha = 0.14f, bottomAlpha = 0.24f)
        }
        val neutralPillFillBrush = remember {
            Brush.verticalGradient(listOf(Color(0x16FFFFFF), Color.Transparent))
        }
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("favorite_stops_bar"),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hasTwoDirections) {
                item(key = "direction_filter_chip") {
                    val palettePrimary = Color(uiState.settings.routeColorPalette.primaryArgb)
                    val paletteSecondary = Color(uiState.settings.routeColorPalette.secondaryArgb)
                    val dir0Name = directionTermini[0] ?: tr("Andata", "Outbound")
                    val dir1Name = directionTermini[1] ?: tr("Ritorno", "Inbound")
                    val activeAccent = when (focusedDirectionFilter) {
                        0 -> palettePrimary
                        1 -> if (uiState.settings.colorByDirection) paletteSecondary else palettePrimary
                        else -> TextPrimary
                    }
                    val isFiltered = focusedDirectionFilter != null
                    val dirInteraction = remember { MutableInteractionSource() }
                    val pillBaseFill = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill
                    val dirBorderBrush = remember(isFiltered, activeAccent) {
                        if (isFiltered) {
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.56f),
                                    activeAccent.copy(alpha = 0.80f),
                                ),
                            )
                        } else {
                            neutralPillRim
                        }
                    }
                    val dirFillBrush = remember(isFiltered, activeAccent) {
                        if (isFiltered) {
                            Brush.verticalGradient(
                                listOf(activeAccent.copy(alpha = 0.22f), activeAccent.copy(alpha = 0.05f)),
                            )
                        } else {
                            neutralPillFillBrush
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .glassInteractive(
                                interactionSource = dirInteraction,
                                hapticKind = LightHapticKind.TAP_SOFT,
                            ) {
                                onCycleDirectionFilter()
                            }
                            .testTag("direction_focus_chip"),
                        shape = RoundedCornerShape(999.dp),
                        color = pillBaseFill,
                        border = BorderStroke(
                            width = if (isFiltered) 1.3.dp else 1.dp,
                            brush = dirBorderBrush,
                        ),
                    ) {
                        Box(modifier = Modifier.background(dirFillBrush)) {
                            AnimatedContent(
                                targetState = focusedDirectionFilter,
                                transitionSpec = {
                                    (fadeIn(tween(150)) + slideInVertically(tween(170)) { -it / 4 })
                                        .togetherWith(fadeOut(tween(100)))
                                        .using(SizeTransform(clip = false))
                                },
                                label = "direction_chip_transition",
                            ) { dirFilter ->
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (dirFilter == null) {
                                        // Dual palette dots indicating both directions active
                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .background(palettePrimary, CircleShape),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .background(
                                                        color = if (uiState.settings.colorByDirection) {
                                                            paletteSecondary
                                                        } else {
                                                            palettePrimary
                                                        },
                                                        shape = CircleShape,
                                                    ),
                                            )
                                        }
                                        Text(
                                            text = tr("2 direzioni", "2 directions"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .background(activeAccent, CircleShape),
                                        )
                                        Text(
                                            text = "→ ${if (dirFilter == 0) dir0Name else dir1Name}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = activeAccent,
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

            items(uiState.favoriteStops, key = { it.stopId }) { fav ->
                val favPrimary = ToBusThemeTokens.primaryAccent
                val isSelectedFav = uiState.selectedStop?.stopId.equals(fav.stopId, ignoreCase = true)
                val favInteraction = remember { MutableInteractionSource() }
                val favLabel = remember(fav.name) { shortTurinPlaceName(fav.name) }
                val favBorderBrush = remember(isSelectedFav, favPrimary) {
                    if (isSelectedFav) {
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.60f), favPrimary.copy(alpha = 0.85f)),
                        )
                    } else {
                        neutralPillRim
                    }
                }
                val favFillBrush = remember(isSelectedFav, favPrimary) {
                    if (isSelectedFav) {
                        Brush.verticalGradient(
                            listOf(favPrimary.copy(alpha = 0.24f), favPrimary.copy(alpha = 0.06f)),
                        )
                    } else {
                        neutralPillFillBrush
                    }
                }
                Surface(
                    modifier = Modifier
                        .animateItem()
                        .glassInteractive(favInteraction) { onOpenFavoriteStop(fav) }
                        .testTag("favorite_stop_chip_${fav.stopId}"),
                    shape = RoundedCornerShape(999.dp),
                    color = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill,
                    border = BorderStroke(
                        width = if (isSelectedFav) 1.25.dp else 1.dp,
                        brush = favBorderBrush,
                    ),
                ) {
                    Box(modifier = Modifier.background(favFillBrush)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = favPrimary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = favLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 128.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .background(favPrimary.copy(alpha = 0.20f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = fav.lineCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = favPrimary,
                                )
                            }
                        }
                    }
                }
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
