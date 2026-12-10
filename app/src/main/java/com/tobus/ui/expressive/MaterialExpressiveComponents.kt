package com.tobus.ui.expressive

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.glass.HeroEntranceText
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Material You tonal triad roles for balanced Material 3 Expressive color-blocking.
 */
enum class ExpressiveTonalRole {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    ;

    val containerColor: Color
        @Composable @ReadOnlyComposable
        get() = when (this) {
            PRIMARY -> MaterialTheme.colorScheme.primaryContainer
            SECONDARY -> MaterialTheme.colorScheme.secondaryContainer
            TERTIARY -> MaterialTheme.colorScheme.tertiaryContainer
        }

    val onContainerColor: Color
        @Composable @ReadOnlyComposable
        get() = when (this) {
            PRIMARY -> MaterialTheme.colorScheme.onPrimaryContainer
            SECONDARY -> MaterialTheme.colorScheme.onSecondaryContainer
            TERTIARY -> MaterialTheme.colorScheme.onTertiaryContainer
        }
}

private val ExpressiveSectionPalette: List<Pair<Shape, ExpressiveTonalRole>> = listOf(
    ExpressiveCookie7Shape to ExpressiveTonalRole.PRIMARY,
    ExpressiveCloverShape to ExpressiveTonalRole.TERTIARY,
    ExpressiveSoftBurstShape to ExpressiveTonalRole.SECONDARY,
    ExpressiveSquircleShape to ExpressiveTonalRole.PRIMARY,
    ExpressiveCookie9Shape to ExpressiveTonalRole.TERTIARY,
)

private val CanonicalSectionStyles: Map<String, Pair<Shape, ExpressiveTonalRole>> = mapOf(
    "ASPETTO E MAPPA" to (ExpressiveCookie7Shape to ExpressiveTonalRole.PRIMARY),
    "APPEARANCE & MAP" to (ExpressiveCookie7Shape to ExpressiveTonalRole.PRIMARY),
    "NOTIFICHE E AVVISI" to (ExpressiveCloverShape to ExpressiveTonalRole.TERTIARY),
    "NOTIFICATIONS & ALERTS" to (ExpressiveCloverShape to ExpressiveTonalRole.TERTIARY),
    "LINEA E PREFERITI" to (ExpressiveSoftBurstShape to ExpressiveTonalRole.SECONDARY),
    "LINE & FAVORITES" to (ExpressiveSoftBurstShape to ExpressiveTonalRole.SECONDARY),
    "WIDGET HOME" to (ExpressiveSquircleShape to ExpressiveTonalRole.PRIMARY),
    "HOME WIDGETS" to (ExpressiveSquircleShape to ExpressiveTonalRole.PRIMARY),
    "AVANZATE" to (ExpressiveCookie9Shape to ExpressiveTonalRole.TERTIARY),
    "ADVANCED" to (ExpressiveCookie9Shape to ExpressiveTonalRole.TERTIARY),
    "APP, BACKUP E SUPPORTO" to (ExpressiveCloverShape to ExpressiveTonalRole.SECONDARY),
    "APP, BACKUP & SUPPORT" to (ExpressiveCloverShape to ExpressiveTonalRole.SECONDARY),
)

private val ExpressiveTitlePreservedTokens: Map<String, String> = mapOf(
    "gtt" to "GTT",
    "gps" to "GPS",
    "mqtt" to "MQTT",
    "apk" to "APK",
    "tobus" to "ToBus",
    "home" to "Home",
)

internal fun formatExpressiveSectionTitle(rawTitle: String): String {
    val trimmed = rawTitle.trim()
    if (trimmed.isEmpty()) return trimmed
    val base = trimmed.lowercase().replaceFirstChar { it.titlecase() }
    return Regex("\\b[A-Za-z]+\\b").replace(base) { match ->
        val token = match.value
        ExpressiveTitlePreservedTokens[token.lowercase()] ?: token
    }
}

/**
 * Deterministically assigns a cohesive Material 3 Expressive organic shape and tonal role
 * to a section header so adjacent sections alternate harmoniously without manual boilerplate.
 */
fun expressiveSectionStyleForKey(key: String): Pair<Shape, ExpressiveTonalRole> {
    val normalized = key.trim().uppercase()
    CanonicalSectionStyles[normalized]?.let { return it }
    val idx = (normalized.hashCode() and Int.MAX_VALUE) % ExpressiveSectionPalette.size
    return ExpressiveSectionPalette[idx]
}

