package com.tobus.ui.components

import com.tobus.ui.linepicker.shouldDismissLinePickerSheet
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinePickerDismissPhysicsTest {

    private val dismissDist = 336f      // ~112dp @ 3x
    private val dismissVel = 2160f      // ~720dp/s @ 3x
    private val minFlickDist = 42f      // ~14dp @ 3x
    private val cancelUpVel = 780f      // ~260dp/s @ 3x

    @Test
    fun fastDownwardFlick_dismissesEvenBeforeFullDistance() {
        assertTrue(
            shouldDismissLinePickerSheet(
                currentOffsetPx = 90f,
                velocityYPxPerSec = 2600f,
                dismissDistancePx = dismissDist,
                dismissVelocityPxPerSec = dismissVel,
                minFlickDistancePx = minFlickDist,
                cancelUpwardVelocityPxPerSec = cancelUpVel,
            ),
        )
    }

    @Test
    fun slowReleasePastDistance_dismisses_unlessFlickedBackUpward() {
        assertTrue(
            shouldDismissLinePickerSheet(
                currentOffsetPx = 360f,
                velocityYPxPerSec = 40f,
                dismissDistancePx = dismissDist,
                dismissVelocityPxPerSec = dismissVel,
                minFlickDistancePx = minFlickDist,
                cancelUpwardVelocityPxPerSec = cancelUpVel,
            ),
        )
        assertFalse(
            "Actively flicking upward must cancel dismiss even past threshold",
            shouldDismissLinePickerSheet(
                currentOffsetPx = 360f,
                velocityYPxPerSec = -1100f,
                dismissDistancePx = dismissDist,
                dismissVelocityPxPerSec = dismissVel,
                minFlickDistancePx = minFlickDist,
                cancelUpwardVelocityPxPerSec = cancelUpVel,
            ),
        )
    }

    @Test
    fun tinyAccidentalJitterOrUpwardStretch_neverDismisses() {
        assertFalse(
            shouldDismissLinePickerSheet(
                currentOffsetPx = -20f,
                velocityYPxPerSec = 3000f,
                dismissDistancePx = dismissDist,
                dismissVelocityPxPerSec = dismissVel,
                minFlickDistancePx = minFlickDist,
                cancelUpwardVelocityPxPerSec = cancelUpVel,
            ),
        )
        assertFalse(
            shouldDismissLinePickerSheet(
                currentOffsetPx = 12f,
                velocityYPxPerSec = 2500f,
                dismissDistancePx = dismissDist,
                dismissVelocityPxPerSec = dismissVel,
                minFlickDistancePx = minFlickDist,
                cancelUpwardVelocityPxPerSec = cancelUpVel,
            ),
        )
        assertFalse(
            shouldDismissLinePickerSheet(
                currentOffsetPx = 180f,
                velocityYPxPerSec = 100f,
                dismissDistancePx = dismissDist,
                dismissVelocityPxPerSec = dismissVel,
                minFlickDistancePx = minFlickDist,
                cancelUpwardVelocityPxPerSec = cancelUpVel,
            ),
        )
    }
}
