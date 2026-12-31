package com.tobus.ui.illustration

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.data.model.transit.isTurinMetroLine
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.performResistanceCreakHaptic
import com.tobus.ui.glass.performRubberSnapBackHaptic
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveDirectionColors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Gap between the lead time buttons: the road has its stops exactly above them. */
internal val LEAD_BUTTON_GAP = 8.dp

/** How far past the last stop the road can be pulled, in stops: it gets there slowly, like a rubber band. */
private const val MAX_PULL = 1f

/** Pull of the rubber band (0..[MAX_PULL], same sign) for a finger [stops] past the end of the road. */
internal fun leadRoadPull(stops: Float): Float {
    val pull = MAX_PULL * (1f - exp(-abs(stops) / 0.55f))
    return if (stops < 0f) -pull else pull
}

/**
 * The road above the lead time buttons: a miniature of the chosen line, as far from its stop as the alert will be early.
 * It can be dragged from button to button. The buttons below stay the plain way to choose, also for TalkBack: this scene
 * says nothing to it. Same point of view and colours as [InteractiveVehicleBadge], front on the left.
 *
 * Every movement is read while drawing only, and nothing moves on its own: at rest it costs no frames.
 */
@Composable
internal fun AlertLeadRoad(
    options: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    lineCode: String,
    isTram: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()

    val lastIndex = options.lastIndex
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)

    // Wheels and body follow two springs: the softer one of the body lags behind, and the difference is its lean
    val wheels = remember { Animatable(selectedIndex.toFloat()) }
    val body = remember { Animatable(selectedIndex.toFloat()) }
    val pull = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    val poleSway = remember { Animatable(0f) }
    val lamps = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }

    suspend fun driveTo(index: Int) = coroutineScope {
        val target = index.toFloat()
        if (isReducedMotion) {
            wheels.snapTo(target)
            body.snapTo(target)
            return@coroutineScope
        }
        val arrives = index == 0 && wheels.value > 0.5f
        launch { body.animateTo(target, spring(dampingRatio = 0.36f, stiffness = 210f)) }
        launch { wheels.animateTo(target, spring(dampingRatio = 0.78f, stiffness = 260f)) }
        if (arrives) {
            // The air moved by the vehicle shakes the stop sign
            launch { poleSway.animateTo(0f, spring(dampingRatio = 0.22f, stiffness = 320f), initialVelocity = -9f) }
        }
    }

    LaunchedEffect(selectedIndex, isReducedMotion) {
        if (!isDragging) driveTo(selectedIndex)
    }

    val palette = rememberMiniaturePalette(accent)
    val roadColor = if (isExpressive) cs.surfaceContainerHighest else Color.White.copy(alpha = 0.11f)
    val roadMark = if (isExpressive) cs.onSurfaceVariant.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.34f)
    val signInk = if (isExpressive) cs.onPrimary else Color(0xFF10151F)

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .clearAndSetSemantics { testTag = "editor_lead_road" }
            .pointerInput(options, isTram, isReducedMotion) {
                detectTapGestures { tap ->
                    val road = LeadRoadLayout(size.width.toFloat(), options.size, this)
                    val touched = road.indexAt(tap.x)
                    if (touched != currentSelected) {
                        performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                        currentOnSelect(options[touched])
                    } else {
                        // Already there: it greets with bell or lights
                        performLightHaptic(view, if (isTram) LightHapticKind.TRAM_BELL else LightHapticKind.SELECT_BUS)
                        if (!isReducedMotion) {
                            scope.launch { hop.animateTo(0f, spring(dampingRatio = 0.34f, stiffness = 380f), initialVelocity = 11f) }
                        }
                        scope.launch {
                            lamps.snapTo(1f)
                            lamps.animateTo(0f, tween(520, easing = FastOutSlowInEasing))
                        }
                    }
                }
            }
            .pointerInput(options, isReducedMotion) {
                var raw = 0f
                var creak = 0
                fun release() {
                    isDragging = false
                    val tension = abs(pull.value)
                    if (tension > 0.14f) performRubberSnapBackHaptic(view, tension)
                    scope.launch {
                        if (isReducedMotion) pull.snapTo(0f) else pull.animateTo(0f, spring(dampingRatio = 0.34f, stiffness = 380f))
                    }
                    scope.launch { driveTo(currentSelected) }
                }
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        raw = wheels.value
                        creak = 0
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    },
                    onDragEnd = { release() },
                    onDragCancel = { release() },
                ) { change, dx ->
                    change.consume()
                    raw += dx / LeadRoadLayout(size.width.toFloat(), options.size, this).step
                    val onRoad = raw.coerceIn(0f, lastIndex.toFloat())
                    val tense = leadRoadPull(raw - onRoad)
                    scope.launch {
                        wheels.snapTo(onRoad)
                        pull.snapTo(if (isReducedMotion) 0f else tense)
                    }
                    scope.launch {
                        if (isReducedMotion) body.snapTo(onRoad) else body.animateTo(onRoad, spring(dampingRatio = 0.5f, stiffness = 260f))
                    }
                    val bucket = (abs(tense) * 5.5f).toInt()
                    if (bucket > creak && abs(tense) > 0.18f) performResistanceCreakHaptic(view, abs(tense))
                    creak = bucket
                    val nearest = onRoad.roundToInt()
                    if (nearest != currentSelected) {
                        performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                        currentOnSelect(options[nearest])
                    }
                }
            }
            .drawWithCache {
                val road = LeadRoadLayout(size.width, options.size, this)
                val u = 1.dp.toPx()
                val ground = 54f * u
                val model = LeadVehicleModel(if (isTram) LeadVehicle.TRAM else LeadVehicle.BUS, u, palette)
                val number = lineCode.takeIf { it.isNotBlank() }?.let {
                    // In dp, not sp: it is painted on the miniature and must not outgrow it
                    fun measured(sizeDp: Float) = textMeasurer.measure(
                        text = lineDisplayName(it),
                        style = TextStyle(fontSize = sizeDp.dp.toSp(), fontWeight = FontWeight.Bold),
                        softWrap = false,
                        maxLines = 1,
                    )
                    // "STAR 1" is wider than the plate: smaller letters instead of cut ones
                    val full = measured(7.5f)
                    val room = LeadVehicleModel.NUMBER_ROOM * u
                    if (full.size.width <= room) full else measured(7.5f * room / full.size.width)
                }
                onDrawBehind {
                    val at = wheels.value
                    val tension = pull.value
                    // Against the stop it is squashed, on the other side it is stretched
                    val nose = road.noseX(at) + tension * (if (tension < 0f) 5f else 9f) * u

                    // Road, and in colour the stretch the alert will cover
                    drawLine(roadColor, Offset(4f * u, ground + u), Offset(size.width - 4f * u, ground + u), 9f * u, StrokeCap.Round)
                    for (i in options.indices) {
                        val x = road.centerX(i)
                        drawLine(roadMark, Offset(x - 3f * u, ground + 2.6f * u), Offset(x + 3f * u, ground + 2.6f * u), 1.4f * u, StrokeCap.Round)
                    }
                    drawLine(accent, Offset(6f * u, ground + 2.6f * u), Offset(nose + 4f * u, ground + 2.6f * u), 2.6f * u, StrokeCap.Round)

                    drawStopSign(u, ground, poleSway.value * 5f + tension.coerceAtMost(0f) * 13f, accent, signInk, palette)

                    val squash = 1f + tension * 0.17f
                    val rise = hop.value
                    translate(left = nose, top = ground - rise.coerceAtLeast(0f) * 7f * u) {
                        drawOval(palette.contactShadowColor, Offset(-5f * u, -1.6f * u), Size(model.length * squash + 7f * u, 4.4f * u))
                        scale(squash, 1f - tension * 0.10f + rise.coerceAtMost(0f) * 0.12f, pivot = Offset.Zero) {
                            val lean = ((body.value - at) * 15f).coerceIn(-model.maxLean, model.maxLean)
                            with(model) { draw(wheelTurn = at * road.step, lean = lean, lamps = lamps.value) }
                            if (number != null) {
                                rotate(lean, model.pivot) { drawText(number, palette.headlightCore, model.numberTopLeft(number.size.width, number.size.height)) }
                            }
                        }
                    }
                }
            },
    )
}

