package com.tobus.ui.onboarding

import android.app.Activity
import android.content.Context
import android.os.Vibrator
import android.view.View
import com.tobus.ui.foundation.runTapWithHaptic
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnboardingHapticsTest {

    /**
     * Android log of 25/12/2026: at every step of the introduction its own effect was "cancelled_superseded" after 0-1 ms
     * by the soft tick meant for mute buttons.
     */
    @Test
    fun `the soft tick of mute buttons does not cut the effects of the introduction`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = View(activity)
        val vibrator = shadowOf(activity.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
        val haptics = OnboardingHaptics(activity, view)

        runTapWithHaptic(view) {}
        val softTick = vibrator.pattern.copyOf()
        haptics.playThemeMorph()
        val themeMorph = vibrator.pattern.copyOf()
        assertFalse("the two effects must differ for this test to mean anything", softTick.contentEquals(themeMorph))

        runTapWithHaptic(view) { haptics.playThemeMorph() }
        assertArrayEquals("last effect asked to the phone", themeMorph, vibrator.pattern)
    }
}
