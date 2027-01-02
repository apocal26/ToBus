package com.tobus.ui.illustration

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.tobus.core.tr
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.onboarding.clipNotched
import kotlinx.coroutines.launch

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
    val AgedParchmentTop = Color(0xFFF4EEE0)
    val AgedParchmentBottom = Color(0xFFE8DEC8)
    val TicketInk = Color(0xFF47161C)
    val TicketInkMuted = Color(0xFF7B564D)
    val TicketGoldBorder = Color(0xFF9E8458)
    val StampCrimson = Color(0xFF8F2933)

    // Light Expressive parchment saloon
    val LightParchmentTop = Color(0xFFFAF5EA)
    val LightParchmentBottom = Color(0xFFEDE3CE)
    val LightBorderGold = Color(0xFF967844)
    val LightBurgundyInk = Color(0xFF661822)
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
 * Restrained warm gallery glow behind the top-left vintage tram miniature — keeps a single clean
 * outer frame on the card itself instead of stacked nested borders.
 */
internal fun Modifier.historicTramCardOrnament(
    isLightExpressive: Boolean,
    cornerRadius: Dp = 20.dp,
): Modifier = this.drawBehind {
    val glowColor = if (isLightExpressive) {
        HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.05f)
    } else {
        HistoricTramPalette.BurgundyChassisLight.copy(alpha = 0.28f)
    }

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glowColor, Color.Transparent),
            center = Offset(44.dp.toPx(), 42.dp.toPx()),
            radius = 96.dp.toPx(),
        ),
        radius = 96.dp.toPx(),
        center = Offset(44.dp.toPx(), 42.dp.toPx()),
    )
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
        HistoricTramPalette.LightBorderGold.copy(alpha = 0.34f)
    } else {
        HistoricTramPalette.AntiqueGold.copy(alpha = 0.34f)
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp),
    ) {
        val midY = size.height * 0.5f
        val midX = size.width * 0.5f
        val gap = 7.dp.toPx()
        val strokeW = 0.75.dp.toPx()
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
        val d = 2.2.dp.toPx()
        val diamond = Path().apply {
            moveTo(midX, midY - d)
            lineTo(midX + d, midY)
            lineTo(midX, midY + d)
            lineTo(midX - d, midY)
            close()
        }
        drawPath(diamond, color = color.copy(alpha = color.alpha * 1.25f))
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
    // The conductor stamps the ticket at every tap: 1 = the stamp is up in the air, below 0 = pressed into the paper
    val stampLift = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val isReducedMotion = LocalToBusReducedMotion.current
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
                onClick = {
                    if (!isReducedMotion) {
                        scope.launch {
                            stampLift.snapTo(1f)
                            stampLift.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 520f))
                        }
                    }
                    onClick()
                },
            )
            .testTag("historic_tram_badge"),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clipNotched(ticketShape)
                .background(parchmentBrush)
                .border(0.85.dp, HistoricTramPalette.TicketGoldBorder.copy(alpha = 0.62f), ticketShape)
                .drawWithContent {
                    drawContent()
                    // Subtle matte archival paper ruling lines
                    val ruleColor = HistoricTramPalette.TicketInkMuted.copy(alpha = 0.055f)
                    drawLine(
                        color = ruleColor,
                        start = Offset(10.dp.toPx(), 4.dp.toPx()),
                        end = Offset(size.width - 10.dp.toPx(), 4.dp.toPx()),
                        strokeWidth = 0.7.dp.toPx(),
                    )
                    drawLine(
                        color = ruleColor,
                        start = Offset(10.dp.toPx(), size.height - 4.dp.toPx()),
                        end = Offset(size.width - 10.dp.toPx(), size.height - 4.dp.toPx()),
                        strokeWidth = 0.7.dp.toPx(),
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
                        .widthIn(min = 66.dp)
                        .fillMaxHeight()
                        .background(HistoricTramPalette.StampCrimson.copy(alpha = 0.08f))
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
                        softWrap = false,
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
                        softWrap = false,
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
                    val sealFontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val sealSizeDp = if (sealFontScale > 1.25f) (35f * (sealFontScale / 1.15f).coerceAtMost(1.38f)).dp else 35.dp
                    val sealTextSp = ((if (stampText.length >= 5) 7.2f else 8f) / sealFontScale.coerceAtLeast(1f)).coerceAtLeast(if (stampText.length >= 5) 5.6f else 6.2f)
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp, end = 2.dp)
                            .size(sealSizeDp)
                            .graphicsLayer {
                                val scale = 1f + 0.55f * stampLift.value
                                scaleX = scale
                                scaleY = scale
                                rotationZ = -10f + 16f * stampLift.value
                                alpha = (1f - 0.65f * stampLift.value).coerceIn(0f, 1f)
                            }
                            .drawBehind {
                                val outerRadius = size.minDimension * 0.5f - 0.8.dp.toPx()
                                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                                drawCircle(
                                    color = HistoricTramPalette.StampCrimson.copy(alpha = 0.36f),
                                    radius = outerRadius,
                                    center = center,
                                    style = Stroke(width = 1.15.dp.toPx()),
                                )
                                drawCircle(
                                    color = HistoricTramPalette.StampCrimson.copy(alpha = 0.22f),
                                    radius = outerRadius - 2.5.dp.toPx(),
                                    center = center,
                                    style = Stroke(width = 0.7.dp.toPx()),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stampText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = sealTextSp.sp,
                                lineHeight = (sealTextSp + 1.2f).sp,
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
