// Front and back faces, printed line badges, and foil/tear-line surface details for the onboarding boarding pass.
package com.tobus.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.BuildConfig
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.ui.icons.ToBusIcons
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.TurinTicketFrontFace(
    favoriteLines: List<String>,
    primaryAccent: Color,
    secondaryAccent: Color,
    liveEmerald: Color,
    ticketTextPrimary: Color,
    ticketTextSecondary: Color,
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    isValidated: Boolean,
    isStampRuined: Boolean,
    isCompact: Boolean,
    showInsertCue: Boolean,
    isReducedMotion: Boolean,
    formattedTime: String,
    formattedDate: String,
    insertPulseState: State<Float>,
    showStampOverlay: Boolean,
    stampProgressProvider: () -> Float,
    parallaxXProvider: () -> Float,
    parallaxYProvider: () -> Float,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!isReducedMotion) {
                    translationX = parallaxXProvider()
                    translationY = parallaxYProvider()
                }
            }
            .padding(horizontal = 20.dp, vertical = if (isCompact) 13.dp else 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // ── UPPER TICKET BODY (above the perforation tear line) ──
        Column(
            modifier = Modifier
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 12.dp else 18.dp),
        ) {
            // Header Row: TOBUS TORINO emblem + Live time & status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // weight(1f): the time is measured first and stays whole, it is the subtitle that gives way
                Row(
                    modifier = Modifier.weight(1f).padding(end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "ToBus",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.2.sp,
                                ),
                                color = ticketTextPrimary,
                            )
                            if (isValidated) {
                                val headerPillAccent = if (isStampRuined) {
                                    if (isExpressive && !isDarkSurface) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
                                } else {
                                    liveEmerald
                                }
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = headerPillAccent.copy(alpha = 0.20f),
                                            shape = RoundedCornerShape(999.dp),
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = if (isStampRuined) tr("PRONTA?", "READY?") else tr("PRONTA", "READY"),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.8.sp,
                                        ),
                                        color = headerPillAccent,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = ticketTextPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = formattedDate,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                        ),
                        color = ticketTextSecondary,
                        maxLines = 1,
                    )
                }
            }

            // Middle Live Printed Content: Style badge + Printed favorite lines
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isCompact) 5.dp else 7.dp),
            ) {
                Text(
                    text = tr("LE TUE LINEE", "YOUR LINES"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp,
                    ),
                    color = ticketTextSecondary,
                )

                AnimatedContent(
                    targetState = favoriteLines,
                    transitionSpec = {
                        (fadeIn(tween(170)) + scaleIn(
                            initialScale = 0.78f,
                            animationSpec = spring(dampingRatio = 0.48f, stiffness = 420f),
                        )).togetherWith(fadeOut(tween(110)))
                    },
                    label = "ticket_printed_lines",
                ) { lines ->
                    if (lines.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (isExpressive) {
                                        colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                                    } else {
                                        Color.White.copy(alpha = 0.06f)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .padding(horizontal = 10.dp, vertical = if (isCompact) 6.dp else 8.dp),
                        ) {
                            Icon(
                                imageVector = ToBusIcons.MapRounded,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = tr(
                                    "Tutte le linee di Torino",
                                    "Every line in Turin",
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = ticketTextPrimary.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            maxLines = 1,
                        ) {
                            val visibleCount = if (isCompact) 4 else 5
                            lines.take(visibleCount).forEach { code ->
                                TicketPrintedLineBadge(
                                    lineCode = code,
                                    primaryAccent = primaryAccent,
                                    isExpressive = isExpressive,
                                )
                            }
                            if (favoriteLines.size > visibleCount) {
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = if (isExpressive) {
                                                colorScheme.tertiaryContainer
                                            } else {
                                                secondaryAccent.copy(alpha = 0.24f)
                                            },
                                            shape = RoundedCornerShape(9.dp),
                                        )
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "+${favoriteLines.size - visibleCount}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = if (isExpressive) {
                                            colorScheme.onTertiaryContainer
                                        } else {
                                            secondaryAccent
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // The foot: the road, with the vehicles of the lines chosen so far
    CardLineScene(
        lines = favoriteLines,
        // Room for "INSERISCI", which grows with the text
        startInset = if (isValidated || showInsertCue) 94.dp * LocalDensity.current.fontScale else 0.dp,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(cardRoadHeight(isCompact)),
    )
    val cueActive = showInsertCue && !isValidated && !isReducedMotion
    val stubValidatedAccent = if (isStampRuined) {
        if (isExpressive && !isDarkSurface) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
    } else {
        liveEmerald
    }
    if (isValidated || showInsertCue) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 18.dp, bottom = 22.dp)
                .graphicsLayer { alpha = if (cueActive) insertPulseState.value else 1f }
                .background(
                    color = when {
                        isValidated -> stubValidatedAccent.copy(alpha = 0.18f)
                        showInsertCue -> primaryAccent.copy(alpha = 0.20f)
                        isExpressive -> colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
                        else -> Color.White.copy(alpha = 0.07f)
                    },
                    shape = RoundedCornerShape(999.dp),
                )
                .border(
                    width = 1.dp,
                    color = when {
                        isValidated -> stubValidatedAccent.copy(alpha = 0.58f)
                        showInsertCue -> primaryAccent.copy(alpha = 0.54f)
                        else -> Color.Transparent
                    },
                    shape = RoundedCornerShape(999.dp),
                )
                .padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            Text(
                text = when {
                    isValidated && isStampRuined -> tr("SALVATA?", "SAVED?")
                    isValidated -> tr("SALVATA", "SAVED")
                    else -> tr("▲ INSERISCI", "▲ INSERT")
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                ),
                color = when {
                    isValidated -> stubValidatedAccent
                    showInsertCue -> primaryAccent
                    else -> ticketTextSecondary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    // ── ANIMATED HIGH-IMPACT INK VALIDATION STAMP SEAL ──
    if (showStampOverlay) {
        if (isStampRuined) {
            RuinedValidationStampSeal(
                isExpressive = isExpressive,
                isDarkSurface = isDarkSurface,
                isCompact = isCompact,
                formattedTime = formattedTime,
                stampProgressProvider = stampProgressProvider,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        } else {
            val sealBg = when {
                isExpressive && !isDarkSurface -> Color(0xF0EAFBF3)
                else -> Color(0xE60B1D17)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isCompact) 48.dp else 54.dp)
                    .graphicsLayer {
                        val p = stampProgressProvider()
                        val stampScale = (2.35f - (1.35f * p)).coerceAtLeast(0.88f)
                        alpha = (p * 1.4f).coerceIn(0f, 1f)
                        scaleX = stampScale
                        scaleY = stampScale
                        rotationZ = -7f + (1f - p) * 12f
                    }
                    .background(
                        color = sealBg,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .background(
                        color = liveEmerald.copy(alpha = if (isExpressive && !isDarkSurface) 0.16f else 0.18f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .border(
                        width = 2.2.dp,
                        color = liveEmerald.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .padding(3.dp)
                    .border(
                        width = 1.dp,
                        color = liveEmerald.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(9.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = tr("★ TUTTO PRONTO ★", "★ ALL SET ★"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.1.sp,
                            fontSize = 10.sp,
                        ),
                        color = liveEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "TORINO · $formattedTime",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            letterSpacing = 0.8.sp,
                        ),
                        color = liveEmerald.copy(alpha = 0.94f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TurinTicketBackFace(
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    primaryAccent: Color,
    liveEmerald: Color,
    ticketTextPrimary: Color,
    ticketTextSecondary: Color,
    isValidated: Boolean,
    isStampRuined: Boolean = false,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = if (isCompact) 13.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TOBUS · TORINO",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                    ),
                    color = ticketTextPrimary,
                )
                val compactPillAccent = when {
                    isValidated && isStampRuined -> if (isExpressive && !isDarkSurface) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
                    isValidated -> liveEmerald
                    else -> primaryAccent
                }
                Text(
                    text = when {
                        isValidated && isStampRuined -> tr("PRONTA?", "READY?")
                        isValidated -> tr("PRONTA", "READY")
                        else -> "v${BuildConfig.VERSION_NAME}"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    ),
                    color = compactPillAccent,
                )
            }
            Text(
                text = tr(
                    "App indipendente, non affiliata a GTT. Non è un titolo di viaggio.",
                    "Independent app, not affiliated with GTT. Not a travel ticket.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = ticketTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Bus and tram are on the front: who turns the card finds the metro
        CardLineScene(
            lines = listOf("METRO"),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(cardRoadHeight(isCompact)),
        )
    }
}

@Composable
private fun TicketPrintedLineBadge(
    lineCode: String,
    primaryAccent: Color,
    isExpressive: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .background(
                color = if (isExpressive) {
                    colorScheme.primaryContainer
                } else {
                    primaryAccent.copy(alpha = 0.22f)
                },
                shape = RoundedCornerShape(9.dp),
            )
            .border(
                width = 1.dp,
                color = if (isExpressive) {
                    colorScheme.primary.copy(alpha = 0.34f)
                } else {
                    primaryAccent.copy(alpha = 0.54f)
                },
                shape = RoundedCornerShape(9.dp),
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(
            imageVector = ToBusIcons.vehicleForLine(lineCode),
            contentDescription = null,
            tint = if (isExpressive) colorScheme.onPrimaryContainer else primaryAccent,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = lineDisplayName(lineCode),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
            color = if (isExpressive) colorScheme.onPrimaryContainer else Color(0xFFF7F9FD),
            maxLines = 1,
        )
    }
}

internal fun DrawScope.drawTicketSurfaceDetails(
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    primaryAccent: Color,
    glow1Brush: Brush,
    glow2Brush: Brush,
    foilBrush: Brush,
    glareBrush: Brush,
    glow1Radius: Float,
    glow2Radius: Float,
    glareRadius: Float,
    insertProgress: Float,
    sheenBiasX: Float,
    sheenBiasY: Float,
    isTouching: Boolean,
    flashSweepProgress: Float,
    shockwaveProgress: Float,
    shockwaveColor: Color,
    printScanProgress: Float,
    perforationFraction: Float,
) {
    val w = size.width
    val h = size.height

    // 1. Dynamic dual ambient glow using cached unit radial shaders (zero allocations/frame)
    val glowAlpha = when {
        !isExpressive -> 0.24f + insertProgress * 0.14f + (if (isTouching) 0.08f else 0f)
        isDarkSurface -> 0.17f + insertProgress * 0.10f + (if (isTouching) 0.06f else 0f)
        else -> 0.13f + insertProgress * 0.08f + (if (isTouching) 0.05f else 0f)
    }
    val glow1X = w * (0.12f + sheenBiasX * 0.28f)
    val glow1Y = h * (0.12f + sheenBiasY * 0.22f)
    translate(left = glow1X, top = glow1Y) {
        drawCircle(
            brush = glow1Brush,
            radius = glow1Radius,
            center = Offset.Zero,
            alpha = glowAlpha.coerceIn(0f, 1f),
        )
    }
    val glow2X = w * (0.94f - sheenBiasX * 0.24f)
    val glow2Y = h * (0.82f - sheenBiasY * 0.18f)
    translate(left = glow2X, top = glow2Y) {
        drawCircle(
            brush = glow2Brush,
            radius = glow2Radius,
            center = Offset.Zero,
            alpha = (glowAlpha * 0.78f).coerceIn(0f, 1f),
        )
    }

    // 3. Prismatic iridescent holographic foil band using cached linear shader (zero allocations/frame)
    val foilAlpha = when {
        !isExpressive -> if (isTouching) 0.22f else 0.09f
        isDarkSurface -> if (isTouching) 0.18f else 0.11f
        else -> if (isTouching) 0.28f else 0.18f
    }
    val sheenCenterX = w * sheenBiasX
    val sheenCenterY = h * sheenBiasY
    translate(left = sheenCenterX, top = sheenCenterY) {
        drawRect(
            brush = foilBrush,
            topLeft = Offset(-sheenCenterX, -sheenCenterY),
            size = size,
            alpha = foilAlpha,
        )
    }

    // 4. Specular touch glare orb directly beneath pointer / tilt highlight
    if (isTouching || insertProgress > 0.12f) {
        val glareStrength = if (isTouching) 0.19f else insertProgress * 0.18f
        translate(left = sheenCenterX, top = sheenCenterY) {
            drawCircle(
                brush = glareBrush,
                radius = glareRadius,
                center = Offset.Zero,
                alpha = glareStrength.coerceIn(0f, 1f),
            )
        }
    }

    // 5. High-energy holographic sweep flash (on dispense, step transition, theme flip, spin, validation)
    if (flashSweepProgress in 0.01f..0.99f) {
        val sweepX = -w * 0.35f + flashSweepProgress * (w * 1.7f)
        val sweepAlpha = sin(flashSweepProgress * PI).toFloat() * 0.38f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = sweepAlpha),
                    primaryAccent.copy(alpha = sweepAlpha * 0.6f),
                    Color.Transparent,
                ),
                start = Offset(sweepX - w * 0.24f, 0f),
                end = Offset(sweepX + w * 0.24f, h),
            ),
        )
    }

    // 6. Expanding radial color shockwave ring (on palette change, feature card tap, validation slam)
    if (shockwaveProgress in 0.01f..0.99f) {
        val ringAlpha = (1f - shockwaveProgress) * 0.62f
        val ringRadius = w * (0.08f + shockwaveProgress * 0.95f)
        val origin = Offset(w * 0.22f, h * 0.28f)
        drawCircle(
            color = shockwaveColor.copy(alpha = ringAlpha),
            radius = ringRadius,
            center = origin,
            style = Stroke(width = (1f - shockwaveProgress * 0.6f) * 3.2.dp.toPx()),
        )
    }

    // 7. Thermal printhead laser scanline sweeping across "LINEE A BORDO" when adding a line
    if (printScanProgress in 0.01f..0.99f) {
        val scanX = printScanProgress * w
        val scanTop = h * 0.36f
        val scanBottom = h * (perforationFraction - 0.03f)
        val scanAlpha = sin(printScanProgress * PI).toFloat()
        val scanHeight = (scanBottom - scanTop).coerceAtLeast(8f)
        val scanCenter = Offset(scanX, scanTop + scanHeight / 2f)
        // A glow that fades on every side: as a band it ended square, and looked like a drawing error on the card
        val scanRadius = 34.dp.toPx()
        scale(scaleX = 1f, scaleY = scanHeight * 0.75f / scanRadius, pivot = scanCenter) {
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color.White.copy(alpha = scanAlpha * 0.42f),
                    0.35f to primaryAccent.copy(alpha = scanAlpha * 0.30f),
                    1f to Color.Transparent,
                    center = scanCenter,
                    radius = scanRadius,
                ),
                radius = scanRadius,
                center = scanCenter,
            )
        }
    }

    // 8. The dashed line from notch to notch
    val tearY = h * perforationFraction
    val inset = 17.dp.toPx()
    val dash = 5.dp.toPx()
    val tearColor = when {
        !isExpressive -> Color.White.copy(alpha = 0.30f)
        isDarkSurface -> Color.White.copy(alpha = 0.26f)
        else -> Color.Black.copy(alpha = 0.22f)
    }
    val dashes = ((w - 2f * inset + dash) / (2f * dash)).toInt().coerceAtLeast(1)
    // Spread so that the row starts and ends with a whole dash
    val pitch = (w - 2f * inset - dash) / (dashes - 1).coerceAtLeast(1)
    for (i in 0 until dashes) {
        val x = inset + i * pitch
        drawLine(tearColor, Offset(x, tearY), Offset(x + dash, tearY), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
    }
}
