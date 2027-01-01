// Header bar, inline Maps pill, ghost action buttons, and expanded touch-target hit-testing for the stop arrivals inspector card.
package com.tobus.ui.stopcard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.R
import com.tobus.core.tr
import com.tobus.data.model.transit.StopArrival
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LocalClosesFromHandle
import com.tobus.ui.glass.DirectionColorBadge
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LocalDynamicIslandHeaderDragModifier
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.InteractiveStopSignBadge
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Destination in the header, only where a single line calls: at Porta Palazzo "→ Hermada Cap" was the one of the 3 above
 * the rows of four lines, each with its own (31/12/2026).
 */
internal fun headerTerminus(terminus: String?, stopLines: List<String>, arrivals: List<StopArrival>): String? =
    terminus.takeIf { timetableLinesForEmptyStop("", stopLines + arrivals.map { it.lineCode }).size <= 1 }

@Composable
internal fun StopArrivalsCardHeader(
    stopKey: String,
    displayStopName: String,
    displayCode: String,
    shortTerminus: String?,
    isServedBothWays: Boolean,
    badgeAccent: Color,
    favoriteAccent: Color,
    isFavorite: Boolean,
    isLoading: Boolean,
    hasImminentArrival: Boolean,
    isMetro: Boolean,
    canOpenInMaps: Boolean,
    onOpenInMaps: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    playHeaderButtonHaptics: Boolean = true,
    expandedTouchTargets: StopHeaderExpandedTouchTargets? = null,
) {
    val headerDragModifier = LocalDynamicIslandHeaderDragModifier.current
    val isReducedMotion = LocalToBusReducedMotion.current
    var prevFavorite by remember(displayCode) { mutableStateOf(isFavorite) }
    val favIconBounceScale = remember(displayCode) { Animatable(1f) }
    LaunchedEffect(displayCode, isFavorite, isReducedMotion) {
        if (!prevFavorite && isFavorite && !isReducedMotion) {
            try {
                favIconBounceScale.snapTo(1f)
                favIconBounceScale.animateTo(
                    targetValue = 1.26f,
                    animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing),
                )
                favIconBounceScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.45f, stiffness = 540f),
                )
            } finally {
                favIconBounceScale.snapTo(1f)
            }
        } else if (!isFavorite) {
            favIconBounceScale.snapTo(1f)
        }
        prevFavorite = isFavorite
    }

    val isExpressiveHeader = ToBusThemeTokens.isExpressive
    val headerColorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(headerDragModifier)
            .padding(
                start = 15.dp,
                end = 12.dp,
                top = 10.dp,
                bottom = if (isExpressiveHeader) 14.dp else 11.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InteractiveStopSignBadge(
            badgeAccent = badgeAccent,
            isFavorite = isFavorite,
            isLoading = isLoading,
            hasImminentArrival = hasImminentArrival,
            stopKey = stopKey,
            isMetro = isMetro,
            modifier = Modifier.testTag("selected_stop_icon_badge"),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (isExpressiveHeader) 8.dp else 7.dp),
        ) {
            // Line 1: Stop name (up to 2 lines for long Turin stop names) + compact utility actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayStopName,
                    style = MaterialTheme.typography.titleMedium.copy(lineHeight = 19.sp),
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("selected_stop_title"),
                )
                Spacer(modifier = Modifier.width(6.dp))
                val actionHeight = 28.dp
                val actionDiscSize = 28.dp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isExpressiveHeader) 4.dp else 2.dp),
                ) {
                    StopHeaderGhostActionButton(
                        icon = if (isFavorite) Icons.Rounded.Star else ToBusIcons.StarOutline,
                        contentDescription = if (isFavorite) {
                            tr("Rimuovi fermata dai preferiti", "Remove stop from favorites")
                        } else {
                            tr("Salva fermata nei preferiti", "Save stop to favorites")
                        },
                        tint = if (isFavorite) favoriteAccent else TextSubtitle.copy(alpha = 0.78f),
                        iconSize = 17.dp,
                        buttonWidth = 34.dp,
                        buttonHeight = actionHeight,
                        discSize = actionDiscSize,
                        activeHaloColor = if (isFavorite) favoriteAccent else Color.Unspecified,
                        iconScaleProvider = { favIconBounceScale.value },
                        hapticKind = if (!playHeaderButtonHaptics) {
                            null
                        } else if (isFavorite) {
                            LightHapticKind.TOGGLE_OFF
                        } else {
                            LightHapticKind.FAVORITE_ADD
                        },
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                expandedTouchTargets?.favoriteRect = coords.boundsInRoot()
                            }
                            .testTag("favorite_stop_button"),
                    )
                    StopHeaderGhostActionButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = tr("Aggiorna arrivi", "Refresh arrivals"),
                        tint = if (isLoading) {
                            if (isExpressiveHeader) headerColorScheme.primary else badgeAccent
                        } else {
                            TextSubtitle.copy(alpha = 0.78f)
                        },
                        iconSize = 17.dp,
                        buttonWidth = 34.dp,
                        buttonHeight = actionHeight,
                        discSize = actionDiscSize,
                        spinning = isLoading,
                        hapticKind = if (playHeaderButtonHaptics) LightHapticKind.TAP_SOFT else null,
                        onClick = onRefresh,
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                expandedTouchTargets?.refreshRect = coords.boundsInRoot()
                            }
                            .testTag("refresh_stop_arrivals_button"),
                    )
                    if (!LocalClosesFromHandle.current) {
                        StopHeaderGhostActionButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = TextSubtitle.copy(alpha = 0.88f),
                            iconSize = 15.dp,
                            buttonWidth = 34.dp,
                            buttonHeight = actionHeight,
                            discSize = actionDiscSize,
                            showSubtleBackdrop = true,
                            hapticKind = if (playHeaderButtonHaptics) LightHapticKind.SHEET_CLOSE else null,
                            onClick = onClose,
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    expandedTouchTargets?.closeRect = coords.boundsInRoot()
                                }
                                .testTag("close_stop_card_button"),
                        )
                    }
                }
            }

            // Line 2: Stop code + direction badge + compact inline Maps pill aligned cleanly on the same centerline
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("selected_stop_meta_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "#$displayCode",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSubtitle,
                    maxLines = 1,
                    softWrap = false,
                )
                if (shortTerminus != null || isServedBothWays) {
                    DirectionColorBadge(
                        label = if (isServedBothWays) tr("2 direzioni", "2 directions") else shortTerminus.orEmpty(),
                        accent = badgeAccent,
                        prefix = if (isServedBothWays) null else "→",
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (canOpenInMaps) {
                    StopMapsPillButton(
                        onClick = onOpenInMaps,
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                expandedTouchTargets?.mapsRect = coords.boundsInRoot()
                            }
                            .testTag("open_stop_in_maps_button"),
                    )
                }
            }
        }
    }
}

