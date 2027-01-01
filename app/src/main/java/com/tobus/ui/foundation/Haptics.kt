package com.tobus.ui.foundation

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.WeakHashMap
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue

enum class LightHapticKind {
    /** Feather-light micro-impulse for tabs, direction filters, and secondary pills. */
    TAP_SOFT,
    /** Ultra-fine mechanical detent for scroll-wheel time pickers and stepped sliders. */
    WHEEL_TICK,
    /** Crisp single-impulse click when locking onto a bus/tram on the map or bottom pill. */
    SELECT_BUS,
    /** Discrete step tick when switching to another stop or scrolling arrivals. */
    SWITCH_STOP,
    /** Ascending two-note confirmation pulse when enabling a switch or alert. */
    TOGGLE_ON,
    /** Soft release tick when disabling a switch or removing a favorite. */
    TOGGLE_OFF,
    /** Warm celebratory double micro-pulse when starring a favorite line or stop. */
    FAVORITE_ADD,
    /** Crisp mechanical confirmation for saving an alert, completing refresh, or export. */
    SUCCESS,
    /** Subtle lift impulse when blooming open a sheet, dialog, or Dynamic Island card. */
    SHEET_OPEN,
    /** Soft settle click when collapsing a popup or snapping a sheet closed. */
    SHEET_CLOSE,
    /** Crisp, understated two-note brass lever pulse when tapping a tram miniature. */
    TRAM_BELL,
    /** Distinct double-pulse feedback when an action reports unavailable GPS or an alert notice. */
    ALERT_NOTICE,
}

private object ToBusHapticSynthesizer {
    private data class VibratorCapabilities(
        val hasAmplitudeControl: Boolean,
        val hasLowTick: Boolean,
        val hasTick: Boolean,
        val hasClick: Boolean,
        val hasThud: Boolean,
        val hasQuickRise: Boolean,
    )

    private val lock = Any()
    private val capabilityCache = WeakHashMap<Vibrator, VibratorCapabilities>()
    @Volatile
    private var cachedVibrator: Vibrator? = null
    @Volatile
    private var vibratorResolved: Boolean = false

    private val touchVibrationAttributes: VibrationAttributes by lazy(LazyThreadSafetyMode.PUBLICATION) {
        VibrationAttributes.Builder()
            .setUsage(VibrationAttributes.USAGE_TOUCH)
            .build()
    }

