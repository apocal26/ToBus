package com.tobus.ui.screens

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.tobus.ui.theme.ExpressiveDirectionColors
import kotlin.math.hypot
import kotlin.math.roundToInt

internal enum class VehicleBadgeMotionState {
    WARNING,
    IN_DEPOT,
    AT_TERMINUS,
    MOVING,
    STATIONARY,
}

internal data class VehicleBadgePhysicsSpec(
    val motionState: VehicleBadgeMotionState,
    val speedFactor: Float,
    val suspensionAmplitudeDp: Float,
    val rollAmplitudeDeg: Float,
    val suspensionHalfPeriodMs: Int,
    val burstPauseMs: Long,
    val allowPlayfulIdleCue: Boolean,
    val showCrowdedAccent: Boolean,
)

internal const val VEHICLE_BADGE_MAX_TILT_DEG = 18f

// 29-degree top-down 3/4 isometric projection basis (cos 29° ≈ 0.8746, sin 29° ≈ 0.4848)
internal const val ISO_COS = 0.8746197f
internal const val ISO_SIN = 0.4848096f

internal data class VehiclePortalFraming(
    val isoScale: Float,
    val originX: Float,
    val originY: Float,
)

/**
 * Pure Option-A "portal" framing solver for [InteractiveVehicleBadge].
 *
 * Positions the isometric vehicle inside the `48.dp` touch slot so its rear/top-right body
 * stays cleanly INSIDE both the Liquid Glass squircle (`42.dp`) and the Material Expressive
 * Cookie7 (`45.dp`) pedestal, while ONLY the front nose, bumper, headlights, and fading
 * light cones intentionally emerge forward past the bottom-left pedestal rim.
 */
internal fun computeVehiclePortalFraming(
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    isTram: Boolean,
    len: Float,
    wid: Float,
    maxVisualZ: Float,
): VehiclePortalFraming {
    if (!canvasWidthPx.isFinite() || !canvasHeightPx.isFinite() || canvasWidthPx <= 0f || canvasHeightPx <= 0f ||
        !len.isFinite() || !wid.isFinite() || !maxVisualZ.isFinite() || len <= 0f || wid <= 0f
    ) {
        return VehiclePortalFraming(isoScale = 0f, originX = 0f, originY = 0f)
    }

    val minIsoX = -wid * ISO_COS
    val maxIsoX = len * ISO_COS
    val minIsoY = -(len + wid) * ISO_SIN - maxVisualZ
    val maxIsoY = 0.06f
    val spanX = (maxIsoX - minIsoX).coerceAtLeast(0.01f)
    val spanY = (maxIsoY - minIsoY).coerceAtLeast(0.01f)

    val spanRatio = if (isTram) 0.94f else 0.875f
    val isoScale = minOf((canvasWidthPx * spanRatio) / spanX, (canvasHeightPx * spanRatio) / spanY)

    // Shift down-left toward the viewer so rear sits snugly inside the upper-right portal
    // and only the front nose emerges cleanly past the bottom-left lip.
    val biasLeft = canvasWidthPx * if (isTram) 0.115f else 0.112f
    val biasDown = canvasHeightPx * if (isTram) 0.065f else 0.088f
    val originX = canvasWidthPx * 0.5f - biasLeft - ((minIsoX + maxIsoX) * 0.5f) * isoScale
    val originY = canvasHeightPx * 0.5f + biasDown - ((minIsoY + maxIsoY) * 0.5f) * isoScale
    return VehiclePortalFraming(
        isoScale = isoScale,
        originX = originX,
        originY = originY,
    )
}

/**
 * Insets both endpoints of the segment `[start, end]` inward by `min(insetPx, 0.35 * length)`
 * so specular catchlight ridges never poke outside Bézier-rounded corners.
 */
