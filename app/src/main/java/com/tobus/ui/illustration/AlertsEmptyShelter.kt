package com.tobus.ui.illustration

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.foundation.performResistanceCreakHaptic
import com.tobus.ui.foundation.performRubberSnapBackHaptic
import com.tobus.ui.theme.ToBusThemeTokens
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// Places in the scene, in units: it is SCENE_WIDTH units wide and scales with the card
private const val SCENE_WIDTH = 176f
private const val SHELTER_START = 34f
private const val SHELTER_END = 92f
private const val BUS_STOP_X = 112f

/** From where a bus comes, and to where it leaves, in units from [BUS_STOP_X]. */
private const val BUS_AWAY = 100f
private const val BUS_GONE = -190f

/** A finger this many units away has pulled the bus by about two thirds of what it gives. */
private const val PULL_SOFTNESS = 60f

/**
 * Shown while there is no arrival alert: a stop with its shelter, and the bus that comes. It replaces a sample card with
 * an invented line and "7 min", which looked like a real arrival.
 *
 * A tap sends the bus off and the next one comes; a tap on the shelter lights its lamp; the bus can be pulled and springs
 * back. Same point of view and vehicle as [AlertLeadRoad]. It says nothing to TalkBack, the text below does, and at rest
 * it costs no frames: every movement is read while drawing only.
 */
