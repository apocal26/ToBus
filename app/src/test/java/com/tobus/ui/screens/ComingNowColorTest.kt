package com.tobus.ui.screens

import com.tobus.data.model.transit.StopArrival
import com.tobus.ui.stopcard.isComingNowLive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Green minutes on a stop card mean "live and about to arrive". An estimate was green as well below two minutes. */
class ComingNowColorTest {
    private val now = 1_798_675_200_000L

    private fun arrival(minutes: Int, isRealtime: Boolean) = StopArrival(
        lineCode = "18",
        headsign = "Regio Parco, Piazza Sofia",
        arrivalEpochSeconds = now / 1000L + minutes * 60L,
        isRealtime = isRealtime,
    )

    @Test
    fun `a live vehicle two minutes away is coming now`() {
        assertTrue(isComingNowLive(arrival(2, isRealtime = true), now))
        assertFalse(isComingNowLive(arrival(3, isRealtime = true), now))
    }

    @Test
    fun `an estimate never takes the colour of live data`() {
        for (minutes in 0..3) assertFalse(isComingNowLive(arrival(minutes, isRealtime = false), now))
    }
}