internal fun insetSegment(
    start: Offset,
    end: Offset,
    insetPx: Float,
): Pair<Offset, Offset> {
    if (!start.x.isFinite() || !start.y.isFinite() || !end.x.isFinite() || !end.y.isFinite() || !insetPx.isFinite()) {
        return start to end
    }
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = hypot(dx, dy)
    if (len <= 0.001f || insetPx <= 0f) return start to end
    val safeInset = minOf(insetPx, len * 0.35f)
    val ux = dx / len
    val uy = dy / len
    return Offset(start.x + ux * safeInset, start.y + uy * safeInset) to
        Offset(end.x - ux * safeInset, end.y - uy * safeInset)
}

/**
 * Pure 3/4 top-down isometric projection helper:
 * - `x`: vehicle length axis (`0` = front nose, `+x` = toward rear, up-right)
 * - `y`: vehicle width axis (`0` = near/visible right flank, `+y` = toward far left side, up-left)
 * - `z`: vertical elevation (`0` = ground plane, `+z` = upward)
 */
internal fun projectIsoPoint(
    x: Float,
    y: Float,
    z: Float,
    originX: Float,
    originY: Float,
    scale: Float,
): Offset {
    if (!x.isFinite() || !y.isFinite() || !z.isFinite() || !scale.isFinite()) {
        return Offset(originX, originY)
    }
    val sx = originX + (x - y) * ISO_COS * scale
    val sy = originY - (x + y) * ISO_SIN * scale - z * scale
    return Offset(sx, sy)
}

/**
 * Builds a closed [Path] from [points] where every corner is smoothly beveled with a quadratic
 * Bézier curve of radius `min(cornerRadiusPx, 0.42 * adjacentEdgeLength)`, eliminating harsh
 * 90° Minecraft-like voxel edges.
 */
internal fun buildRoundedIsoPolyPath(
    points: List<Offset>,
    cornerRadiusPx: Float,
): Path {
    val path = Path()
    val n = points.size
    if (n < 3) return path
    val safeRadius = if (cornerRadiusPx.isFinite()) cornerRadiusPx.coerceAtLeast(0f) else 0f
    if (safeRadius <= 0.05f) {
        path.moveTo(points[0].x, points[0].y)
        for (i in 1 until n) path.lineTo(points[i].x, points[i].y)
        path.close()
        return path
    }

    for (i in 0 until n) {
        val prev = points[(i - 1 + n) % n]
        val curr = points[i]
        val next = points[(i + 1) % n]

        val vPrevX = prev.x - curr.x
        val vPrevY = prev.y - curr.y
        val lenPrev = hypot(vPrevX, vPrevY)

        val vNextX = next.x - curr.x
        val vNextY = next.y - curr.y
        val lenNext = hypot(vNextX, vNextY)

        if (lenPrev <= 0.001f || lenNext <= 0.001f) {
            if (i == 0) path.moveTo(curr.x, curr.y) else path.lineTo(curr.x, curr.y)
            continue
        }

        val r = minOf(safeRadius, lenPrev * 0.42f, lenNext * 0.42f)
        val beforeX = curr.x + (vPrevX / lenPrev) * r
        val beforeY = curr.y + (vPrevY / lenPrev) * r
        val afterX = curr.x + (vNextX / lenNext) * r
        val afterY = curr.y + (vNextY / lenNext) * r

        if (i == 0) {
            path.moveTo(beforeX, beforeY)
        } else {
            path.lineTo(beforeX, beforeY)
        }
        path.quadraticTo(curr.x, curr.y, afterX, afterY)
    }
    path.close()
    return path
}

/**
 * Wraps any angle in degrees continuously into `[-180f, 180f)` so reflection & 2.5D math
 * never experience a discontinuous jump across `0°` or `±360°`.
 */
internal fun normalizeBadgeSignedAngle180(angleDeg: Float): Float {
    if (!angleDeg.isFinite()) return 0f
    return ((angleDeg + 180f) % 360f + 360f) % 360f - 180f
}

/**
 * Pure state-to-physics mapper for [InteractiveVehicleBadge].
 * Guarantees zero NaNs, bounded suspension/pitch amplitudes, true 0-FPS rest pauses between
 * rolling bursts, and calm warning/stationary behavior.
 */
