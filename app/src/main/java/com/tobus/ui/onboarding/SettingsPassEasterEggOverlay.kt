package com.tobus.ui.onboarding

import com.tobus.data.preferences.readCommuterStats
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.tobus.core.tr
import com.tobus.data.model.transit.stopNameLabel
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.ui.glass.BlurredWindowBrush
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.letsWindowFillScreen
import com.tobus.ui.glass.rememberFullScreenWindow
import com.tobus.ui.glass.rememberWindowGlass
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.DarkScrims
import com.tobus.ui.theme.ToBusThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

private val PassButtonShape = RoundedCornerShape(999.dp)
private val OpaqueBackdropBrush = Brush.radialGradient(listOf(Color(0xFF10141F), Color(0xFF05060B)))

/**
 * Minimal, uncluttered overlay presenting the single floating 3D ToBus Torino pass card.
 * Personal stats (Top 3 lines, Days used, Historic trams) live directly on the card's flip side.
 */
@Composable
fun SettingsPassEasterEggOverlay(
    uiState: ToBusUiState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val isReducedMotion = LocalToBusReducedMotion.current
    val haptics = rememberOnboardingHaptics()
    val prefs = remember(context) { ToBusPreferences.getInstance(context) }

    val stats = remember(prefs) { prefs.readCommuterStats() }
    var flipTriggerSeq by remember { mutableIntStateOf(0) }
    var isBackFaceVisible by remember { mutableStateOf(false) }

    val memberSinceLabel = remember(stats.firstSeenMillis) {
        if (stats.firstSeenMillis <= 0L) {
            tr("oggi", "today")
        } else {
            val locale = if (tr("it", "en") == "it") Locale.ITALY else Locale.ENGLISH
            SimpleDateFormat("MMM yyyy", locale).format(Date(stats.firstSeenMillis))
        }
    }

    val topLines = remember(stats.topLines, uiState.favoriteLines, uiState.settings.selectedLine) {
        val ranked = stats.topLines.map { it.first }
        when {
            ranked.isNotEmpty() -> ranked.take(3)
            uiState.favoriteLines.isNotEmpty() -> uiState.favoriteLines.take(3)
            uiState.settings.selectedLine.isNotBlank() -> listOf(uiState.settings.selectedLine)
            else -> emptyList()
        }
    }

    // Decided when the pass opens: a refresh meanwhile must not change the slip being read
    val curiosities = remember(stats) {
        passCuriosities(
            stats = stats,
            lineCode = uiState.settings.selectedLine,
            routePatterns = if (uiState.isLoadingInitialRoute) emptyList() else uiState.routePatterns,
            cityVehicles = uiState.totalCityVehicles,
            lines = uiState.allActiveLines,
            lastUpdatedMillis = uiState.lastUpdatedMillis,
            nowMillis = System.currentTimeMillis(),
        )
    }

    val density = LocalDensity.current
    val initialShiftPx = remember(density) { with(density) { 112.dp.toPx() } }
    val enterAlpha = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    val enterScale = remember { Animatable(if (isReducedMotion) 1f else 0.72f) }
    val enterShiftY = remember { Animatable(if (isReducedMotion) 0f else initialShiftPx) }
    val burstProgress = remember { Animatable(if (isReducedMotion) 1f else 0f) }

    LaunchedEffect(isReducedMotion) {
        if (isReducedMotion) {
            enterAlpha.snapTo(1f)
            enterScale.snapTo(1f)
            enterShiftY.snapTo(0f)
            burstProgress.snapTo(1f)
        } else {
            enterAlpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(isReducedMotion) {
        if (!isReducedMotion) {
            enterScale.animateTo(1f, spring(dampingRatio = 0.60f, stiffness = 260f))
        }
    }
    LaunchedEffect(isReducedMotion) {
        if (!isReducedMotion) {
            enterShiftY.animateTo(0f, spring(dampingRatio = 0.66f, stiffness = 250f))
        }
    }
    LaunchedEffect(isReducedMotion) {
        if (!isReducedMotion) {
            burstProgress.snapTo(0f)
            burstProgress.animateTo(1f, tween(durationMillis = 1_050, easing = LinearOutSlowInEasing))
        }
    }

    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var isLeaving by remember { mutableStateOf(false) }
    // Back where it came from, instead of vanishing: a small jump up, then down and away
    val leave: () -> Unit = {
        if (!isLeaving) {
            isLeaving = true
            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
            if (isReducedMotion) {
                onDismiss()
            } else {
                scope.launch {
                    launch {
                        enterShiftY.animateTo(-initialShiftPx * 0.12f, tween(90, easing = LinearOutSlowInEasing))
                        enterShiftY.animateTo(initialShiftPx * 2.4f, tween(210, easing = FastOutLinearInEasing))
                    }
                    launch { enterScale.animateTo(0.78f, tween(300, easing = FastOutLinearInEasing)) }
                    enterAlpha.animateTo(0f, tween(durationMillis = 190, delayMillis = 110, easing = FastOutLinearInEasing))
                    onDismiss()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = leave,
        properties = DialogProperties(
            usePlatformDefaultWidth = letsWindowFillScreen(),
            decorFitsSystemWindows = false,
        ),
    ) {
        DarkScrims.Track(isDark = true)
        val isBlurred = rememberWindowGlass(rememberFullScreenWindow()) { enterAlpha.value }
        val backdropInteraction = remember { MutableInteractionSource() }
        val cardInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = enterAlpha.value }
                // Without the blur it hides the page completely: its words showed through and ran under the pass
                .background(if (isBlurred) BlurredWindowBrush else OpaqueBackdropBrush)
                .clickable(interactionSource = backdropInteraction, indication = null, onClick = leave)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .testTag("settings_pass_easter_egg_overlay"),
            contentAlignment = Alignment.Center,
        ) {
            // Very subtle localized backdrop glow behind the floating card
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                primaryAccent.copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                            radius = 620f,
                        ),
                    ),
            )

            // Brief pop burst + sparkles right after breakthrough
            if (!isReducedMotion && burstProgress.value < 0.995f) {
                CelebrationConfettiBurst(
                    progressProvider = { burstProgress.value },
                    primaryColor = primaryAccent,
                    secondaryColor = secondaryAccent,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(4f),
                )
            }

            // Accessible 48.dp close button in top-right corner
            GlassCircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = tr("Chiudi", "Close"),
                onClick = leave,
                highContrastOverlay = true,
                iconSize = 19.dp,
                visualSize = 40.dp,
                hapticKind = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(5f)
                    .testTag("settings_pass_easter_egg_close"),
            )

            // Single centered hero card + one quiet flip toggle
            Column(
                modifier = Modifier
                    .widthIn(max = 408.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = enterScale.value
                        scaleY = enterScale.value
                        translationY = enterShiftY.value
                    }
                    .clickable(interactionSource = cardInteraction, indication = null, onClick = {}),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                SecretCommuterPassCard(
                    topLines = topLines,
                    topStopName = stats.topStopName?.let(::stopNameLabel)?.ifBlank { null },
                    daysUsed = stats.activeDaysCount.coerceAtLeast(1),
                    historicTramLabels = stats.historicTramLabels,
                    memberSinceLabel = memberSinceLabel,
                    flipTriggerSeq = flipTriggerSeq,
                    haptics = haptics,
                    onFlipSideChanged = { isBackFaceVisible = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(2f),
                )

                // Comes out from under the pass: the space between the two is taken back
                PassCuriositySlip(
                    curiosities = curiosities,
                    haptics = haptics,
                    modifier = Modifier
                        .offset(y = (-50).dp)
                        .padding(horizontal = 28.dp),
                )

                val flipInteraction = remember { MutableInteractionSource() }
                val flipInk = if (isExpressive) colorScheme.onSecondaryContainer else Color.White.copy(alpha = 0.92f)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .offset(y = (-50).dp)
                        .minimumInteractiveComponentSize()
                        .glassInteractive(flipInteraction) { flipTriggerSeq++ }
                        .clip(PassButtonShape)
                        .then(
                            if (isExpressive) {
                                Modifier.background(colorScheme.secondaryContainer)
                            } else {
                                Modifier
                                    .background(Color(0x24FFFFFF))
                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                    .liquidGlassSpecularPress(flipInteraction, tint = primaryAccent, pressAlpha = 0.22f)
                                    .border(1.dp, liquidGlassRimBrush(topAlpha = 0.45f, midAlpha = 0.16f, bottomAlpha = 0.25f), PassButtonShape)
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                        .testTag("secret_pass_flip_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = tr("Gira", "Flip"),
                        tint = flipInk,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (isBackFaceVisible) tr("Fronte", "Front") else tr("Statistiche", "Stats"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = flipInk,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun CelebrationConfettiBurst(
    progressProvider: () -> Float,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = remember(primaryColor, secondaryColor) {
        listOf(
            Color(0xFFF6C453),
            primaryColor,
            Color(0xFF6FFFE9),
            secondaryColor,
            Color(0xFFFFF4D2),
        )
    }
    Canvas(modifier = modifier) {
        val p = progressProvider().coerceIn(0f, 1f)
        if (p <= 0.001f || p >= 0.995f) return@Canvas
        val cx = size.width * 0.5f
        val cy = size.height * 0.50f
        val maxRadius = size.minDimension * 0.58f

        if (p < 0.52f) {
            val ringP = (p / 0.52f).coerceIn(0f, 1f)
            val ringAlpha = (1f - ringP) * (1f - ringP) * 0.44f
            drawCircle(
                color = primaryColor.copy(alpha = ringAlpha),
                radius = 18.dp.toPx() + maxRadius * 0.82f * ringP,
                center = Offset(cx, cy),
                style = Stroke(width = (3.0.dp.toPx() * (1f - ringP * 0.7f)).coerceAtLeast(1f)),
            )
        }

        val count = 24
        val fade = ((1f - p) * 1.45f).coerceIn(0f, 1f)
        val drag = 1f - (1f - p) * (1f - p) * (1f - p)
        val gravityPx = p * p * 125.dp.toPx()
        for (i in 0 until count) {
            val angleDeg = (i * (360f / count)) + ((i % 3) - 1) * 7.5f
            val rad = (angleDeg * PI / 180.0).toFloat()
            val speed = 0.58f + ((i * 37) % 10) * 0.065f
            val dist = maxRadius * drag * speed
            val x = cx + cos(rad) * dist
            val y = cy + sin(rad) * dist * 0.92f + gravityPx * (0.65f + (i % 4) * 0.14f)
            val color = palette[i % palette.size].copy(alpha = fade * (if (i % 2 == 0) 0.88f else 0.72f))
            val spinDeg = angleDeg + p * (if (i % 2 == 0) 240f else -200f)
            if (i % 3 == 0) {
                val r = (2.6f + (i % 3) * 1.0f).dp.toPx() * (1f - p * 0.35f)
                drawCircle(color = color, radius = r, center = Offset(x, y))
            } else {
                val w = (7.0f + (i % 3) * 2.0f).dp.toPx()
                val h = (3.2f + (i % 2) * 1.2f).dp.toPx()
                withTransform({
                    translate(left = x, top = y)
                    rotate(degrees = spinDeg, pivot = Offset.Zero)
                }) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(-w * 0.5f, -h * 0.5f),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(h * 0.5f, h * 0.5f),
                    )
                }
            }
        }
    }
}
