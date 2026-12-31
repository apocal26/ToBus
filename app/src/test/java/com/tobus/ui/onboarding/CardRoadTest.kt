package com.tobus.ui.onboarding

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The road of the first-run card, frame by frame: seen on a phone on 31/12/2026, a line taken away drove through the others. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CardRoadTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var road: CardRoad
    private val roadLength = 215f

    private fun open() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { road = CardRoad(rememberCoroutineScope()) }
        composeRule.mainClock.advanceTimeByFrame()
    }

    /** Shows [codes] and follows the road for [millis]: wherever they can be seen, two vehicles never touch. */
    private fun show(vararg codes: String, millis: Long = 3_000) {
        composeRule.runOnIdle { road.show(codes.toList(), roadLength, isReducedMotion = false) }
        repeat((millis / 16).toInt()) { frame ->
            composeRule.mainClock.advanceTimeByFrame()
            val seen = road.vehicles.map { it.code to (it.wheels.value - it.length..it.wheels.value) }
                .filter { (_, place) -> place.endInclusive > 0f && place.start < roadLength }
                .sortedBy { (_, place) -> place.start }
            seen.zipWithNext { (behind, a), (ahead, b) ->
                assertTrue("${codes.toList()}, frame $frame: $behind and $ahead touch, $a $b", a.endInclusive <= b.start)
            }
        }
    }

    private fun assertOnTheRoad(vararg codes: String) =
        assertEquals(codes.toList(), road.vehicles.sortedByDescending { it.wheels.value }.map { it.code })

    @Test
    fun `the last line taken away backs out and the one before comes back`() {
        open()
        show("9")
        show("9", "12")
        show("12", "11")
        assertOnTheRoad("12", "11")
        show("9", "12")
        assertOnTheRoad("9", "12")
    }

    @Test
    fun `the line in front taken away goes on, then the one before it comes back`() {
        open()
        show("12", "11")
        show("9", "11")
        assertOnTheRoad("9", "11")
        show("11")
        show()
        assertOnTheRoad()
    }

    @Test
    fun `a line taken away and chosen again goes to the end of the queue`() {
        open()
        show("12", "11")
        show("9", "11", millis = 300)
        show("11", "12")
        assertOnTheRoad("11", "12")
    }

    @Test
    fun `the same line tapped again and again never runs into the others`() {
        open()
        show("9", "12")
        for (pause in listOf(120L, 250L, 400L, 650L)) {
            show("12", "11", millis = pause)
            show("9", "12", millis = pause)
        }
        show("9", "12")
        assertOnTheRoad("9", "12")
    }
}
