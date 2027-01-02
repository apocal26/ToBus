package com.tobus.data.network

import com.tobus.data.preferences.setDetourTrialEnabled
import androidx.test.core.app.ApplicationProvider
import com.tobus.core.AppLocale
import com.tobus.data.model.detours.DetourAtStop
import com.tobus.data.model.detours.DetoursDrivenNoMore
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.core.GttIdentifiers
import com.tobus.data.remote.DetourFeed
import com.tobus.ui.map.maplibre.buildDetourFeatureCollection
import com.tobus.ui.map.maplibre.buildRoutesFeatureCollection
import com.tobus.ui.map.maplibre.longestStraight
import com.tobus.ui.map.maplibre.traceStops
import com.tobus.ui.map.maplibre.twinStops
import com.tobus.ui.stopcard.detourStopMessages
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The road is that of line 94 towards via Biscaretti at the end of 2026: corso Vittorio, corso Ferrucci, via Monginevro. */
@RunWith(RobolectricTestRunner::class)
class DrawnDetoursTest {
    private val now = 1_798_270_000L
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    // The normal route runs north to south; the detour leaves it to the east and comes back 1 km later
    private val route = (0..30).map { GeoPoint(45.0800 - it * 0.001, 7.6500) }
    private val pattern = RoutePattern(id = "p", name = "94", directionId = 0, segments = listOf(route))
    private val road = listOf(45.0750 to 7.6500, 45.0750 to 7.6550, 45.0660 to 7.6550, 45.0660 to 7.6500)

    private fun file(
        checked: Long = now - 3600,
        seen: Long = now - 7200,
        path: List<Pair<Double, Double>> = road,
        version: Int = 1,
        until: Long = 0,
    ) = """{"version":$version,"checked":$checked,"credits":"x","detours":[
        {"id":"broken"},
        {"id":"a","line":"94","route":"94U","direction":0,"notice":"n1","until":$until,"seen":$seen,"vehicles":5,"passages":8,
         "path":${path.map { "[${it.first},${it.second}]" }},"replaced":[[45.0750,7.65],[45.0660,7.65]],
         "skipped":[{"id":"1","code":"1001","name":"UNO","at":[45.07,7.65]}],
         "extra":[{"id":"2","code":"0490","name":"DUE","at":[45.07,7.655],"declared":true},
                  {"id":"3","code":"491","name":"TRE","at":[45.068,7.655],"declared":false}]}]}"""

    private fun parse(json: String) = DrawnDetours.parse(json, GttIdentifiers::normalizeGttLineCode, now)

    @Before
    fun setUp() {
        AppLocale.setTestLocaleOverride(true)
        DetourFeed.resetForTest()
        File(context.filesDir, "detours.json").delete()
    }

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    /** The grey lay on a line still coloured, which came out at its sides: the stretch left out is now cut from the line (02/01/2027). */
    @Test
    fun theStretchLeftOutIsCutFromTheLine() {
        val detours = parse(file())
        val pieces = DrawnDetours.withoutLeftOut(pattern, detours).segments
        assertEquals(2, pieces.size)
        assertEquals(45.0800, pieces[0].first().lat, 1e-6)
        assertEquals(45.0750, pieces[0].last().lat, 1e-5)
        assertEquals(45.0660, pieces[1].first().lat, 1e-5)
        assertEquals(45.0500, pieces[1].last().lat, 1e-6)
        val leftOut = DrawnDetours.leftOut(detours.single(), listOf(pattern))
        assertEquals(45.0750, leftOut.first().lat, 1e-5)
        assertEquals(45.0660, leftOut.last().lat, 1e-5)
        // Another direction, or no detour: the very same line
        assertTrue(DrawnDetours.withoutLeftOut(pattern.copy(directionId = 1), detours).segments.single() == route)
        assertTrue(DrawnDetours.withoutLeftOut(pattern, emptyList()) === pattern)
    }