/** Colours of [InteractiveVehicleBadge] for the drawings of the alerts: road, shelter and clock. */
@Composable
internal fun rememberMiniaturePalette(accent: Color): IsoVehiclePalette {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val cs = MaterialTheme.colorScheme
    val amberInk = ToBusThemeTokens.amberInk
    val orangeInk = ToBusThemeTokens.orangeInk
    val redInk = ToBusThemeTokens.redInk
    return remember(isExpressive, isDarkSurface, accent, cs, amberInk, orangeInk, redInk) {
        miniaturePalette(isExpressive, isDarkSurface, accent, cs, amberInk, orangeInk, redInk)
    }
}

/** Colours of the vehicles and of the street around them, also for who draws outside a screen (the widgets). */
internal fun miniaturePalette(
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    accent: Color,
    cs: ColorScheme,
    amberInk: Color,
    orangeInk: Color,
    redInk: Color,
): IsoVehiclePalette = resolveIsoVehiclePalette(
    isExpressive = isExpressive,
    isDarkSurface = isDarkSurface,
    badgeAccent = accent,
    dirColors = if (isExpressive) expressiveDirectionColors(accent, cs.surfaceContainerLow, isDarkSurface) else null,
    colorScheme = cs,
    motionState = VehicleBadgeMotionState.MOVING,
    showCrowdedAccent = false,
    amberInk = amberInk,
    orangeInk = orangeInk,
    redInk = redInk,
    isInDepot = false,
)