@Composable
internal fun AlertsEmptyShelter(modifier: Modifier = Modifier) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val accent = ToBusThemeTokens.primaryAccent
    val signAccent = ToBusThemeTokens.secondaryAccent
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    // The first bus comes only once, not again after a rotation
    var hasArrived by rememberSaveable { mutableStateOf(false) }
    val start = if (hasArrived || isReducedMotion) 0f else BUS_AWAY
    // As on the road of the editor, the body follows on a softer spring: the difference is its lean
    val wheels = remember { Animatable(start) }
    val body = remember { Animatable(start) }
    val pull = remember { Animatable(0f) }
    val signSway = remember { Animatable(0f) }
    val lamp = remember { Animatable(0f) }
    val busLamps = remember { Animatable(0f) }
    val trip = remember { arrayOfNulls<Job>(1) }

    suspend fun lightLamp() = lamp.flicker(rest = 0f)

    suspend fun arrive() = coroutineScope {
        launch { body.animateTo(0f, spring(dampingRatio = 0.36f, stiffness = 90f)) }
        launch { wheels.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 60f)) }
        launch { lightLamp() }
        // The air moved by the bus shakes the stop sign
        launch { signSway.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 160f), initialVelocity = -9f) }
        hasArrived = true
    }

    suspend fun leaveAndArrive() {
        coroutineScope {
            launch { wheels.animateTo(BUS_GONE, tween(720, easing = FastOutLinearInEasing)) }
            launch { body.animateTo(BUS_GONE + 6f, tween(760, easing = FastOutLinearInEasing)) }
        }
        wheels.snapTo(BUS_AWAY)
        body.snapTo(BUS_AWAY)
        arrive()
    }

    LaunchedEffect(Unit) {
        if (!hasArrived && !isReducedMotion) trip[0] = scope.launch { arrive() }
    }

    val palette = rememberMiniaturePalette(accent)
    val roadColor = if (isExpressive) cs.surfaceContainerHighest else Color.White.copy(alpha = 0.11f)
    val pavement = if (isExpressive) cs.outlineVariant else Color.White.copy(alpha = 0.20f)
    val signInk = if (isExpressive) cs.onSecondary else Color(0xFF10151F)

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp)
            .clearAndSetSemantics { testTag = "alerts_empty_shelter" }
            .pointerInput(isReducedMotion) {
                detectTapGestures { tap ->
                    val scene = ShelterScene(size.width.toFloat(), 1.dp.toPx())
                    val isOnShelter = tap.x < scene.left + (SHELTER_END + 6f) * scene.u
                    performLightHaptic(view, if (isOnShelter) LightHapticKind.TAP_SOFT else LightHapticKind.SELECT_BUS)
                    if (isReducedMotion) return@detectTapGestures
                    if (isOnShelter) {
                        scope.launch { lightLamp() }
                        scope.launch { signSway.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 160f), initialVelocity = 7f) }
                    } else if (trip[0]?.isActive != true) {
                        trip[0] = scope.launch { leaveAndArrive() }
                    }
                    if (!isOnShelter) {
                        scope.launch {
                            busLamps.snapTo(1f)
                            busLamps.animateTo(0f, tween(620, easing = FastOutSlowInEasing))
                        }
                    }
                }
            }
            .pointerInput(isReducedMotion) {
                var raw = 0f
                var creak = 0
                fun release() {
                    val tension = abs(pull.value)
                    if (tension > 0.14f) performRubberSnapBackHaptic(view, tension)
                    scope.launch {
                        if (isReducedMotion) pull.snapTo(0f) else pull.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 300f))
                    }
                }
                detectHorizontalDragGestures(
                    onDragStart = {
                        raw = 0f
                        creak = 0
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    },
                    onDragEnd = { release() },
                    onDragCancel = { release() },
                ) { change, dx ->
                    change.consume()
                    raw += dx / ShelterScene(size.width.toFloat(), 1.dp.toPx()).u
                    val tense = leadRoadPull(raw / PULL_SOFTNESS)
                    scope.launch { pull.snapTo(if (isReducedMotion) 0f else tense) }
                    val bucket = (abs(tense) * 5.5f).toInt()
                    if (bucket > creak && abs(tense) > 0.18f) performResistanceCreakHaptic(view, abs(tense))
                    creak = bucket
                }
            }
            .drawWithCache {
                val scene = ShelterScene(size.width, 1.dp.toPx())
                val u = scene.u
                val ground = size.height - 9f * u
                val bus = LeadVehicleModel(LeadVehicle.BUS, u, palette)
                val shelter = ShelterModel(u, palette, accent)
                // No longer than the trip of the bus, or on a tablet it would appear halfway
                val roadStart = maxOf(u, scene.left - 7f * u)
                val roadEnd = size.width - roadStart
                val fade = 14f * u
                val ends = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    fade / (roadEnd - roadStart) to Color.Black,
                    1f - fade / (roadEnd - roadStart) to Color.Black,
                    1f to Color.Transparent,
                    startX = roadStart,
                    endX = roadEnd,
                )
                val layerPaint = Paint()
                onDrawBehind {
                    drawLine(roadColor, Offset(roadStart + 5f * u, ground + u), Offset(roadEnd - 5f * u, ground + u), 10f * u, StrokeCap.Round)
                    translate(left = scene.left, top = ground - 5f * u) {
                        drawLine(pavement, Offset(8f * u, 0f), Offset((SHELTER_END + 8f) * u, 0f), 2.4f * u, StrokeCap.Round)
                        with(shelter) { draw(lamp.value) }
                        translate(left = 8f * u) {
                            drawStopSign(u, 0f, signSway.value * 5f + pull.value.coerceAtMost(0f) * 9f, signAccent, signInk, palette)
                        }
                    }

                    val at = wheels.value
                    val tension = pull.value
                    val squash = 1f + tension * 0.15f
                    val nose = scene.left + (BUS_STOP_X + at + tension * 12f) * u
                    // The road ends inside the card: a bus fades in and out at its ends
                    val isAtTheEnds = nose < roadStart + fade || nose + bus.length + 2f * u > roadEnd - fade
                    if (isAtTheEnds) drawContext.canvas.saveLayer(Rect(roadStart, 0f, roadEnd, size.height), layerPaint)
                    clipRect(left = roadStart, right = roadEnd, top = -size.height) {
                        translate(left = nose, top = ground) {
                            drawOval(palette.contactShadowColor, Offset(-5f * u, -1.6f * u), Size(bus.length * squash + 7f * u, 4.4f * u))
                            scale(squash, 1f - tension * 0.08f, pivot = Offset.Zero) {
                                val lean = ((body.value - at) * 0.30f).coerceIn(-bus.maxLean, bus.maxLean)
                                with(bus) { draw(wheelTurn = (at + tension * 12f) * u, lean = lean, lamps = busLamps.value) }
                            }
                        }
                    }
                    if (isAtTheEnds) {
                        drawRect(ends, Offset(roadStart, 0f), Size(roadEnd - roadStart, size.height), blendMode = BlendMode.DstIn)
                        drawContext.canvas.restore()
                    }
                }
            },
    )
}