    /** The 17 of 02/01/2027: both directions left out via Filadelfia, and two dashed lines ran into each other. */
    @Test
    fun aStreetLeftOutBothWaysIsDrawnOnce() {
        val there = parse(file()).single()
        val back = there.copy(directionId = 1, path = there.path.reversed(), replaced = there.replaced.reversed())
        val patterns = listOf(pattern, pattern.copy(directionId = 1, segments = listOf(route.reversed())))
        assertEquals(listOf(0), DrawnDetours.leftOutOnce(listOf(there, back), patterns).map { it.first })
        // Another street stays: the same way back, three hundred metres to the west
        val west = route.reversed().map { GeoPoint(it.lat, it.lon - 0.004) }
        val backWest = back.copy(path = back.path.map { if (it.lon < 7.651) GeoPoint(it.lat, 7.646) else it })
        val apart = DrawnDetours.leftOutOnce(listOf(there, backWest), listOf(pattern, pattern.copy(directionId = 1, segments = listOf(west))))
        assertEquals(listOf(0, 1), apart.map { it.first })
    }

    @Test
    fun theLineTracesItselfAroundTheGap() {
        val detours = parse(file())
        val parts = buildRoutesFeatureCollection(listOf(pattern), colorByDirection = true, detours = detours).features()!!
        assertEquals(listOf("seen", "traced"), parts.map { it.getStringProperty("part") })
        val gaps = DrawnDetours.gapShares(0, detours, listOf(pattern))
        assertEquals(5 / 30f, gaps.single().start, 0.002f)
        assertEquals(14 / 30f, gaps.single().endInclusive, 0.002f)
        assertEquals(listOf(0.1f to false), traceStops(0.1f, gaps))
        assertEquals(listOf(gaps[0].start to false), traceStops(0.3f, gaps))
        assertEquals(listOf(gaps[0].start to false, gaps[0].endInclusive to true, 0.8f to false), traceStops(0.8f, gaps))
    }

    @Test
    fun aBrokenDetourDoesNotHideTheOthers() {
        val detour = parse(file()).single()
        assertEquals("94", detour.lineCode)
        assertEquals(4, detour.path.size)
        assertEquals(listOf(true, false), detour.extraStops.map { it.isDeclaredByGtt })
    }

    @Test
    fun oldUnknownOrUnreadableFilesDrawNothing() {
        assertTrue(parse(file(checked = now - 49 * 3600)).isEmpty())
        assertTrue(parse(file(seen = now - 8 * 86_400)).isEmpty())
        assertTrue(parse(file(version = 2)).isEmpty())
        assertTrue(parse("404: Not Found").isEmpty())
        assertTrue(parse("{}").isEmpty())
    }

    @Test
    fun theDrawingGoesAwayWithTheNoticeOfGtt() {
        val detours = parse(file())
        val notice = ServiceAlertInfo("n1", "Linea 94 deviata", "", setOf("94"))
        assertEquals(1, DrawnDetours.stillAnnounced(detours, listOf(notice), now).size)
        assertEquals(0, DrawnDetours.stillAnnounced(detours, listOf(notice.copy(id = "other")), now).size)
        assertEquals(0, DrawnDetours.stillAnnounced(detours, emptyList(), now).size)
        // GTT not answering is not GTT withdrawing it
        assertEquals(1, DrawnDetours.stillAnnounced(detours, null, now).size)
        assertEquals(0, DrawnDetours.stillAnnounced(parse(file(until = now - 1)), null, now).size)
    }

    @Test
    fun itIsDrawnOnlyWhereItFitsTheRouteOnTheMap() {
        val detours = parse(file())
        assertEquals(1, DrawnDetours.fitting(detours, "94", listOf(pattern)).size)
        assertEquals("another line", 0, DrawnDetours.fitting(detours, "9", listOf(pattern)).size)
        assertEquals("other direction", 0, DrawnDetours.fitting(detours, "94", listOf(pattern.copy(directionId = 1))).size)
        assertEquals("route driven the other way", 0, DrawnDetours.fitting(detours, "94", listOf(pattern.copy(segments = listOf(route.reversed())))).size)
        assertEquals("ends away from the route", 0, DrawnDetours.fitting(parse(file(path = road.map { it.first to it.second + 0.002 })), "94", listOf(pattern)).size)
    }

    @Test
    fun nothingIsDrawnWhenTheTimetableAlreadyHasTheDetour() {
        val updated = route.take(6) + road.map { GeoPoint(it.first, it.second) } + route.drop(15)
        assertEquals(0, DrawnDetours.fitting(parse(file()), "94", listOf(pattern.copy(segments = listOf(updated)))).size)
    }