internal fun resolveVehicleBadgePhysicsSpec(
    isMoving: Boolean,
    speedKmh: Float?,
    isAtTerminus: Boolean,
    isInDepot: Boolean,
    hasWarning: Boolean,
    isCrowded: Boolean,
): VehicleBadgePhysicsSpec {
    val motionState = when {
        hasWarning -> VehicleBadgeMotionState.WARNING
        isInDepot -> VehicleBadgeMotionState.IN_DEPOT
        isAtTerminus -> VehicleBadgeMotionState.AT_TERMINUS
        isMoving -> VehicleBadgeMotionState.MOVING
        else -> VehicleBadgeMotionState.STATIONARY
    }

    val safeSpeed = speedKmh?.takeIf { it.isFinite() && it >= 0f } ?: 22f
    val clampedSpeed = safeSpeed.coerceIn(10f, 45f)
    val speedFactor = if (motionState == VehicleBadgeMotionState.MOVING) {
        val normalized = (clampedSpeed - 10f) / 35f
        (0.35f + 0.65f * normalized).coerceIn(0.35f, 1f)
    } else {
        0f
    }

    val suspensionAmplitudeDp = if (motionState == VehicleBadgeMotionState.MOVING) {
        (1.45f + 0.80f * speedFactor).coerceIn(1.45f, 2.25f)
    } else {
        0f
    }

    val rollAmplitudeDeg = if (motionState == VehicleBadgeMotionState.MOVING) {
        (1.20f + 0.95f * speedFactor).coerceIn(1.20f, 2.15f)
    } else {
        0f
    }

    val suspensionHalfPeriodMs = if (motionState == VehicleBadgeMotionState.MOVING) {
        (295f - 85f * speedFactor).roundToInt().coerceIn(205, 300)
    } else {
        0
    }

    // Genuine 0-FPS calm pause between livelier moving bursts so we never burn 90-120 Hz continuously
    val burstPauseMs = if (motionState == VehicleBadgeMotionState.MOVING) {
        (3_500L - (900f * speedFactor).roundToInt()).coerceIn(2_550L, 3_500L)
    } else {
        0L
    }

    val allowPlayfulIdleCue = motionState == VehicleBadgeMotionState.STATIONARY ||
        motionState == VehicleBadgeMotionState.AT_TERMINUS ||
        motionState == VehicleBadgeMotionState.IN_DEPOT

    return VehicleBadgePhysicsSpec(
        motionState = motionState,
        speedFactor = speedFactor,
        suspensionAmplitudeDp = suspensionAmplitudeDp,
        rollAmplitudeDeg = rollAmplitudeDeg,
        suspensionHalfPeriodMs = suspensionHalfPeriodMs,
        burstPauseMs = burstPauseMs,
        allowPlayfulIdleCue = allowPlayfulIdleCue,
        showCrowdedAccent = isCrowded && motionState != VehicleBadgeMotionState.WARNING,
    )
}

/**
 * Maps a finger drag delta on the badge into clamped 2.5D tilt angles `(rotXDeg, rotYDeg)`
 * in `[-maxTiltDeg, maxTiltDeg]`.
 */
internal fun computeBadgeDragTilt(
    deltaX: Float,
    deltaY: Float,
    sizePx: Float,
    maxTiltDeg: Float = VEHICLE_BADGE_MAX_TILT_DEG,
): Offset {
    if (!deltaX.isFinite() || !deltaY.isFinite() || !sizePx.isFinite() || sizePx <= 1f) {
        return Offset.Zero
    }
    val safeMax = maxTiltDeg.takeIf { it.isFinite() && it > 0f } ?: VEHICLE_BADGE_MAX_TILT_DEG
    val normX = (deltaX / (sizePx * 0.72f)).coerceIn(-1f, 1f)
    val normY = (deltaY / (sizePx * 0.72f)).coerceIn(-1f, 1f)
    val rotY = (normX * safeMax).coerceIn(-safeMax, safeMax)
    val rotX = (-normY * safeMax).coerceIn(-safeMax, safeMax)
    return Offset(x = rotX, y = rotY)
}

