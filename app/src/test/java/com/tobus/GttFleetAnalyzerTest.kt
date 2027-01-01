package com.tobus

import com.tobus.data.model.fleet.GttHistoricTrams
import com.tobus.data.model.fleet.GttFleetVehicleModels
import com.tobus.data.model.fleet.GttFleetAccessibility
import com.tobus.core.isTramFleetNumber
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.core.TransitLineMode
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.core.isTurinTramLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.core.transitLineMode
import com.tobus.map.WebMercator
import com.tobus.ui.icons.ToBusIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GttFleetAnalyzerTest {

    private fun sampleBus(
        id: String,
        lat: Double,
        lon: Double,
        timestampSeconds: Long,
        stationarySinceMillis: Long? = null,
    ) = BusVehicle(
        entityId = "ent_$id",
        vehicleId = id,
        label = id,
        rawRouteId = "12U",
        lineCode = "12",
        tripId = "trip_$id",
        directionId = 0,
        latitude = lat,
        longitude = lon,
        bearing = 90f,
        speedKmh = 20f,
        timestampSeconds = timestampSeconds,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        stationarySinceMillis = stationarySinceMillis,
    )

    @Test
    fun detectsGerbidoDepotVehicle() {
        GttFleetAnalyzer.resetDepotsForTest()
        val now = 1_700_000_000_000L
        val bus = sampleBus("2411", 45.0393, 7.5882, (now / 1000L) - 10L)
        val health = GttFleetAnalyzer.assess(bus, emptyList(), now)
        assertTrue(health.isInDepot)
        assertEquals("Deposito Gerbido", health.depotName)
        assertFalse(health.isReliableLive)
        assertNotNull(health.warningMessage())

        // Old offset point (~1.15 km southeast of Via Paolo Gorini 26) must NOT be flagged as Gerbido
        val oldOffsetBus = sampleBus("2413", 45.0345, 7.6012, (now / 1000L) - 10L)
        val oldOffsetHealth = GttFleetAnalyzer.assess(oldOffsetBus, emptyList(), now)
        assertFalse(oldOffsetHealth.isInDepot)
        assertNull(oldOffsetHealth.depotName)

        // Verify Borgo San Paolo residential area (Via Tolmino / Via Malta) is NEVER flagged as a depot
        val residentialBus = sampleBus("2412", 45.0598, 7.6463, (now / 1000L) - 10L)
        val residentialHealth = GttFleetAnalyzer.assess(residentialBus, emptyList(), now)
        assertFalse("Residential Borgo San Paolo must not match any depot", residentialHealth.isInDepot)
        assertNull(residentialHealth.depotName)
    }

    @Test
    fun detectsStaleGpsAndStuckVehicle() {
        val now = 1_700_000_000_000L
        val staleBus = sampleBus("9010", 45.0703, 7.6869, (now / 1000L) - 240L)
        val staleHealth = GttFleetAnalyzer.assess(staleBus, emptyList(), now)
        assertTrue(staleHealth.isStaleGps)
        assertFalse(staleHealth.isInDepot)
        assertFalse(staleHealth.isReliableLive)

        val stuckBus = sampleBus(
            id = "9014",
            lat = 45.0703,
            lon = 7.6869,
            timestampSeconds = (now / 1000L) - 15L,
            stationarySinceMillis = now - 300_000L,
        )
        val stuckHealth = GttFleetAnalyzer.assess(stuckBus, emptyList(), now)
        assertTrue(stuckHealth.isStuck)
        assertFalse(stuckHealth.isReliableLive)
    }

    @Test
    fun decodesCommonTurinFleetSeries() {
        try {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ITALIAN)
            assertEquals("Bus elettrico BYD", GttFleetVehicleModels.decodeFleetModel("2411"))
            assertEquals("Tram Alstom Cityway", GttFleetVehicleModels.decodeFleetModel("6012"))
            assertEquals("Bus elettrico GTT", GttFleetVehicleModels.decodeFleetModel("9027"))
            assertNull(GttFleetVehicleModels.decodeFleetModel("ABC"))

            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ENGLISH)
            assertEquals("BYD Electric Bus", GttFleetVehicleModels.decodeFleetModel("2411"))
            assertEquals("Alstom Cityway Tram", GttFleetVehicleModels.decodeFleetModel("6012"))
            assertEquals("GTT Electric Bus", GttFleetVehicleModels.decodeFleetModel("9027"))
        } finally {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.AUTO)
        }
    }

    @Test
    fun autoFitFramesFullRouteWithoutClipping() {
        val pattern = RoutePattern(
            id = "12_0",
            name = "ALLAMANO",
            directionId = 0,
            segments = listOf(
                listOf(
                    GeoPoint(45.020, 7.610),
                    GeoPoint(45.070, 7.685),
                    GeoPoint(45.105, 7.720),
                ),
            ),
        )
        val singleBus = sampleBus("9027", 45.070, 7.685, 1_700_000_000L)
        val cam = WebMercator.computeAutoFitCamera(
            vehicles = listOf(singleBus),
            patterns = listOf(pattern),
            viewportWidthPx = 640,
            viewportHeightPx = 360,
            paddingFraction = 0.16,
            maxZoom = 14.3,
        )
        // Verify all 3 route endpoints project strictly inside the 640x360 viewport
        for (pt in pattern.segments.first()) {
            val (px, py) = WebMercator.latLonToScreenOffset(pt.lat, pt.lon, cam, 640f, 360f)
            assertTrue("Point $pt clipped horizontally: px=$px", px in 0f..640f)
            assertTrue("Point $pt clipped vertically: py=$py", py in 0f..360f)
        }
    }

    @Test
    fun filtersAlertsToCurrentAndNextSevenDaysOnly() {
        // 2026-05-15 12:00:00 UTC = 1778846400
        val nowSec = 1_778_846_400L
        val day = 86_400L

        val activeAlert = ServiceAlertInfo(
            id = "active",
            headerText = "Deviazione linea 12",
            descriptionText = "Lavori in corso",
            affectedLines = setOf("12"),
            activePeriods = listOf(AlertTimeRange(startEpochSeconds = nowSec - day, endEpochSeconds = nowSec + 2 * day)),
        )
        assertTrue(activeAlert.isCurrentOrUpcoming(nowSec))
        assertTrue(activeAlert.isActiveNow(nowSec))

        val upcomingWithinWeek = ServiceAlertInfo(
            id = "soon",
            headerText = "Evento domenica",
            descriptionText = "Chiusura centro",
            affectedLines = setOf("12"),
            activePeriods = listOf(AlertTimeRange(startEpochSeconds = nowSec + 3 * day, endEpochSeconds = nowSec + 4 * day)),
        )
        assertTrue(upcomingWithinWeek.isCurrentOrUpcoming(nowSec))
        assertFalse(upcomingWithinWeek.isActiveNow(nowSec))

        val tooFarFuture = ServiceAlertInfo(
            id = "far",
            headerText = "Cantiere estivo",
            descriptionText = "Tra un mese",
            affectedLines = setOf("12"),
            activePeriods = listOf(AlertTimeRange(startEpochSeconds = nowSec + 14 * day, endEpochSeconds = nowSec + 20 * day)),
        )
        assertFalse(tooFarFuture.isCurrentOrUpcoming(nowSec))

        val expiredAlert = ServiceAlertInfo(
            id = "expired",
            headerText = "Deviazione vecchia",
            descriptionText = "Terminata",
            affectedLines = setOf("12"),
            activePeriods = listOf(AlertTimeRange(startEpochSeconds = nowSec - 10 * day, endEpochSeconds = nowSec - 1 * day)),
        )
        assertFalse(expiredAlert.isCurrentOrUpcoming(nowSec))

        val ancientOpenEnded = ServiceAlertInfo(
            id = "ancient",
            headerText = "Modifica fermata 2022",
            descriptionText = "Dal 10/03/2022 spostamento fermata",
            affectedLines = setOf("12"),
            activePeriods = listOf(AlertTimeRange(startEpochSeconds = nowSec - 200 * day, endEpochSeconds = null)),
        )
        assertFalse(ancientOpenEnded.isCurrentOrUpcoming(nowSec))

        val noPeriodPastText = ServiceAlertInfo(
            id = "past_text",
            headerText = "Avviso del 12/01/2024",
            descriptionText = "Lavori conclusi il 15/01/2024",
            affectedLines = setOf("12"),
            activePeriods = emptyList(),
        )
        assertFalse(noPeriodPastText.isCurrentOrUpcoming(nowSec))

        // Real GTT case from user screenshot: in November 2026, a July notice with end=31/12 & "sino a nuove comunicazioni"
        // 2026-11-21 12:00:00 UTC = 1795262400, 2026-07-10 = 1783641600, 2026-12-31 = 1798761599
        val novNowSec = 1_795_262_400L
        val julyStartSec = 1_783_641_600L
        val dec31EndSec = 1_798_761_599L
        val gttJulyStanding = ServiceAlertInfo(
            id = "s45_july",
            headerText = "Linea S45 marrone deviata in direzione Chieri",
            descriptionText = "Da venerdi' 10 luglio e sino a nuove comunicazioni. Causa lavori stradali.",
            affectedLines = setOf("S45"),
            activePeriods = listOf(AlertTimeRange(startEpochSeconds = julyStartSec, endEpochSeconds = dec31EndSec)),
        )
        assertFalse(gttJulyStanding.isCurrentOrUpcoming(novNowSec))

        val gttJulyNoPeriod = ServiceAlertInfo(
            id = "14_july_no_period",
            headerText = "Linea 14 ripristino percorso e capolinea",
            descriptionText = "Da martedi' 7 luglio e sino a nuove comunicazioni",
            affectedLines = setOf("14"),
            activePeriods = emptyList(),
        )
        assertFalse(gttJulyNoPeriod.isCurrentOrUpcoming(novNowSec))

        // Immediate temporary match/event boost happening tomorrow in November -> MUST BE KEPT
        val matchBoost = ServiceAlertInfo(
            id = "juve_match",
            headerText = "Potenziamento linea 9/ per partita allo Stadium",
            descriptionText = "Domenica 22 novembre servizio potenziato prima e dopo la partita.",
            affectedLines = setOf("9/"),
            activePeriods = listOf(AlertTimeRange(startEpochSeconds = novNowSec + day, endEpochSeconds = novNowSec + 2 * day)),
        )
        assertTrue(matchBoost.isCurrentOrUpcoming(novNowSec))
    }

    @Test
    fun shortensTurinPlaceNamesCleanly() {
        assertEquals("Mirafiori Nord, Via Allason", shortTurinPlaceName("MIRAFIORI NORD, VIA ALLASON"))
        assertEquals("Porta Nuova, C. Vittorio Emanuele II", shortTurinPlaceName("PORTA NUOVA, C. VITTORIO EMANUELE II"))
        assertEquals("Cap. ALLAMANO", shortTurinPlaceName("Cap. ALLAMANO"))
        assertEquals("Cap. Allamano", shortTurinPlaceName("CAP. ALLAMANO"))
        assertEquals("Via Siccardi", shortTurinPlaceName("CENTRO, VIA SICCARDI"))
        assertEquals("P.za Castello", shortTurinPlaceName("P.ZA CASTELLO"))
        assertEquals("Politecnico", shortTurinPlaceName("Fermata 3284 - POLITECNICO"))
        assertEquals("Santa Rita", shortTurinPlaceName("Fermata 317 - SANTA RITA"))
    }

    @Test
    fun squareWidgetSafeAreaNeverClipsRouteBehindPills() {
        val pattern = RoutePattern(
            id = "12_0",
            name = "MIRAFIORI",
            directionId = 0,
            segments = listOf(
                listOf(
                    GeoPoint(45.018, 7.608),
                    GeoPoint(45.055, 7.655),
                    GeoPoint(45.098, 7.712),
                ),
            ),
        )
        val sizePx = 600
        val cam = WebMercator.computeAutoFitCamera(
            vehicles = emptyList(),
            patterns = listOf(pattern),
            viewportWidthPx = sizePx,
            viewportHeightPx = sizePx,
            paddingFraction = 0.18,
            maxZoom = 13.6,
            topPaddingFraction = 0.27,
            bottomPaddingFraction = 0.19,
        )
        for (pt in pattern.segments.first()) {
            val (px, py) = WebMercator.latLonToScreenOffset(pt.lat, pt.lon, cam, sizePx.toFloat(), sizePx.toFloat())
            assertTrue("X out of safe box: $px", px in (sizePx * 0.17f)..(sizePx * 0.83f))
            assertTrue("Y out of safe box: $py", py in (sizePx * 0.26f)..(sizePx * 0.82f))
        }
    }

    @Test
    fun resolvesMissingAndInvertedBusDirectionFromRouteGeometry() {
        // Two-way Turin corridor: Dir 0 goes North-East (bearing ~37°), Dir 1 goes South-West (bearing ~217°)
        val dir0NorthEast = RoutePattern(
            id = "12_0",
            name = "PORTA NUOVA",
            directionId = 0,
            segments = listOf(
                listOf(
                    GeoPoint(45.0450, 7.6450),
                    GeoPoint(45.0550, 7.6550),
                    GeoPoint(45.0650, 7.6650),
                ),
            ),
        )
        val dir1SouthWest = RoutePattern(
            id = "12_1",
            name = "MIRAFIORI NORD",
            directionId = 1,
            segments = listOf(
                listOf(
                    GeoPoint(45.0650, 7.6652),
                    GeoPoint(45.0550, 7.6552),
                    GeoPoint(45.0450, 7.6452),
                ),
            ),
        )
        val patterns = listOf(dir0NorthEast, dir1SouthWest)

        // 1. Bus #2411 moving SW with missing directionId=null -> must resolve to Cyan (1)
        val nullDirSwBus = sampleBus("2411", 45.0550, 7.6551, 1_700_000_000L).copy(
            directionId = null,
            bearing = 216f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(nullDirSwBus, patterns))

        // 2. Bus moving NE with missing directionId=null -> must resolve to Gold (0)
        val nullDirNeBus = sampleBus("9014", 45.0550, 7.6551, 1_700_000_000L).copy(
            directionId = null,
            bearing = 36f,
        )
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(nullDirNeBus, patterns))

        // 3. Bus with stale/inverted directionId=0 while physically heading SW -> must correct to Cyan (1)
        val invertedBus = sampleBus("3312", 45.0550, 7.6551, 1_700_000_000L).copy(
            directionId = 0,
            bearing = 218f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(invertedBus, patterns))
    }

    @Test
    fun findsCurrentStopOnlyWhenBusIsPhysicallyAtStop() {
        val originStop = TransitStop(
            stopId = "100",
            stopCode = "100",
            name = "VITTORIO EMANUELE II",
            lat = 45.0630,
            lon = 7.6780,
            directionId = 1,
            sequence = 0,
        )
        val largoOrbassano = TransitStop(
            stopId = "317",
            stopCode = "317",
            name = "LARGO ORBASSANO",
            lat = 45.0510,
            lon = 7.6510,
            directionId = 1,
            sequence = 5,
        )
        val pattern = RoutePattern(
            id = "12_1",
            name = "MIRAFIORI NORD",
            directionId = 1,
            segments = listOf(listOf(GeoPoint(45.0630, 7.6780), GeoPoint(45.0510, 7.6510))),
            stops = listOf(originStop, largoOrbassano),
        )

        // Bus physically right at Largo Orbassano (~30m away), even if feed keeps distant origin in nextStopId
        val busAtStop = sampleBus("2411", 45.0512, 7.6512, 1_700_000_000L).copy(
            directionId = 1,
            stopId = null,
            nextStopId = "100",
        )
        val found = GttFleetAnalyzer.findCurrentStop(busAtStop, listOf(pattern), resolvedDirectionId = 1)
        assertNotNull(found)
        assertEquals("LARGO ORBASSANO", found?.name)

        // Bus mid-route (~500m from every stop) with stale departure stopId="100" -> MUST return null!
        val busMidRoute = sampleBus("2411", 45.0565, 7.6635, 1_700_000_000L).copy(
            directionId = 1,
            stopId = "100",
            nextStopId = "100",
        )
        assertNull(GttFleetAnalyzer.findCurrentStop(busMidRoute, listOf(pattern), resolvedDirectionId = 1))
    }

    @Test
    fun toleratesShortTrafficStopAndFlags4MinBlockedWhileDroppingMatoOnlyPhantoms() {
        val now = 1_700_000_000_000L
        val nowSec = now / 1000L
        val terminusStart = TransitStop(
            stopId = "10",
            stopCode = "10",
            name = "CAP. ALLAMANO",
            lat = 45.0330,
            lon = 7.6190,
            directionId = 0,
            sequence = 0,
        )
        val terminusEnd = TransitStop(
            stopId = "90",
            stopCode = "90",
            name = "PORTA NUOVA",
            lat = 45.0620,
            lon = 7.6760,
            directionId = 0,
            sequence = 10,
        )
        val pattern = RoutePattern(
            id = "12_0",
            name = "PORTA NUOVA",
            directionId = 0,
            segments = listOf(
                listOf(
                    GeoPoint(45.0330, 7.6190),
                    GeoPoint(45.0480, 7.6480),
                    GeoPoint(45.0620, 7.6760),
                ),
            ),
            stops = listOf(terminusStart, terminusEnd),
        )
        val patterns = listOf(pattern)

        // 1. Mid-route MaTO-only bus stationary for 2m10s (normal traffic light) -> NOT stuck, NO map !, NOT deleted
        val mato2Min = sampleBus("9050", 45.0480, 7.6480, nowSec - 5L, stationarySinceMillis = now - 130_000L).copy(
            sourceName = "MaTO Live",
            contributingSources = setOf("MaTO Live"),
            speedKmh = 0f,
        )
        val h2Min = GttFleetAnalyzer.assess(mato2Min, patterns, now)
        assertFalse(h2Min.isStuck)
        assertFalse(h2Min.showBlockedWarningOnMap)
        assertFalse(GttFleetAnalyzer.isConfirmedMatoPhantom(mato2Min, patterns, now))

        // 2. Mid-route MaTO-only bus stationary for 4m15s -> stuck + map ! warning + CONFIRMED PHANTOM -> filtered out
        val mato4MinPhantom = mato2Min.copy(
            vehicleId = "9051",
            label = "9051",
            stationarySinceMillis = now - 255_000L,
        )
        val h4Min = GttFleetAnalyzer.assess(mato4MinPhantom, patterns, now)
        assertTrue(h4Min.isStuck)
        assertTrue(h4Min.showBlockedWarningOnMap)
        try {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ITALIAN)
            assertEquals(
                "Vettura ferma da 4 min senza movimento — il segnale potrebbe essere bloccato.",
                h4Min.warningMessage(),
            )
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ENGLISH)
            assertEquals(
                "Stationary for 4 min without movement — GPS signal may be frozen.",
                h4Min.warningMessage(),
            )
        } finally {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.AUTO)
        }
        assertTrue(GttFleetAnalyzer.isConfirmedMatoPhantom(mato4MinPhantom, patterns, now))

        // 3. Corroborated or non-official-online MaTO bus stationary for 5 min AT TERMINUS -> Capolinea, NO !
        val matoTerminus = sampleBus("9052", 45.0621, 7.6761, nowSec - 5L, stationarySinceMillis = now - 300_000L).copy(
            sourceName = "MaTO Live",
            contributingSources = setOf("MaTO Live"),
            speedKmh = 0f,
        )
        val hTerminus = GttFleetAnalyzer.assess(matoTerminus, patterns, now)
        assertFalse(hTerminus.isStuck)
        assertFalse(hTerminus.showBlockedWarningOnMap)
        assertTrue(hTerminus.isAtTerminus)
        assertFalse(GttFleetAnalyzer.isConfirmedMatoPhantom(matoTerminus, patterns, now, healthyOfficialGtfsOnline = false))

        // 4. Multi-source bus stationary for 4m15s -> flagged stuck/! on map, NEVER deleted by MaTO-only phantom filter
        val multiSourceBus = mato4MinPhantom.copy(
            vehicleId = "9053",
            label = "9053",
            sourceName = "MaTO Live",
            contributingSources = setOf("MaTO Live", "GTT Ufficiale"),
        )
        assertFalse(GttFleetAnalyzer.isConfirmedMatoPhantom(multiSourceBus, patterns, now))

        // 5. Safety: if routePatterns is empty and stationary < 30 min, never assume terminus vs mid-route -> keep vehicle
        assertFalse(GttFleetAnalyzer.isConfirmedMatoPhantom(mato4MinPhantom, emptyList(), now))

        val surviving = GttFleetAnalyzer.filterOutConfirmedMatoPhantoms(
            vehicles = listOf(mato2Min, mato4MinPhantom, matoTerminus, multiSourceBus),
            routePatterns = patterns,
            nowMillis = now,
        )
        assertEquals(listOf("9050", "9052", "9053"), surviving.map { it.vehicleId })
    }

    @Test
    fun preventsFirstMovementAndTerminusDirectionFlips() {
        // Dir 0 (Gold): South (45.0350, 7.6450) -> North (45.0650, 7.6450)
        // Dir 1 (Cyan): North (45.0650, 7.6452) -> South (45.0350, 7.6452)
        val stopSouthOut = TransitStop(
            stopId = "S0",
            stopCode = "S0",
            name = "CAP. SUD PARTENZA",
            lat = 45.0350,
            lon = 7.6450,
            directionId = 0,
            sequence = 0,
        )
        val stopMidNorthbound = TransitStop(
            stopId = "M0",
            stopCode = "M0",
            name = "CORSO UNIONE NORD",
            lat = 45.0480,
            lon = 7.6450,
            directionId = 0,
            sequence = 4,
        )
        val stopNorthIn = TransitStop(
            stopId = "N1",
            stopCode = "N1",
            name = "CAP. NORD PARTENZA",
            lat = 45.0650,
            lon = 7.6452,
            directionId = 1,
            sequence = 0,
        )
        val stopMidSouthbound = TransitStop(
            stopId = "M1",
            stopCode = "M1",
            name = "CORSO UNIONE SUD",
            lat = 45.0520,
            lon = 7.6452,
            directionId = 1,
            sequence = 4,
        )
        val dir0 = RoutePattern(
            id = "4_0",
            name = "FALCHERA",
            directionId = 0,
            segments = listOf(listOf(GeoPoint(45.0350, 7.6450), GeoPoint(45.0500, 7.6450), GeoPoint(45.0650, 7.6450))),
            stops = listOf(stopSouthOut, stopMidNorthbound),
        )
        val dir1 = RoutePattern(
            id = "4_1",
            name = "STRADA DEL DROSSO",
            directionId = 1,
            segments = listOf(listOf(GeoPoint(45.0650, 7.6452), GeoPoint(45.0500, 7.6452), GeoPoint(45.0350, 7.6452))),
            stops = listOf(stopNorthIn, stopMidSouthbound),
        )
        val patterns = listOf(dir0, dir1)

        // 1. Stationary bus at North terminus (Dir 1 origin) with missing directionId & bearing
        //    Must resolve immediately to Cyan (1) BEFORE first movement instead of defaulting to null/Gold!
        val waitingAtNorthCap = sampleBus("6012", 45.0648, 7.6451, 1_700_000_000L).copy(
            directionId = null,
            bearing = null,
            speedKmh = 0f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(waitingAtNorthCap, patterns))

        // 2. Stationary bus mid-corridor with unique nextStopId on Dir 1 resolves to Cyan (1) without bearing
        val stationaryWithNextStop = sampleBus("6013", 45.0550, 7.6451, 1_700_000_000L).copy(
            directionId = null,
            bearing = null,
            nextStopId = "M1",
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(stationaryWithNextStop, patterns))

        // 3. Bus previously resolved to Cyan (1) enters a tight ~90° side-street turn (bearing = 90°)
        //    Hysteresis must hold Cyan (1) rather than flipping to null (Gold)
        val cornerBus = sampleBus("6014", 45.0500, 7.6451, 1_700_000_000L).copy(
            directionId = null,
            bearing = 90f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(cornerBus, patterns, previousDirectionId = 1))

        //    ...yet when the same bus genuinely reverses North (bearing = 0° along Dir 0), it flips to 0
        val reversedBus = cornerBus.copy(bearing = 0f)
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(reversedBus, patterns, previousDirectionId = 1))

        // 4. Bay-exit turnaround inside terminus (<125m): explicit directionId=1 must NOT be inverted on a 122° pivot
        val bayExitPivot = sampleBus("6015", 45.0649, 7.6452, 1_700_000_000L).copy(
            directionId = 1,
            bearing = 58f, // 122° from southbound 180°, 58° from northbound 0°
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(bayExitPivot, patterns))

        // 5. Real-world GTT/MaTO MQTT case (#9035 at capolinea): directionId=null, bus parked in terminus bay (~22m)
        //    still holding its inbound arrival bearing (0° north) -> MUST resolve to outbound Dir 1, NOT finished Dir 0!
        val parkedWithArrivalBearing = sampleBus("9035", 45.0648, 7.6451, 1_700_000_000L).copy(
            directionId = null,
            bearing = 0f,
            speedKmh = 0f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(parkedWithArrivalBearing, patterns))

        // 6. Bus pivoting out of terminus loop (~45m from capolinea) after already being outbound at the bay:
        //    temporary turnaround bearing pointing opposite (15° north, 10 km/h) -> MUST stay outbound Dir 1!
        val bayExitNullDirPivot = sampleBus("9035", 45.0646, 7.6451, 1_700_000_000L).copy(
            directionId = null,
            bearing = 15f,
            speedKmh = 10f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(bayExitNullDirPivot, patterns, previousDirectionId = 1))

        // 6b. Cold-start bus mid-turnaround sideways (~45m from capolinea, bearing = 95°) -> prefers outbound Dir 1
        val coldStartSidewaysPivot = bayExitNullDirPivot.copy(bearing = 95f)
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(coldStartSidewaysPivot, patterns))

        // 7. Bus genuinely arriving inbound ~95m before North capolinea at cruise speed (22 km/h, bearing 0° north)
        //    must still classify as inbound Dir 0 until it enters the capolinea bay and stops.
        val arrivingInboundAtSpeed = sampleBus("9035", 45.06415, 7.6450, 1_700_000_000L).copy(
            directionId = null,
            bearing = 0f,
            speedKmh = 22f,
        )
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(arrivingInboundAtSpeed, patterns, previousDirectionId = 0))

        // 8. Slow arriving bus crawling in traffic (8 km/h), paused at a red light (0 km/h), or from GTFS-RT
        //    without speed (null) ~65m before North capolinea MUST stay inbound Dir 0 (never drop the last arrival!)
        val crawlingInboundTraffic = sampleBus("9035", 45.0644, 7.6450, 1_700_000_000L).copy(
            directionId = null,
            bearing = 0f,
            speedKmh = 8f,
        )
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(crawlingInboundTraffic, patterns, previousDirectionId = 0))
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(crawlingInboundTraffic, patterns, previousDirectionId = null))
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(crawlingInboundTraffic.copy(speedKmh = 0f), patterns))
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(crawlingInboundTraffic.copy(speedKmh = null), patterns))
    }

    @Test
    fun resolvesDirectionAcrossLShapedAndBlockLoopTerminusGeometries() {
        // A. L-shaped (90°) terminus: Dir 0 arrives North (0°), Dir 1 departs East (90°) from the corner
        val lDir0 = RoutePattern(
            id = "L_0",
            name = "15",
            directionId = 0,
            segments = listOf(listOf(GeoPoint(45.0500, 7.6450), GeoPoint(45.0650, 7.6450))),
            stops = listOf(
                TransitStop("L_S", "L_S", "SOUTH", 45.0500, 7.6450, 0),
                TransitStop("L_CAP_IN", "L_CAP_IN", "CORNER CAP IN", 45.0650, 7.6450, 0),
            ),
        )
        val lDir1 = RoutePattern(
            id = "L_1",
            name = "15",
            directionId = 1,
            segments = listOf(listOf(GeoPoint(45.0650, 7.6452), GeoPoint(45.0650, 7.6600))),
            stops = listOf(
                TransitStop("L_CAP_OUT", "L_CAP_OUT", "CORNER CAP OUT", 45.0650, 7.6452, 1),
                TransitStop("L_E", "L_E", "EAST", 45.0650, 7.6600, 1),
            ),
        )
        val lPatterns = listOf(lDir0, lDir1)

        // Slow arriving bus 70m south of L-shaped terminus (10 km/h, bearing 0°) -> MUST stay inbound Dir 0
        val lArrivingSlow = sampleBus("6020", 45.06435, 7.6450, 1_700_000_000L).copy(
            directionId = null,
            bearing = 0f,
            speedKmh = 10f,
        )
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(lArrivingSlow, lPatterns))

        // Bus parked in the corner bay (15m away, speed 0, stale arrival bearing 0°) -> MUST resolve outbound Dir 1
        val lParkedInBay = lArrivingSlow.copy(latitude = 45.06488, speedKmh = 0f)
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(lParkedInBay, lPatterns))

        // Bus turning East along outbound branch (25m east of corner, bearing 85°) -> MUST resolve outbound Dir 1
        val lDepartingEast = sampleBus("6020", 45.0650, 7.6455, 1_700_000_000L).copy(
            directionId = null,
            bearing = 85f,
            speedKmh = 12f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(lDepartingEast, lPatterns))

        // B. Block-loop piazza terminus: Dir 0 ends on North side heading East (90°),
        //    Dir 1 starts ~88m South on opposite side of the piazza heading West (270°).
        val bDir0 = RoutePattern(
            id = "B_0",
            name = "12",
            directionId = 0,
            segments = listOf(listOf(GeoPoint(45.0650, 7.6300), GeoPoint(45.0650, 7.6450))),
            stops = listOf(
                TransitStop("B_W0", "B_W0", "WEST START", 45.0650, 7.6300, 0),
                TransitStop("B_IN", "B_IN", "PIAZZA ARRIVI", 45.0650, 7.6450, 0),
            ),
        )
        val bDir1 = RoutePattern(
            id = "B_1",
            name = "12",
            directionId = 1,
            segments = listOf(listOf(GeoPoint(45.0642, 7.6450), GeoPoint(45.0642, 7.6300))),
            stops = listOf(
                TransitStop("B_OUT", "B_OUT", "PIAZZA PARTENZE", 45.0642, 7.6450, 1),
                TransitStop("B_W1", "B_W1", "WEST END", 45.0642, 7.6300, 1),
            ),
        )
        val bPatterns = listOf(bDir0, bDir1)

        // Slow arriving bus 55m West of arrival stop (9 km/h, bearing 90° East) -> MUST stay inbound Dir 0
        val bArrivingSlow = sampleBus("9050", 45.0650, 7.6443, 1_700_000_000L).copy(
            directionId = null,
            bearing = 90f,
            speedKmh = 9f,
        )
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(bArrivingSlow, bPatterns))

        // Bus pulling into the separate outbound departure bay on South side (~10m away, even with stale East bearing) -> Dir 1
        val bAtSeparateOutboundBay = sampleBus("9050", 45.0642, 7.6449, 1_700_000_000L).copy(
            directionId = null,
            bearing = 90f,
            speedKmh = 8f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(bAtSeparateOutboundBay, bPatterns))

        // Bus curving South across the East side of the piazza between arrival & departure bays (bearing 180°) -> Dir 1
        val bLoopingAcrossPiazza = sampleBus("9050", 45.0646, 7.6450, 1_700_000_000L).copy(
            directionId = null,
            bearing = 180f,
            speedKmh = 11f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(bLoopingAcrossPiazza, bPatterns))
    }

    @Test
    fun activelyDepartingBusDoesNotFlickerBackToTerminusNearCapolinea() {
        val now = 1_796_039_256_000L
        val nowSec = now / 1000L
        // Terminus stop at (45.0636, 7.6771), route heading west
        val terminusStop = TransitStop("cap", "cap", "ALLASON CAP", 45.0636, 7.6771, 0)
        val nextStop = TransitStop("s2", "s2", "VIA ROMA", 45.0636, 7.6671, 0)
        val pattern = RoutePattern(
            id = "12_dir0",
            name = "12",
            directionId = 0,
            segments = listOf(listOf(GeoPoint(45.0636, 7.6771), GeoPoint(45.0636, 7.6671))),
            stops = listOf(terminusStop, nextStop),
        )

        // 1. Bus actively departing ~55m out of bay, momentary slow speed 8 km/h (e.g. exit turn), moved 4s ago -> Moving (NOT terminus!)
        val departingSlowTurn = sampleBus("9046", 45.0636, 7.6764, nowSec - 3L).copy(
            speedKmh = 8f,
            bearing = 270f,
            stationarySinceMillis = null,
            lastMovedAtMillis = now - 4_000L,
        )
        assertFalse(
            "Departing bus 55m out with recent motion must stay Moving instead of flickering to Terminus",
            GttFleetAnalyzer.assess(departingSlowTurn, listOf(pattern), now).isAtTerminus,
        )

        // 2. Bus paused briefly (3s) at a crosswalk ~110m from terminus with speed 2 km/h -> still Moving (NOT terminus!)
        val crosswalkPause = departingSlowTurn.copy(
            longitude = 7.6757, // ~110m west of terminus
            speedKmh = 2f,
            lastMovedAtMillis = now - 6_000L,
        )
        assertFalse(
            "Brief slow-down 110m from terminus must NOT flicker back to Terminus",
            GttFleetAnalyzer.assess(crosswalkPause, listOf(pattern), now).isAtTerminus,
        )

        // 3. Bus genuinely parked inside capolinea bay (~10m away, stationary 40s, speed 0) -> Terminus!
        val parkedInBay = sampleBus("9046", 45.0636, 7.6770, nowSec - 5L, stationarySinceMillis = now - 40_000L).copy(
            speedKmh = 0f,
            bearing = 270f,
            lastMovedAtMillis = now - 45_000L,
        )
        assertTrue(
            "Parked bus in capolinea bay must remain At Terminus",
            GttFleetAnalyzer.assess(parkedInBay, listOf(pattern), now).isAtTerminus,
        )

        // 4. Real Line 12 #2415 case: slow 9 km/h maneuver/trip rollover right at capolinea (~6m, statSec=null)
        //    must stay At Terminus instead of emitting spurious TERMINUS_EXIT + TERMINUS_ENTER 4s later
        val coreBayManeuver = sampleBus("2415", 45.06357, 7.67703, nowSec - 2L).copy(
            speedKmh = 9f,
            bearing = 275f,
            stationarySinceMillis = null,
            lastMovedAtMillis = null,
        )
        assertTrue(
            "Slow 9 km/h maneuver 6m from capolinea pole must stay At Terminus",
            GttFleetAnalyzer.assess(coreBayManeuver, listOf(pattern), now).isAtTerminus,
        )

        // 5. Real Line 12 #2415 case: bus just departed 39m–51m out of bay and pauses 1s–6s (statSec set!)
        //    must remain Moving instead of snapping back into TERMINUS_ENTER
        val briefPauseAfterDeparture39m = sampleBus("2415", 45.06360, 7.67660, nowSec - 1L).copy(
            speedKmh = 0f,
            bearing = 270f,
            stationarySinceMillis = now - 6_000L,
            lastMovedAtMillis = now - 6_000L,
        )
        assertFalse(
            "6s pause 39m out right after departing must NOT flicker back to At Terminus",
            GttFleetAnalyzer.assess(briefPauseAfterDeparture39m, listOf(pattern), now).isAtTerminus,
        )
        val oneSecPause51m = briefPauseAfterDeparture39m.copy(
            longitude = 7.67645, // ~51m west of terminus
            stationarySinceMillis = now - 1_000L,
            lastMovedAtMillis = now - 1_000L,
        )
        assertFalse(
            "1s pause 51m out right after departing must NOT flicker back to At Terminus",
            GttFleetAnalyzer.assess(oneSecPause51m, listOf(pattern), now).isAtTerminus,
        )

        // 6. Conversely, genuinely re-parking 51m from terminus for >= 20s cleanly enters At Terminus
        val parkedSecondBay51m = oneSecPause51m.copy(
            stationarySinceMillis = now - 25_000L,
            lastMovedAtMillis = now - 25_000L,
        )
        assertTrue(
            "Sustained >=20s stop within 65m bay must cleanly classify as At Terminus",
            GttFleetAnalyzer.assess(parkedSecondBay51m, listOf(pattern), now).isAtTerminus,
        )
    }

    @Test
    fun identifiesTurinTramLinesFleetNumbersAndIcons() {
        listOf("3", "4", "04", "4U", "7", "9", "9B", "10", "10/", "13", "15", "16 CS", "16CD").forEach { code ->
            assertTrue("Expected $code to be classified as tram", isTurinTramLine(code))
            assertEquals(TransitLineMode.TRAM, transitLineMode(code))
            assertEquals(ToBusIcons.Tram, ToBusIcons.vehicleForLine(code))
        }

        listOf("10N", "13+", "13N", "12", "18", "58", "STAR1").forEach { code ->
            assertFalse("Expected $code NOT to be classified as tram", isTurinTramLine(code))
            assertEquals(TransitLineMode.BUS, transitLineMode(code))
            assertEquals(ToBusIcons.DirectionsBus, ToBusIcons.vehicleForLine(code))
        }

        assertEquals(TransitLineMode.METRO, transitLineMode("M1"))
        assertEquals(ToBusIcons.Subway, ToBusIcons.vehicleForLine("METRO"))

        assertTrue(isTramFleetNumber("2815"))
        assertTrue(isTramFleetNumber("2902"))
        assertTrue(isTramFleetNumber("5012"))
        assertTrue(isTramFleetNumber("6033"))
        assertTrue(isTramFleetNumber("8040"))
        assertFalse(isTramFleetNumber("2415"))
        assertFalse(isTramFleetNumber("9065"))

        val tramOnLine4 = sampleBus("6021", 45.063, 7.677, 1_700_000_000L).copy(lineCode = "4")
        assertTrue(tramOnLine4.isTram())
        assertEquals(ToBusIcons.Tram, ToBusIcons.forVehicle(tramOnLine4))

        val busOnLine12 = sampleBus("2415", 45.063, 7.677, 1_700_000_000L).copy(lineCode = "12")
        assertFalse(busOnLine12.isTram())
        assertEquals(ToBusIcons.DirectionsBus, ToBusIcons.forVehicle(busOnLine12))

        // 2800 1st subseries (1958-1960)
        val historic2815 = GttHistoricTrams.resolveHistoricTramInfo("13", "2815")
        assertNotNull(historic2815)
        assertEquals("58-60", historic2815!!.stampText)
        assertTrue(historic2815.detailText.contains("1958–1960"))

        // Specific restored cars 2847 and 2848
        val historic2847 = GttHistoricTrams.resolveHistoricTramInfo("7", "2847")
        assertEquals("1960", historic2847?.stampText)
        assertTrue(historic2847!!.detailText.contains("2847"))

        val historic2848 = GttHistoricTrams.resolveHistoricTramInfo("7", "2848")
        assertEquals("1959", historic2848?.stampText)
        assertTrue(historic2848!!.detailText.contains("Moncenisio"))

        // 2800 2nd subseries (1982-1983, NOT 1958!) up to 2902
        val historic2875 = GttHistoricTrams.resolveHistoricTramInfo("15", "2875")
        assertEquals("82-83", historic2875?.stampText)
        assertFalse(historic2875!!.detailText.contains("1958"))
        val historic2902 = GttHistoricTrams.resolveHistoricTramInfo("3", "2902")
        assertEquals("82-83", historic2902?.stampText)

        // Generic Line 7 uses 2011 launch year (not 1958)
        val historicLine7 = GttHistoricTrams.resolveHistoricTramInfo("7", "5012")
        assertNotNull(historicLine7)
        assertEquals("2011", historicLine7!!.stampText)
        assertTrue(historicLine7.detailText.contains("2011"))

        // Verified ATTS/GTT single cars on tramway lines vs bus-line collision guards
        assertEquals("1911", GttHistoricTrams.resolveHistoricTramInfo("7", "116")?.stampText)
        assertNull(GttHistoricTrams.resolveHistoricTramInfo("58", "116"))
        assertEquals("1933", GttHistoricTrams.resolveHistoricTramInfo("7", "2592")?.stampText)
        assertNull(GttHistoricTrams.resolveHistoricTramInfo("12", "2592"))
        assertEquals("1949", GttHistoricTrams.resolveHistoricTramInfo("7", "3104")?.stampText)
        assertNull(GttHistoricTrams.resolveHistoricTramInfo("18", "3104"))
        assertEquals("1950s", GttHistoricTrams.resolveHistoricTramInfo("7", "3203")?.stampText)
        assertNull(GttHistoricTrams.resolveHistoricTramInfo("18", "3203"))

        assertNull(GttHistoricTrams.resolveHistoricTramInfo("4", "6021"))
        assertNull(GttHistoricTrams.resolveHistoricTramInfo("15", "8040"))
        assertNull(GttHistoricTrams.resolveHistoricTramInfo("12", "2415"))

        // Verified wheelchair accessibility: active low-floor vs high-floor trams, null for buses/unknowns
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.NOT_ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("7", "2848"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.NOT_ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("15", "2815"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.NOT_ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("3", "2902"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.NOT_ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("7", "116"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.NOT_ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("7", "3203"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("3", "5012"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("4", "6021"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("10", "8040"),
        )
        // Verified GTT low-floor / low-entry urban & suburban buses
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("12", "9065"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("58", "9000"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("19", "42E"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("STAR1", "53E"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("18", "9210"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("8", "9325"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("2", "9415"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("2", "9610"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("2", "9712"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("68", "1370"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("55", "3410"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("14", "3320"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("61", "3015"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("18", "820"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("30", "380"),
        )
        // Collision check: 2592 is a 1933 high-floor tram on line 7, but a low-floor CityClass on bus line 12
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.NOT_ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("7", "2592"),
        )
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("12", "2592"),
        )
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility(null, "2592"))

        // Strict guards: unverified IDs, plain digits without 'E', Classe II interurban coaches, & bus-line tram IDs
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility("12", "2415"))
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility("19", "42"))
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility("58", "116"))
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility("18", "3203"))
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility("10N", "6021"))
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility("4", "9999"))
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility("265", "4012"))
        assertNull(GttFleetAccessibility.resolveWheelchairAccessibility("265", "765"))
    }

    @Test
    fun midRouteStationaryNoiseAndModerateCurveDoNotFlipDirectionOrTerminus() {
        val dir0 = RoutePattern(
            id = "12_0",
            name = "ALLAMANO",
            directionId = 0,
            segments = listOf(listOf(GeoPoint(45.0350, 7.6450), GeoPoint(45.0500, 7.6450), GeoPoint(45.0650, 7.6450))),
            stops = emptyList(),
        )
        val dir1 = RoutePattern(
            id = "12_1",
            name = "C.SO GIULIO CESARE",
            directionId = 1,
            segments = listOf(listOf(GeoPoint(45.0650, 7.6452), GeoPoint(45.0500, 7.6452), GeoPoint(45.0350, 7.6452))),
            stops = emptyList(),
        )
        val patterns = listOf(dir0, dir1)

        // 1. Mid-route bus stopped at traffic light (stationarySinceMillis != null) with inverted GPS compass noise (0°):
        //    neither explicit declared=1 nor established previousDirectionId=1 must flip to 0!
        val stoppedWithNoisyCompass = sampleBus(
            id = "9069",
            lat = 45.0500,
            lon = 7.6451,
            timestampSeconds = 1_700_000_000L,
            stationarySinceMillis = 1_699_999_970_000L,
        ).copy(bearing = 0f, speedKmh = 0f, directionId = 1)
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(stoppedWithNoisyCompass, patterns, previousDirectionId = 1))
        assertEquals(
            1,
            GttFleetAnalyzer.resolveDirectionId(
                stoppedWithNoisyCompass.copy(directionId = null),
                patterns,
                previousDirectionId = 1,
            ),
        )

        // 2. Moving bus with previousDirectionId=1 momentarily wobbling ~118° off-track (~62° from dir0) -> holds 1
        val curveWobble = sampleBus("9069", 45.0500, 7.6451, 1_700_000_000L).copy(
            directionId = null,
            bearing = 62f,
            speedKmh = 20f,
        )
        assertEquals(1, GttFleetAnalyzer.resolveDirectionId(curveWobble, patterns, previousDirectionId = 1))

        // 3. Same moving bus genuinely turning back North (0°) cleanly flips to 0
        assertEquals(
            0,
            GttFleetAnalyzer.resolveDirectionId(curveWobble.copy(bearing = 0f), patterns, previousDirectionId = 1),
        )

        // 4. Accelerating away (>= 8 km/h) before anchorDist clears 22m (stationarySinceMillis still set):
        //    active speed overrides stationary compass protection so valid reversals don't lag.
        val acceleratingTurnaround = stoppedWithNoisyCompass.copy(
            directionId = null,
            bearing = 0f,
            speedKmh = 18f,
        )
        assertEquals(0, GttFleetAnalyzer.resolveDirectionId(acceleratingTurnaround, patterns, previousDirectionId = 1))
    }

    @Test
    fun heritageLine7Accessibility_replacementBusAndHistoricDetailsAreConsistent() {
        for (heritageId in listOf("201", "401", "2759", "3501")) {
            assertEquals(
                "Expected Line 7 heritage tram $heritageId to be NOT_ACCESSIBLE",
                GttFleetAccessibility.VehicleWheelchairAccess.NOT_ACCESSIBLE,
                GttFleetAccessibility.resolveWheelchairAccessibility("7", heritageId),
            )
        }
        assertEquals(
            GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE,
            GttFleetAccessibility.resolveWheelchairAccessibility("4", "3410"),
        )

        try {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ITALIAN)
            val info2848It = GttHistoricTrams.resolveHistoricTramInfo("7", "2848")
            assertNotNull(info2848It)
            assertTrue(info2848It!!.detailText.split("dal 2011").size - 1 <= 1)

            val standaloneIt = GttHistoricTrams.resolveHistoricTramInfo("15", "2847")
            assertNotNull(standaloneIt)
            assertTrue(standaloneIt!!.detailText.first().isUpperCase())

            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ENGLISH)
            val standaloneEn = GttHistoricTrams.resolveHistoricTramInfo("15", "2847")
            assertNotNull(standaloneEn)
            assertTrue(standaloneEn!!.detailText.first().isUpperCase())
        } finally {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.AUTO)
        }
    }

    @Test
    fun standingNoticeStaysVisibleDuringItsFirstDaysAndThenExpires() {
        // GTT alert feed, 24/12/2026: works on line 35 started three days earlier, still in force.
        val startSec = 1_797_820_200L
        val line35 = ServiceAlertInfo(
            id = "6b294e2822bb480c37805ed9",
            headerText = "Linea 35 capolinea spostato",
            descriptionText = "Dalle ore 11.00 di lunedi’ 21 dicembre 2026 e sino a nuove comunicazioni. " +
                "Causa lavori stradali in via Artom.",
            affectedLines = setOf("35"),
            activePeriods = listOf(AlertTimeRange(startSec, 1_829_426_340L)),
        )

        assertTrue(line35.isCurrentOrUpcoming(1_798_122_000L))
        assertFalse(line35.isCurrentOrUpcoming(startSec + 12L * 86_400L))
    }

    @Test
    fun oldDetoursStillInForceAreKeptApartFromRecentAlerts() {
        // Reduced from the GTT alert feed of 24/12/2026.
        val nowSec = 1_798_122_000L
        val day = 86_400L
        fun alert(id: String, line: String, header: String, desc: String, ageDays: Long) = ServiceAlertInfo(
            id = id,
            headerText = header,
            descriptionText = desc,
            affectedLines = setOf(line),
            activePeriods = listOf(AlertTimeRange(nowSec - ageDays * day, nowSec + 300L * day)),
        )
        val feed = listOf(
            alert("35new", "35", "Linea 35 capolinea spostato", "Dalle ore 11.00 di lunedi’ 21 dicembre 2026 e sino a nuove comunicazioni. Causa lavori stradali.", 3),
            alert("35old", "35", "Linea 35 capolinea arretrato via Artom.", "Lunedi' 16 Marzo 2026 dalle ore 9:00 e sino a nuove comunicazioni. Causa lavori stradali", 284),
            alert("68", "68", "Linea 68 deviata in entrambe le direzioni.", "Da mercoledi' 16 settembre 2026 dalle ore 10 e sino a nuove comunicazioni.", 100),
            alert("75", "75", "Linea 75 limitata in corso Gabetti angolo piazza Hermada.", "Dalle ore 9.00 di martedi’ 15 settembre 2026 fino a nuove a comunicazioni. Causa lavori.", 101),
            alert("st2", "ST2", "Linea Star 2 deviata in direzione corso Massimo d’Azeglio", "Da sabato 07 novembre 2026 a domenica 10 gennaio 2027.", 49),
            alert("4108", "4108", "Fermata sospesa n. 11132 (cascina Savonera)", "da mercoledì 11 giugno 2025 e sino a nuove comunicazioni", 561),
            alert("ended", "10", "Linea 10 deviata", "Da sabato 7 novembre 2026 a domenica 22 novembre 2026.", 47),
            alert("restored", "14", "Linea 14 ripristino percorso", "Da martedi' 7 luglio e sino a nuove comunicazioni", 170),
        )

        val recent = com.tobus.data.model.servicealerts.ServiceAlertOrganizer.cleanAndDeduplicate(feed, nowSec)
        val longRunning = com.tobus.data.model.servicealerts.ServiceAlertOrganizer.longRunning(feed, nowSec)

        assertEquals(listOf("35new"), recent.map { it.id })
        assertEquals(listOf("st2", "68", "75", "35old"), longRunning.map { it.id })
        // The feed period starts at publication time (a day off here): the date in the text wins.
        assertTrue(longRunning.first { it.id == "68" }.activeSinceLabel(nowSec)!!.endsWith("16/09/2026"))
    }
}