    @Test
    fun aStopIsNeverCalledServedWithoutGtt() {
        val detours = parse(file())
        assertEquals(DetourAtStop.Kind.SKIPPED, DrawnDetours.at("1001", detours).single().kind)
        assertEquals("zeros in front do not count", DetourAtStop.Kind.SERVED_FOR_NOW, DrawnDetours.at("490", detours).single().kind)
        val maybe = DrawnDetours.at("491", detours)
        assertEquals("La 94 passa di qui, ma non sappiamo se ferma" to "GTT non lo conferma", detourStopMessages(maybe).single().let { it.text to it.proof })
        assertTrue(DrawnDetours.at("7", detours).isEmpty())
        assertTrue(DrawnDetours.at("", detours).isEmpty())
    }

    @Test
    fun eachCaseSaysWhoSaysSo_andOnlyTheEstimateIsBeta() {
        fun at(line: String, kind: DetourAtStop.Kind) = DetourAtStop(line, kind, "n$line")
        val messages = detourStopMessages(
            listOf(
                at("68", DetourAtStop.Kind.SERVED_FOR_NOW),
                at("17", DetourAtStop.Kind.SKIPPED),
                at("58", DetourAtStop.Kind.SKIPPED),
                at("17", DetourAtStop.Kind.SKIPPED),
            ),
        )
        assertEquals(
            listOf("Le linee 17 e 58 per ora non dovrebbero fermare qui", "La 68 per ora ferma anche qui"),
            messages.map { it.text },
        )
        assertEquals(listOf("Stima dal percorso dei bus", "Confermato da GTT"), messages.map { it.proof })
        assertEquals(listOf(true, false), messages.map { it.isEstimate })
    }

    /** 02/01/2027, line 17 during the match: the two buses on the road the app itself had drawn were "+2 off-route". */
    @Test
    fun aBusOnTheDrawnRoadIsNotOffTheRoute() {
        val detours = parse(file())
        val offRoute = VehicleHealthAssessment(null, isStaleGps = false, isStuck = false, isOffRoute = true, gpsAgeSeconds = 5, stationarySeconds = 0)
        fun seen(lat: Double, lon: Double, line: String = "94", direction: Int? = 0) = offRoute.seenOnDetours(
            BusVehicle(
                entityId = "1", vehicleId = "1", label = "1", rawRouteId = "${line}U", lineCode = line, tripId = null, directionId = direction,
                latitude = lat, longitude = lon, bearing = null, speedKmh = null, timestampSeconds = now, stopId = null,
                status = VehicleStopStatus.entries.first(),
            ),
            detours,
        )
        val onDetour = seen(45.0700, 7.6551)
        assertTrue(onDetour.isOnDetour && onDetour.isReliableLive && !onDetour.isOffRoute)
        assertTrue("another street", seen(45.0700, 7.6600).isOffRoute)
        assertTrue("another line", seen(45.0700, 7.6551, line = "9").isOffRoute)
        assertTrue("the other direction", seen(45.0700, 7.6551, direction = 1).isOffRoute)
        assertFalse("where it leaves the route it is still on it", seen(45.0750, 7.6502).isOnDetour)
    }

    @Test
    fun fromFarOneCrossStandsForTheTwoSidesOfAStreet_neverForAnotherSign() {
        val here = GeoPoint(45.07, 7.65)
        val across = GeoPoint(45.0702, 7.6502)
        val next = GeoPoint(45.073, 7.65)
        assertEquals(setOf(1), twinStops(listOf(here to "x", across to "x", next to "x")))
        assertEquals(emptySet<Int>(), twinStops(listOf(here to "x", across to "tick")))
    }

    @Test
    fun theMapGetsTheRoadTheStretchLeftOutAndTheStops() {
        fun kinds(highlighted: Int?, stops: Boolean = true) =
            buildDetourFeatureCollection(parse(file()), true, highlighted, dimAll = false, showStops = stops)
                .features().orEmpty().map { it.getStringProperty("kind") }
        assertEquals(listOf("replaced", "path", "label", "stop", "stop", "stop"), kinds(null))
        assertEquals("the other direction is chosen", listOf("replaced", "path"), kinds(1))
        assertEquals(listOf("replaced", "path", "label"), kinds(null, stops = false))
        // Seen on 30/12/2026 on the real 68+: the open stop had its name written twice
        fun names(open: String?) = buildDetourFeatureCollection(parse(file()), true, null, dimAll = false, showStops = true, selectedStopId = open)
            .features().orEmpty().filter { it.getStringProperty("kind") == "stop" }.map { it.getStringProperty("label") }.filter { it.isNotEmpty() }
        val extra = parse(file()).single().extraStops
        assertEquals(extra.size, names(null).size)
        extra.forEach { assertEquals(extra.size - 1, names(it.stop.stopId).size) }
        assertTrue("the sign already says it is not confirmed", names(null).none { "?" in it })
    }