/**
 * Computes the normalized shift (`-1.4f..1.4f`) of the diagonal specular glass reflection
 * from continuous signed 2.5D tilt angles and optional tap glint sweep.
 */
internal fun computeWindshieldGlintShift(
    rotXDeg: Float,
    rotYDeg: Float,
    tapSweep: Float = 0f,
): Float {
    val safeX = normalizeBadgeSignedAngle180(rotXDeg).coerceIn(-24f, 24f)
    val safeY = normalizeBadgeSignedAngle180(rotYDeg).coerceIn(-24f, 24f)
    val safeSweep = if (tapSweep.isFinite()) tapSweep.coerceIn(-1.2f, 1.2f) else 0f
    return ((safeY / 18f) * 0.65f + (safeX / 24f) * 0.25f + safeSweep * 0.85f).coerceIn(-1.4f, 1.4f)
}

/**
 * Computes the vertical fraction (`0f..0.34f`) of the inner pedestal height covered by the
 * industrial GTT depot shutter door. Returns `0f` when not in depot, `~0.24f` at rest in depot,
 * and smoothly lifts to `~0.12f` during a tactile tap peek. Strictly `NaN`-safe and clamped.
 */
internal fun resolveDepotShutterDropFraction(
    isInDepot: Boolean,
    shutterProgress: Float,
    peekLift: Float = 0f,
): Float {
    if (!isInDepot) return 0f
    val safeProgress = if (shutterProgress.isFinite()) shutterProgress.coerceIn(0f, 1f) else 0f
    val safePeek = if (peekLift.isFinite()) peekLift.coerceIn(0f, 1f) else 0f
    val restedDrop = 0.24f * safeProgress
    val peekedDrop = restedDrop * (1f - safePeek * 0.50f)
    return peekedDrop.coerceIn(0f, 0.34f)
}

/**
 * Pure 3/4 isometric dimensions for the open cantilevered GTT depot canopy sheltering the rear
 * half of a parked vehicle. Coordinates live in the vehicle's own local frame shifted along `+x`
 * by [parkShiftX], so slender steel pillars, fascia eave, skylight roof, and apron markings share
 * the exact 29° isometric projection while keeping the front nose completely unobstructed.
 */
internal data class DepotPortalMetrics(
    val parkShiftX: Float,
    val portalX: Float,
    val rearX: Float,
    val rightY: Float,
    val leftY: Float,
    val roofZ: Float,
    val lintelZ: Float,
    val shutterRestBotZ: Float,
)

internal fun computeDepotPortalMetrics(
    isTram: Boolean,
    len: Float,
    wid: Float,
    zTop: Float,
): DepotPortalMetrics = DepotPortalMetrics(
    parkShiftX = 0.08f,
    portalX = if (isTram) 0.88f else 0.64f,
    rearX = len + 0.18f,
    rightY = -0.28f,
    leftY = wid + 0.22f,
    roofZ = zTop + (if (isTram) 0.30f else 0.26f),
    lintelZ = zTop + (if (isTram) 0.20f else 0.16f),
    shutterRestBotZ = zTop - 0.03f,
)

internal data class IsoVehiclePalette(
    val pedestalContainer: Color,
    val pedestalBorder: Color,
    val roofFront: Color,
    val roofRear: Color,
    val noseTop: Color,
    val noseBottom: Color,
    val flankTop: Color,
    val flankBottom: Color,
    val roofUnitTop: Color,
    val roofUnitSide: Color,
    val bellowsDark: Color,
    val bellowsRib: Color,
    val bumperColor: Color,
    val accentStripe: Color,
    val ledDisplay: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val glintColor: Color,
    val ridgeCatchlight: Color,
    val silhouetteOutline: Color,
    val wheelDark: Color,
    val wheelHub: Color,
    val contactShadowColor: Color,
    val dropShadowColor: Color,
    val trackLineColor: Color,
    val pantographColor: Color,
    val sparkCoreColor: Color,
    val sparkHaloColor: Color,
    val headlightCore: Color,
    val headlightBeam: Color,
    val headlightBaseAlpha: Float,
    val hazardAmber: Color,
    val airPuffColor: Color,
    val bellWaveColor: Color,
    val ambientGlowColor: Color,
    val depotShutterFill: Color,
    val depotShutterRib: Color,
    val depotShutterLip: Color,
    val depotBayLight: Color,
    val depotFloorStripe: Color,
)

