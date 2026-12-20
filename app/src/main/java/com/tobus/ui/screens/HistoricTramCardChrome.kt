package com.tobus.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.data.model.tr
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.glassInteractive

/**
 * Shared Savoy burgundy ("Granata Sabaudo") & brushed antique-gold palette for Turin's
 * historic tram inspector experience (`2800` series and circular heritage Line `7`).
 */
internal object HistoricTramPalette {
    // Dark / Glass velvet saloon
    val BurgundyTop = Color(0xFF4B1018)
    val BurgundyBottom = Color(0xFF21060B)
    val BurgundyDeep = Color(0xFF330A10)
    val BurgundyChassisLight = Color(0xFF9C2230)
    val BurgundyChassisDark = Color(0xFF6A131E)
    val AntiqueGold = Color(0xFFEAC56B)
    val AntiqueGoldSoft = Color(0xFFD2A850)
    val AntiqueGoldBright = Color(0xFFFFE399)
    val WarmIvory = Color(0xFFFBF0D9)
    val WarmCream = Color(0xFFF3E4C0)
    val AgedParchmentTop = Color(0xFFF7EBCE)
    val AgedParchmentBottom = Color(0xFFE8D09B)
    val TicketInk = Color(0xFF491018)
    val TicketInkMuted = Color(0xFF7D453B)
    val TicketGoldBorder = Color(0xFFB58932)
    val StampCrimson = Color(0xFF9B2430)

    // Light Expressive parchment saloon
    val LightParchmentTop = Color(0xFFFBF2DE)
    val LightParchmentBottom = Color(0xFFF0DCBA)
    val LightBorderGold = Color(0xFF9E7120)
    val LightBurgundyInk = Color(0xFF6D1722)
}

/**
 * Classic perforated paper-ticket silhouette with semicircular side punch notches.
 */
private class VintageTicketShape(
    private val cornerRadius: Dp = 6.dp,
    private val notchRadius: Dp = 5.5.dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val cornerPx = with(density) { cornerRadius.toPx() }
        val notchPx = with(density) { notchRadius.toPx() }
        val base = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(0f, 0f, size.width, size.height),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                ),
            )
        }
        val midY = size.height * 0.5f
        val notches = Path().apply {
            addOval(Rect(Offset(0f, midY), notchPx))
            addOval(Rect(Offset(size.width, midY), notchPx))
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, base, notches))
    }
}

/**
 * Delicate inset antique-gold frame with small Liberty / Art-Deco corner flourishes drawn behind
 * the historic tram inspector card content.
 */
internal fun Modifier.historicTramCardOrnament(
    isLightExpressive: Boolean,
    cornerRadius: Dp = 20.dp,
): Modifier = this.drawBehind {
    val lineColor = if (isLightExpressive) {
        HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.22f)
    } else {
        HistoricTramPalette.AntiqueGold.copy(alpha = 0.28f)
    }
    val flourishColor = if (isLightExpressive) {
        HistoricTramPalette.LightBorderGold.copy(alpha = 0.60f)
    } else {
        HistoricTramPalette.AntiqueGold.copy(alpha = 0.68f)
    }
    val glowColor = if (isLightExpressive) {
        HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.06f)
    } else {
        HistoricTramPalette.BurgundyChassisLight.copy(alpha = 0.34f)
    }

    // Warm jewel glow behind the top-left vintage tram miniature
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glowColor, Color.Transparent),
            center = Offset(44.dp.toPx(), 42.dp.toPx()),
            radius = 96.dp.toPx(),
        ),
        radius = 96.dp.toPx(),
        center = Offset(44.dp.toPx(), 42.dp.toPx()),
    )

    // Delicate inset double hairline border
    val inset = 6.dp.toPx()
    val strokeW = 0.75.dp.toPx()
    val innerW = (size.width - inset * 2f).coerceAtLeast(1f)
    val innerH = (size.height - inset * 2f).coerceAtLeast(1f)
    val innerR = (cornerRadius.toPx() - inset * 0.6f).coerceAtLeast(8.dp.toPx())
    drawRoundRect(
        color = lineColor,
        topLeft = Offset(inset, inset),
        size = Size(innerW, innerH),
        cornerRadius = CornerRadius(innerR, innerR),
        style = Stroke(width = strokeW),
    )

    // Subtle Art-Deco corner diamonds tucked cleanly inside the bottom corners away from footer copy
    val d = 2.8.dp.toPx()
    val offX = inset + 9.5.dp.toPx()
    val offY = size.height - inset - 9.5.dp.toPx()
    val corners = listOf(
        Offset(offX, offY),
        Offset(size.width - offX, offY),
    )
    for (c in corners) {
        val diamond = Path().apply {
            moveTo(c.x, c.y - d)
            lineTo(c.x + d, c.y)
            lineTo(c.x, c.y + d)
            lineTo(c.x - d, c.y)
            close()
        }
        drawPath(diamond, color = flourishColor)
    }
}

/**
 * Symmetric antique-gold hairline divider with a centered diamond motif for historic tram cards.
 */
