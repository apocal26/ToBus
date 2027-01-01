package com.tobus.ui.illustration

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.settings.GttOutageKind
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.launch

/** What the lamps of a [SignalLight] say. */
internal enum class Signal {
    /** Red: the data do not arrive. */
    STOPPED,

    /** Steady amber: the data arrive, but old or not all of them. */
    CAUTION,

    /** Flashing amber: the app is asking again. */
    WAITING,

    /** Green: the data are back. */
    GO,
}

internal fun signalOf(isBack: Boolean, isRetrying: Boolean): Signal = when {
    isBack -> Signal.GO
    isRetrying -> Signal.WAITING
    else -> Signal.STOPPED
}

internal fun outageSignal(kind: GttOutageKind): Signal =
    if (kind == GttOutageKind.SERVERS_UNREACHABLE) Signal.STOPPED else Signal.CAUTION

/**
 * Whether the data really came back after an error. The error also goes away when another line is chosen, before anything
 * has been read: only a reading newer than the one known during the error ([updatedDuringError]) counts.
 */
internal fun isDataBack(errorMessage: String?, updatedDuringError: Long?, lastUpdatedMillis: Long?): Boolean =
    errorMessage == null && lastUpdatedMillis != null && lastUpdatedMillis != updatedDuringError

/**
 * Small traffic light beside the messages about missing data. It sways when it appears and when touched; at rest it costs
 * no frames. TalkBack skips it: the words beside it say the same.
 */
@Composable
internal fun SignalLight(signal: Signal, modifier: Modifier = Modifier, height: Dp = 46.dp) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val palette = rememberMiniaturePalette(ToBusThemeTokens.primaryAccent)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lean = remember { Animatable(0f) }
    val flash = remember { Animatable(1f) }
    val red = animateFloatAsState(if (signal == Signal.STOPPED) 1f else 0f, tween(160), label = "signal_red")
    val amber = animateFloatAsState(if (signal == Signal.WAITING || signal == Signal.CAUTION) 1f else 0f, tween(160), label = "signal_amber")
    val green = animateFloatAsState(if (signal == Signal.GO) 1f else 0f, tween(160), label = "signal_green")

    suspend fun sway() = lean.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 240f), initialVelocity = 110f)
    LaunchedEffect(isReducedMotion) { if (!isReducedMotion) sway() }
    LaunchedEffect(signal, isReducedMotion) {
        flash.snapTo(1f)
        while (signal == Signal.WAITING && !isReducedMotion) {
            flash.animateTo(0.15f, tween(380))
            flash.animateTo(1f, tween(240))
        }
    }

    Spacer(
        modifier = modifier
            .size(width = height * 34f / 46f, height = height)
            .clearAndSetSemantics { testTag = "signal_light" }
            .pointerInput(isReducedMotion) {
                detectTapGestures {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    if (!isReducedMotion) scope.launch { sway() }
                }
            }
            .drawWithCache {
                val u = size.height / 46f
                val head = Size(18f * u, 34f * u)
                val at = Offset(6f * u, 4f * u)
                val lamps = listOf(RED to 10f, AMBER to 21f, GREEN to 32f).map { (color, y) ->
                    val center = Offset(15f * u, y * u)
                    Triple(color, center, Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0f)), center, 10f * u))
                }
                val face = Brush.verticalGradient(listOf(HEAD_TOP, HEAD_BOTTOM), at.y, at.y + head.height)
                onDrawBehind {
                    drawOval(palette.contactShadowColor, Offset(5f * u, 42.4f * u), Size(24f * u, 3.4f * u))
                    rotate(lean.value, Offset(16f * u, 44f * u)) {
                        drawLine(palette.flankBottom, Offset(16f * u, 36f * u), Offset(16f * u, 44f * u), 3.4f * u)
                        // Thickness of the head, seen on the right and above like in the other miniatures
                        for (step in 5 downTo 1) {
                            drawRoundRect(HEAD_SIDE, at + Offset(step * 0.7f * u, -step * 0.45f * u), head, CornerRadius(4.5f * u))
                        }
                        drawRoundRect(face, at, head, CornerRadius(4.5f * u))
                        lamps.forEachIndexed { index, (color, center, glow) ->
                            val light = when (index) {
                                0 -> red.value
                                1 -> amber.value * flash.value
                                else -> green.value
                            }
                            drawCircle(Color.Black, 4.7f * u, center - Offset(0f, 0.7f * u), alpha = 0.55f)
                            drawCircle(color, 4.1f * u, center, alpha = 0.20f + 0.80f * light)
                            drawCircle(Color.White, 1.2f * u, center - Offset(1.3f * u, 1.4f * u), alpha = 0.18f + 0.55f * light)
                            if (light > 0f) drawCircle(glow, 10f * u, center, alpha = light)
                        }
                    }
                }
            },
    )
}

private val RED = Color(0xFFFF4B4B)
private val AMBER = Color(0xFFFFB300)
private val GREEN = Color(0xFF2EDB7C)
private val HEAD_TOP = Color(0xFF3A414E)
private val HEAD_BOTTOM = Color(0xFF1C2029)
private val HEAD_SIDE = Color(0xFF525B6B)

/** The same "Riprova" beside every message about missing data. The pill is low, the area that answers the finger is not. */
@Composable
internal fun RetryPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val ink = if (isExpressive) cs.onPrimaryContainer else ToBusThemeTokens.primaryAccent
    val pill = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .glassInteractive(
                interactionSource = remember { MutableInteractionSource() },
                enableHoverScale = false,
                hapticKind = LightHapticKind.TAP_SOFT,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(if (isExpressive) cs.primaryContainer else ink.copy(alpha = 0.18f), pill)
                .then(if (isExpressive) Modifier else Modifier.border(1.dp, ink.copy(alpha = 0.44f), pill))
                .padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = ink, modifier = Modifier.size(15.dp))
            Text(
                text = tr("Riprova", "Retry"),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = ink,
                maxLines = 1,
            )
        }
    }
}
