package com.tobus.ui.onboarding

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.data.model.tr
import com.tobus.ui.theme.ToBusThemeTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val VALIDATOR_STRESS_WARN_THRESHOLD = 3
internal const val VALIDATOR_ABUSE_BREAK_THRESHOLD = 5

internal object ValidatorBreakdownPalette {
    val WarnAmber = Color(0xFFF5A524)
    val FaultCrimson = Color(0xFFFF5A36)
    val SparkGold = Color(0xFFFFC847)
    val SparkWhiteHot = Color(0xFFFFF4D6)
    val RuinedInkDark = Color(0xFFC8432A)
    val RuinedInkLight = Color(0xFF9F2F1B)
    val RuinedSealBgDark = Color(0xEB22100C)
    val RuinedSealBgLight = Color(0xF2FCEAE5)
    val SootCore = Color(0xFF1E1A18)
    val SmokeDark = Color(0xFF474952)
    val SmokeMid = Color(0xFF7B808C)
    val SmokeLight = Color(0xFFB4BAC6)
}

/**
 * Pure threshold helper so abuse escalation and breakage logic can be unit-tested on the JVM.
 */
internal fun computeValidatorStressStep(currentAbuse: Int, delta: Int): Pair<Int, Boolean> {
    val next = (currentAbuse + delta.coerceAtLeast(0)).coerceAtMost(VALIDATOR_ABUSE_BREAK_THRESHOLD)
    val justBroke = currentAbuse < VALIDATOR_ABUSE_BREAK_THRESHOLD && next >= VALIDATOR_ABUSE_BREAK_THRESHOLD
    return next to justBroke
}

/**
 * Renders subtle scorch soot along the slot throat and comic-technical hairline fracture cracks
 * across the validator upper casing once the user breaks the machine.
 */
internal class ValidatorCrackScorchCache(
    val leftCenter: Offset,
    val leftRadius: Float,
    val leftBrush: Brush,
    val rightCenter: Offset,
    val rightRadius: Float,
    val rightBrush: Brush,
    val crackPaths: List<Path>,
    val crackColor: Color,
    val crackShadow: Color,
    val shadowStroke: Stroke,
    val fineStroke: Stroke,
)