/**
 * Resolves vibrant, high-contrast theme palettes for Liquid Glass, Material Expressive Dark
 * (bright satin-titanium body over clean tonal cookie — zero muddy brown-on-charcoal!),
 * and Material Expressive Light, including dedicated sheltered GTT depot aesthetics.
 */
internal fun resolveIsoVehiclePalette(
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    badgeAccent: Color,
    dirColors: ExpressiveDirectionColors?,
    colorScheme: ColorScheme,
    motionState: VehicleBadgeMotionState,
    showCrowdedAccent: Boolean,
    amberInk: Color,
    orangeInk: Color,
    redInk: Color,
    isInDepot: Boolean,
): IsoVehiclePalette {
    val isMovingState = motionState == VehicleBadgeMotionState.MOVING
    val isWarningState = motionState == VehicleBadgeMotionState.WARNING
    val isDepotState = motionState == VehicleBadgeMotionState.IN_DEPOT

    val warningLampColor = if (isInDepot) amberInk else redInk
    val lampCore = when {
        isWarningState -> warningLampColor
        isDepotState -> Color(0xFFFFD88A)
        else -> Color(0xFFFFF5CE)
    }
    val lampBeam = when {
        isWarningState -> warningLampColor
        isDepotState -> Color(0xFFFFCA6B)
        else -> Color(0xFFFFE494)
    }
    val lampAlpha = when {
        isDepotState -> 0.28f
        isWarningState -> 0.84f
        isMovingState -> 0.96f
        else -> 0.62f
    }

    val effectiveRimAccent = when {
        isWarningState -> warningLampColor
        isDepotState -> amberInk
        showCrowdedAccent -> orangeInk
        else -> badgeAccent
    }

    if (isExpressive && dirColors != null) {
        val expressiveAccent = when {
            isWarningState -> warningLampColor
            showCrowdedAccent -> orangeInk
            !isDarkSurface && badgeAccent.luminance() > 0.36f ->
                lerp(badgeAccent, dirColors.onContainer, 0.28f)
            else -> badgeAccent
        }
        return if (isDarkSurface) {
            // Expressive Dark: crisp luminous satin-titanium chassis over a clean dark tonal cookie
            // (high figure-ground separation, zero muddy brown-on-grey!)
            val pedestal = lerp(colorScheme.surfaceContainerHigh, badgeAccent, 0.22f)
            val baseRoofFront = lerp(Color(0xFFE2E8F2), badgeAccent, 0.16f)
            val baseRoofRear = lerp(Color(0xFFBDC7D8), badgeAccent, 0.14f)
            val baseNoseTop = lerp(Color(0xFFA7B4C9), badgeAccent, 0.14f)
            val baseNoseBottom = lerp(Color(0xFF8391A9), badgeAccent, 0.12f)
            val baseFlankTop = lerp(Color(0xFF7B89A1), badgeAccent, 0.10f)
            val baseFlankBottom = lerp(Color(0xFF59667E), badgeAccent, 0.08f)
            val depotShade = Color(0xFF1A1E28)
            val roofFront = if (isDepotState) lerp(baseRoofFront, depotShade, 0.14f) else baseRoofFront
            val roofRear = if (isDepotState) lerp(baseRoofRear, depotShade, 0.14f) else baseRoofRear
            val noseTop = if (isDepotState) lerp(baseNoseTop, depotShade, 0.14f) else baseNoseTop
            val noseBottom = if (isDepotState) lerp(baseNoseBottom, depotShade, 0.14f) else baseNoseBottom
            val flankTop = if (isDepotState) lerp(baseFlankTop, depotShade, 0.14f) else baseFlankTop
            val flankBottom = if (isDepotState) lerp(baseFlankBottom, depotShade, 0.14f) else baseFlankBottom
            val glassTop = Color(0xFF233A59)
            IsoVehiclePalette(
                pedestalContainer = pedestal,
                pedestalBorder = when {
                    isWarningState -> warningLampColor.copy(alpha = 0.72f)
                    isDepotState -> amberInk.copy(alpha = 0.55f)
                    showCrowdedAccent -> orangeInk.copy(alpha = 0.78f)
                    else -> dirColors.onContainer.copy(alpha = 0.28f)
                },
                roofFront = roofFront,
                roofRear = roofRear,
                noseTop = noseTop,
                noseBottom = noseBottom,
                flankTop = flankTop,
                flankBottom = flankBottom,
                roofUnitTop = lerp(roofFront, Color.White, 0.18f),
                roofUnitSide = flankBottom,
                bellowsDark = Color(0xFF1F2736),
                bellowsRib = Color(0xFF47556D),
                bumperColor = Color(0xFF313B4D),
                accentStripe = expressiveAccent,
                ledDisplay = if (isDepotState) lerp(glassTop, amberInk, 0.25f) else expressiveAccent,
                glassTop = glassTop,
                glassBottom = Color(0xFF122034),
                glintColor = Color(0xFFE0F0FF).copy(alpha = 0.44f),
                ridgeCatchlight = Color.White.copy(alpha = 0.48f),
                silhouetteOutline = Color(0xFF0A0E17).copy(alpha = 0.55f),
                wheelDark = Color(0xFF111622),
                wheelHub = Color(0xFF9AA8C0).copy(alpha = 0.65f),
                contactShadowColor = Color.Black.copy(alpha = 0.54f),
                dropShadowColor = Color.Black.copy(alpha = 0.30f),
                trackLineColor = dirColors.onContainer.copy(alpha = 0.28f),
                pantographColor = Color(0xFFEAF0FA),
                sparkCoreColor = Color(0xFFFFFBF0),
                sparkHaloColor = lerp(Color(0xFF7CE8FF), badgeAccent, 0.38f),
                headlightCore = lampCore,
                headlightBeam = lampBeam,
                headlightBaseAlpha = lampAlpha,
                hazardAmber = Color(0xFFFFB703),
                airPuffColor = Color(0xFFD8E6F8).copy(alpha = 0.58f),
                bellWaveColor = lerp(Color(0xFFE0F2FE), badgeAccent, 0.36f),
                ambientGlowColor = if (isDepotState) Color(0xFFFFCA6B).copy(alpha = 0.12f) else badgeAccent.copy(alpha = 0.14f),
                depotShutterFill = Color(0xFF232B3A),
                depotShutterRib = Color(0xFF42506B),
                depotShutterLip = lerp(Color(0xFF4A5872), amberInk, 0.42f),
                depotBayLight = Color(0xFFFFCA6B),
                depotFloorStripe = amberInk,
            )
        } else {
            // Expressive Light: crisp luminous body with mirrored steel-blue windows & clean pop-out shadow
            val baseRoofFront = lerp(colorScheme.surfaceContainerLowest, Color.White, 0.32f)
            val baseRoofRear = lerp(colorScheme.surfaceContainerLow, badgeAccent, 0.12f)
            val baseNoseTop = lerp(colorScheme.surfaceContainerHigh, badgeAccent, 0.12f)
            val baseNoseBottom = lerp(colorScheme.surfaceContainerHighest, dirColors.onContainer, 0.10f)
            val baseFlankTop = lerp(colorScheme.surfaceContainerHighest, dirColors.onContainer, 0.12f)
            val baseFlankBottom = lerp(colorScheme.surfaceContainerHighest, dirColors.onContainer, 0.22f)
            val lightRestTint = Color(0xFFD5DCE6)
            val roofFront = if (isDepotState) lerp(baseRoofFront, lightRestTint, 0.14f) else baseRoofFront
            val roofRear = if (isDepotState) lerp(baseRoofRear, lightRestTint, 0.14f) else baseRoofRear
            val noseTop = if (isDepotState) lerp(baseNoseTop, lightRestTint, 0.14f) else baseNoseTop
            val noseBottom = if (isDepotState) lerp(baseNoseBottom, lightRestTint, 0.12f) else baseNoseBottom
            val flankTop = if (isDepotState) lerp(baseFlankTop, lightRestTint, 0.12f) else baseFlankTop
            val flankBottom = if (isDepotState) lerp(baseFlankBottom, lightRestTint, 0.10f) else baseFlankBottom
            val glassTop = Color(0xFF3A587A)
            IsoVehiclePalette(
                pedestalContainer = dirColors.container,
                pedestalBorder = when {
                    isWarningState -> warningLampColor.copy(alpha = 0.72f)
                    isDepotState -> amberInk.copy(alpha = 0.55f)
                    showCrowdedAccent -> orangeInk.copy(alpha = 0.78f)
                    else -> Color.Transparent
                },
                roofFront = roofFront,
                roofRear = roofRear,
                noseTop = noseTop,
                noseBottom = noseBottom,
                flankTop = flankTop,
                flankBottom = flankBottom,
                roofUnitTop = if (isDepotState) lerp(Color.White, lightRestTint, 0.16f) else Color.White,
                roofUnitSide = flankBottom,
                bellowsDark = lerp(dirColors.onContainer, Color(0xFF242E3F), 0.35f),
                bellowsRib = lerp(flankBottom, Color.White, 0.28f),
                bumperColor = lerp(dirColors.onContainer, colorScheme.surfaceContainerHigh, 0.42f),
                accentStripe = expressiveAccent,
                ledDisplay = if (isDepotState) lerp(glassTop, amberInk, 0.25f) else expressiveAccent,
                glassTop = glassTop,
                glassBottom = Color(0xFF21344D),
                glintColor = Color.White.copy(alpha = 0.50f),
                ridgeCatchlight = Color.White.copy(alpha = 0.74f),
                silhouetteOutline = dirColors.onContainer.copy(alpha = 0.34f),
                wheelDark = Color(0xFF1D2636),
                wheelHub = Color(0xFFC8D2E2),
                contactShadowColor = dirColors.onContainer.copy(alpha = 0.28f),
                dropShadowColor = dirColors.onContainer.copy(alpha = 0.14f),
                trackLineColor = dirColors.onContainer.copy(alpha = 0.28f),
                pantographColor = lerp(dirColors.onContainer, Color(0xFF232C3D), 0.25f),
                sparkCoreColor = Color(0xFFFFFDF4),
                sparkHaloColor = lerp(Color(0xFF38BDF8), badgeAccent, 0.40f),
                headlightCore = if (isWarningState) warningLampColor else Color(0xFFFFDE7A),
                headlightBeam = if (isWarningState) warningLampColor else Color(0xFFF59E0B),
                headlightBaseAlpha = lampAlpha,
                hazardAmber = Color(0xFFF59E0B),
                airPuffColor = dirColors.onContainer.copy(alpha = 0.28f),
                bellWaveColor = lerp(dirColors.onContainer, badgeAccent, 0.45f),
                ambientGlowColor = Color.Transparent,
                depotShutterFill = Color(0xFF3A465A),
                depotShutterRib = Color(0xFF5D6D85),
                depotShutterLip = lerp(Color(0xFF47556D), amberInk, 0.48f),
                depotBayLight = lerp(Color(0xFFFFD478), amberInk, 0.35f),
                depotFloorStripe = amberInk,
            )
        }
    }

    // Liquid Glass: luminous anodized graphite-titanium chassis popping off the obsidian glass pedestal
    val glassTop = Color(0xFF1E3756)
    val displayAccent = when {
        isWarningState -> warningLampColor
        isDepotState -> lerp(glassTop, amberInk, 0.25f)
        showCrowdedAccent -> orangeInk
        else -> badgeAccent
    }
    val depotShade = Color(0xFF1A1E28)
    val baseRoofFront = lerp(Color(0xFFA8B8D0), badgeAccent, 0.16f)
    val baseRoofRear = lerp(Color(0xFF8294B0), badgeAccent, 0.14f)
    val baseNoseTop = lerp(Color(0xFF7A8CA8), badgeAccent, 0.14f)
    val baseNoseBottom = lerp(Color(0xFF566782), badgeAccent, 0.12f)
    val baseFlankTop = lerp(Color(0xFF5C6D88), badgeAccent, 0.10f)
    val baseFlankBottom = lerp(Color(0xFF3A4860), badgeAccent, 0.08f)
    val baseRoofUnitTop = lerp(Color(0xFFBCCAE0), badgeAccent, 0.14f)
    return IsoVehiclePalette(
        pedestalContainer = Color(0xFF0E1523),
        pedestalBorder = effectiveRimAccent,
        roofFront = if (isDepotState) lerp(baseRoofFront, depotShade, 0.14f) else baseRoofFront,
        roofRear = if (isDepotState) lerp(baseRoofRear, depotShade, 0.14f) else baseRoofRear,
        noseTop = if (isDepotState) lerp(baseNoseTop, depotShade, 0.14f) else baseNoseTop,
        noseBottom = if (isDepotState) lerp(baseNoseBottom, depotShade, 0.14f) else baseNoseBottom,
        flankTop = if (isDepotState) lerp(baseFlankTop, depotShade, 0.14f) else baseFlankTop,
        flankBottom = if (isDepotState) lerp(baseFlankBottom, depotShade, 0.14f) else baseFlankBottom,
        roofUnitTop = if (isDepotState) lerp(baseRoofUnitTop, depotShade, 0.14f) else baseRoofUnitTop,
        roofUnitSide = Color(0xFF3E4C64),
        bellowsDark = Color(0xFF121826),
        bellowsRib = Color(0xFF36435B),
        bumperColor = Color(0xFF1A2233),
        accentStripe = badgeAccent,
        ledDisplay = displayAccent,
        glassTop = glassTop,
        glassBottom = Color(0xFF0D1B2E),
        glintColor = Color(0xFFE4F2FF).copy(alpha = 0.44f),
        ridgeCatchlight = Color.White.copy(alpha = 0.42f),
        silhouetteOutline = Color(0xFF060910).copy(alpha = 0.56f),
        wheelDark = Color(0xFF090D15),
        wheelHub = Color(0xFF8C9DB8).copy(alpha = 0.65f),
        contactShadowColor = Color.Black.copy(alpha = 0.60f),
        dropShadowColor = Color.Black.copy(alpha = 0.34f),
        trackLineColor = Color.White.copy(alpha = 0.22f),
        pantographColor = lerp(Color(0xFFE4ECF9), badgeAccent, 0.14f),
        sparkCoreColor = Color(0xFFFFFCF0),
        sparkHaloColor = lerp(Color(0xFF7CE8FF), badgeAccent, 0.38f),
        headlightCore = lampCore,
        headlightBeam = lampBeam,
        headlightBaseAlpha = lampAlpha,
        hazardAmber = Color(0xFFFFB703),
        airPuffColor = Color(0xFFD6E8FF).copy(alpha = 0.56f),
        bellWaveColor = lerp(Color(0xFFBFE9FF), badgeAccent, 0.42f),
        ambientGlowColor = effectiveRimAccent.copy(alpha = if (isDepotState) 0.18f else 0.24f),
        depotShutterFill = Color(0xFF1B2333),
        depotShutterRib = Color(0xFF384660),
        depotShutterLip = lerp(Color(0xFF42516B), amberInk, 0.44f),
        depotBayLight = Color(0xFFFFCA6B),
        depotFloorStripe = amberInk,
    )
}
