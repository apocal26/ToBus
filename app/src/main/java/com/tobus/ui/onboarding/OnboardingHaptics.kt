package com.tobus.ui.onboarding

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.tobus.ui.foundation.noteHapticRequest
import java.util.WeakHashMap

/**
 * Expressive tactile haptic synthesizer crafted for the ToBus Turin boarding-pass onboarding.
 * Uses Android 11+/12+ [VibrationEffect.Composition] primitives with [VibrationAttributes.USAGE_TOUCH]
 * (API 33+) or [AudioAttributes.USAGE_ASSISTANCE_SONIFICATION] (API 26-32) to deliver rich,
 * playful, mechanical feedback across every interaction — from ticket dispensing, 3D foil
 * scrubbing, spin-pop flourishes, theme morphing, and thermal-printer line stamping to the
 * multi-stage GTT obliteratrice punch finale.
 */
internal class OnboardingHaptics(
    private val context: Context,
    private val view: View,
) {
    private data class VibratorCapabilities(
        val hasAmplitudeControl: Boolean,
        val supportedPrimitives: Set<Int>,
    )

    private val vibrator: Vibrator? by lazy(LazyThreadSafetyMode.NONE) {
        val appContext = context.applicationContext ?: context
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()?.takeIf { runCatching { it.hasVibrator() }.getOrDefault(false) }
    }

    private fun capabilitiesFor(vib: Vibrator): VibratorCapabilities {
        synchronized(capabilityCacheLock) {
            capabilityCache[vib]?.let { return it }
        }
        val hasAmplitude = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            runCatching { vib.hasAmplitudeControl() }.getOrDefault(false)
        val supported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val ids = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                    VibrationEffect.Composition.PRIMITIVE_SPIN,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                )
            } else {
                intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_SLOW_RISE,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                )
            }
            val flags = runCatching { vib.arePrimitivesSupported(*ids) }.getOrNull()
            buildSet {
                if (flags != null && flags.size == ids.size) {
                    ids.forEachIndexed { index, id ->
                        if (flags[index]) add(id)
                    }
                } else {
                    ids.forEach { id ->
                        if (runCatching { vib.areAllPrimitivesSupported(id) }.getOrDefault(false)) {
                            add(id)
                        }
                    }
                }
            }
        } else {
            emptySet()
        }
        return VibratorCapabilities(
            hasAmplitudeControl = hasAmplitude,
            supportedPrimitives = supported,
        ).also { caps ->
            synchronized(capabilityCacheLock) {
                capabilityCache[vib] = caps
            }
        }
    }

    private fun isSystemHapticsEnabled(): Boolean {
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
    private fun playPattern(
        fallbackViewConstant: Int,
        fallbackTimings: LongArray,
        fallbackAmplitudes: IntArray,
        buildComposition: (Vibrator) -> VibrationEffect?,
    ) {
        noteHapticRequest()
        if (!isSystemHapticsEnabled()) return
        val vib = vibrator
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = runCatching { buildComposition(vib) }.getOrNull()
            if (effect != null && dispatchEffect(vib, effect)) return
        }
        if (vib != null && Build.VERSION_CODES.O <= Build.VERSION.SDK_INT) {
            val hasAmplitude = capabilitiesFor(vib).hasAmplitudeControl
            val effect = runCatching {
                if (hasAmplitude) {
                    VibrationEffect.createWaveform(fallbackTimings, fallbackAmplitudes, -1)
                } else {
                    VibrationEffect.createWaveform(fallbackTimings, -1)
                }
            }.getOrNull()
            if (effect != null && dispatchEffect(vib, effect)) return
        }
        view.performHapticFeedback(fallbackViewConstant)
    }

    private fun hasPrimitive(vib: Vibrator, primitiveId: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            (primitiveId == VibrationEffect.Composition.PRIMITIVE_LOW_TICK ||
                primitiveId == VibrationEffect.Composition.PRIMITIVE_THUD ||
                primitiveId == VibrationEffect.Composition.PRIMITIVE_SPIN)
        ) {
            return false
        }
        return primitiveId in capabilitiesFor(vib).supportedPrimitives
    }

    fun cancel() {
        runCatching { vibrator?.cancel() }
    }

    /**
     * Playful ticket-dispenser flutter as the boarding pass launches onto the screen:
     * rapid paper-feed clicks culminating in a warm, bouncy landing thud.
     */
    fun playTicketDispense() {
        playPattern(
            fallbackViewConstant = HapticFeedbackConstants.CONTEXT_CLICK,
            fallbackTimings = longArrayOf(0L, 10L, 26L, 12L, 26L, 16L, 34L, 26L),
            fallbackAmplitudes = intArrayOf(0, 95, 0, 130, 0, 175, 0, 235),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            val light = if (hasPrimitive(vib, tick)) tick else click
            val punch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            ) {
                VibrationEffect.Composition.PRIMITIVE_THUD
            } else if (hasPrimitive(vib, click)) {
                click
            } else {
                tick
            }
            comp.addPrimitive(light, 0.46f)
            comp.addPrimitive(light, 0.62f, 24)
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else light, 0.78f, 26)
            comp.addPrimitive(punch, 0.94f, 34)
            comp.compose()
        }
    }

    /** Assertive crisp tactile grab when the user presses or grabs the boarding pass. */
    fun playTicketPickup() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 14L, 18L, 10L),
            fallbackAmplitudes = intArrayOf(0, 150, 0, 95),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            if (!hasPrimitive(vib, click) && !hasPrimitive(vib, tick)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.74f)
            if (hasPrimitive(vib, tick)) {
                comp.addPrimitive(tick, 0.48f, 18)
            }
            comp.compose()
        }
    }

    /**
     * Embossed holographic-foil micro-detent as the finger scrubs across the 3D ticket surface.
     */
    fun playTicketFoilScrub(intensity: Float = 0.55f) {
        val clamped = intensity.coerceIn(0.25f, 1f)
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 9L),
            fallbackAmplitudes = intArrayOf(0, (75 + clamped * 95f).toInt().coerceIn(70, 185)),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val p = when {
                clamped > 0.7f && hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK) ->
                    VibrationEffect.Composition.PRIMITIVE_TICK
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_LOW_TICK) ->
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK) ->
                    VibrationEffect.Composition.PRIMITIVE_TICK
                else -> return@playPattern null
            }
            VibrationEffect.startComposition()
                .addPrimitive(p, (0.42f + clamped * 0.36f).coerceIn(0.42f, 0.80f))
                .compose()
        }
    }

    /**
     * Playful spin-pop flourish when the user taps the ticket to make it perform a 3D spin & bounce.
     */
    fun playTicketSpinPop() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 14L, 22L, 22L, 30L, 14L),
            fallbackAmplitudes = intArrayOf(0, 130, 0, 235, 0, 145),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            if (hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.72f)
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, 0.62f)
            }
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.96f, 26)
            if (hasPrimitive(vib, tick)) {
                comp.addPrimitive(tick, 0.60f, 34)
            }
            comp.compose()
        }
    }

    /**
     * Directional step-change cadence: upbeat ascending pop going forward, soft descending step going back.
     */
    fun playStepTransition(forward: Boolean) {
        val fallbackConst = if (forward && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = if (forward) {
                longArrayOf(0L, 12L, 22L, 18L, 26L, 14L)
            } else {
                longArrayOf(0L, 14L, 22L, 10L)
            },
            fallbackAmplitudes = if (forward) {
                intArrayOf(0, 120, 0, 200, 0, 135)
            } else {
                intArrayOf(0, 145, 0, 85)
            },
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            if (forward) {
                comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, 0.56f)
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.88f, 22)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
                ) {
                    comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.58f, 26)
                }
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.68f)
                comp.addPrimitive(
                    if (hasPrimitive(vib, lowTick)) lowTick else tick,
                    0.46f,
                    22,
                )
            }
            comp.compose()
        }
    }

    /**
     * Playful, distinct tactile signatures for tapping each feature highlight row on Step 0.
     */
    fun playFeatureCardPop(index: Int) {
        val timings = when (index) {
            0 -> longArrayOf(0L, 12L, 18L, 18L)
            1 -> longArrayOf(0L, 10L, 16L, 10L, 16L, 16L)
            else -> longArrayOf(0L, 16L, 24L, 22L)
        }
        val amps = when (index) {
            0 -> intArrayOf(0, 135, 0, 210)
            1 -> intArrayOf(0, 110, 0, 145, 0, 200)
            else -> intArrayOf(0, 165, 0, 225)
        }
        playPattern(
            fallbackViewConstant = HapticFeedbackConstants.CONTEXT_CLICK,
            fallbackTimings = timings,
            fallbackAmplitudes = amps,
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            val t = if (hasPrimitive(vib, tick)) tick else click
            val c = if (hasPrimitive(vib, click)) click else tick
            when (index) {
                0 -> {
                    comp.addPrimitive(t, 0.62f)
                    comp.addPrimitive(c, 0.88f, 20)
                }
                1 -> {
                    comp.addPrimitive(t, 0.52f)
                    comp.addPrimitive(t, 0.68f, 18)
                    comp.addPrimitive(c, 0.88f, 18)
                }
                else -> {
                    comp.addPrimitive(c, 0.78f)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
                    ) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.82f, 26)
                    } else {
                        comp.addPrimitive(c, 0.92f, 26)
                    }
                }
            }
            comp.compose()
        }
    }

    /**
     * Lush resonant material-morph wave when switching Liquid Glass <-> Material Expressive.
     */
    fun playThemeMorph() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 14L, 20L, 24L, 28L, 22L, 30L, 12L),
            fallbackAmplitudes = intArrayOf(0, 125, 0, 235, 0, 190, 0, 110),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            if (hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.72f)
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, 0.64f)
            }
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.96f, 22)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            ) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.84f, 28)
            }
            comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, 0.56f, 34)
            comp.compose()
        }
    }

    /** Crisp sparkling double-pulse when changing route color palette. */
    fun playPaletteSpark() {
        playPattern(
            fallbackViewConstant = HapticFeedbackConstants.CONTEXT_CLICK,
            fallbackTimings = longArrayOf(0L, 11L, 18L, 18L),
            fallbackAmplitudes = intArrayOf(0, 130, 0, 215),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, 0.64f)
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.90f, 20)
            comp.compose()
        }
    }

    /**
     * Mechanical thermal-printer ratchet burst when printing a favorite line onto the ticket,
     * and a brisk two-beat zip-off when removing it.
     */
    fun playLineStamp(added: Boolean) {
        playPattern(
            fallbackViewConstant = HapticFeedbackConstants.CONTEXT_CLICK,
            fallbackTimings = if (added) {
                longArrayOf(0L, 10L, 16L, 18L, 22L, 20L)
            } else {
                longArrayOf(0L, 12L, 18L, 10L)
            },
            fallbackAmplitudes = if (added) {
                intArrayOf(0, 125, 0, 225, 0, 175)
            } else {
                intArrayOf(0, 140, 0, 85)
            },
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            if (added) {
                comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, 0.58f)
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.94f, 18)
                val tail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
                ) {
                    VibrationEffect.Composition.PRIMITIVE_THUD
                } else if (hasPrimitive(vib, lowTick)) {
                    lowTick
                } else {
                    if (hasPrimitive(vib, tick)) tick else click
                }
                comp.addPrimitive(tail, 0.74f, 24)
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.64f)
                comp.addPrimitive(if (hasPrimitive(vib, lowTick)) lowTick else tick, 0.44f, 18)
            }
            comp.compose()
        }
    }

    /**
     * Progressive validator charge-up pulse as the boarding pass approaches the slot:
     * escalates from light magnetic clicks into dense, weighted dual-impulse energy pulses.
     */
    fun playSlideDetent(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        val scale = (0.34f + clamped * 0.64f).coerceIn(0.34f, 0.98f)
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        val fallbackTimings = if (clamped >= 0.55f) {
            longArrayOf(0L, 10L + (clamped * 8f).toLong(), 14L, 12L + (clamped * 8f).toLong())
        } else {
            longArrayOf(0L, 9L + (clamped * 9f).toLong())
        }
        val amp = (82 + clamped * 168f).toInt().coerceIn(82, 250)
        val fallbackAmps = if (clamped >= 0.55f) {
            intArrayOf(0, (amp * 0.78f).toInt(), 0, amp)
        } else {
            intArrayOf(0, amp)
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = fallbackTimings,
            fallbackAmplitudes = fallbackAmps,
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val quickRise = VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click) && !hasPrimitive(vib, lowTick)) {
                return@playPattern null
            }
            val comp = VibrationEffect.startComposition()
            when {
                clamped >= 0.60f -> {
                    if (hasPrimitive(vib, quickRise)) {
                        comp.addPrimitive(quickRise, (scale * 0.78f).coerceIn(0.45f, 0.85f))
                    } else if (hasPrimitive(vib, lowTick)) {
                        comp.addPrimitive(lowTick, (scale * 0.82f).coerceIn(0.45f, 0.85f))
                    }
                    comp.addPrimitive(
                        if (hasPrimitive(vib, click)) click else tick,
                        scale,
                        16,
                    )
                }
                clamped >= 0.30f -> {
                    if (hasPrimitive(vib, lowTick)) {
                        comp.addPrimitive(lowTick, (scale * 0.70f).coerceIn(0.35f, 0.75f))
                        comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, scale, 14)
                    } else {
                        comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, scale)
                    }
                }
                else -> {
                    val p = if (hasPrimitive(vib, tick)) tick else if (hasPrimitive(vib, lowTick)) lowTick else click
                    comp.addPrimitive(p, scale)
                }
            }
            comp.compose()
        }
    }

    /**
     * Subtle magnetic armed pulse while the user holds the ticket inside the >=72% punch zone.
     */
    fun playArmedHeartbeat() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 12L),
            fallbackAmplitudes = intArrayOf(0, 125),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val p = when {
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_LOW_TICK) ->
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK) ->
                    VibrationEffect.Composition.PRIMITIVE_TICK
                else -> return@playPattern null
            }
            VibrationEffect.startComposition()
                .addPrimitive(p, 0.56f)
                .compose()
        }
    }

    /**
     * Taut rubber-band resistance creak when pulling the boarding pass away from the validator.
     * Gets noticeably heavier and grittier as [tension] climbs from 0 -> 1.
     */
    fun playResistanceCreak(tension: Float) {
        val t = tension.coerceIn(0f, 1f)
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        val amp = (110 + t * 135f).toInt().coerceIn(110, 245)
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 14L, 14L, 16L + (t * 10f).toLong()),
            fallbackAmplitudes = intArrayOf(0, (amp * 0.72f).toInt(), 0, amp),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            if (!hasPrimitive(vib, lowTick) && !hasPrimitive(vib, click) && !hasPrimitive(vib, tick)) {
                return@playPattern null
            }
            val comp = VibrationEffect.startComposition()
            val lead = when {
                hasPrimitive(vib, lowTick) -> lowTick
                hasPrimitive(vib, tick) -> tick
                else -> click
            }
            comp.addPrimitive(lead, (0.48f + t * 0.42f).coerceIn(0.48f, 0.90f))
            val stopper = when {
                hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    VibrationEffect.Composition.PRIMITIVE_THUD
                hasPrimitive(vib, lowTick) -> lowTick
                hasPrimitive(vib, click) -> click
                else -> tick
            }
            comp.addPrimitive(stopper, (0.55f + t * 0.45f).coerceIn(0.55f, 1.0f), 16)
            comp.compose()
        }
    }

    /**
     * Elastic spring-rebound thump when releasing a ticket pulled in the opposite direction.
     */
    fun playRubberSnapBack(tension: Float) {
        val t = tension.coerceIn(0.15f, 1f)
        playPattern(
            fallbackViewConstant = HapticFeedbackConstants.CONTEXT_CLICK,
            fallbackTimings = longArrayOf(0L, 18L, 26L, 14L, 24L, 10L),
            fallbackAmplitudes = intArrayOf(
                0,
                (145 + t * 95f).toInt().coerceIn(145, 240),
                0,
                (105 + t * 65f).toInt().coerceIn(105, 170),
                0,
                75,
            ),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, lowTick) && !hasPrimitive(vib, click)) {
                return@playPattern null
            }
            val comp = VibrationEffect.startComposition()
            if (hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, (0.58f + t * 0.34f).coerceIn(0.58f, 0.92f))
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, (0.62f + t * 0.30f).coerceIn(0.62f, 0.92f))
            }
            comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else lowTick, (0.48f + t * 0.24f).coerceIn(0.48f, 0.72f), 28)
            if (hasPrimitive(vib, lowTick)) {
                comp.addPrimitive(lowTick, 0.36f, 26)
            }
            comp.compose()
        }
    }

    /**
     * Unmistakable armed latch-click when the ticket reaches the 72% "RELEASE NOW" punch zone.
     */
    fun playThresholdLock() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 18L, 20L, 28L),
            fallbackAmplitudes = intArrayOf(0, 220, 0, 255),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            if (!hasPrimitive(vib, click) && !hasPrimitive(vib, tick)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.96f)
            val thud = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            ) {
                VibrationEffect.Composition.PRIMITIVE_THUD
            } else if (hasPrimitive(vib, click)) {
                click
            } else {
                tick
            }
            comp.addPrimitive(thud, 0.92f, 22)
            comp.compose()
        }
    }

    /** Playful elastic rubbery boing if released before reaching the stamp threshold. */
    fun playSnapBack() {
        playPattern(
            fallbackViewConstant = HapticFeedbackConstants.CLOCK_TICK,
            fallbackTimings = longArrayOf(0L, 14L, 24L, 12L, 22L, 9L),
            fallbackAmplitudes = intArrayOf(0, 155, 0, 105, 0, 68),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, lowTick)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            if (hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_FALL)) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.74f)
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else lowTick, 0.66f)
            }
            comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else lowTick, 0.48f, 26)
            if (hasPrimitive(vib, lowTick)) {
                comp.addPrimitive(lowTick, 0.34f, 24)
            }
            comp.compose()
        }
    }

    /**
     * Signature GTT obliteratrice mechanical punch + "Buon viaggio!" celebration cadence:
     * 1. Roller intake whirr (QUICK_RISE)
     * 2. Switch seat click
     * 3. Full-power resonant solenoid THUD punch
     * 4. Mechanical spring eject (QUICK_FALL)
     * 5. Upbeat celebratory twin-sparkle confirmation!
     */
    fun playValidatorStamp() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 18L, 20L, 16L, 28L, 48L, 42L, 18L, 52L, 16L, 38L, 28L),
            fallbackAmplitudes = intArrayOf(0, 155, 0, 210, 0, 255, 0, 185, 0, 165, 0, 245),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val hasClick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_CLICK)
            val hasTick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK)
            val hasLowTick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            val hasQuickRise = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)
            val hasQuickFall = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_FALL)
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)

            if (!hasClick && !hasTick) return@playPattern null
            val c = if (hasClick) VibrationEffect.Composition.PRIMITIVE_CLICK else VibrationEffect.Composition.PRIMITIVE_TICK
            val t = if (hasTick) VibrationEffect.Composition.PRIMITIVE_TICK else VibrationEffect.Composition.PRIMITIVE_CLICK

            val comp = VibrationEffect.startComposition()
            // 1. Motor intake whirr
            if (hasQuickRise) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.84f)
            } else {
                comp.addPrimitive(t, 0.72f)
            }
            // 2. Ticket seats at internal stop switch
            comp.addPrimitive(c, 0.92f, 24)
            // 3. HEAVY mechanical obliteratrice solenoid slam
            if (hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 32)
            } else {
                comp.addPrimitive(c, 1.0f, 32)
            }
            // 4. Mechanical spring eject recoil
            if (hasQuickFall) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.78f, 44)
            } else if (hasLowTick) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.72f, 44)
            } else {
                comp.addPrimitive(t, 0.68f, 44)
            }
            // 5. Upbeat "Buon viaggio!" twin celebration sparkle
            comp.addPrimitive(t, 0.76f, 58)
            comp.addPrimitive(c, 1.0f, 42)
            comp.compose()
        }
    }

    /**
     * Annoyed mechanical rattle when the user pokes or repeatedly teases the obliteratrice casing.
     * Escalates in grit and weight as [stressRatio] climbs toward breaking point.
     */
    fun playValidatorPoke(stressRatio: Float) {
        val s = stressRatio.coerceIn(0f, 1f)
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        val amp = (125 + s * 115f).toInt().coerceIn(125, 245)
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 14L, 18L, 16L + (s * 12f).toLong()),
            fallbackAmplitudes = intArrayOf(0, (amp * 0.75f).toInt(), 0, amp),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            if (!hasPrimitive(vib, lowTick) && !hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) {
                return@playPattern null
            }
            val comp = VibrationEffect.startComposition()
            val lead = when {
                hasPrimitive(vib, click) -> click
                hasPrimitive(vib, tick) -> tick
                else -> lowTick
            }
            comp.addPrimitive(lead, (0.55f + s * 0.35f).coerceIn(0.55f, 0.90f))
            val tail = when {
                s >= 0.55f && hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    VibrationEffect.Composition.PRIMITIVE_THUD
                hasPrimitive(vib, lowTick) -> lowTick
                else -> lead
            }
            comp.addPrimitive(tail, (0.62f + s * 0.38f).coerceIn(0.62f, 1.0f), 18)
            comp.compose()
        }
    }

    /**
     * Dramatic, unmistakable mechanical breakdown sequence when the user abuses the obliteratrice:
     * 1. Rapid gear-jam grinding stutter
     * 2. Double full-power solenoid misfire THUD
     * 3. Erratic electrical short-circuit crackle
     * 4. Dying power-down spring recoil groan
     */
    fun playValidatorBreakdown() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(
                0L, 18L, 14L, 22L, 14L, 28L, 18L,
                88L, 38L, 96L, 24L,
                22L, 18L, 26L, 22L, 18L, 28L, 16L, 38L, 48L, 52L,
            ),
            fallbackAmplitudes = intArrayOf(
                0, 210, 0, 240, 0, 255, 0,
                255, 0, 255, 0,
                220, 0, 195, 0, 240, 0, 155, 0, 120, 80,
            ),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val hasClick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_CLICK)
            val hasTick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK)
            val hasLowTick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            val hasQuickFall = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_FALL)
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            if (!hasClick && !hasTick && !hasLowTick && !hasThud) return@playPattern null

            val c = if (hasClick) VibrationEffect.Composition.PRIMITIVE_CLICK else VibrationEffect.Composition.PRIMITIVE_TICK
            val t = if (hasTick) VibrationEffect.Composition.PRIMITIVE_TICK else c
            val lt = if (hasLowTick) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else t
            val heavy = if (hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibrationEffect.Composition.PRIMITIVE_THUD
            } else {
                c
            }

            val comp = VibrationEffect.startComposition()
            // 1. Gear jam crunch stutter
            comp.addPrimitive(c, 0.85f)
            comp.addPrimitive(lt, 0.92f, 16)
            comp.addPrimitive(c, 1.0f, 16)
            // 2. Massive double solenoid failure slam
            comp.addPrimitive(heavy, 1.0f, 24)
            comp.addPrimitive(heavy, 1.0f, 52)
            // 3. Electrical short-circuit sparks & loose rattling screw
            comp.addPrimitive(t, 0.90f, 28)
            comp.addPrimitive(c, 0.96f, 18)
            comp.addPrimitive(t, 0.72f, 26)
            comp.addPrimitive(lt, 0.78f, 22)
            // 4. Power-down spring groan & settle clunk
            if (hasQuickFall) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.92f, 44)
            } else {
                comp.addPrimitive(heavy, 0.65f, 44)
            }
            comp.addPrimitive(lt, 0.42f, 64)
            comp.compose()
        }
    }

    /**
     * Botched mechanical punch when validating on an already-broken obliteratrice:
     * heavy crooked slam, brief spark sputter, dull dying thud.
     */
    fun playBrokenValidatorStamp() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 26L, 24L, 64L, 26L, 20L, 22L, 36L, 40L, 24L),
            fallbackAmplitudes = intArrayOf(0, 210, 0, 255, 0, 170, 0, 220, 0, 125),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val hasClick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_CLICK)
            val hasTick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK)
            val hasLowTick = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            val hasQuickFall = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_FALL)
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            if (!hasClick && !hasTick && !hasLowTick && !hasThud) return@playPattern null

            val c = if (hasClick) VibrationEffect.Composition.PRIMITIVE_CLICK else VibrationEffect.Composition.PRIMITIVE_TICK
            val t = if (hasTick) VibrationEffect.Composition.PRIMITIVE_TICK else c
            val lt = if (hasLowTick) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else t
            val heavy = if (hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibrationEffect.Composition.PRIMITIVE_THUD
            } else {
                c
            }

            val comp = VibrationEffect.startComposition()
            comp.addPrimitive(lt, 0.80f)
            comp.addPrimitive(heavy, 1.0f, 26)
            comp.addPrimitive(t, 0.68f, 34)
            comp.addPrimitive(c, 0.90f, 22)
            if (hasQuickFall) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.72f, 38)
            } else {
                comp.addPrimitive(lt, 0.56f, 38)
            }
            comp.compose()
        }
    }

    /**
     * Velvety machined-metal micro-ridge tick felt while gliding a finger slowly over the 3D card.
     */
    fun playEmbossedMicroRidge(intensity: Float = 0.45f) {
        val clamped = intensity.coerceIn(0.20f, 0.90f)
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 7L),
            fallbackAmplitudes = intArrayOf(0, (55 + clamped * 80f).toInt().coerceIn(55, 145)),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val p = when {
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_LOW_TICK) ->
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK) ->
                    VibrationEffect.Composition.PRIMITIVE_TICK
                else -> return@playPattern null
            }
            VibrationEffect.startComposition()
                .addPrimitive(p, (0.26f + clamped * 0.34f).coerceIn(0.26f, 0.62f))
                .compose()
        }
    }

    /**
     * Tactile cardstock perforation zip felt the instant the user's finger crosses the dashed tear line.
     */
    fun playPerforationZip() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 8L, 10L, 12L, 12L, 7L),
            fallbackAmplitudes = intArrayOf(0, 120, 0, 195, 0, 90),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            if (!hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, 0.56f)
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.78f, 10)
            comp.addPrimitive(if (hasPrimitive(vib, lowTick)) lowTick else tick, 0.40f, 12)
            comp.compose()
        }
    }

    /** True when the motor can play single fine touches: only then a vibration can follow a movement frame by frame. */
    val canFollowMotion: Boolean
        get() {
            val vib = vibrator ?: return false
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK) &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_CLICK)
        }

    /** The push that sets the pass turning. What follows is played by [playSpinTouch]. Only when [canFollowMotion]. */
    fun playSpinLaunch(strength: Float) = playTouch(
        VibrationEffect.Composition.PRIMITIVE_CLICK,
        0.4f + 0.5f * strength.coerceIn(0f, 1f),
    )

    /** One touch of a turning pass, scaled by the [strength] of its launch. Only when [canFollowMotion]. */
    fun playSpinTouch(touch: SpinTouch, strength: Float) {
        val force = strength.coerceIn(0f, 1f)
        when (touch) {
            is SpinTouch.Edge -> playTouch(VibrationEffect.Composition.PRIMITIVE_TICK, 0.25f + 0.5f * touch.speed)
            SpinTouch.Seat -> playTouch(VibrationEffect.Composition.PRIMITIVE_THUD, 0.4f + 0.4f * force)
            SpinTouch.Settle -> playTouch(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.2f + 0.15f * force)
        }
    }

    /** A single primitive; a missing thud becomes a click, a missing low tick a tick. */
    private fun playTouch(primitive: Int, scale: Float) = playPattern(
        fallbackViewConstant = HapticFeedbackConstants.CLOCK_TICK,
        fallbackTimings = longArrayOf(0L, 8L),
        fallbackAmplitudes = intArrayOf(0, (scale * 180f).toInt().coerceIn(1, 255)),
    ) { vib ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
        val played = when {
            hasPrimitive(vib, primitive) -> primitive
            primitive == VibrationEffect.Composition.PRIMITIVE_THUD -> VibrationEffect.Composition.PRIMITIVE_CLICK
            else -> VibrationEffect.Composition.PRIMITIVE_TICK
        }
        VibrationEffect.startComposition().addPrimitive(played, scale.coerceIn(0f, 1f)).compose()
    }

    /**
     * Weighted flywheel barrel-spin using Android 12+ PRIMITIVE_SPIN followed by decelerating
     * bearing micro-ticks as the 3D card settles back flat.
     */
    fun playFlywheelSpin() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 14L, 18L, 22L, 34L, 14L, 48L, 10L, 62L, 7L),
            fallbackAmplitudes = intArrayOf(0, 175, 0, 220, 0, 145, 0, 100, 0, 62),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            if (!hasPrimitive(vib, click) && !hasPrimitive(vib, tick)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.86f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_SPIN)
            ) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 0.90f, 16)
            } else if (hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.76f, 16)
            }
            val coast = if (hasPrimitive(vib, tick)) tick else click
            val settle = if (hasPrimitive(vib, lowTick)) lowTick else coast
            comp.addPrimitive(coast, 0.56f, 44)
            comp.addPrimitive(settle, 0.40f, 54)
            comp.addPrimitive(settle, 0.24f, 64)
            comp.compose()
        }
    }

    /**
     * Weighted magnetic 180° card flip: lift -> 90° mid-air snap -> deep magnetic seating thud.
     */
    fun playMagneticFlip() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 12L, 42L, 16L, 68L, 34L, 36L, 9L),
            fallbackAmplitudes = intArrayOf(0, 115, 0, 200, 0, 245, 0, 82),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            if (!hasPrimitive(vib, click) && !hasPrimitive(vib, tick)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            if (hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE)) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.62f)
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, tick)) tick else click, 0.56f)
            }
            comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.88f, 46)
            if (hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.96f, 70)
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.94f, 70)
            }
            comp.addPrimitive(if (hasPrimitive(vib, lowTick)) lowTick else tick, 0.34f, 38)
            comp.compose()
        }
    }

    /**
     * Deep continuous resonant swell (Android 11+ PRIMITIVE_SLOW_RISE) when pressing and holding
     * the 3D card to charge up a super-spin.
     */
    fun playHoldChargeBloom() {
        playPattern(
            fallbackViewConstant = HapticFeedbackConstants.LONG_PRESS,
            fallbackTimings = longArrayOf(0L, 18L, 28L, 22L, 24L, 28L, 20L, 34L),
            fallbackAmplitudes = intArrayOf(0, 70, 0, 110, 0, 165, 0, 215),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val hasSlowRise = hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_SLOW_RISE)
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            if (!hasSlowRise && !hasPrimitive(vib, tick) && !hasPrimitive(vib, click)) return@playPattern null
            val comp = VibrationEffect.startComposition()
            if (hasSlowRise) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.84f)
            } else {
                val p = if (hasPrimitive(vib, tick)) tick else click
                comp.addPrimitive(p, 0.42f)
                comp.addPrimitive(p, 0.64f, 55)
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else p, 0.84f, 50)
            }
            if (hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.72f, 40)
            } else if (hasPrimitive(vib, click)) {
                comp.addPrimitive(click, 0.72f, 40)
            }
            comp.compose()
        }
    }

    /**
     * Juicy high-inertia double-spin release after a charged press-and-hold on the 3D card.
     */
    fun playHoldSuperRelease() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 36L, 18L, 26L, 26L, 18L, 36L, 14L, 46L, 10L, 58L, 7L),
            fallbackAmplitudes = intArrayOf(0, 255, 0, 230, 0, 185, 0, 140, 0, 98, 0, 62),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            val hasSpin = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_SPIN)
            if (!hasPrimitive(vib, click) && !hasPrimitive(vib, tick) && !hasThud) return@playPattern null
            val comp = VibrationEffect.startComposition()
            if (hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 1.0f)
            }
            if (hasSpin && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 1.0f, 18)
            } else {
                comp.addPrimitive(if (hasPrimitive(vib, click)) click else tick, 0.92f, 18)
            }
            if (hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_FALL)) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.78f, 44)
            }
            val sparkle = if (hasPrimitive(vib, tick)) tick else click
            val settle = if (hasPrimitive(vib, lowTick)) lowTick else sparkle
            comp.addPrimitive(sparkle, 0.62f, 42)
            comp.addPrimitive(settle, 0.42f, 52)
            comp.addPrimitive(settle, 0.26f, 64)
            comp.compose()
        }
    }

    /**
     * Tactile recreation of the iconic Turin 2800 historic tram brass foot-bell ("din-din"):
     * two crisp metallic strikes with shimmering high-frequency overtone decay.
     */
    fun playTurinTramBell() {
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        playPattern(
            fallbackViewConstant = fallbackConst,
            fallbackTimings = longArrayOf(0L, 14L, 12L, 16L, 22L, 9L, 138L, 16L, 12L, 18L, 20L, 10L, 26L, 8L, 32L, 6L),
            fallbackAmplitudes = intArrayOf(0, 225, 0, 145, 0, 78, 0, 250, 0, 160, 0, 105, 0, 70, 0, 44),
        ) { vib ->
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@playPattern null
            val click = VibrationEffect.Composition.PRIMITIVE_CLICK
            val tick = VibrationEffect.Composition.PRIMITIVE_TICK
            val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            val hasThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                hasPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD)
            if (!hasPrimitive(vib, click) && !hasPrimitive(vib, tick)) return@playPattern null
            val c = if (hasPrimitive(vib, click)) click else tick
            val t = if (hasPrimitive(vib, tick)) tick else click
            val lt = if (hasPrimitive(vib, lowTick)) lowTick else t

            val comp = VibrationEffect.startComposition()
            // First brass strike ("DIN-")
            comp.addPrimitive(c, 0.90f)
            if (hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.46f, 10)
            }
            comp.addPrimitive(t, 0.36f, 20)
            comp.addPrimitive(lt, 0.20f, 26)
            // Second resonant brass strike ("-DIN!")
            comp.addPrimitive(c, 1.0f, 142)
            if (hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.56f, 10)
            }
            comp.addPrimitive(t, 0.44f, 20)
            comp.addPrimitive(t, 0.28f, 26)
            comp.addPrimitive(lt, 0.16f, 34)
            comp.compose()
        }
    }

    private companion object {
        private val capabilityCacheLock = Any()
        private val capabilityCache = WeakHashMap<Vibrator, VibratorCapabilities>()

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
    }
}

@Composable
internal fun rememberOnboardingHaptics(): OnboardingHaptics {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    val haptics = remember(context, view) { OnboardingHaptics(context, view) }
    DisposableEffect(haptics) {
        onDispose { haptics.cancel() }
    }
    return haptics
}
