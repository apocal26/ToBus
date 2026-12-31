package com.tobus

import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.ui.map.maplibre.MapLibreTransitIds
import com.tobus.ui.map.maplibre.TurinVectorStyleBuilder
import com.tobus.ui.map.maplibre.buildBusesFeatureCollection
import com.tobus.ui.map.maplibre.buildExternalBusFeatureCollection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.geojson.Point

class TurinVectorStyleAndOverlayTest {

    @Test
    fun allThemesAndSatelliteConfigurationAreValid() {
        try {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ITALIAN)
            assertEquals("Scuro", MapStyle.DARK.labelIt)
            assertEquals("Chiaro", MapStyle.POSITRON.labelIt)
            assertEquals("Classico", MapStyle.VOYAGER.labelIt)
            assertEquals("Satellite", MapStyle.SATELLITE.labelIt)

            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ENGLISH)
            assertEquals("Dark", MapStyle.DARK.labelIt)
            assertEquals("Light", MapStyle.POSITRON.labelIt)
            assertEquals("Classic", MapStyle.VOYAGER.labelIt)
            assertEquals("Satellite", MapStyle.SATELLITE.labelIt)
        } finally {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.AUTO)
        }
        assertTrue(MapStyle.DARK.isDark)
        assertTrue(MapStyle.SATELLITE.isDark)
        assertFalse(MapStyle.POSITRON.isDark)
        assertFalse(MapStyle.VOYAGER.isDark)
        assertEquals(MapStyle.SATELLITE, MapStyle.fromId("satellite"))
        assertEquals(MapStyle.DARK, MapStyle.fromId("dark"))
        // Updated on 25/12/2026: the photo comes from Regione Piemonte (CC BY 4.0) and no longer from Esri
        assertTrue(TurinVectorStyleBuilder.SATELLITE_TILE_URL.startsWith("https://opengis.csi.it/mp/regp_agea_2024?"))
        assertTrue(TurinVectorStyleBuilder.SATELLITE_TILE_URL.endsWith("&BBOX={bbox-epsg-3857}"))
        assertEquals("tobus-minor-landmarks", MapLibreTransitIds.MINOR_LANDMARKS_LAYER)

        val curated = com.tobus.ui.map.maplibre.buildCuratedTurinLandmarksFeatureCollection().features().orEmpty()
        assertTrue(curated.any { it.getStringProperty("name") == "Porta Nuova" && it.getNumberProperty("tier").toInt() == 1 })
        assertTrue(curated.any { it.getStringProperty("name") == "Porta Susa" && it.getNumberProperty("tier").toInt() == 1 })
        val moleFeature = curated.first { it.getStringProperty("name") == "Mole Antonelliana" }
        val molePt = moleFeature.geometry() as Point
        assertEquals(45.0691, molePt.latitude(), 1e-4)
        assertEquals(7.6932, molePt.longitude(), 1e-4)
        assertEquals("mole", moleFeature.getStringProperty("icon"))
        assertTrue("museo nazionale del cinema" in com.tobus.ui.map.maplibre.CURATED_EXCLUDED_VECTOR_POI_NAMES)
        assertEquals(1.25f, com.tobus.ui.map.maplibre.landmarkTextRadialOffset("mole"), 1e-4f)
        assertEquals(0.95f, com.tobus.ui.map.maplibre.landmarkTextRadialOffset(null), 1e-4f)

        assertTrue(curated.any { it.getStringProperty("name") == "Piazza Castello" })
        assertTrue(curated.any { it.getStringProperty("name") == "Parco del Valentino" })
        assertTrue(curated.any { it.getStringProperty("name") == "Politecnico di Torino" })

        val parcoRignonPt = curated.first { it.getStringProperty("name") == "Parco Rignon" }.geometry() as Point
        assertEquals(45.0436, parcoRignonPt.latitude(), 1e-4)
        assertEquals(7.6371, parcoRignonPt.longitude(), 1e-4)

        val unitoEconomiaPt = curated.first { it.getStringProperty("name") == "UniTo · Economia" }.geometry() as Point
        assertEquals(45.0374, unitoEconomiaPt.latitude(), 1e-4)
        assertEquals(7.6508, unitoEconomiaPt.longitude(), 1e-4)

        val maurizianoPt = curated.first { it.getStringProperty("name") == "Ospedale Mauriziano" }.geometry() as Point
        assertEquals(45.0518, maurizianoPt.latitude(), 1e-4)
        assertEquals(7.6656, maurizianoPt.longitude(), 1e-4)

        assertTrue(
            curated.all { feature ->
                val pt = feature.geometry() as Point
                pt.latitude() in 45.00..45.13 && pt.longitude() in 7.60..7.78
            },
        )
    }

    @Test
    fun externalFocusedBusGeneratesValidIsolatedGeoJsonWithArrowOrBusGlyph() {
        val busWithBearing = BusVehicle(
            entityId = "e-859",
            vehicleId = "859",
            label = "859",
            lineCode = "46",
            rawRouteId = "46U",
            latitude = 45.1082,
            longitude = 7.7044,
            bearing = 142f,
            speedKmh = null,
            timestampSeconds = 1_730_000_000L,
            tripId = "T46",
            directionId = 0,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        try {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ITALIAN)
            val fcArrow = buildExternalBusFeatureCollection(busWithBearing)
            val featuresArrow = fcArrow.features().orEmpty()
            assertEquals(1, featuresArrow.size)
            val f1 = featuresArrow.first()
            val pt1 = f1.geometry() as? Point
            assertNotNull(pt1)
            assertEquals(7.7044, pt1!!.longitude(), 1e-6)
            assertEquals(45.1082, pt1.latitude(), 1e-6)
            assertEquals("859", f1.getStringProperty("id"))
            assertEquals(MapLibreTransitIds.ICON_EXT_ARROW, f1.getStringProperty("icon"))
            assertEquals(142.0, f1.getNumberProperty("bearing").toDouble(), 1e-3)
            assertEquals("Linea 46 · #859", f1.getStringProperty("label"))

            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ENGLISH)
            val fcArrowEn = buildExternalBusFeatureCollection(busWithBearing)
            assertEquals("Line 46 · #859", fcArrowEn.features()!!.first().getStringProperty("label"))
        } finally {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.AUTO)
        }

        val busNoBearing = busWithBearing.copy(bearing = null)
        val fcNoDir = buildExternalBusFeatureCollection(busNoBearing)
        val f2 = fcNoDir.features()!!.first()
        assertEquals(MapLibreTransitIds.ICON_EXT_NODIR, f2.getStringProperty("icon"))
        assertEquals(0.0, f2.getNumberProperty("bearing").toDouble(), 1e-3)

        val empty = buildExternalBusFeatureCollection(null)
        assertTrue(empty.features().orEmpty().isEmpty())
    }

    @Test
    fun trackedLineBusesFeatureCollectionUsesDirectionColorsAndSelectionState() {
        val b1 = BusVehicle(
            entityId = "e-2411",
            vehicleId = "2411",
            label = "2411",
            lineCode = "12",
            rawRouteId = "12U",
            latitude = 45.0441,
            longitude = 7.6412,
            bearing = 35f,
            speedKmh = null,
            timestampSeconds = 1_730_000_000L,
            tripId = "T12A",
            directionId = 0,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        val b2 = b1.copy(entityId = "e-2412", vehicleId = "2412", label = "2412", directionId = 1, bearing = null)

        val fc = buildBusesFeatureCollection(
            vehicles = listOf(b1, b2),
            poseForBus = { Triple(it.latitude, it.longitude, it.bearing) },
            selectedVehicleId = "2411",
            busHealthById = emptyMap(),
            resolvedDirectionById = mapOf("2411" to 0, "2412" to 1),
            colorByDirection = true,
            showVehicleLabels = true,
        )
        val features = fc.features().orEmpty()
        assertEquals(2, features.size)

        assertEquals(MapLibreTransitIds.ICON_GOLD_SEL, features[0].getStringProperty("icon"))
        assertEquals("#2411", features[0].getStringProperty("label"))
        assertTrue(features[0].getBooleanProperty("isSelected"))

        assertEquals(MapLibreTransitIds.ICON_CYAN_NODIR, features[1].getStringProperty("icon"))
        assertEquals("#2412", features[1].getStringProperty("label"))
        assertFalse(features[1].getBooleanProperty("isSelected"))
    }

    @Test
    fun stopsPreserveTrueSidewalkCoordinatesAndTerminusNameStripsFermataPrefix() {
        val p0 = com.tobus.data.model.transit.RoutePattern(
            id = "p0",
            name = "Linea 12 verso Fermata 3428 - ALLASON CAP (3428)",
            directionId = 0,
            segments = listOf(
                listOf(
                    com.tobus.data.model.transit.GeoPoint(45.0500, 7.6400),
                    com.tobus.data.model.transit.GeoPoint(45.0600, 7.6400),
                ),
            ),
            stops = listOf(
                com.tobus.data.model.transit.TransitStop("100", "100", "Fermata 100 - GORIZIA", 45.0550, 7.64015, directionId = 0, sequence = 1),
                com.tobus.data.model.transit.TransitStop("3428", "3428", "Fermata 3428 - ALLASON CAP", 45.0600, 7.6400, directionId = 0, sequence = 2),
            ),
        )
        assertEquals("Allason Cap", p0.terminusName())

        assertEquals("tobus-stops-fav-star", MapLibreTransitIds.STOPS_FAV_STAR_LAYER)
        assertEquals("tobus-fav-stop-star", MapLibreTransitIds.ICON_FAV_STOP_STAR)
        assertTrue(MapLibreTransitIds.STOPS_MIN_ML_ZOOM in 10.5f..11.1f)

        val fc = com.tobus.ui.map.maplibre.buildStopsFeatureCollection(
            stops = p0.stops,
            routePatterns = listOf(p0),
            favoriteStopIds = setOf("100"),
            selectedStopId = null,
            colorByDirection = true,
        )
        val features = fc.features().orEmpty()
        assertEquals(2, features.size)
        val f100 = features.first { it.getStringProperty("stopId") == "100" }
        val f3428 = features.first { it.getStringProperty("stopId") == "3428" }
        val pt100 = f100.geometry() as Point
        assertEquals(7.64015, pt100.longitude(), 1e-6)
        assertEquals(45.0550, pt100.latitude(), 1e-6)
        assertEquals("Gorizia", f100.getStringProperty("label"))
        assertTrue(f100.getBooleanProperty("isFav"))
        assertFalse(f3428.getBooleanProperty("isFav"))
        assertTrue(f100.getBooleanProperty("isTerminus"))
        assertTrue(f3428.getBooleanProperty("isTerminus"))
    }

    /** 30/12/2026: with the metro selected each station was drawn twice, by us and by the background map. */
    @Test
    fun metroStops_carryTheStationNameOnlyOnTheMetroLine() {
        val paradiso = com.tobus.data.model.transit.TransitStop("8211", "8211", "METRO PARADISO", 45.0790, 7.5910, directionId = 0, sequence = 1)
        val pattern = com.tobus.data.model.transit.RoutePattern(id = "m", name = "m", directionId = 0, segments = emptyList(), stops = listOf(paradiso))
        fun station(line: String) = com.tobus.ui.map.maplibre.buildStopsFeatureCollection(
            stops = pattern.stops + paradiso.copy(directionId = 1),
            routePatterns = listOf(pattern),
            favoriteStopIds = emptySet(),
            selectedStopId = null,
            colorByDirection = true,
            metroStationIds = com.tobus.ui.map.maplibre.metroStationIds(line, listOf(pattern)),
        ).features().orEmpty().filter { it.hasProperty("station") }.map { it.getStringProperty("station") }

        assertEquals("one name for the two directions", listOf("Paradiso"), station("METRO"))
        assertEquals(emptyList<String>(), station("33"))
        assertTrue("until our stations are there, the background keeps its own", com.tobus.ui.map.maplibre.metroStationIds("METRO", emptyList()).isEmpty())
    }

    @Test
    fun buildStopsMarksBothStartAndEndTerminiAndPreservesRenderHierarchyOrder() {
        val stopStart = com.tobus.data.model.transit.TransitStop(
            stopId = "10",
            stopCode = "10",
            name = "CAPOLINEA PARTENZA",
            lat = 45.0500,
            lon = 7.6400,
            directionId = 0,
            sequence = 1,
        )
        val stopMidNormal = com.tobus.data.model.transit.TransitStop(
            stopId = "20",
            stopCode = "20",
            name = "FERMATA INTERMEDIA",
            lat = 45.0540,
            lon = 7.6440,
            directionId = 0,
            sequence = 2,
        )
        val stopMidFav = com.tobus.data.model.transit.TransitStop(
            stopId = "30",
            stopCode = "30",
            name = "FERMATA PREFERITA",
            lat = 45.0580,
            lon = 7.6480,
            directionId = 0,
            sequence = 3,
        )
        val stopMidSelected = com.tobus.data.model.transit.TransitStop(
            stopId = "40",
            stopCode = "40",
            name = "FERMATA SELEZIONATA",
            lat = 45.0620,
            lon = 7.6520,
            directionId = 0,
            sequence = 4,
        )
        val stopEnd = com.tobus.data.model.transit.TransitStop(
            stopId = "50",
            stopCode = "50",
            name = "CAPOLINEA ARRIVO",
            lat = 45.0660,
            lon = 7.6560,
            directionId = 0,
            sequence = 5,
        )
        val stopOtherDirNormal = com.tobus.data.model.transit.TransitStop(
            stopId = "60",
            stopCode = "60",
            name = "FERMATA RITORNO",
            lat = 45.0550,
            lon = 7.6450,
            directionId = 1,
            sequence = 2,
        )
        val patternDir0 = com.tobus.data.model.transit.RoutePattern(
            id = "p0",
            name = "Andata",
            directionId = 0,
            segments = listOf(
                listOf(
                    com.tobus.data.model.transit.GeoPoint(45.0500, 7.6400),
                    com.tobus.data.model.transit.GeoPoint(45.0660, 7.6560),
                ),
            ),
            stops = listOf(stopStart, stopMidNormal, stopMidFav, stopMidSelected, stopEnd),
        )
        val patternDir1 = com.tobus.data.model.transit.RoutePattern(
            id = "p1",
            name = "Ritorno",
            directionId = 1,
            segments = listOf(
                listOf(
                    com.tobus.data.model.transit.GeoPoint(45.0660, 7.6560),
                    com.tobus.data.model.transit.GeoPoint(45.0500, 7.6400),
                ),
            ),
            stops = listOf(
                stopEnd.copy(stopId = "51", stopCode = "51", directionId = 1, sequence = 1),
                stopOtherDirNormal,
                stopStart.copy(stopId = "11", stopCode = "11", directionId = 1, sequence = 3),
            ),
        )

        // Pass stops in deliberately scrambled order to ensure explicit sorting governs output order
        val fc = com.tobus.ui.map.maplibre.buildStopsFeatureCollection(
            stops = listOf(
                stopMidSelected,
                stopEnd,
                stopMidFav,
                stopStart,
                stopMidNormal,
                stopOtherDirNormal,
            ),
            routePatterns = listOf(patternDir0, patternDir1),
            favoriteStopIds = setOf("30"),
            selectedStopId = "40",
            colorByDirection = true,
            highlightedDirectionId = 0,
        )

        val features = fc.features().orEmpty()
        assertEquals(6, features.size)

        val byId = features.associateBy { it.getStringProperty("stopId") }
        // Both first (10) and last (50) stops of patternDir0 are flagged as termini
        assertTrue(byId.getValue("10").getBooleanProperty("isTerminus"))
        assertTrue(byId.getValue("50").getBooleanProperty("isTerminus"))
        // Intermediate stops are NOT termini
        assertFalse(byId.getValue("20").getBooleanProperty("isTerminus"))
        assertFalse(byId.getValue("30").getBooleanProperty("isTerminus"))
        assertFalse(byId.getValue("40").getBooleanProperty("isTerminus"))
        assertFalse(byId.getValue("60").getBooleanProperty("isTerminus"))

        // Render order: dimmed normal (60) < active normal (20) < termini (10, 50) < favorite (30) < selected (40)
        val orderedIds = features.map { it.getStringProperty("stopId") }
        val idxDimmedNormal = orderedIds.indexOf("60")
        val idxNormal = orderedIds.indexOf("20")
        val idxStartTerminus = orderedIds.indexOf("10")
        val idxEndTerminus = orderedIds.indexOf("50")
        val idxFav = orderedIds.indexOf("30")
        val idxSelected = orderedIds.indexOf("40")

        assertTrue(idxDimmedNormal < idxNormal)
        assertTrue(idxNormal < idxStartTerminus)
        assertTrue(idxNormal < idxEndTerminus)
        assertTrue(idxStartTerminus < idxFav)
        assertTrue(idxEndTerminus < idxFav)
        assertTrue(idxFav < idxSelected)
    }

    @Test
    fun busesGeoJson_separatesDepotOffRouteAndStaleWarningIcons() {
        fun mkBus(id: String) = BusVehicle(
            entityId = "e-$id",
            vehicleId = id,
            label = id,
            lineCode = "4",
            rawRouteId = "4U",
            latitude = 45.0600,
            longitude = 7.6700,
            bearing = 90f,
            speedKmh = 10f,
            timestampSeconds = 1_730_000_000L,
            tripId = "T4-$id",
            directionId = 0,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )

        val depotBus = mkBus("8032")
        val offRouteBus = mkBus("6012")
        val staleBus = mkBus("8011")

        val healthMap = mapOf(
            depotBus.vehicleId to com.tobus.data.model.fleet.VehicleHealthAssessment(
                depotName = "Deposito Nizza",
                isStaleGps = false,
                isStuck = false,
                isOffRoute = true,
                gpsAgeSeconds = 5L,
                stationarySeconds = 120L,
            ),
            offRouteBus.vehicleId to com.tobus.data.model.fleet.VehicleHealthAssessment(
                depotName = null,
                isStaleGps = false,
                isStuck = false,
                isOffRoute = true,
                gpsAgeSeconds = 5L,
                stationarySeconds = 0L,
            ),
            staleBus.vehicleId to com.tobus.data.model.fleet.VehicleHealthAssessment(
                depotName = null,
                isStaleGps = true,
                isStuck = false,
                isOffRoute = false,
                gpsAgeSeconds = 400L,
                stationarySeconds = 300L,
            ),
        )

        val fcUnselected = buildBusesFeatureCollection(
            vehicles = listOf(depotBus, offRouteBus, staleBus),
            poseForBus = { Triple(it.latitude, it.longitude, it.bearing) },
            selectedVehicleId = null,
            busHealthById = healthMap,
            resolvedDirectionById = emptyMap(),
            colorByDirection = false,
            showVehicleLabels = false,
        )
        val iconById = fcUnselected.features().orEmpty().associate {
            it.getStringProperty("id") to it.getStringProperty("icon")
        }
        assertEquals(MapLibreTransitIds.ICON_DEPOT, iconById["8032"])
        assertEquals(MapLibreTransitIds.ICON_OFF_ROUTE, iconById["6012"])
        assertEquals(MapLibreTransitIds.ICON_STALE, iconById["8011"])

        val fcOffRouteSel = buildBusesFeatureCollection(
            vehicles = listOf(offRouteBus),
            poseForBus = { Triple(it.latitude, it.longitude, it.bearing) },
            selectedVehicleId = "6012",
            busHealthById = healthMap,
            resolvedDirectionById = emptyMap(),
            colorByDirection = false,
            showVehicleLabels = false,
        )
        assertEquals(
            MapLibreTransitIds.ICON_OFF_ROUTE_SEL,
            fcOffRouteSel.features()!!.first().getStringProperty("icon"),
        )
    }
}