@Composable
internal fun HistoricGoldDivider(
    isLightExpressive: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = if (isLightExpressive) {
        HistoricTramPalette.LightBorderGold.copy(alpha = 0.55f)
    } else {
        HistoricTramPalette.AntiqueGold.copy(alpha = 0.62f)
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(9.dp),
    ) {
        val midY = size.height * 0.5f
        val midX = size.width * 0.5f
        val gap = 9.dp.toPx()
        val strokeW = 0.9.dp.toPx()
        if (midX > gap) {
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, color),
                    startX = 0f,
                    endX = midX - gap,
                ),
                start = Offset(0f, midY),
                end = Offset(midX - gap, midY),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(color, Color.Transparent),
                    startX = midX + gap,
                    endX = size.width,
                ),
                start = Offset(midX + gap, midY),
                end = Offset(size.width, midY),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
        val d = 3.2.dp.toPx()
        val diamond = Path().apply {
            moveTo(midX, midY - d)
            lineTo(midX + d, midY)
            lineTo(midX, midY + d)
            lineTo(midX - d, midY)
            close()
        }
        drawPath(diamond, color = color)
        val dotOff = 6.2.dp.toPx()
        drawCircle(color = color.copy(alpha = color.alpha * 0.75f), radius = 1.15.dp.toPx(), center = Offset(midX - dotOff, midY))
        drawCircle(color = color.copy(alpha = color.alpha * 0.75f), radius = 1.15.dp.toPx(), center = Offset(midX + dotOff, midY))
    }
}

/**
 * Tactile old-school perforated Turin paper ticket stub replacing the generic "Storico" pill.
 * Tapping rings a soft tram-bell haptic pulse and toggles the heritage detail caption below.
 */
@Composable
internal fun VintageTramTicketStub(
    stubCode: String,
    title: String,
    subtitle: String,
    stampText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ticketShape = remember { VintageTicketShape(cornerRadius = 6.dp, notchRadius = 5.5.dp) }
    val interaction = remember { MutableInteractionSource() }
    val parchmentBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                HistoricTramPalette.AgedParchmentTop,
                HistoricTramPalette.AgedParchmentBottom,
            ),
        )
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = LightHapticKind.TRAM_BELL,
                onClick = onClick,
            )
            .testTag("historic_tram_badge"),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(ticketShape)
                .background(parchmentBrush)
                .border(1.1.dp, HistoricTramPalette.TicketGoldBorder, ticketShape)
                .drawWithContent {
                    drawContent()
                    // Subtle warm aged paper ruling lines
                    val ruleColor = HistoricTramPalette.TicketInkMuted.copy(alpha = 0.08f)
                    drawLine(
                        color = ruleColor,
                        start = Offset(10.dp.toPx(), 4.dp.toPx()),
                        end = Offset(size.width - 10.dp.toPx(), 4.dp.toPx()),
                        strokeWidth = 0.75.dp.toPx(),
                    )
                    drawLine(
                        color = ruleColor,
                        start = Offset(10.dp.toPx(), size.height - 4.dp.toPx()),
                        end = Offset(size.width - 10.dp.toPx(), size.height - 4.dp.toPx()),
                        strokeWidth = 0.75.dp.toPx(),
                    )
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left ticket stub ("N° 2848" / "L. 7")
                Column(
                    modifier = Modifier
                        .width(66.dp)
                        .fillMaxHeight()
                        .background(HistoricTramPalette.StampCrimson.copy(alpha = 0.11f))
                        .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tr("N°", "NO."),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            lineHeight = 9.5.sp,
                            letterSpacing = 0.9.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        textAlign = TextAlign.Center,
                        color = HistoricTramPalette.StampCrimson,
                        maxLines = 1,
                    )
                    Text(
                        text = stubCode,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 14.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.4.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        textAlign = TextAlign.Center,
                        color = HistoricTramPalette.TicketInk,
                        maxLines = 1,
                    )
                }

                // Vertical dashed perforation seam
                Canvas(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .padding(vertical = 3.dp),
                ) {
                    drawLine(
                        color = HistoricTramPalette.TicketInkMuted.copy(alpha = 0.50f),
                        start = Offset(0.5f, 0f),
                        end = Offset(0.5f, size.height),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(3.dp.toPx(), 2.5.dp.toPx()),
                            0f,
                        ),
                    )
                }

                // Main ticket body
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                letterSpacing = 1.1.sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = HistoricTramPalette.StampCrimson,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.15.sp,
                            ),
                            color = HistoricTramPalette.TicketInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Self-contained tilted circular burgundy validation seal with dead-center stamp text
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp, end = 2.dp)
                            .size(35.dp)
                            .graphicsLayer { rotationZ = -10f }
                            .drawBehind {
                                val outerRadius = size.minDimension * 0.5f - 0.8.dp.toPx()
                                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                                drawCircle(
                                    color = HistoricTramPalette.StampCrimson.copy(alpha = 0.42f),
                                    radius = outerRadius,
                                    center = center,
                                    style = Stroke(width = 1.25.dp.toPx()),
                                )
                                drawCircle(
                                    color = HistoricTramPalette.StampCrimson.copy(alpha = 0.28f),
                                    radius = outerRadius - 2.6.dp.toPx(),
                                    center = center,
                                    style = Stroke(width = 0.75.dp.toPx()),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stampText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = if (stampText.length >= 5) 7.2.sp else 8.sp,
                                lineHeight = 8.5.sp,
                                letterSpacing = if (stampText.length >= 5) 0.1.sp else 0.45.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            color = HistoricTramPalette.StampCrimson.copy(alpha = 0.88f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
