package com.tobus.ui.glass

import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.view.FrameMetrics
import android.view.Window
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How much of the glass is real. Light, rims, colours and touch are the same in all three: only what lies behind changes. */
enum class GlassQuality {
    /** Nearly opaque glass painted with gradients: what every device drew until 1.1.0. */
    DRAWN,

    /** What lies behind shows through, blurred. */
    BLUR,

    /** Blurred and also bent at the edges, like a lens. */
    LENS,
}

val LocalGlassQuality = staticCompositionLocalOf { GlassQuality.DRAWN }

/** The best glass this phone may try: blur exists from Android 12, the lens (AGSL) from 13. Saving battery wins over looks. */
internal fun bestGlassQuality(sdk: Int, isLowRam: Boolean, isPowerSaving: Boolean): GlassQuality = when {
    isLowRam || isPowerSaving || sdk < Build.VERSION_CODES.S -> GlassQuality.DRAWN
    sdk < Build.VERSION_CODES.TIRAMISU -> GlassQuality.BLUR
    else -> GlassQuality.LENS
}

/**
 * Watches the time the GPU spends on each frame and says when the glass is too much for it. An Android version says nothing about how
 * fast a phone is, so it is measured on the phone itself. Only GPU time counts: a frame late because the app was busy opening a
 * screen is not the glass's fault, and would take it away from fast phones.
 *
 * Only frames well past the time available count. A GPU slows its clock down until it just makes it, so "nearly full" is its normal
 * state: with a limit at 70 % the emulator lost the glass within seconds, though it spent 14 ms a frame with the old glass as well.
 */
internal class GlassLoadMeter(private val warmUp: Int = 120, private val window: Int = 90) {
    private var seen = 0
    private var frames = 0
    private var heavy = 0
    private var badWindows = 0

    /** True when, twice in a row, over a fifth of [window] frames took the GPU a quarter more than the time available. */
    fun isTooHeavy(gpuNanos: Long, budgetNanos: Long): Boolean {
        if (gpuNanos <= 0L || budgetNanos <= 0L) return false
        // The first frames compile the shaders and load the map
        if (seen < warmUp) {
            seen++
            return false
        }
        frames++
        if (gpuNanos > budgetNanos * 5 / 4) heavy++
        if (frames < window) return false
        badWindows = if (heavy * 5 > frames) badWindows + 1 else 0
        frames = 0
        heavy = 0
        return badWindows >= 2
    }
}

/** Remembers how far this phone had to step down, so that it does not stutter again at every start. */
private class GlassLimitStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("glass_quality", Context.MODE_PRIVATE)

    // A system update can bring a better graphics driver, and a backup can land on another phone: both deserve a new try
    private val key = "limit_${Build.FINGERPRINT.hashCode()}"

    fun read(): GlassQuality =
        GlassQuality.entries.getOrElse(prefs.getInt(key, GlassQuality.LENS.ordinal)) { GlassQuality.LENS }

    fun write(limit: GlassQuality) = prefs.edit().clear().putInt(key, limit.ordinal).apply()
}

/** How long a crash of the graphics keeps the glass lighter. A passing fault of a driver must not take it away for good. */
private const val GRAPHICS_CRASH_MS = 7 * 24 * 3_600_000L

/** What the graphics thread writes when the card stops answering or has no memory left (Pixel 6, 01/01/2027). */
internal fun isGraphicsCrash(trace: String): Boolean =
    "VK_ERROR_DEVICE_LOST" in trace || "VK_ERROR_OUT_OF_DEVICE_MEMORY" in trace || "MEM_GROWTH_FAILED" in trace

/** One step lighter for every crash of the graphics, or the next start could fall in the same place. */
internal fun lighterAfterCrashes(limit: GlassQuality, graphicsCrashes: Int): GlassQuality =
    GlassQuality.entries[(limit.ordinal - graphicsCrashes).coerceAtLeast(0)]

/** Android itself keeps the list of how the app ended: nothing to save, and it also covers crashes the app could not see. */
private fun recentGraphicsCrashes(context: Context, nowMillis: Long): Int {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0
    return runCatching {
        val activities = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        activities.getHistoricalProcessExitReasons(context.packageName, 0, 15)
            .filter { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE && nowMillis - it.timestamp < GRAPHICS_CRASH_MS }
            .count { exit ->
                // A binary file with the texts inside it: one byte a letter is enough to find them, and the reason is at the top
                val head = exit.traceInputStream?.use { stream ->
                    val bytes = ByteArray(32_768)
                    var read = 0
                    while (read < bytes.size) {
                        val n = stream.read(bytes, read, bytes.size - read)
                        if (n <= 0) break
                        read += n
                    }
                    String(bytes, 0, read, Charsets.ISO_8859_1)
                }
                head != null && isGraphicsCrash(head)
            }
    }.getOrDefault(0)
}

/** The glass to draw now: the best allowed, stepping down by itself where the GPU cannot keep up. */
@Composable
internal fun rememberGlassQuality(isLowRam: Boolean, isGlassActive: Boolean = true): GlassQuality {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    var isPowerSaving by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(received: Context, intent: Intent) {
                isPowerSaving = power?.isPowerSaveMode == true
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        isPowerSaving = power?.isPowerSaveMode == true
        onDispose { context.unregisterReceiver(receiver) }
    }

    val store = remember(context) { GlassLimitStore(context) }
    var limit by remember { mutableStateOf(store.read()) }
    var graphicsCrashes by remember { mutableIntStateOf(0) }
    LaunchedEffect(context) {
        graphicsCrashes = withContext(Dispatchers.IO) { recentGraphicsCrashes(context, System.currentTimeMillis()) }
    }
    val quality = minOf(bestGlassQuality(Build.VERSION.SDK_INT, isLowRam, isPowerSaving), lighterAfterCrashes(limit, graphicsCrashes))

    val window = (context as? Activity)?.window
    DisposableEffect(window, quality, isGlassActive) {
        val stop = if (isGlassActive && window != null && quality != GlassQuality.DRAWN && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            watchGpu(window) {
                limit = GlassQuality.entries[quality.ordinal - 1]
                store.write(limit)
            }
        } else {
            null
        }
        onDispose { stop?.invoke() }
    }
    return quality
}

/** Calls [onTooHeavy] once, on the main thread, if the frames of [window] cost the GPU too much. Returns how to stop watching. */
@RequiresApi(Build.VERSION_CODES.S)
private fun watchGpu(window: Window, onTooHeavy: () -> Unit): () -> Unit {
    val thread = HandlerThread("glass-load").apply { start() }
    val main = Handler(window.context.mainLooper)
    val meter = GlassLoadMeter()
    var isDone = false
    val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        // Read here and not kept: Android reuses the object for the next frame
        val gpu = metrics.getMetric(FrameMetrics.GPU_DURATION)
        val budget = metrics.getMetric(FrameMetrics.DEADLINE)
        if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L && meter.isTooHeavy(gpu, budget)) {
            main.post {
                if (!isDone) {
                    isDone = true
                    onTooHeavy()
                }
            }
        }
    }
    window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
    return {
        isDone = true
        runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
        thread.quitSafely()
    }
}