    @Test
    fun theDrawingStartsAndEndsOnTheRoute() {
        // About 8 metres off at both ends, as on the real 68+ of 30/12/2026
        val gap = parse(file(path = road.map { it.first to it.second + 0.0001 })).single()
        assertTrue(DrawnDetours.alongAndAway(gap.path.first(), route).second > 5.0)
        val drawn = DrawnDetours.joinedToRoute(gap, listOf(pattern))
        for (end in listOf(drawn.first(), drawn[1], drawn[drawn.size - 2], drawn.last())) {
            assertTrue("$end", DrawnDetours.alongAndAway(end, route).second < 0.5)
        }
        assertTrue("same road between the joints", drawn.containsAll(gap.path))
        assertEquals("no route, no joints", gap.path, DrawnDetours.joinedToRoute(gap, emptyList()))
    }

    @Test
    fun theDetourIsTracedWhenThePenGetsToIt() {
        val window = DrawnDetours.traceWindow(parse(file()).single(), listOf(pattern))!!
        assertTrue("$window", window.start > 0.05f && window.endInclusive <= 1f && window.start < window.endInclusive)
        // The same pace as the route: its share of the time is its share of the length
        val road = DrawnDetours.alongAndAway(parse(file()).single().path.last(), parse(file()).single().path).first
        val whole = DrawnDetours.alongAndAway(route.last(), route).first
        assertEquals((road / whole).toFloat().coerceAtMost(1f - window.start), window.endInclusive - window.start, 0.01f)
        assertEquals("another route", null, DrawnDetours.traceWindow(parse(file()).single(), listOf(pattern.copy(directionId = 1))))
    }

    @Test
    fun aNotchOfAFewMetresIsNotDrawnButTheCornersStay() {
        val real = listOf(45.075046 to 7.690193, 45.074955 to 7.689583, 45.074823 to 7.689333, 45.074766 to 7.689509, 45.074704 to 7.689505, 45.073367 to 7.69353)
        val drawn = DrawnDetours.joinedToRoute(parse(file(path = real)).single(), emptyList())
        assertTrue(GeoPoint(45.074766, 7.689509) !in drawn)
        assertTrue(GeoPoint(45.074823, 7.689333) in drawn)
    }

    @Test
    fun estimatedRouteIsWrittenOnTheLongestStraightStretch() {
        fun points(vararg p: Pair<Double, Double>) = p.map { GeoPoint(it.first, it.second) }
        val road = points(45.0750 to 7.6500, 45.0750 to 7.6550, 45.0700 to 7.6551, 45.0660 to 7.6550, 45.0660 to 7.6500)
        assertEquals(road.subList(1, 4), longestStraight(road))
        // The real 68+ of 29/12/2026: all bends but the last street, corso Regina Margherita
        val real = points(45.07423 to 7.694341, 45.074628 to 7.693582, 45.075917 to 7.692303, 45.0759 to 7.692064, 45.075778 to 7.691797, 45.074992 to 7.690115,
            45.074953 to 7.689552, 45.074823 to 7.689333, 45.074238 to 7.691116, 45.074177 to 7.691071, 45.073304 to 7.693644)
        assertEquals(real.takeLast(2), longestStraight(real))
        assertEquals(real.take(2), longestStraight(real.take(2)))
        // Never on the side where the stops write their names
        fun below(vararg path: Pair<Double, Double>) = buildDetourFeatureCollection(parse(file()).map { it.copy(path = points(*path)) }, true, null, false, false)
            .features().orEmpty().single { it.getStringProperty("kind") == "label" }.getBooleanProperty("below")
        assertEquals(listOf(true, true, false), listOf(below(45.07 to 7.65, 45.06 to 7.66), below(45.06 to 7.66, 45.07 to 7.65), below(45.06 to 7.65, 45.07 to 7.66)))
    }

