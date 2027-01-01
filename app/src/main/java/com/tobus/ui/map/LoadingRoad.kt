package com.tobus.ui.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.illustration.LeadVehicle
import com.tobus.ui.illustration.LeadVehicleModel
import com.tobus.ui.illustration.drawMetroGuide
import com.tobus.ui.illustration.drawStopSign
import com.tobus.ui.illustration.rememberMiniaturePalette
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.launch

/** Part of the road driven when [ready] of [total] things are loaded. It leaves already a little ahead, and arrives only with all of them. */
internal fun loadingRoadTarget(ready: Int, total: Int): Float =
    if (ready >= total) 1f else 0.06f + 0.80f * ready.coerceAtLeast(0) / total

/** While it waits the vehicle keeps moving slowly, but never as far as the next target: it must not promise what is not loaded. */
internal fun loadingRoadCreep(ready: Int, total: Int): Float =
    if (ready >= total) 1f else loadingRoadTarget(ready, total) + 0.36f / total

/**
 * Progress of the loading card: a miniature of the chosen line drives to its stop, and the road behind it is coloured. Same
 * model as [AlertLeadRoad], turned to the right because progress goes that way. TalkBack skips it: the card has words.
 */
@Composable
internal fun LoadingRoad(ready: Int, total: Int, lineCode: String, modifier: Modifier = Modifier) {
    val kind = LeadVehicleModel.kindOf(lineCode)
    val isMetro = kind == LeadVehicle.METRO
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val accent = ToBusThemeTokens.primaryAccent
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()

    // As in AlertLeadRoad the softer spring of the body lags behind the wheels: the difference is its lean
    val wheels = remember { Animatable(0f) }
    val body = remember { Animatable(0f) }
    val creep = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    val lamps = remember { Animatable(0f) }
    val poleSway = remember { Animatable(0f) }

    LaunchedEffect(ready, total, isReducedMotion) {
        val target = loadingRoadTarget(ready, total)
        if (isReducedMotion) {
            wheels.snapTo(target)
            body.snapTo(target)
            return@LaunchedEffect
        }
        // What was gained by waiting becomes part of the road already driven
        val gained = creep.value
        creep.snapTo(0f)
        wheels.snapTo(wheels.value + gained)
        body.snapTo(body.value + gained)
        // The last stretch is quick: the card leaves as soon as everything is ready, and nobody waits for a miniature
        val haste = if (ready >= total) 4f else 1f
        launch { body.animateTo(target, spring(dampingRatio = 0.42f, stiffness = 120f * haste)) }
        launch { wheels.animateTo(target, spring(dampingRatio = 0.86f, stiffness = 130f * haste)) }
        if (ready >= total) {
            poleSway.animateTo(0f, spring(dampingRatio = 0.22f, stiffness = 320f), initialVelocity = 9f)
        } else {
            creep.animateTo(loadingRoadCreep(ready, total) - target, tween(5_000, delayMillis = 350, easing = LinearOutSlowInEasing))
        }
    }

    val palette = rememberMiniaturePalette(accent)
    val roadColor = if (isExpressive) cs.surfaceContainerHighest else Color.White.copy(alpha = 0.11f)
    val guideColor = if (isExpressive) cs.outline else Color.White.copy(alpha = 0.42f)
    val signInk = if (isExpressive) cs.onPrimary else Color(0xFF10151F)

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clearAndSetSemantics { testTag = "loading_road" }
            .pointerInput(kind, isReducedMotion) {
                detectTapGestures {
                    performLightHaptic(view, if (kind == LeadVehicle.TRAM) LightHapticKind.TRAM_BELL else LightHapticKind.SELECT_BUS)
                    if (!isReducedMotion) {
                        scope.launch { hop.animateTo(0f, spring(dampingRatio = 0.34f, stiffness = 380f), initialVelocity = 11f) }
                    }
                    scope.launch {
                        lamps.snapTo(1f)
                        lamps.animateTo(0f, tween(520, easing = FastOutSlowInEasing))
                    }
                }
            }
            .drawWithCache {
                val u = 1.dp.toPx()
                val ground = 54f * u
                val model = LeadVehicleModel(kind, u, palette)
                val first = model.length + 8f * u
                val last = (size.width - 26f * u).coerceAtLeast(first)
                val number = lineCode.takeIf { it.isNotBlank() }?.let {
                    // In dp, not sp: it is painted on the miniature and must not outgrow it
                    fun measured(sizeDp: Float) = textMeasurer.measure(
                        text = if (isMetro) "M" else lineDisplayName(it),
                        style = TextStyle(fontSize = sizeDp.dp.toSp(), fontWeight = FontWeight.Bold),
                        softWrap = false,
                        maxLines = 1,
                    )
                    val full = measured(7.5f)
                    val room = LeadVehicleModel.NUMBER_ROOM * u
                    if (full.size.width <= room) full else measured(7.5f * room / full.size.width)
                }
                onDrawBehind {
                    val at = wheels.value + creep.value
                    val nose = first + (last - first) * at
                    val rise = hop.value
                    drawLine(roadColor, Offset(4f * u, ground + u), Offset(size.width - 4f * u, ground + u), 9f * u, StrokeCap.Round)
                    drawLine(accent, Offset(5f * u, ground + 2.6f * u), Offset(nose - 4f * u, ground + 2.6f * u), 2.6f * u, StrokeCap.Round)
                    translate(left = size.width - 17f * u) {
                        drawStopSign(u, ground, poleSway.value * 5f, accent, signInk, palette, isMetro)
                    }
                    translate(left = nose, top = ground - rise.coerceAtLeast(0f) * 7f * u) {
                        drawOval(palette.contactShadowColor, Offset(-model.length - 2f * u, -1.6f * u), Size(model.length + 7f * u, 4.4f * u))
                        val lean = ((body.value - wheels.value) * 60f).coerceIn(-model.maxLean, model.maxLean)
                        // The model looks to the left: mirrored it looks where it goes. Its number is drawn after, or it would be mirrored too
                        scale(-1f, 1f + rise.coerceAtMost(0f) * 0.12f, pivot = Offset.Zero) {
                            with(model) { draw(wheelTurn = (last - first) * at, lean = -lean, lamps = lamps.value) }
                        }
                        if (number != null) {
                            val topLeft = model.numberTopLeft(number.size.width, number.size.height)
                            rotate(lean, Offset(-model.pivot.x, model.pivot.y)) {
                                drawText(number, palette.headlightCore, Offset(-topLeft.x - number.size.width, topLeft.y))
                            }
                        }
                    }
                    if (isMetro) drawMetroGuide(u, ground, guideColor)
                }
            },
    )
}