/** A tube that catches at the second try, then goes back to [rest]. */
private suspend fun Animatable<Float, *>.flicker(rest: Float) {
    animateTo(rest, keyframes {
        durationMillis = 1500
        0.9f at 60
        0.1f at 130
        1f at 220
        1f at 800
    })
}

/** Low enough to put out the glow that [ShelterModel] has at rest. */
private const val LAMP_OUT = -0.3f

/**
 * The shelter alone, beside the words of a stop card without arrivals. No bus here: one coming would tell what the card
 * denies. Its lamp catches as the card opens and at each tap; with [isLit] false (feeds not answering) it goes out again.
 * As in [AlertsEmptyShelter] nothing for TalkBack and no frames at rest.
 */
@Composable
internal fun EmptyStopShelter(isLit: Boolean, modifier: Modifier = Modifier) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val accent = ToBusThemeTokens.primaryAccent
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val rest = if (isLit) 0f else LAMP_OUT
    val lamp = remember { Animatable(rest) }
    // The card is rebuilt at every rotation: the lamp catches only the first time
    var hasBeenLit by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isLit) {
        if (isLit && !hasBeenLit && !isReducedMotion) lamp.flicker(rest) else lamp.snapTo(rest)
        hasBeenLit = true
    }
    val palette = rememberMiniaturePalette(accent)

    Spacer(
        modifier = modifier
            .size(width = 74.dp, height = 52.dp)
            .clearAndSetSemantics { testTag = "empty_stop_shelter" }
            .pointerInput(isReducedMotion, rest) {
                detectTapGestures {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    if (!isReducedMotion) scope.launch { lamp.flicker(rest) }
                }
            }
            .drawWithCache {
                val drawShelter = emptyShelterDrawing(size, palette, accent)
                onDrawBehind { drawShelter(lamp.value) }
            },
    )
}

/** The shelter alone in a space of [size], for a given light of its lamp. The stop widget draws the same one, see `WidgetMiniatures`. */
internal fun emptyShelterDrawing(size: Size, palette: IsoVehiclePalette, accent: Color): DrawScope.(lamp: Float) -> Unit {
    // From the end of the shadow to the end of the roof, and from the far side of the roof to the ground
    val u = minOf(size.width / 80f, size.height / 54f)
    val shelter = ShelterModel(u, palette, accent)
    return { lamp ->
        translate(left = -(SHELTER_START - 18f) * u, top = size.height - 3f * u) {
            with(shelter) { draw(lamp) }
        }
    }
}

/** Size of a unit and left edge of the scene, centred in a card [width] pixels wide. */
private class ShelterScene(width: Float, dp: Float) {
    val u: Float = minOf(width / SCENE_WIDTH, 1.75f * dp)
    val left: Float = (width - SCENE_WIDTH * u) / 2f
}

/** Shelter with its bench, open towards the road. The far side is moved up and to the left, like in [LeadVehicleModel]. */
private class ShelterModel(private val u: Float, private val c: IsoVehiclePalette, private val accent: Color) {
    private val x0 = SHELTER_START
    private val x1 = SHELTER_END

    private fun p(x: Float, z: Float, far: Float = 0f) = Offset((x - 6f * far) * u, (-z - 4.4f * far) * u)
    private fun shape(corner: Float, a: Offset, b: Offset, c: Offset, d: Offset): Path = buildRoundedIsoPolyPath(listOf(a, b, c, d), corner * u)