    @Suppress("DEPRECATION")
    private val legacyHapticAudioAttributes: AudioAttributes by lazy(LazyThreadSafetyMode.PUBLICATION) {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        if (vibratorResolved) return cachedVibrator
        synchronized(lock) {
            if (vibratorResolved) return cachedVibrator
            val appContext = context.applicationContext ?: context
            val resolved = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    manager?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
            }.getOrNull()?.takeIf { runCatching { it.hasVibrator() }.getOrDefault(false) }
            cachedVibrator = resolved
            vibratorResolved = true
            return resolved
        }
    }

    private fun capabilitiesFor(vib: Vibrator): VibratorCapabilities {
        synchronized(lock) {
            capabilityCache[vib]?.let { return it }
        }
        val hasAmplitude = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            runCatching { vib.hasAmplitudeControl() }.getOrDefault(false)
        var hasLowTick = false
        var hasTick = false
        var hasClick = false
        var hasThud = false
        var hasQuickRise = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val primitives = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                )
            } else {
                intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                )
            }
            val flags = runCatching { vib.arePrimitivesSupported(*primitives) }.getOrNull()
            if (flags != null && flags.size >= 3) {
                hasLowTick = flags[0]
                hasTick = flags[1]
                hasClick = flags[2]
                if (flags.size >= 5) {
                    hasThud = flags[3]
                    hasQuickRise = flags[4]
                }
            } else {
                hasLowTick = runCatching {
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
                }.getOrDefault(false)
                hasTick = runCatching {
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
                }.getOrDefault(false)
                hasClick = runCatching {
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
                }.getOrDefault(false)
            }
        }
        return VibratorCapabilities(
            hasAmplitudeControl = hasAmplitude,
            hasLowTick = hasLowTick,
            hasTick = hasTick,
            hasClick = hasClick,
            hasThud = hasThud,
            hasQuickRise = hasQuickRise,
        ).also { caps ->
            synchronized(lock) {
                capabilityCache[vib] = caps
            }
        }
    }

    private fun isSystemHapticsEnabled(view: View, context: Context): Boolean {
        if (!view.isHapticFeedbackEnabled) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return true
        return runCatching {
            @Suppress("DEPRECATION")
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
        }.getOrDefault(true)
    }

    @SuppressLint("MissingPermission")
    private fun dispatchEffect(vib: Vibrator, effect: VibrationEffect): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vib.vibrate(effect, touchVibrationAttributes)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            vib.vibrate(effect, legacyHapticAudioAttributes)
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(effect)
        }
        true
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun play(view: View, kind: LightHapticKind) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return

        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            val composed = runCatching { buildComposition(caps, kind) }.getOrNull()
            if (composed != null && dispatchEffect(vib, composed)) return
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            val effect = runCatching { buildWaveformFallback(caps, kind) }.getOrNull()
            if (effect != null && dispatchEffect(vib, effect)) return
        }
        view.performHapticFeedback(fallbackViewConstant(kind))
    }

    private fun buildComposition(caps: VibratorCapabilities, kind: LightHapticKind): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val hasLowTick = caps.hasLowTick
        val hasTick = caps.hasTick
        val hasClick = caps.hasClick
        if (!hasLowTick && !hasTick && !hasClick) return null

        val lowTick = when {
            hasLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            hasTick -> VibrationEffect.Composition.PRIMITIVE_TICK
            else -> VibrationEffect.Composition.PRIMITIVE_CLICK
        }
        val tick = when {
            hasTick -> VibrationEffect.Composition.PRIMITIVE_TICK
            hasLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            else -> VibrationEffect.Composition.PRIMITIVE_CLICK
        }
        val click = when {
            hasClick -> VibrationEffect.Composition.PRIMITIVE_CLICK
            hasTick -> VibrationEffect.Composition.PRIMITIVE_TICK
            else -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
        }

        val comp = VibrationEffect.startComposition()
        when (kind) {
            LightHapticKind.WHEEL_TICK -> comp.addPrimitive(lowTick, 0.26f)
            LightHapticKind.TAP_SOFT -> comp.addPrimitive(lowTick, 0.36f)
            LightHapticKind.SELECT_BUS -> comp.addPrimitive(click, 0.64f)
            LightHapticKind.SWITCH_STOP -> comp.addPrimitive(tick, 0.48f)
            LightHapticKind.TOGGLE_ON -> {
                comp.addPrimitive(lowTick, 0.34f)
                comp.addPrimitive(click, 0.66f, 18)
            }
            LightHapticKind.TOGGLE_OFF -> comp.addPrimitive(lowTick, 0.38f)
            LightHapticKind.FAVORITE_ADD -> {
                comp.addPrimitive(tick, 0.50f)
                comp.addPrimitive(click, 0.72f, 30)
            }
            LightHapticKind.SUCCESS -> {
                comp.addPrimitive(tick, 0.46f)
                comp.addPrimitive(click, 0.76f, 26)
            }
            LightHapticKind.SHEET_OPEN -> comp.addPrimitive(lowTick, 0.44f)
            LightHapticKind.SHEET_CLOSE -> comp.addPrimitive(lowTick, 0.28f)
            LightHapticKind.TRAM_BELL -> {
                comp.addPrimitive(tick, 0.46f)
                comp.addPrimitive(tick, 0.32f, 74)
            }
            LightHapticKind.ALERT_NOTICE -> {
                comp.addPrimitive(click, 0.74f)
                comp.addPrimitive(click, 0.54f, 48)
            }
        }
        return comp.compose()
    }

    private fun buildWaveformFallback(caps: VibratorCapabilities, kind: LightHapticKind): VibrationEffect {
        val ampControl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && caps.hasAmplitudeControl
        fun oneShot(ms: Long, amp: Int): VibrationEffect =
            VibrationEffect.createOneShot(ms, if (ampControl) amp.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE)

        fun wave(timings: LongArray, amps: IntArray): VibrationEffect =
            if (ampControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }

        return when (kind) {
            LightHapticKind.WHEEL_TICK -> oneShot(5L, 30)
            LightHapticKind.TAP_SOFT -> oneShot(7L, 42)
            LightHapticKind.SELECT_BUS -> oneShot(12L, 108)
            LightHapticKind.SWITCH_STOP -> oneShot(9L, 72)
            LightHapticKind.TOGGLE_ON -> wave(longArrayOf(0L, 6L, 18L, 12L), intArrayOf(0, 52, 0, 118))
            LightHapticKind.TOGGLE_OFF -> oneShot(8L, 48)
            LightHapticKind.FAVORITE_ADD -> wave(longArrayOf(0L, 9L, 28L, 14L), intArrayOf(0, 76, 0, 132))
            LightHapticKind.SUCCESS -> wave(longArrayOf(0L, 8L, 24L, 14L), intArrayOf(0, 70, 0, 138))
            LightHapticKind.SHEET_OPEN -> oneShot(9L, 58)
            LightHapticKind.SHEET_CLOSE -> oneShot(6L, 36)
            LightHapticKind.TRAM_BELL -> wave(longArrayOf(0L, 6L, 74L, 5L), intArrayOf(0, 74, 0, 50))
            LightHapticKind.ALERT_NOTICE -> wave(longArrayOf(0L, 14L, 46L, 12L), intArrayOf(0, 138, 0, 96))
        }
    }

    private fun fallbackViewConstant(kind: LightHapticKind): Int = when (kind) {
        LightHapticKind.WHEEL_TICK,
        LightHapticKind.TAP_SOFT,
        -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        LightHapticKind.SELECT_BUS -> HapticFeedbackConstants.CONTEXT_CLICK
        LightHapticKind.SWITCH_STOP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        LightHapticKind.TOGGLE_ON,
        LightHapticKind.FAVORITE_ADD,
        LightHapticKind.SUCCESS,
        -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        LightHapticKind.TOGGLE_OFF,
        LightHapticKind.SHEET_CLOSE,
        -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_END
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        LightHapticKind.SHEET_OPEN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        LightHapticKind.TRAM_BELL -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        LightHapticKind.ALERT_NOTICE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
    }
    @SuppressLint("MissingPermission")
    fun playResistanceCreak(view: View, tension: Float) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return
        val t = tension.coerceIn(0f, 1f)
        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            if (caps.hasLowTick || caps.hasTick || caps.hasClick) {
                val composed = runCatching {
                    val comp = VibrationEffect.startComposition()
                    val lead = when {
                        caps.hasLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                        caps.hasTick -> VibrationEffect.Composition.PRIMITIVE_TICK
                        else -> VibrationEffect.Composition.PRIMITIVE_CLICK
                    }
                    comp.addPrimitive(lead, (0.48f + t * 0.42f).coerceIn(0.48f, 0.90f))
                    val stopper = when {
                        caps.hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                            VibrationEffect.Composition.PRIMITIVE_THUD
                        caps.hasLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                        caps.hasClick -> VibrationEffect.Composition.PRIMITIVE_CLICK
                        else -> VibrationEffect.Composition.PRIMITIVE_TICK
                    }
                    comp.addPrimitive(stopper, (0.55f + t * 0.45f).coerceIn(0.55f, 1.0f), 16)
                    comp.compose()
                }.getOrNull()
                if (composed != null && dispatchEffect(vib, composed)) return
            }
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            val amp = (110 + t * 135f).toInt().coerceIn(110, 245)
            val timings = longArrayOf(0L, 14L, 14L, 16L + (t * 10f).toLong())
            val amps = intArrayOf(0, (amp * 0.72f).toInt(), 0, amp)
            val effect = if (caps.hasAmplitudeControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (dispatchEffect(vib, effect)) return
        }
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(fallbackConst)
    }

    @SuppressLint("MissingPermission")
    fun playRubberSnapBack(view: View, tension: Float) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return
        val t = tension.coerceIn(0.15f, 1f)
        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            if (caps.hasLowTick || caps.hasTick || caps.hasClick) {
                val composed = runCatching {
                    val comp = VibrationEffect.startComposition()
                    if (caps.hasQuickRise && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        comp.addPrimitive(
                            VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                            (0.58f + t * 0.34f).coerceIn(0.58f, 0.92f),
                        )
                    } else {
                        val lead = if (caps.hasClick) {
                            VibrationEffect.Composition.PRIMITIVE_CLICK
                        } else {
                            VibrationEffect.Composition.PRIMITIVE_TICK
                        }
                        comp.addPrimitive(lead, (0.62f + t * 0.30f).coerceIn(0.62f, 0.92f))
                    }
                    val mid = if (caps.hasTick) {
                        VibrationEffect.Composition.PRIMITIVE_TICK
                    } else {
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                    }
                    comp.addPrimitive(mid, (0.48f + t * 0.24f).coerceIn(0.48f, 0.72f), 28)
                    if (caps.hasLowTick) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.36f, 26)
                    }
                    comp.compose()
                }.getOrNull()
                if (composed != null && dispatchEffect(vib, composed)) return
            }
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            val timings = longArrayOf(0L, 18L, 26L, 14L, 24L, 10L)
            val amps = intArrayOf(
                0,
                (145 + t * 95f).toInt().coerceIn(145, 240),
                0,
                (105 + t * 65f).toInt().coerceIn(105, 170),
                0,
                75,
            )
            val effect = if (caps.hasAmplitudeControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (dispatchEffect(vib, effect)) return
        }
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    @SuppressLint("MissingPermission")
    fun playEasterEggTensionPulse(view: View, progress: Float) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return
        val p = progress.coerceIn(0f, 1f)
        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            if (caps.hasLowTick || caps.hasTick || caps.hasClick) {
                val composed = runCatching {
                    val comp = VibrationEffect.startComposition()
                    val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                    val tick = VibrationEffect.Composition.PRIMITIVE_TICK
                    val click = VibrationEffect.Composition.PRIMITIVE_CLICK
                    val quickRise = VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                    val hasThud = caps.hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    when {
                        // Stage 4 (84%-100%): intense pre-detonation double-rumble + rising snap
                        p >= 0.84f -> {
                            val strain = ((p - 0.84f) / 0.16f).coerceIn(0f, 1f)
                            val heavy = if (hasThud) VibrationEffect.Composition.PRIMITIVE_THUD else if (caps.hasClick) click else tick
                            if (caps.hasQuickRise && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                comp.addPrimitive(quickRise, (0.76f + strain * 0.24f).coerceIn(0.76f, 1f))
                                comp.addPrimitive(heavy, (0.88f + strain * 0.12f).coerceIn(0.88f, 1f), 12)
                            } else {
                                comp.addPrimitive(if (caps.hasClick) click else tick, (0.86f + strain * 0.14f).coerceIn(0.86f, 1f))
                                comp.addPrimitive(heavy, 1.0f, 12)
                            }
                        }
                        // Stage 3 (62%-84%): taut weighted straining thud
                        p >= 0.62f -> {
                            val stage = ((p - 0.62f) / 0.22f).coerceIn(0f, 1f)
                            val lead = if (caps.hasLowTick) lowTick else if (caps.hasTick) tick else click
                            val stopper = if (hasThud) VibrationEffect.Composition.PRIMITIVE_THUD else if (caps.hasClick) click else tick
                            comp.addPrimitive(lead, (0.58f + stage * 0.30f).coerceIn(0.58f, 0.88f))
                            comp.addPrimitive(stopper, (0.68f + stage * 0.28f).coerceIn(0.68f, 0.96f), 14)
                        }
                        // Stage 2 (34%-62%): playful curious ratchet double-click
                        p >= 0.34f -> {
                            val stage = ((p - 0.34f) / 0.28f).coerceIn(0f, 1f)
                            val tPrim = if (caps.hasTick) tick else if (caps.hasLowTick) lowTick else click
                            val cPrim = if (caps.hasClick) click else tPrim
                            comp.addPrimitive(tPrim, (0.38f + stage * 0.26f).coerceIn(0.38f, 0.64f))
                            comp.addPrimitive(cPrim, (0.44f + stage * 0.28f).coerceIn(0.44f, 0.72f), 16)
                        }
                        // Stage 1 (0%-34%): whisper-soft curiosity micro-detent
                        else -> {
                            val stage = (p / 0.34f).coerceIn(0f, 1f)
                            val soft = if (caps.hasLowTick) lowTick else if (caps.hasTick) tick else click
                            comp.addPrimitive(soft, (0.24f + stage * 0.24f).coerceIn(0.24f, 0.48f))
                        }
                    }
                    comp.compose()
                }.getOrNull()
                if (composed != null && dispatchEffect(vib, composed)) return
            }
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            val amp = (58 + (p * p) * 197f).toInt().coerceIn(58, 255)
            val timings = if (p >= 0.62f) {
                longArrayOf(0L, 12L + (p * 10f).toLong(), 10L, 14L + (p * 14f).toLong())
            } else {
                longArrayOf(0L, 8L + (p * 10f).toLong())
            }
            val amps = if (p >= 0.62f) {
                intArrayOf(0, (amp * 0.76f).toInt().coerceAtLeast(60), 0, amp)
            } else {
                intArrayOf(0, amp)
            }
            val effect = if (caps.hasAmplitudeControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (dispatchEffect(vib, effect)) return
        }
        val fallbackConst = when {
            p >= 0.78f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.REJECT
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(fallbackConst)
    }

    @SuppressLint("MissingPermission")
    fun playOverscrollBreakBurst(view: View) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return
        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            if (caps.hasClick || caps.hasTick || caps.hasLowTick) {
                val composed = runCatching {
                    val comp = VibrationEffect.startComposition()
                    val tick = VibrationEffect.Composition.PRIMITIVE_TICK
                    val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                    val click = VibrationEffect.Composition.PRIMITIVE_CLICK
                    // 1. Taut snap-charge right into detonation
                    if (caps.hasQuickRise && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f)
                    } else if (caps.hasTick) {
                        comp.addPrimitive(tick, 0.90f)
                    }
                    // 2. Full-power resonant BOOM thud + crisp cork-pop crack
                    if (caps.hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 14)
                    } else if (caps.hasClick) {
                        comp.addPrimitive(click, 1.0f, 14)
                    }
                    val pop = when {
                        caps.hasClick -> click
                        caps.hasTick -> tick
                        else -> lowTick
                    }
                    comp.addPrimitive(pop, 1.0f, 22)
                    // 3. Celebratory confetti-sparkle flutter trailing off smoothly
                    val sparkle = when {
                        caps.hasTick -> tick
                        caps.hasLowTick -> lowTick
                        else -> click
                    }
                    comp.addPrimitive(sparkle, 0.84f, 34)
                    comp.addPrimitive(sparkle, 0.64f, 30)
                    if (caps.hasLowTick) {
                        comp.addPrimitive(lowTick, 0.48f, 34)
                    } else {
                        comp.addPrimitive(sparkle, 0.44f, 34)
                    }
                    comp.addPrimitive(sparkle, 0.34f, 38)
                    comp.compose()
                }.getOrNull()
                if (composed != null && dispatchEffect(vib, composed)) return
            }
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            // Snap -> BOOM -> Pop -> Sparkling confetti cascade
            val timings = longArrayOf(0L, 18L, 12L, 52L, 20L, 24L, 30L, 14L, 28L, 11L, 34L, 9L)
            val amps = intArrayOf(0, 215, 0, 255, 0, 235, 0, 175, 0, 130, 0, 85)
            val effect = if (caps.hasAmplitudeControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (dispatchEffect(vib, effect)) return
        }
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(fallbackConst)
    }
}

