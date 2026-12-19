package com.tobus.ui.screens

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.tobus.ui.theme.ExpressiveDirectionColors

internal enum class StopSignBadgeMode {
    LOADING,
    IMMINENT,
    IDLE,
}

internal const val STOP_SIGN_MAX_TILT_DEG = 16f

// Sculpted 3/4 isometric Turin GTT totem dimensions (in model units)
internal const val STOP_SIGN_BOARD_WIDTH = 1.04f
internal const val STOP_SIGN_BOARD_DEPTH = 0.24f
internal const val STOP_SIGN_BOARD_Z_BOT = 0.50f
internal const val STOP_SIGN_BOARD_Z_TOP = 1.60f

internal data class StopSignFraming(
    val isoScale: Float,
    val originX: Float,
    val originY: Float,
)

/**
 * Pure state-to-mode resolver for [InteractiveStopSignBadge].
 * Loading wave takes priority while arrivals refresh; otherwise imminent realtime arrivals
 * (`<= 2 min`) activate the emerald indicator; otherwise the badge stays at absolute 0 FPS.
 */
internal fun resolveStopSignBadgeMode(
    isLoading: Boolean,
    hasImminentArrival: Boolean,
): StopSignBadgeMode = when {
    isLoading -> StopSignBadgeMode.LOADING
    hasImminentArrival -> StopSignBadgeMode.IMMINENT
    else -> StopSignBadgeMode.IDLE
}

/**
 * Pure vertical Option-A "portal" framing solver for [InteractiveStopSignBadge].
 *
 * Places the isometric Turin GTT stop totem inside the `44.dp` slot so:
 * - the sidewalk plinth and metallic cylindrical pole stay firmly planted INSIDE both the
 *   Liquid Glass squircle (`40.dp`) and Material Expressive squircle (`42.dp`) pedestals,
 * - the sign head stays centered horizontally with wide margin (never encroaching on the
 *   right-hand stop title),
 * - ONLY the beveled upper crown emerges gracefully `~2.4–3.4.dp` above the top pedestal rim.
 */
internal fun computeStopSignFraming(
    canvasWidthPx: Float,
    canvasHeightPx: Float,
): StopSignFraming {
    if (!canvasWidthPx.isFinite() || !canvasHeightPx.isFinite() || canvasWidthPx <= 0f || canvasHeightPx <= 0f) {
        return StopSignFraming(isoScale = 0f, originX = 0f, originY = 0f)
    }

    val halfW = STOP_SIGN_BOARD_WIDTH * 0.5f
    val minIsoX = -halfW * ISO_COS
    val maxIsoX = (STOP_SIGN_BOARD_DEPTH + halfW) * ISO_COS
    // Topmost vertex is the rear-left crown corner (x = depth, y = +halfW, z = zTop)
    val minIsoY = -(STOP_SIGN_BOARD_DEPTH + halfW) * ISO_SIN - STOP_SIGN_BOARD_Z_TOP
    // Bottommost point is the near edge of the sidewalk plinth at z = 0
    val maxIsoY = 0.18f

    val spanX = (maxIsoX - minIsoX).coerceAtLeast(0.01f)
    val spanY = (maxIsoY - minIsoY).coerceAtLeast(0.01f)

    // Fit vertically so crown sits ~3.2% above top of 44dp slot (~2.4dp over Expressive 42dp rim,
    // ~3.4dp over Glass 40dp rim) while plinth sits comfortably inside the bottom rim (~90.5% h).
    val isoScale = minOf(
        (canvasWidthPx * 0.62f) / spanX,
        (canvasHeightPx * 0.94f) / spanY,
    )

    // Center the pole shaft (x = depth * 0.5, y = 0) squarely on canvasWidthPx * 0.5f
    val poleIsoX = (STOP_SIGN_BOARD_DEPTH * 0.5f) * ISO_COS
    val originX = canvasWidthPx * 0.5f - poleIsoX * isoScale
    val targetCrownTopY = -canvasHeightPx * 0.032f
    val originY = targetCrownTopY - minIsoY * isoScale

    return StopSignFraming(
        isoScale = isoScale,
        originX = originX,
        originY = originY,
    )
}

