package com.tobus.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
internal fun AppearanceSettingsSection(
    uiState: ToBusUiState,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit,
    onSelectRouteColorPalette: (RouteColorPalette) -> Unit,
) {
    val settings = uiState.settings
    // How the app looks; what the map draws has its own section, or this card would be two screens long
    SettingsSection(
        title = tr("ASPETTO", "APPEARANCE"),
        icon = ToBusIcons.AutoAwesome,
    ) {
        AppVisualStylePickerSection(
            selected = settings.appVisualStyle,
            onSelect = onSelectAppVisualStyle,
            isDarkTheme = settings.resolvedMapStyle(isSystemInDarkTheme()).isDark,
        )

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = GlassBandBorder)
        Spacer(modifier = Modifier.height(12.dp))

        RoutePalettePickerRow(
            selected = settings.routeColorPalette,
            onSelect = onSelectRouteColorPalette,
        )
    }
}

@Composable
internal fun MapSettingsSection(
    uiState: ToBusUiState,
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit,
    onToggleColorByDirection: (Boolean) -> Unit,
    onToggleRouteLine: (Boolean) -> Unit,
    onToggleStopsOnMap: (Boolean) -> Unit,
    onToggleVehicleLabels: (Boolean) -> Unit,
    onToggleNearbyVehicles: (Boolean) -> Unit = {},
    onToggleHideInactiveOnMap: (Boolean) -> Unit,
    onToggleDepotsOnMap: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // MAPPA (stile basemap, colori direzione e opzioni mappa)
    // ═══════════════════════════════════════════════════════════════════════
    SettingsSection(
        title = tr("MAPPA", "MAP"),
        icon = ToBusIcons.MapRounded,
    ) {
            val systemDark = isSystemInDarkTheme()
            val effectiveMapStyle = settings.resolvedMapStyle(systemDark)
            val autoInteraction = remember { MutableInteractionSource() }
            val autoReducedMotion = LocalToBusReducedMotion.current
            val autoActive = settings.autoMapStyle
            val autoBg by animateColorAsState(
                targetValue = when {
                    isExpressive && autoActive -> colorScheme.primaryContainer
                    isExpressive -> colorScheme.surfaceContainerHigh
                    autoActive -> primaryAccent.copy(alpha = 0.20f)
                    else -> GlassPillFill
                },
                animationSpec = if (autoReducedMotion) snap() else tween(180),
                label = "auto_map_pill_bg",
            )
            val autoBorder by animateColorAsState(
                targetValue = when {
                    isExpressive && autoActive -> colorScheme.primary.copy(alpha = 0.65f)
                    isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.55f)
                    autoActive -> primaryAccent.copy(alpha = 0.72f)
                    else -> GlassPillBorder
                },
                animationSpec = if (autoReducedMotion) snap() else tween(180),
                label = "auto_map_pill_border",
            )
            val autoTextColor by animateColorAsState(
                targetValue = when {
                    isExpressive && autoActive -> colorScheme.onPrimaryContainer
                    isExpressive -> colorScheme.onSurfaceVariant
                    autoActive -> primaryAccent
                    else -> TextSubtitle
                },
                animationSpec = if (autoReducedMotion) snap() else tween(180),
                label = "auto_map_pill_text",
            )
            val autoDotColor by animateColorAsState(
                targetValue = when {
                    isExpressive && autoActive -> colorScheme.primary
                    isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
                    autoActive -> primaryAccent
                    else -> TextSubtitle.copy(alpha = 0.45f)
                },
                animationSpec = if (autoReducedMotion) snap() else tween(180),
                label = "auto_map_pill_dot",
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tr("Stile mappa", "Map style"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    // Wraps instead of ellipsizing beside the System theme chip at 1.5x font scale
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics(mergeDescendants = true) {
                            role = Role.Switch
                            toggleableState = if (autoActive) ToggleableState.On else ToggleableState.Off
                        }
                        .glassInteractive(
                            interactionSource = autoInteraction,
                            enableHoverScale = false,
                            hapticKind = if (!autoActive) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                            onClick = { onToggleAutoMapStyle(!autoActive) },
                        )
                        .testTag("map_style_auto_chip"),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    val autoActiveRim = remember(primaryAccent) {
                        liquidGlassTintedRimBrush(
                            accent = primaryAccent,
                            topWhiteAlpha = 0.62f,
                            midAccentAlpha = 0.44f,
                            bottomAccentAlpha = 0.56f,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(autoBg, CircleShape)
                            .then(
                                if (isExpressive) {
                                    Modifier.border(1.dp, autoBorder, CircleShape)
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                                        .liquidGlassSpecularPress(autoInteraction, tint = if (autoActive) primaryAccent else Color.White)
                                        .border(
                                            1.dp,
                                            if (autoActive) autoActiveRim else LiquidGlassBrushes.TrackRimBrush,
                                            CircleShape,
                                        )
                                },
                            )
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(autoDotColor, CircleShape),
                        )
                        Text(
                            text = tr("Tema di sistema", "System theme"),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (autoActive) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = autoTextColor,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            MapStylePreviews(
                selected = effectiveMapStyle,
                palette = settings.routeColorPalette,
                onSelect = onSelectMapStyle,
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(12.dp))

            val dir0Short = uiState.terminusForDirection(0)?.let(::shortTurinPlaceName)
            val dir1Short = uiState.terminusForDirection(1)?.let(::shortTurinPlaceName)
            Text(
                text = tr("Percorso e fermate", "Route & stops"),
                style = MaterialTheme.typography.labelMedium,
                color = TextSubtitle,
                modifier = Modifier.padding(start = 4.dp, bottom = if (isExpressive) 6.dp else 4.dp),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 0.dp),
            ) {
                DirectionColorsToggleRow(
                    dir0Name = dir0Short,
                    dir1Name = dir1Short,
                    palette = settings.routeColorPalette,
                    checked = settings.colorByDirection,
                    onCheckedChange = onToggleColorByDirection,
                    restingShape = expressiveGroupedShape(0, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) {
                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(color = GlassBandBorder)
                    Spacer(modifier = Modifier.height(4.dp))
                }
                GlassToggleRow(
                    title = tr("Percorso linea", "Route line"),
                    subtitle = null,
                    icon = ToBusIcons.MapRounded,
                    iconAccent = secondaryAccent,
                    checked = settings.showRouteLine,
                    onCheckedChange = onToggleRouteLine,
                    testTag = "toggle_route_line",
                    restingShape = expressiveGroupedShape(1, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Fermate sul percorso", "Stops along route"),
                    subtitle = null,
                    icon = Icons.Rounded.Place,
                    iconAccent = secondaryAccent,
                    checked = settings.showStopsOnMap,
                    onCheckedChange = onToggleStopsOnMap,
                    testTag = "toggle_stops_on_map",
                    restingShape = expressiveGroupedShape(2, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Depositi GTT sulla mappa", "GTT depots on map"),
                    subtitle = null,
                    icon = ToBusIcons.DepotGarage,
                    iconAccent = primaryAccent,
                    checked = settings.showDepotsOnMap,
                    onCheckedChange = onToggleDepotsOnMap,
                    testTag = "toggle_depots_on_map",
                    restingShape = expressiveGroupedShape(3, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
            }
            Spacer(modifier = Modifier.height(if (isExpressive) 14.dp else 10.dp))
            if (!isExpressive) {
                HorizontalDivider(color = GlassBandBorder)
                Spacer(modifier = Modifier.height(10.dp))
            }
            Text(
                text = tr("Veicoli e schermo", "Vehicles & display"),
                style = MaterialTheme.typography.labelMedium,
                color = TextSubtitle,
                modifier = Modifier.padding(start = 4.dp, bottom = if (isExpressive) 6.dp else 4.dp),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 0.dp),
            ) {
                GlassToggleRow(
                    title = tr("Numero vettura sui mezzi", "Fleet numbers on vehicles"),
                    subtitle = null,
                    icon = ToBusIcons.VehicleTag,
                    iconAccent = secondaryAccent,
                    checked = settings.showVehicleLabels,
                    onCheckedChange = onToggleVehicleLabels,
                    testTag = "toggle_vehicle_labels",
                    restingShape = expressiveGroupedShape(0, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Mezzi vicini a te", "Vehicles near you"),
                    subtitle = tr("Con la posizione attiva, in basso con la distanza", "With location on, at the bottom with their distance"),
                    icon = ToBusIcons.MyLocation,
                    iconAccent = secondaryAccent,
                    checked = settings.showNearbyVehicles,
                    onCheckedChange = onToggleNearbyVehicles,
                    testTag = "toggle_nearby_vehicles",
                    restingShape = expressiveGroupedShape(1, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Nascondi mezzi fermi", "Hide inactive vehicles"),
                    subtitle = tr("Esclude dalla mappa mezzi fermi o in deposito", "Hide stopped or depot vehicles from the map"),
                    icon = ToBusIcons.VisibilityOff,
                    iconAccent = secondaryAccent,
                    checked = settings.hideInactiveOnMap,
                    onCheckedChange = onToggleHideInactiveOnMap,
                    testTag = "toggle_hide_inactive_map",
                    restingShape = expressiveGroupedShape(2, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Schermo sempre acceso", "Keep screen on"),
                    subtitle = tr("Evita lo spegnimento mentre aspetti il mezzo", "Prevent screen timeout while waiting"),
                    icon = ToBusIcons.KeepScreenOn,
                    iconAccent = secondaryAccent,
                    checked = settings.keepScreenOn,
                    onCheckedChange = onToggleKeepScreenOn,
                    testTag = "toggle_keep_screen_on",
                    restingShape = expressiveGroupedShape(3, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
            }
        }
}
