package com.tobus.ui.map

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.tr
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.realGlass
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Top-level destinations, compact dock dimensions, return-to-map pill, and detached location island.
 */
internal enum class AppDestination(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    MAP("map_screen", ToBusIcons.MapRounded, ToBusIcons.MapOutlined),
    WIDGET("widget_studio_screen", Icons.Rounded.Settings, Icons.Outlined.Settings);

    fun localizedLabel(): String = when (this) {
        MAP -> tr("Mappa", "Map")
        WIDGET -> tr("Impostazioni", "Settings")
    }
}

private val NavSliderShape = RoundedCornerShape(999.dp)
internal val NavGlassRimBrush = liquidGlassRimBrush(
    topAlpha = 0.45f,
    midAlpha = 0.16f,
    bottomAlpha = 0.25f,
)

internal val CompactDockHeight: Dp = 52.dp
internal val DetachedIslandSize: Dp = 52.dp
internal val DetachedIslandGap: Dp = 12.dp

/**
 * Sleek 52 dp height at 1.0x–1.15x, breathing up gently (max 58 dp) at 1.3x–1.4x+ font scales
 * so two-line fleet text and micro favorite dots never crowd vertically.
 */
internal fun computeCompactDockHeight(fontScale: Float = 1f): Dp =
    (52f + (fontScale - 1.15f).coerceAtLeast(0f) * 20f).coerceIn(52f, 58f).dp

/**
 * Compact, content-hugging primary line island width on smartphone:
 * keeps balanced breathing room on both sides like a true floating Dynamic Island at 1.0x,
 * widens smoothly for larger font scales, and stays crash-proof even on ultra-narrow foldable cover screens.
 */
internal fun computeMapLineDockWidth(availableWidth: Dp, fontScale: Float = 1f): Dp {
    val islandSize = computeCompactDockHeight(fontScale)
    val maxForPrimary = (availableWidth - 32.dp - islandSize - DetachedIslandGap)
        .coerceAtLeast(140.dp)
    val minForPrimary = minOf(184.dp, maxForPrimary)
    val preferred = (212f + (fontScale - 1f).coerceAtLeast(0f) * 110f).dp
    return preferred.coerceIn(minForPrimary, maxForPrimary)
}

/** Compact return-to-map island width on Settings, widening smoothly with font scale so "Mappa" never crowds. */
internal fun computeSettingsReturnPillWidth(fontScale: Float, availableWidth: Dp): Dp {
    val islandSize = computeCompactDockHeight(fontScale)
    val maxForPair = (availableWidth - 32.dp - islandSize - DetachedIslandGap)
        .coerceAtLeast(112.dp)
    val minForPair = minOf(124.dp, maxForPair)
    return (126f + (fontScale - 1f).coerceAtLeast(0f) * 84f).dp.coerceIn(minForPair, maxForPair)
}

/**
 * Compact return-to-map pill displayed inside the primary Dynamic Island while on Settings.
 * Alone in the middle: the location island beside it belongs to the map and tucks away.
 */