/**
 * Android 16 Material 3 Expressive editorial hero header with oversized Bricolage Grotesque
 * typography and a signature organic Cookie-9 emblem medallion.
 */
@Composable
fun ExpressiveSettingsHeroHeader(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ExpressiveOrganicBadge(
            shape = ExpressiveCookie9Shape,
            containerColor = cs.primaryContainer,
            size = 54.dp,
            restingRotationDegrees = -8f,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.onPrimaryContainer,
                modifier = Modifier.size(26.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            HeroEntranceText(
                text = title,
                key = "expressive_hero_$title",
                style = MaterialTheme.typography.headlineMedium,
                color = cs.onSurface,
                maxLines = 2,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Editorial Material 3 Expressive section header pairing an organic tonal medallion
 * with bold Bricolage Grotesque title typography and an optional high-contrast pill badge.
 */
@Composable
fun ExpressiveSettingsSectionHeader(
    title: String,
    icon: ImageVector,
    trailingBadge: String? = null,
    modifier: Modifier = Modifier,
) {
    val (badgeShape, tonalRole) = remember(title) { expressiveSectionStyleForKey(title) }
    val displayTitle = remember(title) {
        formatExpressiveSectionTitle(title)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(tonalRole.containerColor, badgeShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tonalRole.onContainerColor,
                modifier = Modifier.size(19.dp),
            )
        }
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!trailingBadge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .background(tonalRole.containerColor, RoundedCornerShape(999.dp))
                    .padding(horizontal = 11.dp, vertical = 4.dp),
            ) {
                Text(
                    text = trailingBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = tonalRole.onContainerColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun rememberExpressivePressedShape(
    restingShape: Shape,
    pressed: Boolean,
    isReducedMotion: Boolean,
): Shape {
    if (restingShape !is RoundedCornerShape) {
        return if (pressed) RoundedCornerShape(12.dp) else restingShape
    }
    val density = LocalDensity.current
    val pressedPx = with(density) { 12.dp.toPx() }
    val refSize = Size(1000f, 1000f)
    val animSpec = if (isReducedMotion) snap<Float>() else expressiveFastSpatial()
    val ts by animateFloatAsState(
        targetValue = if (pressed) pressedPx else restingShape.topStart.toPx(refSize, density),
        animationSpec = animSpec,
        label = "exp_card_ts",
    )
    val te by animateFloatAsState(
        targetValue = if (pressed) pressedPx else restingShape.topEnd.toPx(refSize, density),
        animationSpec = animSpec,
        label = "exp_card_te",
    )
    val bs by animateFloatAsState(
        targetValue = if (pressed) pressedPx else restingShape.bottomStart.toPx(refSize, density),
        animationSpec = animSpec,
        label = "exp_card_bs",
    )
    val be by animateFloatAsState(
        targetValue = if (pressed) pressedPx else restingShape.bottomEnd.toPx(refSize, density),
        animationSpec = animSpec,
        label = "exp_card_be",
    )
    return RoundedCornerShape(
        topStart = ts.coerceAtLeast(0f),
        topEnd = te.coerceAtLeast(0f),
        bottomStart = bs.coerceAtLeast(0f),
        bottomEnd = be.coerceAtLeast(0f),
    )
}

/**
 * Android 16 Material 3 Expressive nested tonal toggle card:
 * Borderless surface-container pill with elastic press corner morph (`restingShape -> 12dp`),
 * vibrant organic icon medallion, and expressive check/close switch.
 */
@Composable
fun ExpressiveToggleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    restingShape: Shape = RoundedCornerShape(20.dp),
) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val shape = rememberExpressivePressedShape(
        restingShape = restingShape,
        pressed = pressed,
        isReducedMotion = isReducedMotion,
    )
    val cardFill by animateColorAsState(
        targetValue = when {
            pressed -> cs.secondaryContainer.copy(alpha = 0.72f)
            else -> cs.surfaceContainerLowest
        },
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "exp_toggle_card_fill",
    )
    val iconContainer by animateColorAsState(
        targetValue = if (checked) cs.primary else cs.surfaceContainerHighest,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "exp_toggle_icon_bg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (checked) cs.onPrimary else cs.onSurfaceVariant,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "exp_toggle_icon_tint",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(cardFill, shape)
            .semantics(mergeDescendants = true) {}
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            )
            .padding(horizontal = 13.dp, vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(iconContainer, ExpressiveSquircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = null,
            interactionSource = interaction,
        )
    }
}

/**
 * Android 16 Material 3 Expressive borderless tonal action card (sibling of [ExpressiveToggleCard]):
 * `surfaceContainerLowest` container, `ExpressiveSquircleShape` icon medallion in
 * `secondaryContainer` / `primaryContainer`, trailing tonal pill or chevron circle, and elastic
 * corner morph (`restingShape -> 12dp`) on press.
 */
@Composable
fun ExpressiveActionCard(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    usePrimaryMedallion: Boolean = false,
    subtitleColor: Color? = null,
    trailingLabel: String? = null,
    trailingIcon: ImageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
    trailingContentDescription: String? = null,
    trailingIconRotation: Float = 0f,
    restingShape: Shape = RoundedCornerShape(20.dp),
    testTag: String? = null,
    trailingTestTag: String? = null,
    onTitleClick: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val shape = rememberExpressivePressedShape(
        restingShape = restingShape,
        pressed = pressed && enabled,
        isReducedMotion = isReducedMotion,
    )
    val cardFill by animateColorAsState(
        targetValue = if (pressed && enabled) cs.secondaryContainer.copy(alpha = 0.72f) else cs.surfaceContainerLowest,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "exp_action_card_fill",
    )
    val medallionBg = if (usePrimaryMedallion) cs.primaryContainer else cs.secondaryContainer
    val medallionTint = if (usePrimaryMedallion) cs.onPrimaryContainer else cs.onSecondaryContainer

    val rowClickableModifier = if (onTitleClick == null) {
        if (enabled) {
            Modifier.clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onClick()
                },
            )
        } else {
            Modifier.semantics { disabled() }
        }
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(cardFill, shape)
            .then(rowClickableModifier)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(medallionBg, ExpressiveSquircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = medallionTint,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        val titleInteraction = remember { MutableInteractionSource() }
        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (onTitleClick != null) {
                        Modifier.clickable(
                            interactionSource = titleInteraction,
                            indication = null,
                            onClick = onTitleClick,
                        )
                    } else {
                        Modifier
                    },
                ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor ?: cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        if (trailingLabel != null) {
            val pillInteraction = remember { MutableInteractionSource() }
            val pillClickable = if (onTitleClick != null) {
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = pillInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            onClick()
                        },
                    )
                } else {
                    Modifier.semantics { disabled() }
                }
            } else {
                Modifier
            }
            Box(
                modifier = Modifier
                    .widthIn(min = 48.dp)
                    .heightIn(min = if (onTitleClick != null) 48.dp else 36.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        color = if (enabled) cs.secondaryContainer else cs.surfaceContainerHighest,
                        shape = RoundedCornerShape(999.dp),
                    )
                    .then(pillClickable)
                    .then(if (trailingTestTag != null) Modifier.testTag(trailingTestTag) else Modifier)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = trailingLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) cs.onSecondaryContainer else cs.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(cs.surfaceContainerHighest, CircleShape)
                    .then(if (trailingTestTag != null) Modifier.testTag(trailingTestTag) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = trailingContentDescription,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = trailingIconRotation },
                )
            }
        }
    }
}

