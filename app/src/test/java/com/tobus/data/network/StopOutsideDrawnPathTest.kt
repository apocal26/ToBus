package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsMatching
import com.tobus.data.arrivals.GttStopArrivalsReconciler
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.ui.state.AlertNotificationsCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Real case (GTFS of 24/12/2026): stop 1659 is served only by the line 12 runs to Porta Nuova (direction 1) that take
 * a variant. The drawn path misses it, the app fell back to direction 0 and showed as live a bus going to Mirafiori.
 */
class StopOutsideDrawnPathTest {
    private val nowMillis = 1_798_193_400_000L
    private val nowSec = nowMillis / 1000L
    private val run = "28681483U"

    /** As the search opens it: direction 0 stands for "unknown". */
    private val stop1659 = TransitStop("734", "1659", "Fermata 1659", 45.03787, 7.63731, directionId = 0)

    private fun pattern(directionId: Int, name: String, vararg stops: Triple<String, Double, Double>) = RoutePattern(
        id = "12:$directionId",
        name = name,
        directionId = directionId,
        segments = listOf(stops.map { GeoPoint(it.second, it.third) }),
        stops = stops.mapIndexed { i, (code, lat, lon) -> TransitStop("id$code", code, code, lat, lon, directionId, i) },
    )

    private val patterns = listOf(
        pattern(
            0, "Mirafiori Nord",
            Triple("322", 45.04888, 7.64975), Triple("320", 45.04739, 7.64749), Triple("318", 45.04602, 7.64529),
            Triple("1664", 45.04233, 7.63997), Triple("1662", 45.04, 7.6396), Triple("3430", 45.03593, 7.63833),
            Triple("3432", 45.03345, 7.63615), Triple("3434", 45.03542, 7.6328), Triple("3436", 45.03628, 7.6305),
        ),
        pattern(
            1, "Porta Nuova",
            Triple("3435", 45.03622, 7.63028), Triple("3433", 45.03528, 7.63283), Triple("3431", 45.03331, 7.63613),
            Triple("3429", 45.03552, 7.63831), Triple("1661", 45.03911, 7.63964), Triple("1663", 45.04199, 7.64014),
            Triple("315", 45.0437, 7.64144), Triple("317", 45.04598, 7.64552),
        ),
    )

    private val busToMirafiori = BusVehicle(
        entityId = "e3301", vehicleId = "3301", label = "3301", lineCode = "12", rawRouteId = "12U", tripId = null,
        latitude = 45.0442, longitude = 7.64263, bearing = 225f, speedKmh = 20f, directionId = null,
        timestampSeconds = nowSec - 20L, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO,
        fetchedAtMillis = nowMillis,
    )

    private fun arrival(tripId: String?, line: String = "12", minutes: Int = 25, live: Boolean = false) = StopArrival(
        lineCode = line, headsign = "Linea $line", arrivalEpochSeconds = nowSec + minutes * 60, isRealtime = live,
        tripId = tripId, sourceLabel = "MATO",
    )