    private val back = shape(1f, p(x0, 4f, 1.8f), p(x1, 4f, 1.8f), p(x1, 37f, 1.8f), p(x0, 37f, 1.8f))
    private val side = shape(1f, p(x1, 3f, 0.2f), p(x1, 37f, 0.2f), p(x1, 37f, 1.8f), p(x1, 3f, 1.8f))
    private val roofTop = shape(2f, p(x0 - 3f, 40f, -0.5f), p(x1 + 3f, 40f, -0.5f), p(x1 + 3f, 40f, 2.1f), p(x0 - 3f, 40f, 2.1f))
    private val roofEdge = shape(1.2f, p(x0 - 3f, 36.6f, -0.5f), p(x1 + 3f, 36.6f, -0.5f), p(x1 + 3f, 40.4f, -0.5f), p(x0 - 3f, 40.4f, -0.5f))
    private val seat = shape(1f, p(x0 + 12f, 11f, 0.8f), p(x1 - 12f, 11f, 0.8f), p(x1 - 12f, 11f, 1.5f), p(x0 + 12f, 11f, 1.5f))
    private val backrest = shape(1f, p(x0 + 12f, 14f, 1.5f), p(x1 - 12f, 14f, 1.5f), p(x1 - 12f, 18f, 1.5f), p(x0 + 12f, 18f, 1.5f))
    private val light = shape(1f, p(x0 + 4f, 36f, 0.8f), p(x1 - 4f, 36f, 0.8f), p(x1 - 1f, 0f, 0.4f), p(x0 + 1f, 0f, 0.4f))

    private val glass = Brush.verticalGradient(listOf(c.glassTop, c.glassBottom), startY = -45f * u, endY = -10f * u)
    private val lightBrush = Brush.verticalGradient(listOf(c.headlightBeam, Color.Transparent), startY = -38f * u, endY = 0f)
    private val outline = Stroke(0.6f * u)

    /** [lamp] 0..1 on top of the glow it always has. */
    fun DrawScope.draw(lamp: Float) {
        drawOval(c.contactShadowColor, p(x0 - 9f, 6f), Size((x1 - x0 + 14f) * u, 8f * u))
        drawPath(back, glass, alpha = 0.55f)
        for (i in 1..2) {
            val x = x0 + (x1 - x0) * i / 3f
            drawLine(c.ridgeCatchlight, p(x, 4f, 1.8f), p(x, 37f, 1.8f), 0.7f * u, alpha = 0.6f)
        }
        drawPath(back, c.silhouetteOutline, style = outline)
        post(x0, 1.8f)

        // Bench
        for (x in listOf(x0 + 16f, x1 - 16f)) drawLine(c.flankBottom, p(x, 1f, 1.1f), p(x, 11f, 1.1f), 1.8f * u, StrokeCap.Round)
        drawPath(backrest, accent)
        drawPath(seat, accent)
        drawLine(c.flankBottom, p(x0 + 12.6f, 10.4f, 0.8f), p(x1 - 12.6f, 10.4f, 0.8f), 1.2f * u, StrokeCap.Round)

        drawPath(light, lightBrush, alpha = (0.18f + 0.62f * lamp).coerceIn(0f, 1f))
        drawPath(side, glass, alpha = 0.42f)
        drawPath(side, c.silhouetteOutline, style = outline)
        post(x0, 0f)
        post(x1, 0f)

        drawLine(c.headlightCore, p(x0 + 6f, 36f, 0.6f), p(x1 - 6f, 36f, 0.6f), (1.1f + 0.7f * lamp) * u, StrokeCap.Round, alpha = (0.55f + 0.45f * lamp).coerceIn(0f, 1f))
        drawPath(roofTop, c.roofFront)
        drawPath(roofEdge, c.flankTop)
        drawLine(accent, p(x0, 38.4f, -0.5f), p(x1, 38.4f, -0.5f), 1.3f * u, StrokeCap.Round)
        drawPath(roofTop, c.silhouetteOutline, style = outline)
    }

    private fun DrawScope.post(x: Float, far: Float) {
        drawLine(c.flankBottom, p(x, 0f, far), p(x, 37f, far), 2.2f * u, StrokeCap.Round)
        drawLine(c.ridgeCatchlight, p(x - 0.5f, 1f, far), p(x - 0.5f, 36f, far), 0.6f * u)
    }
}