internal data class StopSignPalette(
    val pedestalContainer: Color,
    val pedestalBorder: Color,
    val crownFront: Color,
    val crownRear: Color,
    val faceTop: Color,
    val faceBottom: Color,
    val flankTop: Color,
    val flankBottom: Color,
    val poleLight: Color,
    val poleMid: Color,
    val poleShadow: Color,
    val poleHighlight: Color,
    val plinthTop: Color,
    val plinthSide: Color,
    val ledPanelFill: Color,
    val ledPanelBorder: Color,
    val ledIdleColor: Color,
    val ledActiveColor: Color,
    val accentBand: Color,
    val lowerPanelFill: Color,
    val routePillAccent: Color,
    val routePillNeutral: Color,
    val glintColor: Color,
    val ridgeCatchlight: Color,
    val silhouetteOutline: Color,
    val contactShadowColor: Color,
    val ambientGlowColor: Color,
    val favoriteCrownColor: Color,
    val metroRed: Color,
    val metroRedHighlight: Color,
    val metroLetterColor: Color,
)

/**
 * Resolves high-contrast, industrial satin-metallic palettes for [InteractiveStopSignBadge]
 * across Liquid Glass, Material Expressive Dark, and Material Expressive Light, including the
 * dedicated Turin Metro red emblem + bold white "M" totem variant when [isMetro] is true.
 */