/** Horizontal places of the road, aligned with a row of [count] equal buttons as wide as the road. */
internal class LeadRoadLayout(width: Float, private val count: Int, density: Density) {
    private val gap = with(density) { LEAD_BUTTON_GAP.toPx() }
    private val u = with(density) { 1.dp.toPx() }
    private val button = (width - gap * (count - 1)) / count
    val step: Float = button + gap
    fun centerX(index: Int): Float = button / 2f + index * step

    /** The front stays right of the stop sign even on narrow phones. */
    fun noseX(at: Float): Float = button / 2f + at * step - minOf(20f * u, button / 2f - 15f * u)
    fun indexAt(x: Float): Int = ((x - button / 2f) / step).roundToInt().coerceIn(0, count - 1)
}

internal fun DrawScope.drawStopSign(
    u: Float,
    ground: Float,
    sway: Float,
    accent: Color,
    ink: Color,
    palette: IsoVehiclePalette,
    isMetro: Boolean = false,
) {
    val x = 7f * u
    rotate(sway, Offset(x, ground)) {
        drawOval(palette.contactShadowColor, Offset(x - 5f * u, ground - 2.6f * u), Size(11f * u, 4f * u))
        drawLine(palette.flankBottom, Offset(x, ground - u), Offset(x, ground - 38f * u), 2.4f * u, StrokeCap.Round)
        drawLine(palette.ridgeCatchlight, Offset(x - 0.5f * u, ground - 2f * u), Offset(x - 0.5f * u, ground - 36f * u), 0.7f * u)
        // Plate with its thickness on the right, like the pole of the stop card
        val plate = Size(13f * u, 15f * u)
        val topLeft = Offset(x - 6.5f * u, ground - 51f * u)
        val corner = CornerRadius(3.4f * u)
        drawRoundRect(palette.flankBottom, topLeft + Offset(1.8f * u, 0.9f * u), plate, corner)
        drawRoundRect(if (isMetro) MetroSignRed else accent, topLeft, plate, corner)
        drawRoundRect(palette.ridgeCatchlight, topLeft + Offset(0.4f * u, 0.4f * u), Size(12.2f * u, 14.2f * u), corner, Stroke(0.7f * u))
        if (isMetro) {
            // The white M on red of the stations
            val m = Path().apply {
                moveTo(x - 3.2f * u, ground - 39.6f * u)
                lineTo(x - 3.2f * u, ground - 47.4f * u)
                lineTo(x, ground - 42.6f * u)
                lineTo(x + 3.2f * u, ground - 47.4f * u)
                lineTo(x + 3.2f * u, ground - 39.6f * u)
            }
            drawPath(m, Color.White, style = Stroke(1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            return@rotate
        }
        // Front of a bus
        val busAt = topLeft + Offset(3.2f * u, 3.2f * u)
        drawRoundRect(ink, busAt, Size(6.6f * u, 7.4f * u), CornerRadius(1.6f * u))
        drawRoundRect(accent, busAt + Offset(1f * u, 1.3f * u), Size(4.6f * u, 2.7f * u), CornerRadius(0.6f * u))
        drawCircle(accent, 0.65f * u, busAt + Offset(1.7f * u, 5.6f * u))
        drawCircle(accent, 0.65f * u, busAt + Offset(4.9f * u, 5.6f * u))
        drawLine(ink, busAt + Offset(1.4f * u, 8f * u), busAt + Offset(1.4f * u, 8.4f * u), 1.3f * u, StrokeCap.Round)
        drawLine(ink, busAt + Offset(5.2f * u, 8f * u), busAt + Offset(5.2f * u, 8.4f * u), 1.3f * u, StrokeCap.Round)
    }
}

internal enum class LeadVehicle { BUS, TRAM, METRO }

/**
 * Bus, two-module tram or Turin's driverless metro (two cars, no cab, no pantograph) seen from its left side, a little from above. The origin is the lower front corner on the road;
 * the far side is moved up and to the left. Shapes are built once for each size, not for each frame.
 */
internal class LeadVehicleModel(kind: LeadVehicle, private val u: Float, private val c: IsoVehiclePalette) {
    private val isTram = kind == LeadVehicle.TRAM
    private val isMetro = kind == LeadVehicle.METRO
    val length: Float = u * when (kind) {
        LeadVehicle.BUS -> 47f
        LeadVehicle.TRAM -> 57f
        LeadVehicle.METRO -> 61f
    }
    val pivot = Offset(length / 2f, -4f * u)

    /** Degrees. The tram is longer: with the lean of a bus its ends would leave the wheels. */
    val maxLean: Float = if (isMetro) 2.4f else if (isTram) 3.2f else 5.5f

    private fun p(x: Float, z: Float, far: Float = 0f) = Offset((x - 6f * far) * u, (-z - 4.4f * far) * u)
    private fun shape(corner: Float, a: Offset, b: Offset, c: Offset, d: Offset): Path = buildRoundedIsoPolyPath(listOf(a, b, c, d), corner * u)

    private class Module(val flank: Path, val roof: Path, val front: Path?, val windows: List<Path>, val from: Offset, val to: Offset)

    private fun module(x0: Float, x1: Float, hasFront: Boolean, windows: List<ClosedFloatingPointRange<Float>>) = Module(
        flank = shape(2.6f, p(x0, 3f), p(x1, 3f), p(x1, 23f), p(x0 + (if (hasFront) 1.4f else 0f), 23f)),
        roof = shape(1.8f, p(x0 + 1.4f, 22.6f), p(x1 - 0.4f, 22.6f), p(x1 - 0.4f, 22.6f, 1f), p(x0 + 1.4f, 22.6f, 1f)),
        front = if (hasFront) shape(1.6f, p(x0 + 0.6f, 3f), p(x0 + 2f, 23f), p(x0 + 2f, 23f, 1f), p(x0 + 0.6f, 3f, 1f)) else null,
        windows = windows.map { shape(1.2f, p(it.start, 12f), p(it.endInclusive, 12f), p(it.endInclusive, 20f), p(it.start, 20f)) },
        from = p(x0 + 2f, 8f),
        to = p(x1 - 1.6f, 8f),
    )

    private val modules = if (isMetro) {
        listOf(module(32f, 61f, false, listOf(42.6f..50.4f)), module(0f, 29f, true, listOf(3.6f..7.2f)))
    } else if (isTram) {
        listOf(module(30f, 57f, false, listOf(32.5f..42f, 44f..54.5f)), module(0f, 27f, true, listOf(3f..7.4f)))
    } else {
        listOf(module(0f, 47f, true, listOf(3f..7.4f, 26.5f..34.5f, 36f..44f)))
    }
    // Without a driver the metro is all glass in front
    private val glassFoot = if (isMetro) 8.4f else 11.5f
    private val windscreen = shape(1f, p(1.2f, glassFoot, 0.12f), p(1.8f, 20.2f, 0.12f), p(1.8f, 20.2f, 0.88f), p(1.2f, glassFoot, 0.88f))
    private val plateX = if (isMetro) 8.8f..18.8f else 9f..25f
    private val numberPlate =
        shape(1.4f, p(plateX.start, 11.6f), p(plateX.endInclusive, 11.6f), p(plateX.endInclusive, 20.4f), p(plateX.start, 20.4f))
    private val joint = if (isMetro) 28f..33f else 26f..31f
    private val bellows = shape(0.8f, p(joint.start, 4f), p(joint.endInclusive, 4f), p(joint.endInclusive, 22f), p(joint.start, 22f))
    private val doorsX = if (isMetro) listOf(20.6f, 34.6f, 52.2f) else emptyList()
    private val pods = (if (isMetro) emptyList() else if (isTram) listOf(8f..19f) else listOf(9f..20f, 28f..38f)).map {
        shape(0.8f, p(it.start, 24f, 0.2f), p(it.endInclusive, 24f, 0.2f), p(it.endInclusive, 26f, 0.2f), p(it.start, 26f, 0.2f)) to
            shape(0.8f, p(it.start, 26f, 0.2f), p(it.endInclusive, 26f, 0.2f), p(it.endInclusive, 26f, 0.8f), p(it.start, 26f, 0.8f))
    }
    private val wheelsX = if (isMetro) listOf(8f, 22f, 39f, 54f) else if (isTram) listOf(8f, 18f, 39f, 49f) else listOf(10f, 36f)
    private val wheelRadius = (if (isMetro) 2.5f else if (isTram) 2.9f else 4f) * u

    private val flankBrush = Brush.verticalGradient(listOf(c.flankTop, c.flankBottom), startY = -23f * u, endY = -3f * u)
    private val frontBrush = Brush.verticalGradient(listOf(c.noseTop, c.noseBottom), startY = -27f * u, endY = -3f * u)
    private val glassBrush = Brush.verticalGradient(listOf(c.glassTop, c.glassBottom), startY = -21f * u, endY = -11f * u)
    private val beamBrush = Brush.horizontalGradient(listOf(Color.Transparent, c.headlightBeam), startX = -26f * u, endX = -3f * u)
    private val beam = Path().apply {
        moveTo(-3f * u, -8f * u); lineTo(-26f * u, -12f * u); lineTo(-26f * u, 1f * u); lineTo(-3f * u, -6f * u); close()
    }
    private val outline = Stroke(0.6f * u)
    private val catchlight = 0.8f * u

    fun numberTopLeft(width: Int, height: Int) = Offset((plateX.start + plateX.endInclusive) / 2f * u - width / 2f, -16f * u - height / 2f)

    fun DrawScope.draw(wheelTurn: Float, lean: Float, lamps: Float) {
        // Wheels stay on the road, only the body leans
        rotate(lean, pivot) {
            drawPath(beam, beamBrush, alpha = c.headlightBaseAlpha * 0.24f + lamps * 0.6f)
            if (isTram || isMetro) {
                drawPath(bellows, c.bellowsDark)
                for (x in listOf(joint.start + 1.6f, joint.start + 2.6f, joint.start + 3.6f)) drawLine(c.bellowsRib, p(x, 5f), p(x, 21f), 0.5f * u)
            }
            for (m in modules) {
                drawPath(m.roof, c.roofFront)
                m.front?.let { drawPath(it, frontBrush) }
                drawPath(m.flank, flankBrush)
                for (w in m.windows) drawPath(w, glassBrush)
                drawLine(c.accentStripe, m.from, m.to, 1.7f * u, StrokeCap.Round)
                drawLine(c.ridgeCatchlight, m.from.copy(y = -22.6f * u), m.to.copy(y = -22.6f * u), catchlight, StrokeCap.Round)
                drawPath(m.flank, c.silhouetteOutline, style = outline)
            }
            // A tap opens the doors for a moment, as the lamps of the others flash
            for (x in doorsX) drawDoor(x, open = lamps)
            drawPath(windscreen, glassBrush)
            drawPath(numberPlate, c.glassBottom)
            for ((side, top) in pods) {
                drawPath(side, c.roofUnitSide)
                drawPath(top, c.roofUnitTop)
            }
            if (isTram) drawPantograph(lamps)
            drawCircle(c.headlightCore, (1.2f + lamps * 0.8f) * u, p(0.7f, 7f, 0.25f))
            drawCircle(c.headlightCore, (1f + lamps * 0.7f) * u, p(0.7f, 7f, 0.8f))
        }
        val angle = wheelTurn / wheelRadius
        for (x in wheelsX) {
            val center = Offset(x * u, -wheelRadius + 0.6f * u)
            drawCircle(c.wheelDark, wheelRadius, center)
            drawCircle(c.wheelHub, wheelRadius * 0.52f, center)
            val spoke = Offset(cos(angle), sin(angle)) * (wheelRadius * 0.5f)
            drawLine(c.wheelDark, center - spoke, center + spoke, 0.9f * u)
        }
    }

    /** Two sliding leaves; behind them the lit car. */
    private fun DrawScope.drawDoor(x: Float, open: Float) {
        val height = 16.4f * u
        val top = -20.6f * u
        drawRect(c.headlightCore, Offset(x * u, top), Size(DOOR_WIDTH * u, height), alpha = 0.9f)
        val leaf = DOOR_WIDTH / 2f * (1f - 0.62f * open.coerceIn(0f, 1f))
        for (left in listOf(x, x + DOOR_WIDTH - leaf)) {
            drawRect(flankBrush, Offset(left * u, top), Size(leaf * u, height))
            drawRect(glassBrush, Offset((left + 0.5f) * u, top + 1.2f * u), Size((leaf - 1f).coerceAtLeast(0.2f) * u, 8.4f * u))
            drawRect(c.accentStripe, Offset(left * u, -8.85f * u), Size(leaf * u, 1.7f * u))
        }
        drawRect(c.silhouetteOutline, Offset(x * u, top), Size(DOOR_WIDTH * u, height), style = outline)
        if (open < 0.02f) drawLine(c.silhouetteOutline, p(x + DOOR_WIDTH / 2f, 4.2f), p(x + DOOR_WIDTH / 2f, 20.6f), 0.6f * u)
    }

    companion object {
        private const val DOOR_WIDTH = 6.6f

        /** Width for the line number inside its plate, in dp. The metro has a shorter plate, for its M alone. */
        const val NUMBER_ROOM = 14f

        /** The model of a line, by its code. */
        fun kindOf(lineCode: String): LeadVehicle = when {
            isTurinMetroLine(lineCode) -> LeadVehicle.METRO
            isTurinTramLine(lineCode) -> LeadVehicle.TRAM
            else -> LeadVehicle.BUS
        }
    }

    private fun DrawScope.drawPantograph(spark: Float) {
        val foot = p(42f, 23f, 0.5f)
        val knee = foot + Offset(5f * u, -4.4f * u)
        val head = foot + Offset(0.5f * u, -8.6f * u)
        drawLine(c.pantographColor, foot, knee, 0.9f * u, StrokeCap.Round)
        drawLine(c.pantographColor, knee, head, 0.9f * u, StrokeCap.Round)
        drawLine(c.pantographColor, head - Offset(3.4f * u, 0f), head + Offset(3.4f * u, 0f), 1.1f * u, StrokeCap.Round)
        if (spark > 0f) {
            drawCircle(c.sparkHaloColor, 3.4f * u * spark, head, alpha = 0.5f * spark)
            drawCircle(c.sparkCoreColor, 1.3f * u * spark, head)
        }
    }
}

/** Side guides of the metro track, in front of the wheels: the metro of Turin runs on tyres between them. */
internal fun DrawScope.drawMetroGuide(u: Float, ground: Float, color: Color) {
    val top = ground - 2.2f * u
    drawLine(color, Offset(4f * u, top), Offset(size.width - 4f * u, top), 1.3f * u, StrokeCap.Round)
    var x = 9f * u
    while (x < size.width - 6f * u) {
        drawLine(color, Offset(x, top), Offset(x, ground), 1f * u)
        x += 13f * u
    }
}