/**
 * Reusable Material 3 Expressive borderless tonal status pill with optional crisp indicator dot.
 */
@Composable
fun ExpressiveStatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    useCloverDot: Boolean = false,
) {
    Row(
        modifier = modifier
            .background(containerColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(if (useCloverDot) 8.dp else 6.dp)
                    .background(dotColor, if (useCloverDot) ExpressiveCloverShape else CircleShape),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Reusable Material 3 Expressive loading panel combining the signature morphing polygon loader
 * and animated wavy progress bar inside a calm tonal card.
 */
@Composable
fun ExpressiveLoadingCard(
    message: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(cs.surfaceContainerHigh, RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExpressiveMorphingLoader(
            size = 48.dp,
            containerColor = cs.primaryContainer,
            indicatorColor = cs.primary,
        )
        ExpressiveWavyProgressBar(
            progress = 0.62f,
            activeColor = cs.primary,
            trackColor = cs.secondaryContainer,
            height = 10.dp,
            strokeWidth = 3.5.dp,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.labelMedium,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal enum class ExpressiveMapChromeTone {
    NEUTRAL,
    MUTED_NEUTRAL,
    PRIMARY_TONAL,
    TERTIARY_TONAL,
    PRIMARY_SOLID,
    INSPECTOR_SURFACE,
}

internal data class ExpressiveMapChromeSpec(
    val containerColor: Color,
    val borderColor: Color,
    val borderWidth: Dp,
    val shadowElevation: Dp,
)

/**
 * Calibrated Material 3 Expressive surface, hairline border, and elevation spec for floating
 * interactive pills, chips, and docks rendered directly over map basemaps (Light, Dark, Satellite).
 * Keeps surfaces 100% opaque and framed with a restrained tonal hairline so interactive controls
 * separate crisply from map roads, labels, and satellite imagery in both Light & Dark system themes.
 */
@Composable
internal fun expressiveMapControlChrome(
    tone: ExpressiveMapChromeTone,
    isLightBasemap: Boolean,
    shadowElevationOverride: Dp? = null,
): ExpressiveMapChromeSpec {
    val cs = MaterialTheme.colorScheme
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    return remember(cs, isDarkSurface, isLightBasemap, tone, shadowElevationOverride) {
        val container = when (tone) {
            ExpressiveMapChromeTone.NEUTRAL -> if (isDarkSurface) {
                lerp(cs.surfaceContainerHigh, cs.secondaryContainer, 0.18f)
            } else {
                lerp(cs.surfaceContainerLowest, cs.primaryContainer, 0.14f)
            }

            ExpressiveMapChromeTone.MUTED_NEUTRAL -> if (isDarkSurface) {
                lerp(cs.surfaceContainerHigh, cs.surfaceContainer, 0.30f)
            } else {
                lerp(cs.surfaceContainerLow, cs.surfaceContainer, 0.25f)
            }

            ExpressiveMapChromeTone.PRIMARY_TONAL -> cs.primaryContainer
            ExpressiveMapChromeTone.TERTIARY_TONAL -> cs.tertiaryContainer
            ExpressiveMapChromeTone.PRIMARY_SOLID -> cs.primary
            ExpressiveMapChromeTone.INSPECTOR_SURFACE -> cs.surfaceContainerLow
        }

        val border = when (tone) {
            ExpressiveMapChromeTone.NEUTRAL -> when {
                isDarkSurface && !isLightBasemap ->
                    lerp(cs.outlineVariant, cs.onSurface, 0.28f).copy(alpha = 0.64f)
                isDarkSurface ->
                    cs.outlineVariant.copy(alpha = 0.80f)
                isLightBasemap ->
                    lerp(cs.outlineVariant, cs.outline, 0.38f).copy(alpha = 0.78f)
                else ->
                    cs.outlineVariant.copy(alpha = 0.72f)
            }

            ExpressiveMapChromeTone.MUTED_NEUTRAL -> if (isDarkSurface) {
                lerp(cs.outlineVariant, cs.onSurface, 0.18f).copy(alpha = 0.48f)
            } else {
                cs.outlineVariant.copy(alpha = 0.70f)
            }

            ExpressiveMapChromeTone.PRIMARY_TONAL -> if (isDarkSurface) {
                lerp(cs.outline, cs.primary, 0.48f).copy(alpha = 0.62f)
            } else {
                cs.primary.copy(alpha = 0.32f)
            }

            ExpressiveMapChromeTone.TERTIARY_TONAL -> if (isDarkSurface) {
                lerp(cs.outline, cs.tertiary, 0.48f).copy(alpha = 0.62f)
            } else {
                cs.tertiary.copy(alpha = 0.34f)
            }

            ExpressiveMapChromeTone.PRIMARY_SOLID -> lerp(
                cs.primary,
                cs.onPrimary,
                0.28f,
            ).copy(alpha = if (isDarkSurface) 0.56f else 0.36f)

            ExpressiveMapChromeTone.INSPECTOR_SURFACE -> if (isDarkSurface) {
                lerp(cs.outlineVariant, cs.onSurface, 0.22f).copy(alpha = 0.56f)
            } else {
                cs.outlineVariant.copy(alpha = 0.78f)
            }
        }

        val defaultShadow = when (tone) {
            ExpressiveMapChromeTone.NEUTRAL -> 8.dp
            ExpressiveMapChromeTone.MUTED_NEUTRAL -> 4.dp
            ExpressiveMapChromeTone.PRIMARY_TONAL -> 9.dp
            ExpressiveMapChromeTone.TERTIARY_TONAL -> 8.dp
            ExpressiveMapChromeTone.PRIMARY_SOLID -> 9.dp
            ExpressiveMapChromeTone.INSPECTOR_SURFACE -> 16.dp
        }

        ExpressiveMapChromeSpec(
            containerColor = container,
            borderColor = border,
            borderWidth = 1.dp,
            shadowElevation = shadowElevationOverride ?: defaultShadow,
        )
    }
}