/**
 * Triggers a precision hardware haptic signature tailored for linear resonant actuators (HD haptics)
 * via Android 11+ [VibrationEffect.Composition] primitives, with calibrated waveform and
 * [View.performHapticFeedback] fallbacks while automatically respecting system settings.
 */
fun performLightHaptic(view: View, kind: LightHapticKind) {
    lastLightHapticKind = kind
    noteHapticRequest()
    ToBusHapticSynthesizer.play(view, kind)
}

/** Haptics asked so far, even if the phone has them off. Main thread only, like every tap. */
internal var lightHapticRequests: Int = 0
    private set

/** Last haptic kind requested through [performLightHaptic], for deterministic unit/Compose assertions. */
internal var lastLightHapticKind: LightHapticKind? = null
    private set

/**
 * To be called by whoever vibrates without [performLightHaptic], like the introduction. Otherwise [runTapWithHaptic]
 * takes the tap for a mute one and its soft tick cuts the real effect after a millisecond.
 */
internal fun noteHapticRequest() {
    lightHapticRequests++
}

/**
 * Runs a tap and vibrates softly only if the tap did not already vibrate: no button stays mute, and
 * those with their own feeling (favorites, bus selection) are never felt twice.
 */
internal fun runTapWithHaptic(view: View, onClick: () -> Unit) {
    val before = lightHapticRequests
    onClick()
    if (lightHapticRequests == before) performLightHaptic(view, LightHapticKind.TAP_SOFT)
}

/**
 * Taut rubber-band resistance creak matching the boarding-pass validator feel.
 * Escalates smoothly as [tension] climbs from 0f -> 1f.
 */
fun performResistanceCreakHaptic(view: View, tension: Float) {
    ToBusHapticSynthesizer.playResistanceCreak(view, tension)
}

/**
 * Four-stage progressive haptic crescendo tailored for pulling past the bottom of Settings:
 * starts whisper-soft and intensifies into a weighty pre-explosion pulse.
 */
fun performEasterEggTensionHaptic(view: View, progress: Float) {
    ToBusHapticSynthesizer.playEasterEggTensionPulse(view, progress)
}

/**
 * Celebratory detonation + sparkling cascade played when pulling past the resistance limit
 * pops open the secret commuter pass reward.
 */
fun performOverscrollBreakBurstHaptic(view: View) {
    ToBusHapticSynthesizer.playOverscrollBreakBurst(view)
}

/**
 * Elastic spring-rebound thump played when releasing a stretched Dynamic Island card or sheet.
 */
fun performRubberSnapBackHaptic(view: View, tension: Float) {
    ToBusHapticSynthesizer.playRubberSnapBack(view, tension)
}
