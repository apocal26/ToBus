package com.tobus.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.screens.IsoVehiclePalette
import com.tobus.ui.screens.LeadVehicle
import com.tobus.ui.screens.LeadVehicleModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Room kept on the left for the name of the line and "Orari stimati", in dp at normal text. */
private const val WORDS_ROOM = 99f

/** Where the vehicle of a favourite line is: 1 is beyond the right edge, 0 at its place. Only the chosen line ever moves. */
@Stable
internal class LineVehicleMotion(startsAway: Boolean) {
    val wheels = Animatable(if (startsAway) 1f else 0f)

    /** Softer than the wheels: what it lags behind them is the lean of the body. */
    val body = Animatable(if (startsAway) 1f else 0f)

    /** Weight of the finger on the suspension, 0..1. */
    val press = Animatable(0f)

    suspend fun rollIn() = coroutineScope {
        launch { body.animateTo(0f, spring(dampingRatio = 0.40f, stiffness = 110f)) }
        launch { wheels.animateTo(0f, spring(dampingRatio = 0.88f, stiffness = 120f)) }
    }
}

/** The vehicle of the line on its own road: asphalt for a bus, rails and wire for a tram, the guides for the metro. */
@Composable
internal fun LineVehicleScene(
    tile: LineTileUi,
    isLit: Boolean,
    palette: IsoVehiclePalette,
    colors: LineSceneColors,
    motion: LineVehicleMotion,
    endInset: Dp,
    maxScale: Float = 1.12f,
    modifier: Modifier = Modifier,
) {
    val kind = LeadVehicleModel.kindOf(tile.lineCode)
    val textMeasurer = rememberTextMeasurer()
    val lights = remember { Animatable(if (isLit) 1f else 0f) }
    LaunchedEffect(isLit) { lights.animateTo(if (isLit) 1f else 0f, tween(260)) }
    Spacer(
        modifier = modifier.drawWithCache {
            val dp = 1.dp.toPx()
            // As big as the words on the left allow: on a narrow phone the vehicle gives way, not "Orari stimati"
            val end = size.width - endInset.toPx() - 10f * dp
            val natural = LeadVehicleModel(kind, dp, palette).length
            val scale = ((end - WORDS_ROOM * dp * fontScale) / natural).coerceIn(0.58f, maxScale)
            val u = dp * scale
            val model = LeadVehicleModel(kind, u, palette)
            val ground = size.height - 9f * dp
            val restingNose = end - model.length
            // Fades out before the words on the left, that it would cross
            val wireBrush = Brush.horizontalGradient(
                0f to Color.Transparent,
                (restingNose / size.width).coerceIn(0f, 0.9f) to Color.Transparent,
                1f to colors.wire,
                startX = 0f,
                endX = size.width,
            )
            val beamLength = 38f * u
            val beam = Path().apply {
                moveTo(0f, -8.4f * u)
                lineTo(-beamLength, -13f * u)
                lineTo(-beamLength, 1f * u)
                lineTo(0f, -5f * u)
                close()
            }
            // Glass has light that fades, Material has flat shapes of colour
            val beamBrush = if (colors.isLightFlat) {
                SolidColor(colors.beam)
            } else {
                Brush.horizontalGradient(listOf(Color.Transparent, colors.beam), startX = -beamLength, endX = 0f)
            }
            val number = textMeasurer.run {
                fun measured(sizeDp: Float) = measure(
                    text = if (kind == LeadVehicle.METRO) "M" else tile.name,
                    // In dp, not sp: it is painted on the vehicle and must not outgrow it
                    style = TextStyle(fontSize = sizeDp.dp.toSp(), fontWeight = FontWeight.Bold),
                    softWrap = false,
                    maxLines = 1,
                )
                val full = measured(7.5f * scale)
                val room = LeadVehicleModel.NUMBER_ROOM * u
                if (full.size.width <= room) full else measured(7.5f * scale * room / full.size.width)
            }
            onDrawBehind {
                val away = motion.wheels.value
                val travel = size.width - restingNose + 8f * dp
                val nose = restingNose + away * travel
                val lit = lights.value
                val press = motion.press.value

                drawRect(colors.road, Offset(0f, ground - 3f * dp), Size(size.width, size.height - ground + 3f * dp))
                when (kind) {
                    LeadVehicle.TRAM -> {
                        drawLine(colors.rail, Offset(0f, ground + 1.2f * dp), Offset(size.width, ground + 1.2f * dp), 1.3f * dp)
                        // The wire is where the pantograph touches it
                        val wire = ground - 34f * u
                        drawLine(wireBrush, Offset(0f, wire), Offset(size.width, wire), 0.9f * dp)
                    }
                    LeadVehicle.METRO -> {
                        val y = ground - 1.8f * dp
                        drawLine(colors.rail, Offset(0f, y), Offset(size.width, y), 1.4f * dp)
                    }
                    LeadVehicle.BUS -> {
                        var x = 6f * dp
                        while (x < size.width) {
                            drawLine(colors.rail, Offset(x, ground + 4.6f * dp), Offset(x + 8f * dp, ground + 4.6f * dp), 1.2f * dp, StrokeCap.Round)
                            x += 17f * dp
                        }
                    }
                }
                translate(left = nose, top = ground) {
                    drawOval(palette.contactShadowColor, Offset(-3f * u, -2.2f * u), Size(model.length + 6f * u, 5.4f * u))
                    if (lit > 0f) drawPath(beam, beamBrush, alpha = lit)
                    val lean = ((motion.body.value - away) * 34f).coerceIn(-model.maxLean, model.maxLean)
                    // The body goes down on the suspension, the wheels stay
                    scale(1f + press * 0.025f, 1f - press * 0.075f, pivot = Offset(model.length / 2f, 0f)) {
                        with(model) { draw(wheelTurn = -away * travel, lean = lean, lamps = lit * 0.12f) }
                        rotate(lean, model.pivot) {
                            drawText(number, palette.headlightCore, model.numberTopLeft(number.size.width, number.size.height))
                        }
                    }
                    if (lit > 0f) {
                        for (far in listOf(0.25f, 0.8f)) {
                            val lamp = Offset((0.7f - 6f * far) * u, (-7f - 4.4f * far) * u)
                            if (colors.isLightFlat) continue
                            drawCircle(
                                Brush.radialGradient(listOf(palette.headlightCore, Color.Transparent), center = lamp, radius = 6f * u),
                                radius = 6f * u,
                                center = lamp,
                                alpha = 0.8f * lit,
                            )
                        }
                    }
                }
            }
        },
    )
}

internal class LineSceneColors(
    val road: Color,
    val rail: Color,
    val wire: Color,
    val beam: Color,
    val isLightFlat: Boolean,
)
