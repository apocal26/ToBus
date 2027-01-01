// Animated miniature Turin road scene (queue state, vehicle motion, and empty stop sign) at the foot of the ticket.
package com.tobus.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.illustration.LeadVehicle
import com.tobus.ui.illustration.LeadVehicleModel
import com.tobus.ui.illustration.drawStopSign
import com.tobus.ui.linepicker.rememberLineTileStyle
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun cardRoadHeight(isCompact: Boolean): Dp = if (isCompact) 66.dp else 76.dp

/** Vehicles that stay on the road, and the space between them: closer or more of them read as one long tram. */
private const val ROAD_VEHICLES = 2

internal const val ROAD_GAP = 26f

/** Of the stop sign on the empty road, in units of its drawing. */
private const val SIGN_HEIGHT = 53f

/** One vehicle on the road. Positions are how far its front is from the right edge, in units of the drawing. */
@Stable
internal class CardRoadVehicle(val code: String, start: Float) {
    val kind = LeadVehicleModel.kindOf(code)
    val label = if (kind == LeadVehicle.METRO) "M" else lineDisplayName(code)
    val length = kind.roadLength()
    val wheels = Animatable(start)

    /** Softer than the wheels: what it lags behind them is the lean of the body. */
    val body = Animatable(start)
    var isLeaving = false

    /** While leaving: on along the road, or back where it came from. */
    var leavesAhead = false
    var job: Job? = null

    suspend fun driveTo(target: Float) = coroutineScope {
        launch { body.animateTo(target, spring(dampingRatio = 0.42f, stiffness = 100f)) }
        launch { wheels.animateTo(target, spring(dampingRatio = 0.90f, stiffness = 105f)) }
    }

    suspend fun driveAway(target: Float) = coroutineScope {
        launch { body.animateTo(target, tween(820, delayMillis = 45, easing = LeavingEasing)) }
        launch { wheels.animateTo(target, tween(820, easing = LeavingEasing)) }
    }
}

private val LeavingEasing = CubicBezierEasing(0.35f, 0f, 0.85f, 0.9f)

internal fun LeadVehicle.roadLength(): Float = when (this) {
    LeadVehicle.BUS -> 47f
    LeadVehicle.TRAM -> 57f
    LeadVehicle.METRO -> 61f
}

/** Where the front of each of these vehicles stops, the last one nearest to the right edge. */
internal fun cardRoadStops(lengths: List<Float>, gap: Float): List<Float> {
    var back = 0f
    return lengths.asReversed().map { length -> (back + length).also { back = it + gap } }.asReversed()
}

/**
 * Who is on the road. Outside composition, so that who is leaving finishes its way while the next one comes in.
 *
 * The queue never changes order, because nobody can overtake on one road: who is at the head leaves ahead, who has someone in
 * front backs out where it came from. Until 31/12/2026 the last line, taken away, drove through the two in front of it.
 */
internal class CardRoad(private val scope: CoroutineScope) {
    val vehicles = mutableStateListOf<CardRoadVehicle>()

    fun show(codes: List<String>, roadLength: Float, isReducedMotion: Boolean) {
        val stops = cardRoadStops(codes.map { LeadVehicleModel.kindOf(it).roadLength() }, ROAD_GAP)
        if (isReducedMotion) {
            vehicles.forEach { it.job?.cancel() }
            vehicles.clear()
            codes.forEachIndexed { i, code -> vehicles += CardRoadVehicle(code, stops[i]) }
            return
        }
        // As far as the one in front moves on: they come in and back out together, always at the same distance
        val beyondRight = -ROAD_GAP
        fun beyondLeft(length: Float) = roadLength + length + 30f
        // By place on the road, the head first: the list is in the order they were made
        val before = vehicles.filterNot { it.isLeaving }.sortedByDescending { it.wheels.value }.map { it.code }
        var isRoadBusy = false
        vehicles.filter { it.code !in codes && !it.isLeaving }.forEach { vehicle ->
            val hasSomeoneInFront = before.takeWhile { it != vehicle.code }.any { it in codes }
            vehicle.isLeaving = true
            vehicle.leavesAhead = !hasSomeoneInFront
            isRoadBusy = isRoadBusy || vehicle.leavesAhead
            vehicle.job?.cancel()
            vehicle.job = scope.launch {
                if (hasSomeoneInFront) vehicle.driveTo(beyondRight) else vehicle.driveAway(beyondLeft(vehicle.length))
                vehicles.remove(vehicle)
            }
        }
        val leavingAhead = vehicles.filter { it.isLeaving && it.leavesAhead }
        var arriving = 0
        codes.forEachIndexed { i, code ->
            // Its place is in front of someone who never left
            val isAhead = codes.drop(i + 1).any { it in before }
            // One that is leaving turns back only if its place is on the side where it is going
            val known = vehicles.find { it.code == code && (!it.isLeaving || it.leavesAhead == isAhead) }
            val fromLeft = known == null && isAhead
            val vehicle = known ?: CardRoadVehicle(code, if (isAhead) beyondLeft(LeadVehicleModel.kindOf(code).roadLength()) else beyondRight).also { vehicles += it }
            val wait = (if (isRoadBusy) 200L else 0L) + if (known == null && !fromLeft) 90L + 260L * arriving++ else 0L
            vehicle.isLeaving = false
            vehicle.job?.cancel()
            vehicle.job = scope.launch {
                if (fromLeft) {
                    // Not against who is going out on that side
                    leavingAhead.forEach { it.job?.join() }
                } else {
                    delay(wait)
                }
                vehicle.driveTo(stops[i])
            }
        }
    }
}