@Composable
internal fun SettingsReturnToMapPillContent(
    onReturnToMap: () -> Unit,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val view = LocalView.current
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val mapLabel = AppDestination.MAP.localizedLabel()
    val backToMapA11y = tr("Torna alla mappa", "Back to map")

    Row(
        modifier = modifier
            .fillMaxSize()
            .clip(NavSliderShape)
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.liquidGlassSpecularPress(
                        interactionSource = interaction,
                        tint = primaryAccent,
                        pressAlpha = 0.20f,
                    )
                },
            )
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                selected = false
                contentDescription = backToMapA11y
            }
            .then(
                if (enabled) {
                    Modifier.selectable(
                        selected = false,
                        interactionSource = interaction,
                        indication = null,
                        enabled = true,
                        role = Role.Tab,
                    ) {
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        onReturnToMap()
                    }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 18.dp)
            .testTag("nav_${AppDestination.MAP.route}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = ToBusIcons.MapRounded,
            contentDescription = null,
            tint = if (isExpressive) MaterialTheme.colorScheme.primary else primaryAccent,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = mapLabel,
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The location, as a round island beside the line: under the thumb because it is what one taps most after the line, and what
 * makes the row of nearby vehicles appear above. The settings, opened rarely, are at the top. Detached from the pill so that a
 * swipe between favourite lines cannot reach it.
 */
@Composable
internal fun DetachedLocationIslandButton(
    isOn: Boolean,
    isLocating: Boolean,
    isLightBasemap: Boolean,
    enabled: Boolean = true,
    size: Dp = DetachedIslandSize,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = when {
            isReducedMotion -> 1f
            pressed -> if (isExpressive) 0.90f else 0.94f
            else -> 1f
        },
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> LiquidGlassMotion.silkyFast()
        },
        label = "detached_location_scale",
    )
    val locationLabel = stringResource(R.string.cd_user_location)
    val iconAlpha = rememberLocatingAlpha(isLocating)
    val tapModifier = Modifier
        .toggleable(value = isOn, interactionSource = interaction, indication = null, enabled = enabled, role = Role.Switch) {
            performLightHaptic(view, if (isOn) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON)
            onClick()
        }
        .semantics { contentDescription = locationLabel }
        .testTag("user_location_button")

    if (isExpressive) {
        val cornerDp by animateDpAsState(
            targetValue = when {
                pressed -> 14.dp
                isOn -> 16.dp
                else -> size / 2f
            },
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "detached_location_exp_corner",
        )
        val chrome = expressiveMapControlChrome(
            tone = if (isOn) {
                ExpressiveMapChromeTone.PRIMARY_SOLID
            } else {
                ExpressiveMapChromeTone.NEUTRAL
            },
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 11.dp,
        )
        val fill by animateColorAsState(
            targetValue = chrome.containerColor,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastEffects(),
            label = "detached_location_exp_fill",
        )
        val borderColor by animateColorAsState(
            targetValue = chrome.borderColor,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastEffects(),
            label = "detached_location_exp_border",
        )
        val iconTint by animateColorAsState(
            targetValue = if (isOn) colorScheme.onPrimary else colorScheme.onSurface,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastEffects(),
            label = "detached_location_exp_tint",
        )
        val shape = RoundedCornerShape(cornerDp)
        Surface(
            modifier = modifier
                .size(size)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .then(tapModifier),
            shape = shape,
            color = fill,
            shadowElevation = chrome.shadowElevation,
            border = BorderStroke(chrome.borderWidth, borderColor),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = ToBusIcons.MyLocation,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer { alpha = iconAlpha() },
                )
            }
        }
        return
    }

    val realGlassNow = isRealGlass()
    val fallbackFill by animateColorAsState(
        targetValue = if (isLightBasemap) {
            OverlayPillLightMapFill
        } else {
            Color(0xFB10131C)
        },
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
        label = "detached_location_glass_fill",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isOn) secondaryAccent else TextPrimary.copy(alpha = 0.90f),
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
        label = "detached_location_glass_tint",
    )
    val activeAccentWash = remember(secondaryAccent) {
        Brush.verticalGradient(
            colors = listOf(
                secondaryAccent.copy(alpha = 0.26f),
                secondaryAccent.copy(alpha = 0.08f),
                Color.Transparent,
            ),
        )
    }
    val activeRimBrush = remember(secondaryAccent) {
        liquidGlassTintedRimBrush(
            accent = secondaryAccent,
            topWhiteAlpha = 0.68f,
            midAccentAlpha = 0.36f,
            bottomAccentAlpha = 0.56f,
        )
    }
    val circleShape = RoundedCornerShape(999.dp)
    Surface(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(tapModifier),
        shape = circleShape,
        color = if (realGlassNow) Color.Transparent else fallbackFill,
        shadowElevation = LiquidGlassElevation.DockCollapsed,
        border = when {
            isOn -> BorderStroke(1.35.dp, activeRimBrush)
            realGlassNow -> null
            else -> BorderStroke(1.2.dp, NavGlassRimBrush)
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (realGlassNow) {
                        Modifier.realGlass(
                            corner = { size / 2f },
                            veil = Color(0x9410141F),
                            blur = 6.dp,
                            edge = 20.dp,
                            bend = 30.dp,
                            isOverPages = true,
                        )
                    } else {
                        Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush)
                    },
                )
                .then(if (isOn) Modifier.background(activeAccentWash) else Modifier)
                .liquidGlassSpecularPress(
                    interactionSource = interaction,
                    tint = if (isOn) secondaryAccent else Color.White,
                    pressAlpha = 0.22f,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ToBusIcons.MyLocation,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer { alpha = iconAlpha() },
            )
        }
    }
}
