package com.tobus.ui.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.app.AppDestination
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSoftBurstShape
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassRim
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.realGlass
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveBellColors
import com.tobus.ui.theme.visualStyle

/**
 * Floating Liquid Glass controls overlaid on [MapScreen]:
 * - [StartupGlassLoadingOverlay] shown while cold-boot route and live feeds hydrate.
 * - [ActiveBusDirectionGlassPill] bottom fleet chips colored by direction and health.
 * - [GttAlertsGlassButton] and [UserLocationGlassButton] top-right actions.
 */
@Composable
internal fun GttAlertsGlassButton(
    lineAlertCategory: ServiceAlertCategory?,
    hasUnreadGeneralAlerts: Boolean,
    badgeCount: Int,
    isLineAlertBadge: Boolean = lineAlertCategory != null && badgeCount > 0,
    isLightBasemap: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val hasLineAlert = lineAlertCategory != null
    val lineStyle = remember(lineAlertCategory, isDarkSurface) {
        lineAlertCategory?.visualStyle(isDarkSurface = isDarkSurface)
    }
    val interaction = remember { MutableInteractionSource() }
    val expressiveBell = remember(lineAlertCategory, isDarkSurface, colorScheme) {
        lineAlertCategory?.expressiveBellColors(
            isDarkSurface = isDarkSurface,
            errorContainer = colorScheme.errorContainer,
            onErrorContainer = colorScheme.onErrorContainer,
            error = colorScheme.error,
            onError = colorScheme.onError,
        )
    }
    val neutralBellChrome = expressiveMapControlChrome(
        tone = if (hasUnreadGeneralAlerts) {
            ExpressiveMapChromeTone.TERTIARY_TONAL
        } else {
            ExpressiveMapChromeTone.NEUTRAL
        },
        isLightBasemap = isLightBasemap,
        shadowElevationOverride = 8.dp,
    )
    val expressiveAlertContainer = expressiveBell?.container ?: neutralBellChrome.containerColor
    val expressiveAlertBorder = if (expressiveBell != null) {
        expressiveBell.onContainer.copy(alpha = if (isDarkSurface) 0.40f else 0.28f)
    } else {
        neutralBellChrome.borderColor
    }
    val expressiveAlertOnContainer = when {
        expressiveBell != null -> expressiveBell.onContainer
        hasUnreadGeneralAlerts -> colorScheme.onTertiaryContainer
        else -> lerp(colorScheme.onSurface, colorScheme.onSurfaceVariant, 0.25f)
    }
    val glassIconTint by animateColorAsState(
        targetValue = when {
            lineStyle != null -> lineStyle.softText
            hasUnreadGeneralAlerts -> TextPrimary.copy(alpha = 0.92f)
            else -> TextSubtitle
        },
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
        label = "glass_alerts_icon_tint",
    )
    val iconTint = if (isExpressive) expressiveAlertOnContainer else glassIconTint

    var displayedBadgeCount by remember { mutableIntStateOf(badgeCount.coerceAtLeast(1)) }
    if (badgeCount > 0) {
        displayedBadgeCount = badgeCount
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = LightHapticKind.SHEET_OPEN,
                onClick = onClick,
            )
            .testTag("gtt_alerts_button"),
        contentAlignment = Alignment.Center,
    ) {
        val buttonBoxModifier = if (isExpressive) {
            val pressed by interaction.collectIsPressedAsState()
            val expressiveCorner by animateDpAsState(
                targetValue = if (pressed || hasLineAlert) 12.dp else 23.dp,
                animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
                label = "alerts_btn_corner",
            )
            val animatedContainer by animateColorAsState(
                targetValue = expressiveAlertContainer,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "alerts_btn_container",
            )
            val animatedBorder by animateColorAsState(
                targetValue = expressiveAlertBorder,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "alerts_btn_border",
            )
            val expressiveShape = RoundedCornerShape(expressiveCorner)
            Modifier
                .size(46.dp)
                .shadow(elevation = neutralBellChrome.shadowElevation, shape = expressiveShape, clip = false)
                .background(
                    color = animatedContainer,
                    shape = expressiveShape,
                )
                .border(
                    width = neutralBellChrome.borderWidth,
                    color = animatedBorder,
                    shape = expressiveShape,
                )
        } else {
            val bgBrush = remember(lineStyle, isLightBasemap) {
                val neutralFill = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill
                if (lineStyle != null) {
                    Brush.verticalGradient(listOf(lineStyle.bellGradientTop, lineStyle.bellGradientBottom))
                } else {
                    Brush.verticalGradient(listOf(neutralFill, neutralFill))
                }
            }
            val borderBrush = remember(lineStyle, hasUnreadGeneralAlerts) {
                when {
                    lineStyle != null -> liquidGlassTintedRimBrush(
                        accent = lineStyle.accent,
                        topWhiteAlpha = 0.56f,
                        midAccentAlpha = 0.48f,
                        bottomAccentAlpha = 0.90f,
                    )
                    hasUnreadGeneralAlerts -> liquidGlassRimBrush(topAlpha = 0.58f, midAlpha = 0.22f, bottomAlpha = 0.36f)
                    else -> liquidGlassRimBrush(topAlpha = 0.48f, midAlpha = 0.16f, bottomAlpha = 0.28f)
                }
            }
            Modifier
                .size(44.dp)
                .shadow(elevation = LiquidGlassElevation.MapCircleButton, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .glassOr(if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill)
                .background(bgBrush, CircleShape, alpha = if (lineStyle != null) 0.55f else 0f)
                .liquidGlassSpecularPress(
                    interactionSource = interaction,
                    tint = lineStyle?.accent ?: Color.White,
                )
                .border(
                    width = if (hasLineAlert) 1.5.dp else 1.dp,
                    brush = borderBrush,
                    shape = CircleShape,
                )
        }
        Box(
            modifier = buttonBoxModifier,
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (hasLineAlert || hasUnreadGeneralAlerts) {
                    ToBusIcons.NotificationsActive
                } else {
                    ToBusIcons.NotificationsNone
                },
                contentDescription = stringResource(R.string.cd_gtt_alerts),
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }

        AnimatedVisibility(
            visible = badgeCount > 0,
            enter = if (isReducedMotion) {
                EnterTransition.None
            } else {
                scaleIn(
                    initialScale = 0.6f,
                    animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                ) + fadeIn(tween(140))
            },
            exit = if (isReducedMotion) {
                ExitTransition.None
            } else {
                scaleOut(
                    targetScale = 0.6f,
                    animationSpec = tween(120),
                ) + fadeOut(tween(110))
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 2.dp, end = 2.dp),
        ) {
            val useLineBadgeColors = isLineAlertBadge && lineStyle != null
            val dotColor = when {
                isExpressive && useLineBadgeColors && expressiveBell != null -> expressiveBell.badgeContainer
                useLineBadgeColors -> lineStyle.accent
                isExpressive -> colorScheme.primary
                else -> Color(0xFF334155)
            }
            val badgeTextColor = when {
                isExpressive && useLineBadgeColors && expressiveBell != null -> expressiveBell.onBadge
                useLineBadgeColors -> lineStyle.onAccentInk
                isExpressive -> colorScheme.onPrimary
                else -> Color(0xFFE2E8F0)
            }
            Box(
                modifier = when {
                    isExpressive && displayedBadgeCount > 9 -> {
                        Modifier
                            .defaultMinSize(minWidth = 24.dp, minHeight = 20.dp)
                            .background(dotColor, RoundedCornerShape(999.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                            .testTag("gtt_alerts_unread_badge")
                    }
                    isExpressive -> {
                        Modifier
                            .size(21.dp)
                            .background(dotColor, ExpressiveSoftBurstShape)
                            .testTag("gtt_alerts_unread_badge")
                    }
                    else -> {
                        Modifier
                            .background(dotColor, CircleShape)
                            .border(
                                width = 1.dp,
                                color = if (useLineBadgeColors) Color(0xFF0A0A0E) else Color(0x66FFFFFF),
                                shape = CircleShape,
                            )
                            .padding(horizontal = if (displayedBadgeCount > 9) 4.dp else 5.dp, vertical = 1.dp)
                            .testTag("gtt_alerts_unread_badge")
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (displayedBadgeCount > 9) "9+" else "$displayedBadgeCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeTextColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** The location icon breathes while the position is being looked for, and is still in every other moment. */
@Composable
internal fun rememberLocatingAlpha(isLocating: Boolean): () -> Float {
    val isReducedMotion = LocalToBusReducedMotion.current
    val locatingAlphaState: State<Float>? = if (isLocating && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "gps_locating_pulse")
        transition.animateFloat(
            initialValue = 0.42f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 700),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "gps_locating_alpha",
        )
    } else {
        null
    }
    return { locatingAlphaState?.value ?: if (isLocating) 0.78f else 1f }
}

/** On tablets only: on phones the location is the island beside the line, under the thumb. */
@Composable
internal fun UserLocationGlassButton(
    isEnabled: Boolean,
    isLocating: Boolean,
    isLightBasemap: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = MapControlButton(
    isOn = isEnabled,
    icon = ToBusIcons.MyLocation,
    description = stringResource(R.string.cd_user_location),
    hapticKind = if (isEnabled) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON,
    isLightBasemap = isLightBasemap,
    iconAlpha = rememberLocatingAlpha(isLocating),
    onClick = onClick,
    modifier = modifier.testTag("user_location_button"),
)

/** On phones only: tablets open the settings from the side rail. */
@Composable
internal fun MapSettingsGlassButton(isLightBasemap: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) = MapControlButton(
    isOn = false,
    icon = Icons.Outlined.Settings,
    description = AppDestination.WIDGET.localizedLabel(),
    hapticKind = LightHapticKind.TAP_SOFT,
    isLightBasemap = isLightBasemap,
    onClick = onClick,
    modifier = modifier.testTag("nav_${AppDestination.WIDGET.route}"),
)

@Composable
private fun MapControlButton(
    isOn: Boolean,
    icon: ImageVector,
    description: String,
    hapticKind: LightHapticKind,
    isLightBasemap: Boolean,
    iconAlpha: () -> Float = { 1f },
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val iconTint by animateColorAsState(
        targetValue = when {
            isExpressive && isOn -> colorScheme.onPrimary
            isExpressive -> lerp(colorScheme.onSurface, colorScheme.onSurfaceVariant, 0.25f)
            isOn -> secondaryAccent
            else -> TextPrimary.copy(alpha = 0.88f)
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "map_control_icon_tint",
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = hapticKind,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val locationBoxModifier = if (isExpressive) {
            val pressed by interaction.collectIsPressedAsState()
            val expressiveCorner by animateDpAsState(
                targetValue = if (pressed || isOn) 12.dp else 23.dp,
                animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
                label = "map_control_btn_corner",
            )
            val expressiveShape = RoundedCornerShape(expressiveCorner)
            val gpsChrome = expressiveMapControlChrome(
                tone = if (isOn) {
                    ExpressiveMapChromeTone.PRIMARY_SOLID
                } else {
                    ExpressiveMapChromeTone.NEUTRAL
                },
                isLightBasemap = isLightBasemap,
                shadowElevationOverride = 8.dp,
            )
            val animatedGpsBg by animateColorAsState(
                targetValue = gpsChrome.containerColor,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "map_control_btn_bg",
            )
            val animatedGpsBorder by animateColorAsState(
                targetValue = gpsChrome.borderColor,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "map_control_btn_border",
            )
            Modifier
                .size(46.dp)
                .shadow(elevation = gpsChrome.shadowElevation, shape = expressiveShape, clip = false)
                .background(
                    color = animatedGpsBg,
                    shape = expressiveShape,
                )
                .border(
                    width = gpsChrome.borderWidth,
                    color = animatedGpsBorder,
                    shape = expressiveShape,
                )
        } else {
            val activeAlpha by animateFloatAsState(
                targetValue = if (isOn) 1f else 0f,
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "map_control_active_alpha",
            )
            val baseFill = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill
            val activeSheenBrush = remember(secondaryAccent, activeAlpha) {
                if (activeAlpha > 0.01f) {
                    Brush.verticalGradient(
                        listOf(
                            secondaryAccent.copy(alpha = 0.22f * activeAlpha),
                            secondaryAccent.copy(alpha = 0.08f * activeAlpha),
                            Color.Transparent,
                        ),
                    )
                } else {
                    null
                }
            }
            val inactiveRimBrush = remember {
                liquidGlassRimBrush(topAlpha = 0.46f, midAlpha = 0.15f, bottomAlpha = 0.26f)
            }
            val activeRimBrush = remember(secondaryAccent) {
                glassRim(
                    lit = secondaryAccent.copy(alpha = 0.90f),
                    side = Color.White.copy(alpha = 0.22f),
                    thrown = secondaryAccent.copy(alpha = 0.56f),
                )
            }
            Modifier
                .size(44.dp)
                .shadow(elevation = LiquidGlassElevation.MapCircleButton, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .glassOr(baseFill)
                .then(
                    if (activeSheenBrush != null) {
                        Modifier.background(activeSheenBrush, CircleShape)
                    } else {
                        Modifier
                    },
                )
                .liquidGlassSpecularPress(
                    interactionSource = interaction,
                    tint = if (isOn) secondaryAccent else Color.White,
                )
                .border(
                    width = if (isOn) 1.35.dp else 1.dp,
                    brush = if (isOn) activeRimBrush else inactiveRimBrush,
                    shape = CircleShape,
                )
        }
        Box(
            modifier = locationBoxModifier,
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = iconTint,
                modifier = Modifier
                    .size(19.dp)
                    .graphicsLayer { alpha = iconAlpha() },
            )
        }
    }
}

/** Real glass where the phone can draw it, else the smoked one filled with [fill]. */
@Composable
private fun Modifier.glassOr(fill: Color): Modifier = if (isRealGlass()) {
    this.realGlass({ 99.dp })
} else {
    background(fill, CircleShape).background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
}
