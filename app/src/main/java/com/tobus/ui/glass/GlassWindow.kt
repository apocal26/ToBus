package com.tobus.ui.glass

import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.function.Consumer
import kotlin.math.roundToInt

/** Blur of what lies behind an open window, in pixels: Android limits it to 150. */
private const val WINDOW_BLUR_PX = 60

/** Every new radius goes through the window manager: a few steps look continuous under the fading veil, one a frame would be waste. */
private const val BLUR_STEPS = 6

/**
 * Android draws the blur on the layer that darkens the screen, and with no darkness at all it often leaves that layer out: on the
 * emulator (Android 16) the blur was missing 4 times out of 5, and the window lay on a sharp map. A trace of black is enough.
 */
private const val BLUR_DIM = 0.04f
private const val BLUR_FLAGS = WindowManager.LayoutParams.FLAG_BLUR_BEHIND or WindowManager.LayoutParams.FLAG_DIM_BEHIND

internal fun windowBlurRadius(amount: Float): Int =
    (amount.coerceIn(0f, 1f) * BLUR_STEPS).roundToInt() * WINDOW_BLUR_PX / BLUR_STEPS

/**
 * Smoke of a window whose background is blurred: lets the colours behind through, but keeps white text over 10:1 on a white map.
 * About one start in fourteen (emulator, Android 16) the system says the blur is on and never draws it, and the app cannot know:
 * the smoke must be dense enough to read on a sharp map too. The window's own blur (setBackgroundBlurRadius) draws nothing here.
 */
internal val BlurredWindowBrush = Brush.verticalGradient(
    listOf(Color(0xD01A2131), Color(0xD8111622), Color(0xE00B0F18)),
)
internal val BlurredWindowBottom = Color(0xE00B0F18)

/**
 * Real glass for windows. A window cannot draw the one below it as [realGlass] does on the map, so the system blurs it (Android 12
 * and later). [amount] goes from 0, closed, to 1, open, and follows the finger that drags the window away.
 *
 * Returns false where there is no blur (Expressive, older phones, battery saver, blur turned off by the maker or by the user): the
 * window must then keep its nearly opaque background, or the text would lie on a sharp map.
 */
@Composable
internal fun rememberWindowGlass(window: Window?, amount: () -> Float): Boolean {
    val isWanted = LocalGlassQuality.current != GlassQuality.DRAWN && !ToBusThemeTokens.isExpressive
    if (window == null || !isWanted || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    return rememberSystemBlur(window, amount)
}

@RequiresApi(Build.VERSION_CODES.S)
@Composable
private fun rememberSystemBlur(window: Window, amount: () -> Float): Boolean {
    val manager = window.windowManager
    var isEnabled by remember(window) { mutableStateOf(manager.isCrossWindowBlurEnabled) }
    DisposableEffect(window) {
        val listener = Consumer<Boolean> { isEnabled = it }
        manager.addCrossWindowBlurEnabledListener(listener)
        onDispose { manager.removeCrossWindowBlurEnabledListener(listener) }
    }
    val latestAmount by rememberUpdatedState(amount)
    LaunchedEffect(window, isEnabled) {
        if (!isEnabled) {
            window.clearFlags(BLUR_FLAGS)
            return@LaunchedEffect
        }
        window.addFlags(BLUR_FLAGS)
        snapshotFlow { windowBlurRadius(latestAmount()) }.collect { radius ->
            window.attributes = window.attributes.apply {
                blurBehindRadius = radius
                dimAmount = if (radius > 0) BLUR_DIM else 0f
            }
        }
    }
    return isEnabled
}

/** The window of the dialog around this, spread under the system bars and without Android's own darkness and animations. */
@Composable
internal fun rememberFullScreenWindow(): Window? {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(window) {
        window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            decorView.setPadding(0, 0, 0, 0)
            addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setWindowAnimations(0)
            @Suppress("DEPRECATION")
            statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            navigationBarColor = android.graphics.Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                attributes = attributes.apply {
                    layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
            }
            WindowCompat.setDecorFitsSystemWindows(this, false)
        }
        onDispose {}
    }
    return window
}

/** The light gathered in the rounded edge of a thick pane: without it a large window looks like a flat sheet with an outline. */
internal fun Modifier.glassBevel(corner: Dp): Modifier = drawWithCache {
    val glow = glassRim(lit = Color(0x12FFFFFF), side = Color(0x05FFFFFF), thrown = Color(0x0AFFFFFF))
    val radius = corner.toPx()
    onDrawBehind {
        // Three nested strokes fade inwards: far cheaper than a blur, and drawn once
        for (width in BEVEL_WIDTHS) {
            val stroke = width.toPx()
            drawRoundRect(
                brush = glow,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius((radius - stroke / 2f).coerceAtLeast(0f)),
                style = Stroke(stroke),
            )
        }
    }
}

private val BEVEL_WIDTHS = listOf(3.dp, 7.dp, 12.dp)