@Composable
private fun StopMapsPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val isReducedMotion = LocalToBusReducedMotion.current
    val fill by animateColorAsState(
        targetValue = when {
            isExpressive && pressed -> colorScheme.primaryContainer
            isExpressive -> colorScheme.surfaceContainerHighest
            pressed -> Color(0x2CFFFFFF)
            else -> Color(0x16FFFFFF)
        },
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> com.tobus.ui.expressive.expressiveDefaultEffects()
            else -> tween(durationMillis = 150)
        },
        label = "stop_maps_pill_fill",
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            isExpressive && pressed -> colorScheme.onPrimaryContainer
            isExpressive -> colorScheme.onSurfaceVariant
            else -> TextPrimary.copy(alpha = 0.86f)
        },
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> com.tobus.ui.expressive.expressiveDefaultEffects()
            else -> tween(durationMillis = 150)
        },
        label = "stop_maps_pill_tint",
    )
    val pillCorner by animateDpAsState(
        targetValue = if (isExpressive && pressed && !isReducedMotion) 8.dp else 12.dp,
        animationSpec = if (isExpressive && !isReducedMotion) {
            com.tobus.ui.expressive.expressiveFastSpatial()
        } else {
            snap()
        },
        label = "stop_maps_pill_corner",
    )
    val border = when {
        isExpressive && pressed -> colorScheme.primary.copy(alpha = 0.36f)
        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.40f)
        pressed -> Color(0x48FFFFFF)
        else -> Color(0x28FFFFFF)
    }
    val pillShape = RoundedCornerShape(pillCorner)

    // Compact pill aligned cleanly to Line 2 height (24dp) without invisible vertical bloat
    Box(
        modifier = modifier
            .size(width = 36.dp, height = 24.dp)
            .glassInteractive(interactionSource = interactionSource, onClick = onClick)
            .then(
                if (isExpressive) {
                    Modifier
                        .background(fill, pillShape)
                        .border(0.75.dp, border, pillShape)
                } else {
                    Modifier
                        .clip(pillShape)
                        .background(fill, pillShape)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                        .liquidGlassSpecularPress(interactionSource)
                        .border(
                            width = 1.dp,
                            brush = if (pressed) {
                                LiquidGlassBrushes.SubtleCircleActiveRimBrush
                            } else {
                                LiquidGlassBrushes.SubtleCircleRimBrush
                            },
                            shape = pillShape,
                        )
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ToBusIcons.Directions,
            contentDescription = stringResource(R.string.cd_open_stop_in_maps),
            tint = iconTint,
            modifier = Modifier.size(15.dp),
        )
    }
}

