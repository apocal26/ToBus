package com.tobus.ui.glass

import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import android.graphics.ComposeShader
import android.graphics.PorterDuff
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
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

/**
 * For `usePlatformDefaultWidth` of our full screen windows. With false Compose gives the window the height of the screen without
 * the system bars, which before Android 15 left two light strips above and below the darkness (Huawei with Android 8, 1722 of
 * 1920 pixels, 01/01/2027). With true it leaves the size alone, and these windows ask for the whole screen by themselves.
 */
internal fun letsWindowFillScreen(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk < Build.VERSION_CODES.VANILLA_ICE_CREAM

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

/**
 * The light gathered in the rounded edge of a thick pane: without it a large window looks like a flat sheet with an outline.
 *
 * It must be a real gradient: it was three nested strokes, and on a phone each of them ended in a line, like coloured bands along
 * the edge. Four sides and four corners meet without a seam, because all of them depend only on the distance from the edge; what
 * lies outside the round corners is cut by whoever uses this. No pixel is painted twice. Before Android 9 the graphics card cannot
 * multiply two gradients: those phones keep the outline alone.
 */
internal fun Modifier.glassBevel(corner: Dp): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val r = corner.toPx().coerceAtMost(size.minDimension / 2f)
    val depth = BEVEL_DEPTH.toPx().coerceAtMost(r)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || depth < 1f) return@drawWithCache onDrawBehind {}

    val light = GlassLightBrush(at = listOf(0f, 0.20f, 0.46f, 0.72f, 1f), colors = BEVEL_LIGHT).createShader(size)
    val stops = List(BEVEL_STOPS + 1) { it / BEVEL_STOPS.toFloat() }
    val fades = stops.map { Color.Black.copy(alpha = bevelFade(it)) }
    // DST_IN keeps the colour of the light and takes how much of it from the distance
    fun lit(fade: Shader): Brush = ShaderBrush(ComposeShader(light, fade, PorterDuff.Mode.DST_IN))
    fun side(from: Offset, to: Offset) = lit(LinearGradientShader(from, to, fades, stops))
    fun round(center: Offset) = lit(
        RadialGradientShader(center, r, fades.reversed(), stops.map { 1f - (1f - it) * depth / r }),
    )
    val square = Size(r, r)
    val pieces = listOf(
        Triple(side(Offset.Zero, Offset(0f, depth)), Offset(r, 0f), Size(w - 2 * r, depth)),
        Triple(side(Offset(0f, h), Offset(0f, h - depth)), Offset(r, h - depth), Size(w - 2 * r, depth)),
        Triple(side(Offset.Zero, Offset(depth, 0f)), Offset(0f, r), Size(depth, h - 2 * r)),
        Triple(side(Offset(w, 0f), Offset(w - depth, 0f)), Offset(w - depth, r), Size(depth, h - 2 * r)),
        Triple(round(Offset(r, r)), Offset.Zero, square),
        Triple(round(Offset(w - r, r)), Offset(w - r, 0f), square),
        Triple(round(Offset(r, h - r)), Offset(0f, h - r), square),
        Triple(round(Offset(w - r, h - r)), Offset(w - r, h - r), square),
    )
    onDrawBehind {
        for ((brush, topLeft, area) in pieces) drawRect(brush, topLeft, area)
    }
}

/** How much light is left at [t] of the way from the edge (0) to the flat glass (1): it dies out with no visible end. */
internal fun bevelFade(t: Float): Float = (1f - t.coerceIn(0f, 1f)).let { it * it * it }

private val BEVEL_DEPTH = 20.dp
private const val BEVEL_STOPS = 10
private val BEVEL_LIGHT = listOf(Color(0x34FFFFFF), Color(0x22FFFFFF), Color(0x10FFFFFF), Color(0x10FFFFFF), Color(0x1EFFFFFF))