/**
 * The road at the foot of the card. Until a line is chosen there is only a stop waiting, because a line there
 * would look like someone's choice; then its vehicle comes in, and with a third one the first goes on along the road and out
 * of sight.
 */
@Composable
internal fun CardLineScene(lines: List<String>, modifier: Modifier = Modifier, startInset: Dp = 0.dp) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val style = rememberLineTileStyle()
    val textMeasurer = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    val road = remember(scope) { CardRoad(scope) }
    val colors = if (style.isExpressive) style.scene else style.sceneSelected
    BoxWithConstraints(modifier = modifier.clearAndSetSemantics {}) {
        // Always sized for two trams: they must not shrink while lines are added
        val row = ROAD_VEHICLES * LeadVehicle.TRAM.roadLength() + ROAD_GAP
        val unit = ((maxWidth - 28.dp) / row).coerceAtMost(1.55.dp)
        val end = maxWidth - 14.dp
        val codes = remember(lines, end, unit, startInset) {
            val last = lines.takeLast(ROAD_VEHICLES)
            val front = cardRoadStops(last.map { LeadVehicleModel.kindOf(it).roadLength() }, ROAD_GAP).firstOrNull() ?: 0f
            // "INSERISCI" stands at the left: where there is no room for both, only the last one stays
            if (end - unit * front < startInset) last.takeLast(1) else last
        }
        LaunchedEffect(road, codes, isReducedMotion) { road.show(codes, roadLength = end / unit, isReducedMotion = isReducedMotion) }
        val vehicles = road.vehicles.toList()
        // 1 = under the road, 0 = planted. It comes up a moment after the last vehicle has started to leave
        val signRise = remember { Animatable(1f) }
        val isEmpty = codes.isEmpty()
        LaunchedEffect(isEmpty, isReducedMotion) {
            val target = if (isEmpty) 0f else 1f
            when {
                isReducedMotion -> signRise.snapTo(target)
                isEmpty -> {
                    delay(420)
                    signRise.animateTo(target, spring(dampingRatio = 0.58f, stiffness = 130f))
                }
                else -> signRise.animateTo(target, tween(260, easing = LeavingEasing))
            }
        }
        val signAccent = ToBusThemeTokens.secondaryAccent
        val signInk = if (style.isExpressive) MaterialTheme.colorScheme.onSecondary else Color(0xFF10151F)
        Spacer(
            modifier = Modifier.fillMaxSize().drawWithCache {
                val dp = 1.dp.toPx()
                val u = unit.toPx()
                val ground = size.height - 10f * dp
                val drawn = vehicles.map { vehicle ->
                    // In dp, not sp: it is painted on the vehicle and must not outgrow it
                    fun measured(px: Float) = textMeasurer.measure(
                        text = vehicle.label,
                        style = TextStyle(fontSize = px.toSp(), fontWeight = FontWeight.Bold),
                        softWrap = false,
                        maxLines = 1,
                    )
                    val full = measured(7.5f * u)
                    val room = LeadVehicleModel.NUMBER_ROOM * u
                    val number = if (full.size.width <= room) full else measured(7.5f * u * room / full.size.width)
                    Triple(vehicle, LeadVehicleModel(vehicle.kind, u, style.vehicle), number)
                }
                // The one of the alert road: drawn from the side as the vehicles are, so it stands on the same ground
                val signUnit = minOf(u, (ground - 6f * dp) / SIGN_HEIGHT)
                val signLeft = size.width * 0.68f
                onDrawBehind {
                    val rise = signRise.value
                    if (rise < 1f) {
                        clipRect(top = -size.height, bottom = ground + 1.5f * dp) {
                            // Past the end of the spring it sways, it never leaves the ground
                            translate(left = signLeft, top = rise.coerceAtLeast(0f) * SIGN_HEIGHT * signUnit) {
                                drawStopSign(signUnit, ground, sway = rise * 14f, accent = signAccent, ink = signInk, palette = style.vehicle)
                            }
                        }
                    }
                    drawRect(colors.road, Offset(0f, ground - 3f * dp), Size(size.width, size.height - ground + 3f * dp))
                    drawLine(colors.rail, Offset(0f, ground + 1.2f * dp), Offset(size.width, ground + 1.2f * dp), 1.3f * dp)
                    for ((vehicle, model, number) in drawn) {
                        val at = vehicle.wheels.value
                        val x = end.toPx() - at * u
                        // Still beyond the edge, waiting for its turn
                        if (at < 0f && x >= size.width) continue
                        translate(left = x, top = ground) {
                            drawOval(style.vehicle.contactShadowColor, Offset(-3f * u, -2.2f * u), Size(model.length + 6f * u, 5.4f * u))
                            val lean = ((at - vehicle.body.value) * 0.45f).coerceIn(-model.maxLean, model.maxLean)
                            with(model) { draw(wheelTurn = x, lean = lean, lamps = 0.3f) }
                            rotate(lean, model.pivot) {
                                drawText(number, style.vehicle.headlightCore, model.numberTopLeft(number.size.width, number.size.height))
                            }
                        }
                    }
                }
            },
        )
    }
}
