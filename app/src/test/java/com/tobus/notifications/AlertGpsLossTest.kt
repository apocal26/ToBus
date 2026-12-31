package com.tobus.notifications

import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A vehicle that goes silent at 380-650 m was assumed to have passed, and the alert ended without a word.
 * Real feed, 24/12/2026: of 19 signal gaps of 110 s or more, 14 vehicles had moved less than 380 m.
 */
class AlertGpsLossTest {
    private val nowMillis = 1_798_126_860_000L

    private fun track(meters: Double, windowEnd: Long = nowMillis + 600_000L, manual: Boolean = false, eta: Long = 100L) = ActiveLiveTrackState(
        ruleId = "r", windowInstanceKey = "w", lockedVehicleId = "1", vehicleLabel = "1",
        initialRemainingMeters = 2_000.0, maxProgressPermille = 500, hasAlertedOnce = true,
        lastSeenAtMillis = nowMillis - 111_000L, lastRemainingMeters = meters, lastEtaSeconds = eta,
        lastIntermediateStops = 1, isManualTest = manual, windowEndEpochMillis = windowEnd,
    )

    @Test
    fun alertKeepsSearchingWhenTheBusHadNotReachedTheStop() {
        for (meters in listOf(381.0, 500.0, 650.0, 1_500.0)) {
            assertTrue("$meters m", StopArrivalAlertEngine.canSearchAgainAfterGpsLoss(track(meters), nowMillis))
        }
    }

    @Test
    fun alertEndsWithItsWindowOrAfterAManualTest() {
        assertFalse(StopArrivalAlertEngine.canSearchAgainAfterGpsLoss(track(500.0, windowEnd = nowMillis), nowMillis))
        assertFalse(StopArrivalAlertEngine.canSearchAgainAfterGpsLoss(track(500.0, manual = true), nowMillis))
    }

    @Test
    fun arrivingNoticeWaitsForTheLastLiveEstimate() {
        val threshold = ArrivalScheduleCalculator.ARRIVAL_THRESHOLD_SECONDS
        // 380 m and two stops to go: 35 s of silence are not enough to say it is arriving
        assertEquals((94L - threshold) * 1_000L, StopArrivalAlertEngine.missingGpsGraceMs(track(380.0, eta = 94L)))
        // Close to the stop nothing changes, and a vehicle stuck in traffic never waits longer than elsewhere
        assertEquals(35_000L, StopArrivalAlertEngine.missingGpsGraceMs(track(150.0, eta = 40L)))
        assertEquals(110_000L, StopArrivalAlertEngine.missingGpsGraceMs(track(350.0, eta = 400L)))
        assertEquals(110_000L, StopArrivalAlertEngine.missingGpsGraceMs(track(500.0, eta = 60L)))
    }
}