    private fun shown(
        directionId: Int,
        isProven: Boolean,
        vararg arrivals: StopArrival,
    ) = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
        stop = stop1659.copy(directionId = directionId),
        preferredLine = "12",
        liveVehicles = listOf(busToMirafiori),
        allLivePool = listOf(busToMirafiori),
        routePatterns = patterns,
        rawArrivals = arrivals.toList(),
        nowMillis = nowMillis,
        isStopDirectionProven = isProven,
    )

    private fun liveVehiclesShown(directionId: Int) =
        shown(directionId, isProven = true, arrival("gtt:$run")).filter { it.isRealtime }.map { it.vehicleId }

    @Test
    fun `the runs tell the direction the path cannot`() {
        assertNull(GttStopArrivalsMatching.resolveStopDirectionOnLinePatterns(stop1659, patterns))
        val direction = GttStopArrivalsMatching.directionOfRunsAtStop("12", listOf(arrival("gtt:$run")), mapOf(run to 1))
        assertEquals(1, direction)
        assertEquals("with the old fallback the wrong bus is shown", listOf("3301"), liveVehiclesShown(0))
        assertEquals("a bus going the other way is not an arrival", emptyList<String>(), liveVehiclesShown(direction!!))
    }

    @Test
    fun `a line that does not call here today shows no vehicle`() {
        assertEquals("with the old fallback the passing bus is shown", 1, shown(0, isProven = true).size)
        assertEquals(emptyList<StopArrival>(), shown(0, isProven = false))
    }

    @Test
    fun `the rows of the board stay when the direction is unknown`() {
        // The palina is live and says 4 minutes: no rule based on a guessed path may remove it
        val board = arrayOf(arrival(null, minutes = 4, live = true), arrival(null, minutes = 30))
        assertEquals(listOf(4, 30), shown(0, isProven = false, *board).map { it.minutesUntil(nowMillis) })
    }

    @Test
    fun `no direction is guessed without proof`() {
        val directions = mapOf(run to 1, "back" to 0)
        fun direction(vararg arrivals: StopArrival) =
            GttStopArrivalsMatching.directionOfRunsAtStop("12", arrivals.toList(), directions)

        assertNull("run without id", direction(arrival(null)))
        assertNull("run missing from the timetable", direction(arrival("gtt:unknown")))
        assertNull("runs both ways", direction(arrival(run), arrival("back")))
        assertNull("run of another line", direction(arrival(run, line = "58")))
    }

    private fun departure(tripId: String, headsign: String?) =
        ScheduledStopDeparture(nowSec, hourOfDay = 11, minuteOfHour = 0, headsign = headsign, tripId = tripId)

    private fun alertDirection(runsDirection: Int?, stop: TransitStop = stop1659) =
        AlertNotificationsCoordinator.resolveDirectionForStopOnLine(
            patterns, stop, headsign = "PORTA NUOVA", isCurrentlySelectedLine = true, runsDirection = runsDirection,
        ).first

    @Test
    fun `an alert follows the runs that call at the stop`() {
        assertEquals(1, alertDirection(runsDirection = 1))
    }

    @Test
    fun `an alert does not take the direction of the pole across the street`() {
        // 60 m from pole 317 (direction 1), 25 m from 318 (direction 0): the old rule took the nearest
        val facing = TransitStop("x", "9999", "Di fronte", 45.0462, 7.6455, directionId = 1)
        assertEquals(1, alertDirection(runsDirection = 1, stop = facing))
    }

    @Test
    fun `an alert at a stop of the drawn path keeps its direction`() {
        val onPath = TransitStop("id317", "317", "317", 45.04598, 7.64552, directionId = 0)
        assertEquals(1, alertDirection(runsDirection = null, stop = onPath))
    }

    /**
     * Real case of 29/12/2026, line 67 at Genova (3504): the drawn paths call there only towards Moncalieri, but 20 runs
     * go to Piazza Arbarello. The bell of those runs started an alert for the buses to Moncalieri.
     */
    @Test
    fun `an alert follows the runs tapped even where only the other direction is drawn`() {
        val runs = listOf(
            departure("m", "MONCALIERI, BORGATA NASI - VIA NEGRI"),
            departure("a", "CITTADELLA, PIAZZA ARBARELLO"),
            departure("z", "LIMITATO, PIAZZA ZARA"),
        )
        val tapped = GttStopArrivalsMatching.directionOfScheduledRuns(
            runs, headsign = "Cittadella, Piazza Arbarello", tripDirections = mapOf("m" to 0, "a" to 1, "z" to 1),
        )
        assertEquals(1, tapped)
        val genova = TransitStop("2727", "3504", "GENOVA", 45.03, 7.66, directionId = 0)
        val drawnOneWay = listOf(patterns[0].copy(stops = patterns[0].stops + genova), patterns[1])
        val (direction, terminus) = AlertNotificationsCoordinator.resolveDirectionForStopOnLine(
            drawnOneWay, genova, "Cittadella, Piazza Arbarello", isCurrentlySelectedLine = true, runsDirection = tapped,
        )
        assertEquals(1, direction)
        assertEquals("Cittadella, Piazza Arbarello", terminus)
    }

    @Test
    fun `scheduled runs both ways are told apart by the headsign`() {
        val runs = listOf(departure("1U", "PORTA NUOVA"), departure("2U", "MIRAFIORI"))
        val directions = mapOf("1U" to 1, "2U" to 0)
        assertEquals(1, GttStopArrivalsMatching.directionOfScheduledRuns(runs, "Porta Nuova", directions))
        assertNull(GttStopArrivalsMatching.directionOfScheduledRuns(runs, "Altro", directions))
        assertNull(GttStopArrivalsMatching.directionOfScheduledRuns(runs, null, directions))
        assertEquals(1, GttStopArrivalsMatching.directionOfScheduledRuns(runs.take(1), "Altro", directions))
    }

    private fun savedAlert(directionId: Int, terminus: String?, stopId: String = "734", code: String = "1659") =
        StopArrivalAlertRule(
            id = "a", lineCode = "12", stopId = stopId, stopCode = code, stopName = code, directionId = directionId,
            terminusName = terminus, lat = 45.03787, lon = 7.63731,
        )

    @Test
    fun `an alert saved with the wrong direction is corrected with its terminus`() {
        val wrongTerminus = patterns[0].terminusName()
        val fixed = AlertNotificationsCoordinator.withDirection(savedAlert(0, wrongTerminus), patterns, runsDirection = 1)
        assertEquals(1, fixed.directionId)
        assertEquals(patterns[1].terminusName(), fixed.terminusName)
        // The headsign of an arrival was right already
        val fromArrival = AlertNotificationsCoordinator.withDirection(savedAlert(0, "Porta Nuova"), patterns, 1)
        assertEquals("Porta Nuova", fromArrival.terminusName)
    }

    @Test
    fun `a saved alert follows the only path that calls at its stop`() {
        val saved = savedAlert(0, null, stopId = "id317", code = "317")
        assertEquals(1, AlertNotificationsCoordinator.withDirection(saved, patterns, runsDirection = null).directionId)
    }

    @Test
    fun `a saved alert stays as it is where both directions call or nothing is known`() {
        val bothWays = patterns.map { it.copy(stops = it.stops + TransitStop("t", "77", "Cap", 45.05, 7.65, it.directionId)) }
        val chosen = savedAlert(0, "X", stopId = "t", code = "77")
        assertEquals(chosen, AlertNotificationsCoordinator.withDirection(chosen, bothWays, runsDirection = null))
        val unknown = savedAlert(0, "X")
        assertEquals(unknown, AlertNotificationsCoordinator.withDirection(unknown, patterns, runsDirection = null))
    }

    /**
     * Real case of 25/12/2026: at Christmas line 67 calls at Ada Negri (3303) only towards direction 1, but on weekdays
     * 38 runs call there in direction 0. Judged by today's path, a right Mon-Fri alert was turned round.
     */
    @Test
    fun `a direction served on other days is not wrong`() {
        val adaNegri = TransitStop("2520", "3303", "Fermata 3303 - ADA NEGRI CAP", 45.05, 7.65, 0)
        val wholeTimetable = mapOf(0 to listOf(stop1659, adaNegri), 1 to listOf(adaNegri))
        val weekdays = savedAlert(0, "Ada Negri", stopId = "2520", code = "3303")
        val christmasPaths = listOf(patterns[0], patterns[1].copy(stops = patterns[1].stops + adaNegri))
        // Today's paths alone would turn it round
        assertEquals(1, AlertNotificationsCoordinator.withDirection(weekdays, christmasPaths, null).directionId)
        assertEquals(true, AlertNotificationsCoordinator.isDirectionServed(weekdays, wholeTimetable))
        // The guess of v1.1.0 is still found: no run ever calls at 1659 in direction 1
        assertEquals(false, AlertNotificationsCoordinator.isDirectionServed(savedAlert(1, null), wholeTimetable))
        assertEquals(false, AlertNotificationsCoordinator.isDirectionServed(weekdays, emptyMap()))
    }

    @Test
    fun `the days of a weekday alert skip the weekend`() {
        val christmasFriday = 1_798_193_400_000L // 25/12/2026
        assertEquals(listOf(0, 3, 4, 5, 6, 7), ArrivalScheduleCalculator.nextDayOffsets(setOf(1, 2, 3, 4, 5), christmasFriday))
        assertEquals(listOf(2), ArrivalScheduleCalculator.nextDayOffsets(setOf(7), christmasFriday))
    }
}
