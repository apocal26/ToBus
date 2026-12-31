package com.tobus

import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.timetable.GtfsStaticStopTimetableExtractor
import com.tobus.ui.timetable.buildTimetableHourGroups
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StopLineTimetableTest {

    private val romeTz: TimeZone = TimeZone.getTimeZone("Europe/Rome")

    private fun romeEpochMillis(year: Int, monthOneBased: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(romeTz).apply {
            set(year, monthOneBased - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun createSyntheticGtfsZip(files: Map<String, String>): File {
        val tempZip = File.createTempFile("tobus_timetable_test_", ".zip")
        tempZip.deleteOnExit()
        ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
            files.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }
        return tempZip
    }

    @Test
    fun extractsTodayAndTomorrowTimetableRespectingCalendarPickupTypeAndStopCode() {
        val zip = createSyntheticGtfsZip(
            mapOf(
                "stops.txt" to """
                    stop_id,stop_code,stop_name,stop_lat,stop_lon
                    S_317,317,SANTA RITA,45.0410,7.6380
                    S_999,999,ALTRA FERMATA,45.0500,7.6500
                """.trimIndent(),
                "routes.txt" to """
                    route_id,route_short_name,route_long_name
                    R12,12,ALLAMANO - REPETTI
                    R5,5,ORBASSANO - PIAZZA ARBARELLO
                """.trimIndent(),
                "calendar.txt" to """
                    service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date
                    FER,1,1,1,1,1,0,0,20261201,20261231
                    SAB,0,0,0,0,0,1,0,20261201,20261231
                """.trimIndent(),
                "trips.txt" to """
                    route_id,service_id,trip_id,trip_headsign
                    R12,FER,T_FRI_1,ALLAMANO
                    R12,FER,T_FRI_2,ALLAMANO
                    R12,FER,T_FRI_DROPOFF,ALLAMANO
                    R12,FER,T_FRI_LATE,ALLAMANO
                    R12,SAB,T_SAT_1,REPETTI
                    R5,FER,T_L5,ORBASSANO
                """.trimIndent(),
                "stop_times.txt" to """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type
                    T_FRI_1,08:15:00,08:15:00,S_317,4,0
                    T_FRI_2,14:31:00,14:31:00,S_317,4,0
                    T_FRI_DROPOFF,14:45:00,14:45:00,S_317,22,1
                    T_FRI_LATE,24:15:00,24:15:00,S_317,4,0
                    T_SAT_1,09:05:00,09:05:00,S_317,4,0
                    T_L5,14:20:00,14:20:00,S_317,3,0
                    T_FRI_1,08:25:00,08:25:00,S_999,5,0
                """.trimIndent(),
            ),
        )

        // Friday 2026-12-04 12:00 Europe/Rome; stop identified via palina stopCode "317"
        val fridayNoon = romeEpochMillis(2026, 12, 4, 12, 0)
        val stop = TransitStop(
            stopId = "gtt:317",
            stopCode = "317",
            name = "SANTA RITA",
            lat = 45.0410,
            lon = 7.6380,
            directionId = 0,
        )

        val today = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = stop,
            lineCode = "12",
            dayOffset = 0,
            nowMillis = fridayNoon,
        )
        assertTrue(today.sourceAvailable)
        assertFalse(today.isCalendarExpired)
        assertEquals(20261204, today.dateYyyymmdd)
        assertEquals(listOf("08:15", "14:31", "00:15"), today.departures.map { it.clockTime })
        assertFalse(today.departures[0].isPostMidnight)
        assertTrue(today.departures[2].isPostMidnight)
        assertEquals("ALLAMANO", today.primaryHeadsign)

        // Hour grouping hides 08:15 when includePast = false at 12:00, and reveals it when includePast = true
        val upcomingGroups = buildTimetableHourGroups(
            departures = today.departures,
            isToday = true,
            nowSec = fridayNoon / 1000L,
            includePast = false,
            nextUpcomingEpochSec = today.departures[1].epochSeconds,
        )
        assertEquals(listOf(14, 0), upcomingGroups.map { it.hourOfDay })
        assertTrue(upcomingGroups[0].isNextActiveHour)
        assertTrue(upcomingGroups[1].isPostMidnight)

        val allGroups = buildTimetableHourGroups(
            departures = today.departures,
            isToday = true,
            nowSec = fridayNoon / 1000L,
            includePast = true,
            nextUpcomingEpochSec = today.departures[1].epochSeconds,
        )
        assertEquals(listOf(8, 14, 0), allGroups.map { it.hourOfDay })

        // Tomorrow (Saturday 2026-12-05) picks SAB service cleanly
        val tomorrow = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = stop,
            lineCode = "12",
            dayOffset = 1,
            nowMillis = fridayNoon,
        )
        assertEquals(20261205, tomorrow.dateYyyymmdd)
        assertEquals(listOf("09:05"), tomorrow.departures.map { it.clockTime })
        assertEquals("REPETTI", tomorrow.primaryHeadsign)
    }

    @Test
    fun expiredGtfsCalendarReportsExpiredAndNeverLeaksPhantomTrips() {
        val zip = createSyntheticGtfsZip(
            mapOf(
                "routes.txt" to "route_id,route_short_name\nR12,12\n",
                "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nFER,1,1,1,1,1,1,1,20250101,20250131\n",
                "trips.txt" to "route_id,service_id,trip_id,trip_headsign\nR12,FER,T1,ALLAMANO\n",
                "stop_times.txt" to "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nT1,14:00:00,14:00:00,317,1\n",
            ),
        )
        val now = romeEpochMillis(2026, 12, 4, 12, 0)
        val stop = TransitStop("317", "317", "SANTA RITA", 45.041, 7.638, directionId = 0)

        val result = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = stop,
            lineCode = "12",
            dayOffset = 0,
            nowMillis = now,
        )
        assertTrue(result.isCalendarExpired)
        assertTrue(result.departures.isEmpty())
    }

    @Test
    fun suggestedOneShotAlertStartPreservesTomorrowEvenBeyond24HoursAndSwitchesNowWhenImminent() {
        val fridayMorning = romeEpochMillis(2026, 12, 4, 10, 0)
        val saturdayAfternoonSec = romeEpochMillis(2026, 12, 5, 15, 30) / 1000L

        val suggestedTomorrowMs = ArrivalScheduleCalculator.computeSuggestedOneShotStartEpochMillis(
            targetArrivalEpochSeconds = saturdayAfternoonSec,
            leadMinutes = 10,
            nowMillis = fridayMorning,
        )
        assertNotNull(suggestedTomorrowMs)
        val expectedTomorrowStartMs = romeEpochMillis(2026, 12, 5, 15, 17)
        assertEquals(expectedTomorrowStartMs, suggestedTomorrowMs)

        // Imminent bus 11 minutes away with 10-minute lead (+ 3 min buffer) -> null signals startNow = true
        val imminentSec = (fridayMorning + 11L * 60_000L) / 1000L
        val suggestedImminent = ArrivalScheduleCalculator.computeSuggestedOneShotStartEpochMillis(
            targetArrivalEpochSeconds = imminentSec,
            leadMinutes = 10,
            nowMillis = fridayMorning,
        )
        assertNull(suggestedImminent)
    }

    @Test
    fun typicalHeadwayComputesMedianIntervalAcrossUpcomingWindow() {
        val baseSec = romeEpochMillis(2026, 12, 5, 10, 0) / 1000L
        val departures = listOf(5, 26, 47, 68, 88).mapIndexed { idx, mins ->
            com.tobus.data.model.transit.ScheduledStopDeparture(
                epochSeconds = baseSec + mins * 60L,
                hourOfDay = (10 + mins / 60) % 24,
                minuteOfHour = mins % 60,
                isPostMidnight = false,
                headsign = "MIRAFIORI",
                tripId = "T$idx",
            )
        }
        assertEquals(21, com.tobus.ui.timetable.computeTypicalHeadwayMinutes(departures, baseSec))
        assertNull(com.tobus.ui.timetable.computeTypicalHeadwayMinutes(departures.take(2), baseSec))
    }

    @Test
    fun dstFallBackSundayProducesValidNonInvertedWindowBounds() {
        // Sunday 2026-10-25 is the Europe/Rome DST fall-back day (25 hours; 03:00 CEST -> 02:00 CET).
        val rule = com.tobus.data.model.arrivalalerts.StopArrivalAlertRule(
            id = "dst_rule",
            stopId = "gtt:317",
            stopCode = "317",
            stopName = "SANTA RITA",
            directionId = 0,
            lat = 45.0410,
            lon = 7.6380,
            lineCode = "12",
            daysOfWeek = setOf(7), // ISO Sunday
            defaultWindow = com.tobus.data.model.arrivalalerts.TimeWindow(
                startMinuteOfDay = 8 * 60, // 08:00
                endMinuteOfDay = 8 * 60 + 20, // 08:20
            ),
            leadMinutes = 8,
            enabled = true,
        )
        val sunday0805 = romeEpochMillis(2026, 10, 25, 8, 5)
        val expectedStart = romeEpochMillis(2026, 10, 25, 8, 0)
        val expectedEnd = romeEpochMillis(2026, 10, 25, 8, 20)

        val active = ArrivalScheduleCalculator.findActiveWindow(rule, sunday0805, romeTz)
        assertNotNull(active)
        assertEquals(expectedStart, active!!.startEpochMillis)
        assertEquals(expectedEnd, active.endEpochMillis)
        assertTrue(active.endEpochMillis > active.startEpochMillis)

        // While inside the uncompleted window on DST fall-back Sunday, findNextWindowStart must return nowMillis
        val nextInside = ArrivalScheduleCalculator.findNextWindowStart(listOf(rule), sunday0805, emptySet(), romeTz)
        assertNotNull(nextInside)
        assertEquals(sunday0805, nextInside!!.startEpochMillis)
    }

    @Test
    fun stopTimetablePrefersDepartureTimeOverArrivalTimeAtDwellStops() {
        val zip = createSyntheticGtfsZip(
            mapOf(
                "routes.txt" to "route_id,route_short_name\nR12,12\n",
                "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nFER,1,1,1,1,1,1,1,20261201,20261231\n",
                "trips.txt" to "route_id,service_id,trip_id,trip_headsign\nR12,FER,T1,ALLAMANO\n",
                "stop_times.txt" to "trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type\nT1,08:10:00,08:16:00,317,1,0\n",
            ),
        )
        val now = romeEpochMillis(2026, 12, 4, 7, 0)
        val stop = TransitStop("317", "317", "CAPOLINEA", 45.041, 7.638, directionId = 0)

        val result = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = stop,
            lineCode = "12",
            dayOffset = 0,
            nowMillis = now,
        )
        assertEquals(listOf("08:16"), result.departures.map { it.clockTime })
    }

    @Test
    fun sharedTerminusExcludesIncomingFinalStopArrivalsEvenWhenPickupTypeIsBlank() {
        // Mirrors real GTT Line 12 at Vittorio Emanuele II Cap (#3588):
        // Incoming trips end at #3588 (last stop_sequence) with blank pickup_type 3 min before
        // the outgoing trip departs from #3588 (stop_sequence = 1).
        val zip = createSyntheticGtfsZip(
            mapOf(
                "stops.txt" to """
                    stop_id,stop_code,stop_name,stop_lat,stop_lon
                    3588,3588,VITTORIO EMANUELE II CAP,45.0630,7.6780
                    1001,1001,POLITECNICO,45.0620,7.6600
                    3428,3428,ALLASON CAP,45.0270,7.6200
                """.trimIndent(),
                "routes.txt" to "route_id,route_short_name\n12U,12\n",
                "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nFER,1,1,1,1,1,1,1,20261201,20261231\n",
                "trips.txt" to """
                    route_id,service_id,trip_id,trip_headsign
                    12U,FER,IN_1,VITTORIO EMANUELE II CAP
                    12U,FER,OUT_1,MIRAFIORI NORD VIA ALLASON
                    12U,FER,IN_2,VITTORIO EMANUELE II CAP
                    12U,FER,OUT_2,MIRAFIORI NORD VIA ALLASON
                    12U,FER,IN_3,VITTORIO EMANUELE II CAP
                    12U,FER,OUT_3,MIRAFIORI NORD VIA ALLASON
                    12U,FER,LOOP_1,CIRCOLARE CENTRO
                """.trimIndent(),
                // Intentionally mix row order to verify order-independence
                "stop_times.txt" to """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type
                    IN_1,08:35:00,08:35:00,3428,1,
                    IN_1,08:50:00,08:50:00,1001,2,
                    IN_1,09:02:00,09:02:00,3588,3,
                    OUT_1,09:05:00,09:05:00,3588,1,
                    OUT_1,09:18:00,09:18:00,1001,2,
                    OUT_1,09:33:00,09:33:00,3428,3,
                    IN_2,09:25:00,09:25:00,3588,3,
                    IN_2,09:00:00,09:00:00,3428,1,
                    OUT_2,09:28:00,09:28:00,3588,1,
                    OUT_2,09:55:00,09:55:00,3428,2,
                    IN_3,09:20:00,09:20:00,3428,1,
                    IN_3,09:48:00,09:48:00,3588,2,
                    OUT_3,09:53:00,09:53:00,3588,1,
                    OUT_3,10:20:00,10:20:00,3428,2,
                    LOOP_1,10:18:00,10:18:00,3588,1,
                    LOOP_1,10:30:00,10:30:00,1001,2,
                    LOOP_1,10:42:00,10:42:00,3588,3,
                """.trimIndent(),
            ),
        )

        val tuesdayMorning = romeEpochMillis(2026, 12, 8, 8, 58)
        val terminusStop = TransitStop("3588", "3588", "VITTORIO EMANUELE II CAP", 45.063, 7.678, directionId = 0)

        val timetable = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = terminusStop,
            lineCode = "12",
            dayOffset = 0,
            nowMillis = tuesdayMorning,
        )

        // Incoming drop-offs (09:02, 09:25, 09:48) and LOOP_1 returning arrival (10:42) MUST be excluded;
        // outgoing departures (09:05, 09:28, 09:53) and LOOP_1 departure (10:18) MUST remain.
        assertEquals(listOf("09:05", "09:28", "09:53", "10:18"), timetable.departures.map { it.clockTime })
        assertEquals("MIRAFIORI NORD VIA ALLASON", timetable.primaryHeadsign)
        // Headway reflects the true ~25 min interval, never the bogus 3 min layover gap
        val headway = com.tobus.ui.timetable.computeTypicalHeadwayMinutes(
            departures = timetable.departures,
            fromEpochSec = tuesdayMorning / 1000L,
        )
        assertEquals(25, headway)

        // Static fallback stop arrivals must also exclude the 09:02 / 09:25 incoming terminal arrivals
        val fallbackArrivals = com.tobus.data.timetable.GtfsStaticScheduleAndSearch.extractScheduledArrivalsFromZip(
            zipFile = zip,
            stopId = "3588",
            preferredLine = "12",
            nowMillis = tuesdayMorning,
        )
        val fallbackTripIds = fallbackArrivals.map { it.tripId }
        assertTrue(fallbackTripIds.contains("OUT_1"))
        assertTrue(fallbackTripIds.contains("OUT_2"))
        assertFalse(fallbackTripIds.contains("IN_1"))
        assertFalse(fallbackTripIds.contains("IN_2"))
    }

    @Test
    fun timetableDoesNotMixTwoStopsWhenOneStopIdIsAnotherStopCode() {
        // Real GTT stops, both on line 4: Pastrengo is id 253 / code 1220, Porta Nuova is id 1687 / code 253.
        val zip = createSyntheticGtfsZip(
            mapOf(
                "stops.txt" to """
                    "stop_id","stop_code","stop_name","stop_lat","stop_lon"
                    "253","1220","Fermata 1220 - PASTRENGO","45.05808","7.67406"
                    "1687","253","Fermata 253 - PORTA NUOVA","45.06263","7.6775"
                """.trimIndent(),
                "routes.txt" to "route_id,route_short_name\n4U,4\n",
                "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nFER,1,1,1,1,1,1,1,20261201,20261231\n",
                "trips.txt" to "route_id,service_id,trip_id,trip_headsign\n4U,FER,A,DROSSO\n",
                "stop_times.txt" to """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type
                    A,08:11:00,08:11:00,1687,1,0
                    A,08:14:00,08:14:00,253,2,0
                    A,08:20:00,08:20:00,999,3,0
                """.trimIndent(),
            ),
        )
        fun times(id: String, code: String) = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = TransitStop(id, code, "", 45.06, 7.67, directionId = 0),
            lineCode = "4",
            dayOffset = 0,
            nowMillis = romeEpochMillis(2026, 12, 24, 7, 0),
        ).departures.map { it.clockTime }

        assertEquals(listOf("08:14"), times("253", "1220"))
        assertEquals(listOf("08:14"), times("gtt:253", "1220"))
        assertEquals(listOf("08:11"), times("1687", "253"))
    }

    /** Line 26 at stop 2641 on 13/01/2027 (GTT): at 05:22 two buses leave, one per terminus. Only one was listed. */
    @Test
    fun runsLeavingTogetherForDifferentPlacesAreBothListed() {
        val zip = createSyntheticGtfsZip(
            mapOf(
                "stops.txt" to """
                    stop_id,stop_code,stop_name,stop_lat,stop_lon
                    1700,2641,BORGATA VILLARETTO,45.1300,7.6900
                """.trimIndent(),
                "routes.txt" to """
                    route_id,route_short_name
                    26U,26
                """.trimIndent(),
                "calendar.txt" to """
                    service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date
                    FER,1,1,1,1,1,0,0,20270101,20270131
                """.trimIndent(),
                "trips.txt" to """
                    route_id,service_id,trip_id,trip_headsign
                    26U,FER,28664425U,"STURA, CORSO VERCELLI"
                    26U,FER,28664480U,"BORGARO TORINESE, VIA ITALIA"
                    26U,FER,DOPPIA,"STURA, CORSO VERCELLI"
                    26U,FER,SENZA_NOME,
                    26U,FER,DOPO,"STURA, CORSO VERCELLI"
                """.trimIndent(),
                "stop_times.txt" to """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence
                    SENZA_NOME,05:22:00,05:22:00,1700,1
                    28664425U,05:22:00,05:22:00,1700,1
                    28664480U,05:22:30,05:22:30,1700,1
                    DOPPIA,05:22:40,05:22:40,1700,1
                    DOPO,05:42:00,05:42:00,1700,1
                """.trimIndent(),
            ),
        )
        val timetable = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = TransitStop("1700", "2641", "BORGATA VILLARETTO", 45.13, 7.69, directionId = 0),
            lineCode = "26",
            dayOffset = 0,
            nowMillis = romeEpochMillis(2027, 1, 13, 4, 0),
        )
        // The second run to Stura in the same minute and the one without a destination add nothing for the reader
        assertEquals(
            listOf("28664425U" to "05:22", "28664480U" to "05:22", "DOPO" to "05:42"),
            timetable.departures.map { it.tripId to it.clockTime },
        )
    }

    @Test
    fun overnightDeparturesMatchTurinWallClockOnDstTransitionNights() {
        val zip = createSyntheticGtfsZip(
            mapOf(
                "stops.txt" to "stop_id,stop_code,stop_name,stop_lat,stop_lon\n100,100,CENTRO,45.07,7.68\n",
                "routes.txt" to "route_id,route_short_name\nN4U,N4\n",
                "calendar.txt" to "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\nSAT,0,0,0,0,0,1,0,20260101,20261231\n",
                "trips.txt" to "route_id,service_id,trip_id,trip_headsign\nN4U,SAT,T_SPRING,FALCHERA\nN4U,SAT,T_FALL_1,FALCHERA\nN4U,SAT,T_FALL_2,FALCHERA\n",
                "stop_times.txt" to """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type
                    T_SPRING,26:30:00,26:30:00,100,1,0
                    T_SPRING,26:50:00,26:50:00,999,2,0
                    T_FALL_1,27:30:00,27:30:00,100,1,0
                    T_FALL_1,27:50:00,27:50:00,999,2,0
                    T_FALL_2,28:00:00,28:00:00,100,1,0
                    T_FALL_2,28:20:00,28:20:00,999,2,0
                """.trimIndent(),
            ),
        )
        val stop = TransitStop("100", "100", "CENTRO", 45.07, 7.68, directionId = 0)

        // Spring forward: 2026-03-29 02:00 CET -> 03:00 CEST. Saturday 26:30:00 is Sunday 03:30 CEST.
        val spring = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = stop,
            lineCode = "N4",
            dayOffset = 0,
            nowMillis = romeEpochMillis(2026, 3, 29, 1, 0),
        )
        val springDep = spring.departures.firstOrNull { it.tripId == "T_SPRING" }
        assertNotNull("Expected Saturday 26:30 run on Sunday spring-forward morning", springDep)
        assertEquals("03:30", springDep!!.clockTime)

        // Fall back: 2026-10-25 03:00 CEST -> 02:00 CET. Saturday 27:30:00 = 02:30 CET, 28:00:00 = 03:00 CET.
        val fall = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
            zipFile = zip,
            stop = stop,
            lineCode = "N4",
            dayOffset = 0,
            nowMillis = romeEpochMillis(2026, 10, 25, 1, 0),
        )
        assertEquals(
            listOf("T_FALL_1" to "02:30", "T_FALL_2" to "03:00"),
            fall.departures.filter { it.tripId.startsWith("T_FALL") }.map { it.tripId to it.clockTime },
        )
    }
}