internal fun resolveStopSignPalette(
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    badgeAccent: Color,
    dirColors: ExpressiveDirectionColors?,
    colorScheme: ColorScheme,
    isFavorite: Boolean,
    hasImminentArrival: Boolean,
    liveEmerald: Color,
    amberInk: Color,
    isMetro: Boolean = false,
): StopSignPalette {
    val favoriteGold = lerp(Color(0xFFFFD166), amberInk, 0.35f)
    val activeLed = if (hasImminentArrival) liveEmerald else Color(0xFFFFC145)
    // Official Italian / Turin Metro sign: vivid red square emblem with pure crisp white "M"
    val metroRedDark = Color(0xFFE3261E)
    val metroRedHighlightDark = Color(0xFFFF4D45)
    val metroRedLight = Color(0xFFD61F18)
    val metroRedHighlightLight = Color(0xFFF03C34)
    val metroLetterWhite = Color.White

    if (isExpressive && dirColors != null) {
        val expressiveAccent = if (!isDarkSurface && badgeAccent.luminance() > 0.36f) {
            lerp(badgeAccent, dirColors.onContainer, 0.28f)
        } else {
            badgeAccent
        }
        return if (isDarkSurface) {
            // Expressive Dark: bright satin-titanium totem over clean tonal dark squircle
            // (high figure-ground separation >= 0.40 luminance, zero muddy tones)
            val pedestal = if (isMetro) {
                lerp(colorScheme.surfaceContainerLow, metroRedDark, 0.14f)
            } else {
                lerp(colorScheme.surfaceContainerLow, badgeAccent, 0.16f)
            }
            val crownFront = if (isMetro) Color(0xFFEFF3F9) else lerp(Color(0xFFE6ECF6), badgeAccent, 0.14f)
            val crownRear = if (isMetro) Color(0xFFCED7E6) else lerp(Color(0xFFC2CDE0), badgeAccent, 0.12f)
            val faceTop = if (isMetro) Color(0xFFE5ECF6) else lerp(Color(0xFFD2DCEB), badgeAccent, 0.12f)
            val faceBottom = if (isMetro) Color(0xFFC0CCE0) else lerp(Color(0xFFAAB8CE), badgeAccent, 0.10f)
            val flankTop = if (isMetro) Color(0xFF8392AA) else lerp(Color(0xFF7E8DA6), badgeAccent, 0.10f)
            val flankBottom = if (isMetro) Color(0xFF5C6B84) else lerp(Color(0xFF5A6882), badgeAccent, 0.08f)
            StopSignPalette(
                pedestalContainer = pedestal,
                pedestalBorder = when {
                    isMetro && isFavorite -> lerp(metroRedDark, favoriteGold, 0.35f).copy(alpha = 0.62f)
                    isMetro -> metroRedDark.copy(alpha = 0.55f)
                    isFavorite -> favoriteGold.copy(alpha = 0.56f)
                    else -> dirColors.onContainer.copy(alpha = 0.18f)
                },
                crownFront = crownFront,
                crownRear = crownRear,
                faceTop = faceTop,
                faceBottom = faceBottom,
                flankTop = flankTop,
                flankBottom = flankBottom,
                poleLight = Color(0xFFD8E1F0),
                poleMid = Color(0xFF8C9BB5),
                poleShadow = Color(0xFF47546C),
                poleHighlight = Color.White.copy(alpha = 0.72f),
                plinthTop = Color(0xFF6B7992),
                plinthSide = Color(0xFF394459),
                ledPanelFill = Color(0xFF101C2E),
                ledPanelBorder = Color.White.copy(alpha = 0.18f),
                ledIdleColor = if (hasImminentArrival) {
                    liveEmerald.copy(alpha = 0.40f)
                } else {
                    Color(0xFFFFC145).copy(alpha = 0.36f)
                },
                ledActiveColor = activeLed,
                accentBand = if (isMetro) metroRedDark else expressiveAccent,
                lowerPanelFill = if (isMetro) metroRedDark else lerp(faceTop, Color.White, 0.24f),
                routePillAccent = if (isMetro) metroRedDark else expressiveAccent,
                routePillNeutral = Color(0xFF5A6B84).copy(alpha = 0.55f),
                glintColor = Color(0xFFE4F2FF).copy(alpha = 0.36f),
                ridgeCatchlight = Color.White.copy(alpha = 0.56f),
                silhouetteOutline = Color(0xFF0A0E17).copy(alpha = 0.52f),
                contactShadowColor = Color.Black.copy(alpha = 0.52f),
                ambientGlowColor = if (isMetro) metroRedDark.copy(alpha = 0.18f) else badgeAccent.copy(alpha = 0.15f),
                favoriteCrownColor = favoriteGold,
                metroRed = metroRedDark,
                metroRedHighlight = metroRedHighlightDark,
                metroLetterColor = metroLetterWhite,
            )
        } else {
            // Expressive Light: crisp pearl-white totem over soft tonal squircle with deep slate LED visor
            val crownFront = lerp(colorScheme.surfaceContainerLowest, Color.White, 0.48f)
            val crownRear = if (isMetro) Color(0xFFECEFF4) else lerp(colorScheme.surfaceContainerLow, badgeAccent, 0.10f)
            val faceTop = lerp(colorScheme.surfaceContainerLowest, Color.White, 0.32f)
            val faceBottom = if (isMetro) Color(0xFFE9EEF5) else lerp(colorScheme.surfaceContainerLow, badgeAccent, 0.10f)
            val flankTop = lerp(colorScheme.surfaceContainerHighest, dirColors.onContainer, 0.14f)
            val flankBottom = lerp(colorScheme.surfaceContainerHighest, dirColors.onContainer, 0.26f)
            StopSignPalette(
                pedestalContainer = if (isMetro) lerp(dirColors.container, Color(0xFFFCE8E9), 0.45f) else dirColors.container,
                pedestalBorder = when {
                    isMetro && isFavorite -> lerp(metroRedLight, amberInk, 0.35f).copy(alpha = 0.56f)
                    isMetro -> metroRedLight.copy(alpha = 0.48f)
                    isFavorite -> lerp(amberInk, dirColors.onContainer, 0.18f).copy(alpha = 0.52f)
                    else -> Color.Transparent
                },
                crownFront = crownFront,
                crownRear = crownRear,
                faceTop = faceTop,
                faceBottom = faceBottom,
                flankTop = flankTop,
                flankBottom = flankBottom,
                poleLight = Color(0xFFE4E9F2),
                poleMid = lerp(colorScheme.surfaceContainerHighest, dirColors.onContainer, 0.22f),
                poleShadow = lerp(dirColors.onContainer, Color(0xFF3A4659), 0.35f),
                poleHighlight = Color.White.copy(alpha = 0.85f),
                plinthTop = lerp(colorScheme.surfaceContainerHighest, dirColors.onContainer, 0.18f),
                plinthSide = lerp(dirColors.onContainer, colorScheme.surfaceContainerHigh, 0.42f),
                ledPanelFill = Color(0xFF162436),
                ledPanelBorder = dirColors.onContainer.copy(alpha = 0.22f),
                ledIdleColor = if (hasImminentArrival) {
                    liveEmerald.copy(alpha = 0.42f)
                } else {
                    Color(0xFFFFB703).copy(alpha = 0.38f)
                },
                ledActiveColor = if (hasImminentArrival) liveEmerald else Color(0xFFFFB703),
                accentBand = if (isMetro) metroRedLight else expressiveAccent,
                lowerPanelFill = if (isMetro) metroRedLight else lerp(faceTop, colorScheme.surfaceContainerLow, 0.35f),
                routePillAccent = if (isMetro) metroRedLight else expressiveAccent,
                routePillNeutral = dirColors.onContainer.copy(alpha = 0.30f),
                glintColor = Color.White.copy(alpha = 0.52f),
                ridgeCatchlight = Color.White.copy(alpha = 0.78f),
                silhouetteOutline = dirColors.onContainer.copy(alpha = 0.34f),
                contactShadowColor = dirColors.onContainer.copy(alpha = 0.26f),
                ambientGlowColor = Color.Transparent,
                favoriteCrownColor = lerp(Color(0xFFF59E0B), amberInk, 0.40f),
                metroRed = metroRedLight,
                metroRedHighlight = metroRedHighlightLight,
                metroLetterColor = metroLetterWhite,
            )
        }
    }

    // Liquid Glass (Dark): bright anodized satin-titanium totem popping cleanly off obsidian glass
    val effectiveRimAccent = when {
        isMetro && isFavorite -> lerp(metroRedDark, favoriteGold, 0.32f).copy(alpha = 0.78f)
        isMetro -> metroRedDark.copy(alpha = 0.70f)
        isFavorite -> lerp(badgeAccent, favoriteGold, 0.45f)
        else -> badgeAccent
    }
    return StopSignPalette(
        pedestalContainer = Color(0xFF0E1523),
        pedestalBorder = effectiveRimAccent,
        crownFront = if (isMetro) Color(0xFFD6E1F0) else lerp(Color(0xFFB4C4DC), badgeAccent, 0.15f),
        crownRear = if (isMetro) Color(0xFFAABBD2) else lerp(Color(0xFF8C9EB9), badgeAccent, 0.14f),
        faceTop = if (isMetro) Color(0xFFDCE6F4) else lerp(Color(0xFF9EB0CA), badgeAccent, 0.14f),
        faceBottom = if (isMetro) Color(0xFFAFBFD6) else lerp(Color(0xFF6F829E), badgeAccent, 0.12f),
        flankTop = if (isMetro) Color(0xFF687A96) else lerp(Color(0xFF5D6F8A), badgeAccent, 0.10f),
        flankBottom = if (isMetro) Color(0xFF41506A) else lerp(Color(0xFF3A4962), badgeAccent, 0.08f),
        poleLight = Color(0xFFC8D5E8),
        poleMid = Color(0xFF7D8FA9),
        poleShadow = Color(0xFF3B4860),
        poleHighlight = Color.White.copy(alpha = 0.68f),
        plinthTop = Color(0xFF5C6D88),
        plinthSide = Color(0xFF2B374D),
        ledPanelFill = Color(0xFF0B1320),
        ledPanelBorder = Color.White.copy(alpha = 0.20f),
        ledIdleColor = if (hasImminentArrival) {
            liveEmerald.copy(alpha = 0.42f)
        } else {
            Color(0xFFFFC145).copy(alpha = 0.38f)
        },
        ledActiveColor = activeLed,
        accentBand = if (isMetro) metroRedDark else badgeAccent,
        lowerPanelFill = if (isMetro) metroRedDark else lerp(Color(0xFFB2C1D8), badgeAccent, 0.10f),
        routePillAccent = if (isMetro) metroRedDark else badgeAccent,
        routePillNeutral = Color(0xFF34435C).copy(alpha = 0.65f),
        glintColor = Color(0xFFE4F2FF).copy(alpha = 0.42f),
        ridgeCatchlight = Color.White.copy(alpha = 0.48f),
        silhouetteOutline = Color(0xFF060910).copy(alpha = 0.56f),
        contactShadowColor = Color.Black.copy(alpha = 0.58f),
        ambientGlowColor = if (isMetro) metroRedDark.copy(alpha = 0.24f) else effectiveRimAccent.copy(alpha = 0.24f),
        favoriteCrownColor = favoriteGold,
        metroRed = metroRedDark,
        metroRedHighlight = metroRedHighlightDark,
        metroLetterColor = metroLetterWhite,
    )
}