    @Test
    fun theFileIsAskedEveryHalfHourAndTheLastOneStaysIfGitHubFails() {
        val answers = listOf("200 OK" to file(), "500 Error" to "")
        val asked = java.util.concurrent.atomic.AtomicInteger()
        java.net.ServerSocket(0, 5, java.net.InetAddress.getLoopbackAddress()).use { server ->
            kotlin.concurrent.thread(isDaemon = true) {
                runCatching {
                    while (true) server.accept().use { socket ->
                        val lines = socket.getInputStream().bufferedReader()
                        while (lines.readLine().orEmpty().isNotEmpty()) Unit
                        val (status, body) = answers[asked.getAndIncrement().coerceAtMost(1)]
                        socket.getOutputStream().write(
                            "HTTP/1.1 $status\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body".toByteArray(),
                        )
                    }
                }
            }
            val url = "http://127.0.0.1:${server.localPort}/detours.json"
            fun at(seconds: Long) = runBlocking { DetourFeed.current(context, seconds * 1000L, url).size }
            assertEquals(1, at(now))
            assertEquals(1, at(now + 9 * 60))
            assertEquals(1, asked.get())
            assertEquals(1, at(now + 11 * 60))
            assertEquals(1, at(now + 11 * 60 + 60))
            assertEquals("a failure is not tried again at once", 2, asked.get())
        }
    }

    @Test
    fun itIsOnForEveryoneWithoutTheTrialSwitch() {
        ToBusPreferences.getInstance(context).setDetourTrialEnabled(false)
        assertTrue(DetourFeed.isEnabled(context))
    }

    private fun bus(id: String, lat: Double, lon: Double, at: Long, direction: Int? = 0, line: String = "94") = BusVehicle(
        entityId = id, vehicleId = id, label = id, lineCode = line, rawRouteId = "${line}U", tripId = null, latitude = lat, longitude = lon,
        bearing = null, speedKmh = null, directionId = direction, timestampSeconds = at, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO,
    )

    /** What lines 42 and STAR 1 did on 28 and 29/12/2026: works over, notice still there, buses on their normal route. */
    @Test
    fun aVehicleBackOnTheNormalRouteTakesTheDrawingAway() {
        val detours = parse(file())
        val watch = DetoursDrivenNoMore()
        assertEquals("one position proves nothing", 1, watch.without(detours, listOf(bus("1", 45.0720, 7.65, now))).size)
        assertEquals("200 m further on", 0, watch.without(detours, listOf(bus("1", 45.0702, 7.65, now + 40))).size)
        assertEquals("it stays away", 0, watch.without(detours, emptyList()).size)
        assertEquals("a later file has seen it driven again", 1, watch.without(parse(file(seen = now + 3600)), emptyList()).size)
    }

    @Test
    fun whatProvesNothingLeavesTheDrawing() {
        fun after(vararg seen: BusVehicle): Int {
            val watch = DetoursDrivenNoMore()
            return seen.map { watch.without(parse(file()), listOf(it)).size }.last()
        }
        assertEquals("the other direction, not said", 1, after(bus("1", 45.0702, 7.65, now, null), bus("1", 45.0720, 7.65, now + 40, null)))
        assertEquals("the other direction, said", 1, after(bus("1", 45.0720, 7.65, now, 1), bus("1", 45.0702, 7.65, now + 40, 1)))
        assertEquals("standing still", 1, after(bus("1", 45.0720, 7.65, now), bus("1", 45.07195, 7.65, now + 40)))
        assertEquals("driving the detour", 1, after(bus("1", 45.0720, 7.655, now), bus("1", 45.0702, 7.655, now + 40)))
        assertEquals("another line", 1, after(bus("1", 45.0720, 7.65, now, line = "9"), bus("1", 45.0702, 7.65, now + 40, line = "9")))
        assertEquals("two vehicles, one position each", 1, after(bus("1", 45.0720, 7.65, now), bus("2", 45.0702, 7.65, now + 40)))
        assertEquals("ten minutes apart", 1, after(bus("1", 45.0720, 7.65, now), bus("1", 45.0702, 7.65, now + 600)))
    }
}