internal fun buildValidatorCrackScorchCache(
    w: Float,
    h: Float,
    isDarkSurface: Boolean,
    isExpressive: Boolean,
    shadowStrokePx: Float,
    fineStrokePx: Float,
): ValidatorCrackScorchCache {
    val scorchAlpha = if (isExpressive && !isDarkSurface) 0.18f else 0.30f
    val leftCenter = Offset(w * 0.36f, h * 0.99f)
    val leftRadius = (w * 0.17f).coerceAtLeast(1f)
    val rightCenter = Offset(w * 0.72f, h * 0.99f)
    val rightRadius = (w * 0.14f).coerceAtLeast(1f)
    val leftBrush = Brush.radialGradient(
        colors = listOf(
            ValidatorBreakdownPalette.SootCore.copy(alpha = scorchAlpha),
            Color.Transparent,
        ),
        center = leftCenter,
        radius = leftRadius,
    )
    val rightBrush = Brush.radialGradient(
        colors = listOf(
            ValidatorBreakdownPalette.SootCore.copy(alpha = scorchAlpha * 0.85f),
            Color.Transparent,
        ),
        center = rightCenter,
        radius = rightRadius,
    )
    val crackColor = if (isExpressive && !isDarkSurface) {
        Color(0xFF2B1A16).copy(alpha = 0.52f)
    } else {
        Color.White.copy(alpha = 0.42f)
    }
    val crackShadow = Color.Black.copy(alpha = if (isExpressive && !isDarkSurface) 0.10f else 0.45f)
    val mainCrack = Path().apply {
        moveTo(w * 0.64f, h * 0.02f)
        lineTo(w * 0.60f, h * 0.30f)
        lineTo(w * 0.56f, h * 0.50f)
        lineTo(w * 0.59f, h * 0.74f)
        lineTo(w * 0.54f, h * 0.97f)
    }
    val branchA = Path().apply {
        moveTo(w * 0.60f, h * 0.30f)
        lineTo(w * 0.67f, h * 0.44f)
        lineTo(w * 0.71f, h * 0.54f)
    }
    val branchB = Path().apply {
        moveTo(w * 0.56f, h * 0.50f)
        lineTo(w * 0.49f, h * 0.61f)
        lineTo(w * 0.46f, h * 0.75f)
    }
    val smallLeftCrack = Path().apply {
        moveTo(w * 0.24f, h * 0.98f)
        lineTo(w * 0.26f, h * 0.78f)
        lineTo(w * 0.22f, h * 0.66f)
    }
    return ValidatorCrackScorchCache(
        leftCenter = leftCenter,
        leftRadius = leftRadius,
        leftBrush = leftBrush,
        rightCenter = rightCenter,
        rightRadius = rightRadius,
        rightBrush = rightBrush,
        crackPaths = listOf(mainCrack, branchA, branchB, smallLeftCrack),
        crackColor = crackColor,
        crackShadow = crackShadow,
        shadowStroke = Stroke(width = shadowStrokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        fineStroke = Stroke(width = fineStrokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

internal fun DrawScope.drawValidatorCrackAndScorch(cache: ValidatorCrackScorchCache) {
    drawCircle(brush = cache.leftBrush, radius = cache.leftRadius, center = cache.leftCenter)
    drawCircle(brush = cache.rightBrush, radius = cache.rightRadius, center = cache.rightCenter)
    for (i in cache.crackPaths.indices) {
        val crack = cache.crackPaths[i]
        drawPath(path = crack, color = cache.crackShadow, style = cache.shadowStroke)
        drawPath(path = crack, color = cache.crackColor, style = cache.fineStroke)
    }
}

private fun DrawScope.drawSoftSmokePuff(
    center: Offset,
    radius: Float,
    unitBrush: Brush,
    alpha: Float,
) {
    if (radius <= 0.5f || alpha <= 0.005f) return
    val clamped = alpha.coerceIn(0f, 1f)
    withTransform({
        translate(left = center.x, top = center.y)
        scale(scaleX = radius, scaleY = radius, pivot = Offset.Zero)
    }) {
        drawCircle(
            brush = unitBrush,
            radius = 1f,
            center = Offset.Zero,
            alpha = clamped,
        )
    }
}

private fun createUnitSmokeBrush(color: Color): Brush = Brush.radialGradient(
    colorStops = arrayOf(
        0.0f to color,
        0.48f to color.copy(alpha = 0.62f),
        0.78f to color.copy(alpha = 0.20f),
        1.0f to Color.Transparent,
    ),
    center = Offset.Zero,
    radius = 1f,
)

/**
 * Unclipped full-screen smoke plume + hot short-circuit sparks overlay rendered above scroll
 * containers so billowing smoke rises cleanly toward the top of the screen without any hard cut.
 */
@Composable
internal fun OnboardingValidatorSmokeOverlay(
    controller: OnboardingValidatorController,
    isReducedMotion: Boolean,
    isValidatorStep: Boolean = true,
    rootOriginProvider: () -> Offset = { Offset.Zero },
    modifier: Modifier = Modifier,
) {
    val showSmokeBurst by remember(controller, isReducedMotion, isValidatorStep) {
        derivedStateOf {
            isValidatorStep && !isReducedMotion && controller.smokeBurstProgress.value in 0.005f..0.995f
        }
    }
    val isAmbientSmokeActive by remember(controller, isReducedMotion, isValidatorStep) {
        derivedStateOf {
            isValidatorStep && !isReducedMotion && controller.isBroken
        }
    }

    val smokePhaseState: State<Float> = if (isAmbientSmokeActive) {
        val infinite = rememberInfiniteTransition(label = "validator_broken_smoke")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2_800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "validator_smoke_phase",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val isDarkSmokeMode = !ToBusThemeTokens.isExpressive || ToBusThemeTokens.isDarkSurface

    if (showSmokeBurst || isAmbientSmokeActive || (isReducedMotion && isValidatorStep && controller.isBroken)) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .drawWithCache {
                    val smokeDarkBrush = createUnitSmokeBrush(ValidatorBreakdownPalette.SmokeDark)
                    val smokeMidBrush = createUnitSmokeBrush(ValidatorBreakdownPalette.SmokeMid)
                    val smokeLightBrush = createUnitSmokeBrush(ValidatorBreakdownPalette.SmokeLight)
                    val faultCrimsonBrush = createUnitSmokeBrush(ValidatorBreakdownPalette.FaultCrimson)
                    val sparkGoldBrush = createUnitSmokeBrush(ValidatorBreakdownPalette.SparkGold)
                    val sparkWhiteHotColor = if (isDarkSmokeMode) ValidatorBreakdownPalette.SparkWhiteHot else Color(0xFF9A5B00)
                    val sparkGoldColor = if (isDarkSmokeMode) ValidatorBreakdownPalette.SparkGold else Color(0xFFC27200)
                    val sparkFaultColor = if (isDarkSmokeMode) ValidatorBreakdownPalette.FaultCrimson else ValidatorBreakdownPalette.RuinedInkLight
                    val sparkAmberColor = if (isDarkSmokeMode) ValidatorBreakdownPalette.WarnAmber else Color(0xFFB45309)

                    onDrawBehind {
                        val anchor = controller.slotAnchorInRoot
                        val rootOrigin = rootOriginProvider()
                        val slotW = if (anchor != null && anchor.width > 1f) anchor.width else size.width
                        val slotCenterX = if (anchor != null && anchor.width > 1f) {
                            anchor.left + anchor.width * 0.5f - rootOrigin.x
                        } else {
                            size.width * 0.5f
                        }
                        val slotY = if (anchor != null && anchor.height > 1f) {
                            anchor.bottom - rootOrigin.y - 6.dp.toPx()
                        } else {
                            50.dp.toPx()
                        }

                        // Static gentle smoke puff cue for reduced motion users
                        if (isReducedMotion && controller.isBroken) {
                            val baseBrush = if (isDarkSmokeMode) smokeLightBrush else smokeDarkBrush
                            drawSoftSmokePuff(
                                center = Offset(slotCenterX - slotW * 0.14f, slotY - 22.dp.toPx()),
                                radius = 28.dp.toPx(),
                                unitBrush = baseBrush,
                                alpha = 0.28f,
                            )
                            drawSoftSmokePuff(
                                center = Offset(slotCenterX + slotW * 0.18f, slotY - 28.dp.toPx()),
                                radius = 22.dp.toPx(),
                                unitBrush = baseBrush,
                                alpha = 0.22f,
                            )
                            return@onDrawBehind
                        }

                        // 1. Continuous gentle rising feathery wisps curling upward out of the damaged slot
                        if (isAmbientSmokeActive) {
                            val phase = smokePhaseState.value
                            val wispCount = 9
                            for (i in 0 until wispCount) {
                                val t = (phase + i.toFloat() / wispCount) % 1f
                                val originXOffset = when (i % 3) {
                                    0 -> -slotW * 0.22f
                                    1 -> slotW * 0.08f
                                    else -> slotW * 0.22f
                                }
                                val sway = sin((t * 2.2f + i * 0.9f) * PI).toFloat() * (16.dp.toPx() * (0.35f + t))
                                val cx = slotCenterX + originXOffset + sway
                                val cy = slotY - t * 124.dp.toPx()
                                val r = (14.dp.toPx() + t * 44.dp.toPx()) * (if (i % 2 == 0) 1.0f else 0.84f)
                                val a = sin(t * PI).toFloat() * (if (isDarkSmokeMode) 0.34f else 0.24f)
                                val puffBrush = when {
                                    !isDarkSmokeMode -> if (t < 0.42f) smokeDarkBrush else smokeMidBrush
                                    t < 0.35f -> smokeDarkBrush
                                    t < 0.72f -> smokeMidBrush
                                    else -> smokeLightBrush
                                }
                                drawSoftSmokePuff(center = Offset(cx, cy), radius = r, unitBrush = puffBrush, alpha = a)
                            }
                        }

                        // 2. Dramatic breakdown billowing smoke burst + flying orange electrical sparks
                        if (showSmokeBurst) {
                            val p = controller.smokeBurstProgress.value
                            val eased = 1f - (1f - p) * (1f - p)
                            val puffFade = ((1f - p) * 1.3f).coerceIn(0f, 1f)

                            // Hot scorch flash right inside the slot throat at t=0..0.34
                            if (p < 0.34f) {
                                val flashAlpha = (1f - p / 0.34f) * 0.72f
                                drawSoftSmokePuff(
                                    center = Offset(slotCenterX, slotY),
                                    radius = 44.dp.toPx() + p * 76.dp.toPx(),
                                    unitBrush = faultCrimsonBrush,
                                    alpha = flashAlpha * 0.65f,
                                )
                                drawSoftSmokePuff(
                                    center = Offset(slotCenterX, slotY),
                                    radius = 24.dp.toPx() + p * 40.dp.toPx(),
                                    unitBrush = sparkGoldBrush,
                                    alpha = flashAlpha,
                                )
                            }

                            // 14 soft billowing smoke clouds shooting outward & curling freely upward
                            val cloudCount = 14
                            for (i in 0 until cloudCount) {
                                val frac = i.toFloat() / (cloudCount - 1).toFloat()
                                val spreadX = (frac - 0.5f) * slotW * 0.90f
                                val jitterY = if (i % 3 == 0) -14f else if (i % 2 == 0) 8f else -4f
                                val liftY = (eased * (76f + (i % 4) * 24f) + jitterY).dp.toPx()
                                val cx = slotCenterX + spreadX * (0.30f + eased * 0.76f)
                                val cy = slotY - liftY + (p * p * 16.dp.toPx())
                                val radius = 22.dp.toPx() + eased * (40.dp.toPx() + (i % 3) * 14.dp.toPx())
                                val puffBrush = when {
                                    !isDarkSmokeMode -> if (i % 2 == 0) smokeDarkBrush else smokeMidBrush
                                    i % 3 == 0 -> smokeDarkBrush
                                    i % 3 == 1 -> smokeMidBrush
                                    else -> smokeLightBrush
                                }
                                drawSoftSmokePuff(
                                    center = Offset(cx, cy),
                                    radius = radius,
                                    unitBrush = puffBrush,
                                    alpha = puffFade * (if (i % 2 == 0) 0.56f else 0.42f),
                                )
                            }

                            // 20 hot orange/gold/white electrical sparks arcing out violently with gravity
                            val sparkFade = (1f - p * 1.15f).coerceIn(0f, 1f)
                            if (sparkFade > 0.02f) {
                                val origin = Offset(slotCenterX, slotY)
                                val sparkCount = 20
                                for (i in 0 until sparkCount) {
                                    val frac = i.toFloat() / (sparkCount - 1).toFloat()
                                    val angleDeg = -170f + frac * 340f
                                    val rad = (angleDeg * PI / 180.0).toFloat()
                                    val speed = if (i % 3 == 0) 1.24f else if (i % 2 == 0) 0.92f else 0.66f
                                    val dist = 16.dp.toPx() + slotW * 0.48f * eased * speed
                                    val gravityY = p * p * 76.dp.toPx()
                                    val tip = Offset(
                                        x = origin.x + cos(rad) * dist,
                                        y = origin.y + sin(rad) * dist * 0.72f + gravityY,
                                    )
                                    val tailLen = (20.dp.toPx() * (1f - p * 0.55f)).coerceAtLeast(4f)
                                    val tailDist = (dist - tailLen).coerceAtLeast(0f)
                                    val tail = Offset(
                                        x = origin.x + cos(rad) * tailDist,
                                        y = origin.y + sin(rad) * tailDist * 0.72f + gravityY * 0.84f,
                                    )
                                    val sparkColor = when (i % 4) {
                                        0 -> sparkWhiteHotColor
                                        1 -> sparkGoldColor
                                        2 -> sparkFaultColor
                                        else -> sparkAmberColor
                                    }
                                    drawLine(
                                        color = sparkColor.copy(alpha = sparkFade * 0.96f),
                                        start = tail,
                                        end = tip,
                                        strokeWidth = (3.4.dp.toPx() * (1f - p * 0.42f)).coerceAtLeast(1.2f),
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                    }
                },
        )
    }
}

/**
 * Hilariously crooked, double-imprinted, slightly smudged validation seal stamped when the user
 * completes onboarding on an obliteratrice they already broke by abusing it.
 */
@Composable
internal fun RuinedValidationStampSeal(
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    isCompact: Boolean,
    formattedTime: String,
    stampProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val isLight = isExpressive && !isDarkSurface
    val inkColor = if (isLight) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.RuinedInkDark
    val sealBg = if (isLight) ValidatorBreakdownPalette.RuinedSealBgLight else ValidatorBreakdownPalette.RuinedSealBgDark
    val outerDash = remember { PathEffect.dashPathEffect(floatArrayOf(18f, 7f, 9f, 5f), 0f) }
    val innerDash = remember { PathEffect.dashPathEffect(floatArrayOf(11f, 8f), 2f) }

    Box(
        modifier = modifier
            .padding(top = if (isCompact) 48.dp else 56.dp)
            .offset(x = 12.dp, y = 4.dp)
            .graphicsLayer {
                val p = stampProgressProvider()
                val stampScale = (2.45f - (1.45f * p)).coerceAtLeast(0.86f)
                val slamWobble = sin(p * PI * 2.5f).toFloat() * (1f - p) * 14f
                alpha = (p * 1.45f).coerceIn(0f, 1f)
                scaleX = stampScale
                scaleY = stampScale * 0.96f
                rotationZ = -16.5f + slamWobble
            },
        contentAlignment = Alignment.Center,
    ) {
        // 1. Soot smudge & accidental ink splatters smeared underneath the seal
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                ValidatorBreakdownPalette.SootCore.copy(alpha = if (isLight) 0.16f else 0.34f),
                                inkColor.copy(alpha = 0.22f),
                                ValidatorBreakdownPalette.SootCore.copy(alpha = if (isLight) 0.18f else 0.38f),
                                Color.Transparent,
                            ),
                        ),
                        topLeft = Offset(-24.dp.toPx(), -6.dp.toPx()),
                        size = Size(size.width + 48.dp.toPx(), size.height + 12.dp.toPx()),
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    )
                    // Ink blot droplets around the jammed stamp head
                    drawCircle(inkColor.copy(alpha = 0.72f), 2.8.dp.toPx(), Offset(-10.dp.toPx(), 8.dp.toPx()))
                    drawCircle(inkColor.copy(alpha = 0.56f), 1.9.dp.toPx(), Offset(-16.dp.toPx(), 15.dp.toPx()))
                    drawCircle(inkColor.copy(alpha = 0.68f), 3.1.dp.toPx(), Offset(size.width + 9.dp.toPx(), size.height - 6.dp.toPx()))
                    drawCircle(inkColor.copy(alpha = 0.45f), 2.2.dp.toPx(), Offset(size.width + 16.dp.toPx(), 6.dp.toPx()))
                    drawCircle(ValidatorBreakdownPalette.SootCore.copy(alpha = if (isLight) 0.28f else 0.52f), 3.6.dp.toPx(), Offset(size.width * 0.82f, -6.dp.toPx()))
                },
        )

        // 2. Misfired ghost double-imprint offset slightly behind (classic jammed mechanical punch)
        Box(
            modifier = Modifier
                .offset(x = (-7).dp, y = 5.dp)
                .graphicsLayer {
                    rotationZ = 6.5f
                    alpha = 0.34f
                }
                .drawBehind {
                    drawRoundRect(
                        color = inkColor,
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                        style = Stroke(width = 1.6.dp.toPx(), pathEffect = outerDash),
                    )
                }
                .padding(horizontal = 13.dp, vertical = 6.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = tr("★ C0NVAL1DAT0? ★", "★ VAL1D@T3D? ★"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.0.sp,
                        fontSize = 10.sp,
                    ),
                    color = inkColor,
                    maxLines = 1,
                )
                Text(
                    text = "T0R!N0 · $formattedTime · ERR",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        letterSpacing = 0.6.sp,
                    ),
                    color = inkColor,
                    maxLines = 1,
                )
            }
        }

        // 3. Main crooked, cracked dashed stamp imprint
        Box(
            modifier = Modifier
                .background(color = sealBg, shape = RoundedCornerShape(10.dp))
                .background(
                    color = inkColor.copy(alpha = if (isLight) 0.11f else 0.15f),
                    shape = RoundedCornerShape(10.dp),
                )
                .drawBehind {
                    drawRoundRect(
                        color = inkColor.copy(alpha = 0.94f),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                        style = Stroke(width = 2.3.dp.toPx(), pathEffect = outerDash),
                    )
                    val inset = 3.5.dp.toPx()
                    drawRoundRect(
                        color = inkColor.copy(alpha = 0.56f),
                        topLeft = Offset(inset, inset),
                        size = Size((size.width - inset * 2f).coerceAtLeast(1f), (size.height - inset * 2f).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                        style = Stroke(width = 1.0.dp.toPx(), pathEffect = innerDash),
                    )
                    // Missing-ink diagonal scrape line across the corner
                    drawLine(
                        color = sealBg.copy(alpha = 0.72f),
                        start = Offset(size.width * 0.68f, -2.dp.toPx()),
                        end = Offset(size.width * 0.86f, size.height + 2.dp.toPx()),
                        strokeWidth = 3.dp.toPx(),
                    )
                }
                .padding(horizontal = 13.dp, vertical = 6.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = tr("★ C0NVAL1DAT0? ★", "★ VAL1D@T3D? ★"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.0.sp,
                        fontSize = 10.sp,
                    ),
                    color = inkColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "T0R!N0 · $formattedTime · ERR",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        letterSpacing = 0.6.sp,
                    ),
                    color = inkColor.copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
