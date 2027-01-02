// Live widget preview showcase band and Home-screen pin CTA used by SettingsScreen.
package com.tobus.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.tr
import com.tobus.core.turinClockFormat
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.map.WidgetMapCameraAndScale
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassRim
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.WidgetPreviewSize
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.widgetconfig.FavoriteAlertsWidgetPreviewCard
import com.tobus.ui.widgetconfig.MapLiveWidgetPreviewCard
import com.tobus.ui.widgetconfig.StopsLiveWidgetPreviewCard
import com.tobus.ui.widgetconfig.rememberWidgetPreviewWallpaperBrush
import java.util.Date

@Composable
internal fun WidgetShowcasePaneHeader() = SettingsSectionHeader(
    title = tr("Anteprima widget", "Widget preview"),
    icon = ToBusIcons.Widgets,
)

@Composable
internal fun LiveWidgetShowcaseBand(
    uiState: ToBusUiState,
    onSelectPreviewSize: (WidgetPreviewSize) -> Unit,
    onRefreshPreview: () -> Unit,
) {
    val timeFormatter = remember { turinClockFormat() }
    val timeLabel = uiState.lastUpdatedMillis?.let { timeFormatter.format(Date(it)) } ?: "--:--"
    val aspectRatio = uiState.previewSize.widthDp.toFloat() / uiState.previewSize.heightDp.toFloat()
    val isSquare = uiState.previewSize.isSquare

    val isSystemDark = isSystemInDarkTheme()
    val effectiveMapIsDark = uiState.settings.resolvedWidgetMapStyle(isSystemDark).isDark

    val showcaseContent: @Composable ColumnScope.() -> Unit = {
        val isExpressive = ToBusThemeTokens.isExpressive
        val wallpaperBrush = rememberWidgetPreviewWallpaperBrush()
        val stageShape = remember(isExpressive) { RoundedCornerShape(if (isExpressive) 24.dp else 20.dp) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(wallpaperBrush, stageShape)
                .then(
                    if (isExpressive) Modifier else Modifier.border(1.dp, GlassBandBorder, stageShape),
                )
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Only the widget card inside the stage reflects the device's OS theme,
            // matching how default Android Home Screen widgets appear without jarring black framing.
            val isStageReducedMotion = LocalToBusReducedMotion.current
            ToBusTheme(
                palette = uiState.settings.routeColorPalette,
                visualStyle = uiState.settings.appVisualStyle,
                darkThemeOverride = isSystemDark,
            ) {
                AnimatedContent(
                    targetState = uiState.previewSize,
                    transitionSpec = {
                        if (isStageReducedMotion) {
                            (EnterTransition.None togetherWith ExitTransition.None)
                                .using(SizeTransform(clip = false))
                        } else {
                            (fadeIn(tween(175, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(190, easing = FastOutSlowInEasing)))
                                .togetherWith(fadeOut(tween(110, easing = FastOutSlowInEasing)))
                                .using(SizeTransform(clip = false))
                        }
                    },
                    contentAlignment = Alignment.Center,
                    label = "widget_preview_stage",
                ) { targetPreview ->
                    when (targetPreview) {
                        WidgetPreviewSize.STOPS_LIVE -> {
                            StopsLiveWidgetPreviewCard(
                                uiState = uiState,
                                timeLabel = timeLabel,
                                onRefreshPreview = onRefreshPreview,
                            )
                        }

                        WidgetPreviewSize.ALERTS_LIVE -> {
                            FavoriteAlertsWidgetPreviewCard(
                                uiState = uiState,
                                timeLabel = timeLabel,
                                onRefreshPreview = onRefreshPreview,
                            )
                        }

                        WidgetPreviewSize.MAP_LIVE -> {
                            val previewNowBucket = uiState.nowMillis / 5_000L
                            val displayedCount = remember(
                                uiState.lineVehicles,
                                uiState.routePatterns,
                                uiState.settings.hideInactiveInWidget,
                                previewNowBucket,
                            ) {
                                WidgetMapCameraAndScale.filterVehiclesForWidget(
                                    vehicles = uiState.lineVehicles,
                                    routePatterns = uiState.routePatterns,
                                    hideInactive = uiState.settings.hideInactiveInWidget,
                                    directionFilter = WidgetDirectionFilter.BOTH,
                                    nowMillis = previewNowBucket * 5_000L,
                                ).let {
                                    WidgetMapCameraAndScale.countActiveVehicles(
                                        shownVehicles = it,
                                        routePatterns = uiState.routePatterns,
                                        nowMillis = previewNowBucket * 5_000L,
                                    )
                                }
                            }
                            MapLiveWidgetPreviewCard(
                                lineCode = uiState.settings.selectedLine,
                                isSquare = isSquare,
                                aspectRatio = aspectRatio,
                                bitmap = uiState.widgetPreviewBitmap,
                                isRefreshing = uiState.isRefreshing,
                                displayedCount = displayedCount,
                                timeLabel = timeLabel,
                                routeColorPalette = uiState.settings.routeColorPalette,
                                effectiveMapIsDark = effectiveMapIsDark,
                                onRefreshPreview = onRefreshPreview,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Clean 3-tab Sliding Glass Segmented Control: Mappa · Fermate · Avvisi
        val presets = WidgetPreviewSize.entries
        SlidingGlassSegmentedControl(
            items = presets,
            selectedIndex = presets.indexOf(uiState.previewSize),
            labelProvider = { it.labelIt },
            onSelect = { _, item -> onSelectPreviewSize(item) },
            tagPrefix = "preview_size",
        )
    }

    GlassBand(
        modifier = Modifier.testTag("widget_live_preview_card"),
        contentPadding = 14.dp,
        content = showcaseContent,
    )
}

@Composable
internal fun PinWidgetActionButton(
    previewSize: WidgetPreviewSize,
    onPin: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val isMap = previewSize == WidgetPreviewSize.MAP_LIVE
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val accent = ToBusThemeTokens.primaryAccent
    val buttonSurfaceModifier = if (isExpressive) {
        val expressiveCorner by animateDpAsState(
            targetValue = if (pressed) 14.dp else 28.dp,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "expressive_cta_corner",
        )
        val expressiveShape = RoundedCornerShape(expressiveCorner)
        Modifier
            .clip(expressiveShape)
            .background(colorScheme.primary, expressiveShape)
    } else {
        val pillShape = RoundedCornerShape(999.dp)
        val glassSheenBrush = remember(accent, pressed) {
            Brush.verticalGradient(
                colors = listOf(
                    accent.copy(alpha = if (pressed) 0.34f else 0.24f),
                    accent.copy(alpha = if (pressed) 0.16f else 0.10f),
                    Color.Transparent,
                ),
            )
        }
        val specularRimBrush = remember(accent, pressed) {
            glassRim(
                lit = accent.copy(alpha = if (pressed) 0.95f else 0.80f),
                side = Color.White.copy(alpha = if (pressed) 0.28f else 0.18f),
                thrown = accent.copy(alpha = if (pressed) 0.58f else 0.44f),
            )
        }
        Modifier
            .clip(pillShape)
            .background(Color(0xD9101520), pillShape)
            .background(glassSheenBrush, pillShape)
            .border(1.15.dp, specularRimBrush, pillShape)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isExpressive) 56.dp else 54.dp)
                .glassInteractive(
                    interactionSource = interaction,
                    hapticKind = LightHapticKind.TAP_SOFT,
                    onClick = onPin,
                )
                .then(buttonSurfaceModifier)
                .testTag("pin_widget_button"),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = previewSize,
                transitionSpec = {
                    if (isReducedMotion) {
                        (EnterTransition.None togetherWith ExitTransition.None)
                            .using(SizeTransform(clip = false))
                    } else {
                        fadeIn(tween(150, easing = FastOutSlowInEasing))
                            .togetherWith(fadeOut(tween(95, easing = FastOutSlowInEasing)))
                            .using(SizeTransform(clip = false))
                    }
                },
                label = "pin_widget_cta_content",
            ) { target ->
                val targetLabel = when (target) {
                    WidgetPreviewSize.MAP_LIVE -> tr("Aggiungi widget Mappa alla Home", "Add Map widget to Home")
                    WidgetPreviewSize.STOPS_LIVE -> tr("Aggiungi widget Fermate alla Home", "Add Stops widget to Home")
                    WidgetPreviewSize.ALERTS_LIVE -> tr("Aggiungi widget Avvisi alla Home", "Add Alerts widget to Home")
                }
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(
                                color = if (isExpressive) colorScheme.onPrimary.copy(alpha = 0.16f) else accent.copy(alpha = 0.18f),
                                shape = CircleShape,
                            )
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier.border(0.85.dp, accent.copy(alpha = 0.45f), CircleShape)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when (target) {
                                WidgetPreviewSize.ALERTS_LIVE -> Icons.Rounded.Notifications
                                WidgetPreviewSize.STOPS_LIVE -> Icons.Rounded.Star
                                WidgetPreviewSize.MAP_LIVE -> ToBusIcons.Widgets
                            },
                            contentDescription = stringResource(R.string.cd_pin_widget),
                            tint = if (isExpressive) colorScheme.onPrimary else accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = targetLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isExpressive) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = if (isExpressive) colorScheme.onPrimary else TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (isMap) {
            Text(
                text = tr(
                    "Ridimensionabile sulla Home · resta fisso sulla linea che scegli.",
                    "Resizable on Home · stays fixed on the line you choose.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                textAlign = TextAlign.Center,
            )
        }
    }
}
