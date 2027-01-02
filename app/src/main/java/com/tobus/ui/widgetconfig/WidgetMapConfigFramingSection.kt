package com.tobus.ui.widgetconfig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.theme.GlassRowActiveFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle

/** Map framing mode selector with conditional favorite-stop and radius controls in [WidgetMapConfigStep]. */
@NonRestartableComposable
@Composable
internal fun WidgetMapConfigFramingSection(
    cleanLine: String,
    selectableModes: List<WidgetCameraMode>,
    cameraMode: WidgetCameraMode,
    favoriteStops: List<FavoriteStop>,
    anchorStopId: String?,
    framingRadius: WidgetFramingRadius,
    directionFilter: WidgetDirectionFilter,
    colorByDirection: Boolean,
    palette: RouteColorPalette,
    isExpressiveRoot: Boolean,
    isExpressiveStep: Boolean,
    stepScheme: ColorScheme,
    secondaryAccent: Color,
    onSelectCameraMode: (WidgetCameraMode) -> Unit,
    onSelectAnchorStopId: (String?) -> Unit,
    onSelectFramingRadius: (WidgetFramingRadius) -> Unit,
) {
    // Framing mode section
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = tr("Inquadratura mappa", "Map framing"),
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
        )
        selectableModes.forEach { mode ->
            val isSelected = cameraMode == mode
            val modeInt = remember(mode) { MutableInteractionSource() }
            val shape = RoundedCornerShape(if (isExpressiveStep) 18.dp else 14.dp)
            val isConfigRowReducedMotion = LocalToBusReducedMotion.current
            val modeFill by animateColorAsState(
                targetValue = when {
                    isExpressiveStep && isSelected -> stepScheme.secondaryContainer
                    isExpressiveStep -> stepScheme.surfaceContainerHigh
                    isSelected -> GlassRowActiveFill
                    else -> GlassRowFill
                },
                animationSpec = if (isConfigRowReducedMotion) snap() else tween(170),
                label = "widget_cam_bg_${mode.id}",
            )
            val modeTitleColor by animateColorAsState(
                targetValue = if (isExpressiveStep && isSelected) {
                    stepScheme.onSecondaryContainer
                } else {
                    TextPrimary
                },
                animationSpec = if (isConfigRowReducedMotion) snap() else tween(170),
                label = "widget_cam_title_${mode.id}",
            )
            val modeDescColor by animateColorAsState(
                targetValue = if (isExpressiveStep && isSelected) {
                    stepScheme.onSecondaryContainer.copy(alpha = 0.78f)
                } else {
                    TextSubtitle
                },
                animationSpec = if (isConfigRowReducedMotion) snap() else tween(170),
                label = "widget_cam_desc_${mode.id}",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .glassInteractive(modeInt) { onSelectCameraMode(mode) }
                    .background(modeFill, shape)
                    .then(
                        if (isExpressiveStep) {
                            Modifier
                        } else {
                            Modifier.border(
                                width = if (isSelected) 1.3.dp else 1.dp,
                                color = if (isSelected) secondaryAccent.copy(alpha = 0.55f) else GlassRowBorder,
                                shape = shape,
                            )
                        },
                    )
                    .padding(12.dp)
                    .selectedForAccessibility(isSelected)
                    .testTag("widget_config_camera_${mode.id}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentIconBadge(
                    icon = widgetCameraModeIcon(mode),
                    accent = when {
                        isExpressiveStep && isSelected -> stepScheme.onSecondaryContainer
                        isSelected -> secondaryAccent
                        else -> TextSubtitle
                    },
                    size = 36.dp,
                    iconSize = 18.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mode.labelIt,
                        style = MaterialTheme.typography.titleSmall,
                        color = modeTitleColor,
                    )
                    Text(
                        text = mode.descriptionIt,
                        style = MaterialTheme.typography.bodySmall,
                        color = modeDescColor,
                    )
                }
            }
        }

        val isConfigReducedMotion = LocalToBusReducedMotion.current
        val expandSpring = if (isExpressiveRoot) {
            ExpressiveMotion.defaultSpatial<IntSize>()
        } else {
            LiquidGlassMotion.silkySpatial()
        }
        AnimatedVisibility(
            visible = cameraMode == WidgetCameraMode.AROUND_FAVORITE_STOP,
            enter = if (isConfigReducedMotion) EnterTransition.None else fadeIn(tween(170)) + expandVertically(animationSpec = expandSpring),
            exit = if (isConfigReducedMotion) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(animationSpec = expandSpring),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                WidgetAnchorStopSelector(
                    lineCode = cleanLine,
                    favoriteStops = favoriteStops,
                    selectedStopId = anchorStopId,
                    directionFilter = directionFilter,
                    colorByDirection = colorByDirection,
                    palette = palette,
                    onSelectStopId = onSelectAnchorStopId,
                    tagPrefix = "widget_config_anchor_stop",
                )
                WidgetFramingRadiusSelector(
                    selectedRadius = framingRadius,
                    onSelectRadius = onSelectFramingRadius,
                    tagPrefix = "widget_config_radius",
                )
            }
        }

        AnimatedVisibility(
            visible = cameraMode == WidgetCameraMode.AROUND_ME,
            enter = if (isConfigReducedMotion) EnterTransition.None else fadeIn(tween(170)) + expandVertically(animationSpec = expandSpring),
            exit = if (isConfigReducedMotion) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(animationSpec = expandSpring),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WidgetFramingRadiusSelector(
                    selectedRadius = framingRadius,
                    onSelectRadius = onSelectFramingRadius,
                    tagPrefix = "widget_config_radius",
                )
                Text(
                    text = tr(
                        "Usa l'ultima posizione rilevata a Torino (senza GPS continuo in background). Se non disponibile mostra tutta la linea.",
                        "Uses your last known location in Turin (no continuous background GPS). Falls back to the whole line if unavailable.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        }
    }
}