/**
 * Low-profile, visually calm header icon button with configurable hit-box dimensions around a 30dp visual disc.
 */
@Composable
internal fun StopHeaderGhostActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 48.dp,
    buttonWidth: Dp = buttonSize,
    buttonHeight: Dp = buttonSize,
    discSize: Dp = 30.dp,
    showSubtleBackdrop: Boolean = false,
    activeHaloColor: Color = Color.Unspecified,
    forceCircleShape: Boolean = false,
    backdropFillOverride: Color = Color.Unspecified,
    backdropBorderOverride: Color = Color.Unspecified,
    spinning: Boolean = false,
    hapticKind: com.tobus.ui.foundation.LightHapticKind? = com.tobus.ui.foundation.LightHapticKind.TAP_SOFT,
    iconScaleProvider: () -> Float = { 1f },
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val rotationState: State<Float>? = if (spinning && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "stop_header_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "stop_header_spin_angle",
        )
    } else {
        null
    }

    val hasActiveHalo = activeHaloColor != Color.Unspecified
    val hasFillOverride = backdropFillOverride != Color.Unspecified
    val hasBorderOverride = backdropBorderOverride != Color.Unspecified
    val activeScaleState = animateFloatAsState(
        targetValue = if (hasActiveHalo && !isExpressive) 1.05f else 1f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> LiquidGlassMotion.silkyFast()
        },
        label = "stop_header_active_scale",
    )
    val discShape = if (isExpressive && !forceCircleShape) {
        val expressiveCorner by animateDpAsState(
            targetValue = if (pressed || hasActiveHalo) 9.dp else 15.dp,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "stop_header_corner",
        )
        RoundedCornerShape(expressiveCorner)
    } else {
        CircleShape
    }
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
        label = "stop_header_tint",
    )
    val targetBackdropFill = when {
        hasFillOverride && pressed -> androidx.compose.ui.graphics.lerp(backdropFillOverride, tint, 0.18f)
        hasFillOverride -> backdropFillOverride
        isExpressive && pressed -> colorScheme.primaryContainer
        isExpressive && hasActiveHalo -> activeHaloColor.copy(alpha = 0.16f)
        isExpressive && showSubtleBackdrop -> colorScheme.surfaceContainerHighest
        pressed -> Color(0x28FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.18f)
        showSubtleBackdrop -> Color(0x16FFFFFF)
        else -> Color.Transparent
    }
    val backdropFill by animateColorAsState(
        targetValue = targetBackdropFill,
        animationSpec = if (isReducedMotion) {
            snap()
        } else if (isExpressive) {
            com.tobus.ui.expressive.expressiveDefaultEffects()
        } else {
            liquidGlassEffectsSpec(160)
        },
        label = "stop_header_backdrop",
    )
    val backdropBorder = when {
        hasBorderOverride && pressed -> backdropBorderOverride.copy(alpha = (backdropBorderOverride.alpha + 0.22f).coerceAtMost(1f))
        hasBorderOverride -> backdropBorderOverride
        isExpressive && pressed -> colorScheme.primary.copy(alpha = 0.34f)
        isExpressive && showSubtleBackdrop -> colorScheme.outlineVariant.copy(alpha = 0.38f)
        isExpressive -> Color.Transparent
        pressed -> Color(0x38FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.34f)
        showSubtleBackdrop -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }
    val glassActiveHaloRim = remember(activeHaloColor) {
        if (activeHaloColor != Color.Unspecified) {
            liquidGlassTintedRimBrush(
                accent = activeHaloColor,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.32f,
                bottomAccentAlpha = 0.50f,
            )
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .size(width = buttonWidth, height = buttonHeight)
            .glassInteractive(
                interactionSource = interactionSource,
                hapticKind = hapticKind,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(discSize)
                .graphicsLayer {
                    val activeScale = activeScaleState.value
                    scaleX = activeScale
                    scaleY = activeScale
                }
                .then(
                    if (isExpressive) {
                        Modifier
                            .background(backdropFill, discShape)
                            .then(
                                if (backdropBorder == Color.Transparent) Modifier else Modifier.border(0.85.dp, backdropBorder, discShape),
                            )
                    } else {
                        val showGlassChrome = pressed || hasActiveHalo || showSubtleBackdrop || hasFillOverride || hasBorderOverride
                        Modifier
                            .clip(discShape)
                            .background(backdropFill, discShape)
                            .then(
                                if (showGlassChrome) {
                                    Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, discShape)
                                } else {
                                    Modifier
                                },
                            )
                            .liquidGlassSpecularPress(
                                interactionSource = interactionSource,
                                tint = if (hasActiveHalo) activeHaloColor else Color.White,
                            )
                            .then(
                                when {
                                    hasBorderOverride ->
                                        Modifier.border(0.85.dp, backdropBorder, discShape)
                                    hasActiveHalo && glassActiveHaloRim != null ->
                                        Modifier.border(0.85.dp, glassActiveHaloRim, discShape)
                                    pressed ->
                                        Modifier.border(0.85.dp, LiquidGlassBrushes.SubtleCircleActiveRimBrush, discShape)
                                    showSubtleBackdrop ->
                                        Modifier.border(0.75.dp, LiquidGlassBrushes.SubtleCircleRimBrush, discShape)
                                    else -> Modifier
                                },
                            )
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        rotationZ = rotationState?.value ?: 0f
                        val scale = iconScaleProvider()
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}

internal enum class StopHeaderTouchTargetId {
    FAVORITE,
    REFRESH,
    CLOSE,
}

internal class StopHeaderExpandedTouchTargets {
    @Volatile var containerOrigin: Offset = Offset.Zero
    @Volatile var favoriteRect: Rect = Rect.Zero
    @Volatile var refreshRect: Rect = Rect.Zero
    @Volatile var closeRect: Rect = Rect.Zero
    @Volatile var mapsRect: Rect = Rect.Zero

    fun hitTestExpandedMargin(
        rootPos: Offset,
        outerSidePx: Float,
        innerSidePx: Float,
        verticalPadPx: Float,
        isRtl: Boolean,
    ): StopHeaderTouchTargetId? {
        // Let the buttons themselves handle taps inside their own compact inner bounds.
        if (favoriteRect.contains(rootPos) ||
            refreshRect.contains(rootPos) ||
            closeRect.contains(rootPos) ||
            mapsRect.contains(rootPos)
        ) {
            return null
        }
        val favExpanded = favoriteRect.takeIf { !it.isEmpty }?.let { r ->
            Rect(
                left = r.left - if (isRtl) innerSidePx else outerSidePx,
                top = r.top - verticalPadPx,
                right = r.right + if (isRtl) outerSidePx else innerSidePx,
                bottom = r.bottom + verticalPadPx,
            )
        }
        val refreshExpanded = refreshRect.takeIf { !it.isEmpty }?.let { r ->
            Rect(
                left = r.left - innerSidePx,
                top = r.top - verticalPadPx,
                right = r.right + innerSidePx,
                bottom = r.bottom + verticalPadPx,
            )
        }
        val closeExpanded = closeRect.takeIf { !it.isEmpty }?.let { r ->
            Rect(
                left = r.left - if (isRtl) outerSidePx else innerSidePx,
                top = r.top - verticalPadPx,
                right = r.right + if (isRtl) innerSidePx else outerSidePx,
                bottom = r.bottom + verticalPadPx,
            )
        }
        return when {
            closeExpanded?.contains(rootPos) == true -> StopHeaderTouchTargetId.CLOSE
            refreshExpanded?.contains(rootPos) == true -> StopHeaderTouchTargetId.REFRESH
            favExpanded?.contains(rootPos) == true -> StopHeaderTouchTargetId.FAVORITE
            else -> null
        }
    }
}
