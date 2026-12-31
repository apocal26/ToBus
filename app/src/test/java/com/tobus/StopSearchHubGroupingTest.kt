package com.tobus

import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.stopsearch.StopLineChipTier
import com.tobus.ui.stopsearch.StopSearchGrouping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StopSearchHubGroupingTest {

    @Test
    fun groupStopsIntoHubs_mergesNearbyHomonymsAndSplitsDistantOnes() {
        val pnNord = StopSearchEntry(
            stopId = "40",
            stopCode = "40",
            name = "PORTA NUOVA",
            lat = 45.0622,
            lon = 7.6786,
            lines = listOf("4", "12", "55"),
            headsigns = listOf("Falchera", "Allason Cap"),
            lineHeadsigns = mapOf("4" to "Falchera", "12" to "Allason Cap", "55" to "Vanchiglia"),
        )
        val pnSud = StopSearchEntry(
            stopId = "41",
            stopCode = "41",
            name = "PORTA NUOVA",
            lat = 45.0616,
            lon = 7.6789,
            lines = listOf("12", "68"),
            headsigns = listOf("Allamano", "Cafasso"),
            lineHeadsigns = mapOf("12" to "Allamano", "68" to "Cafasso"),
        )
        val farSameName = StopSearchEntry(
            stopId = "9999",
            stopCode = "9999",
            name = "PORTA NUOVA",
            lat = 45.0800, // > 1.9 km away
            lon = 7.6900,
            lines = listOf("51"),
            headsigns = listOf("Park Stura"),
            lineHeadsigns = mapOf("51" to "Park Stura"),
        )

        val hubs = StopSearchGrouping.groupStopsIntoHubs(
            entries = listOf(pnNord, pnSud, farSameName),
            query = "Porta Nuova 12",
            selectedLine = "12",
            favoriteLines = setOf("55"),
            favoriteStopIds = setOf("41"),
            userLat = 45.0620,
            userLon = 7.6787,
        )

        assertEquals(2, hubs.size)
        val mainHub = hubs.first()
        assertEquals(2, mainHub.poles.size)
        assertTrue(mainHub.isMultiPole)
        assertEquals(1, hubs[1].poles.size)

        // Exact per-line direction resolution for line 12 on each pole
        val pole40 = mainHub.poles.first { it.entry.stopId == "40" }
        val pole41 = mainHub.poles.first { it.entry.stopId == "41" }
        assertEquals("12", pole40.focusLineCode)
        assertEquals("Allason Cap", pole40.primaryDirectionLabel)
        assertEquals("12", pole41.focusLineCode)
        assertEquals("Allamano", pole41.primaryDirectionLabel)
        assertTrue(pole41.isFavoriteStop)

        // Line 12 matches both query & active line -> first chip tier is QUERY_MATCH
        assertEquals("12", pole40.visibleLines.first().code)
        assertEquals(StopLineChipTier.QUERY_MATCH, pole40.visibleLines.first().tier)
        val fav55Chip = pole40.visibleLines.firstOrNull { it.code == "55" }
        assertNotNull(fav55Chip)
        assertEquals(StopLineChipTier.FAVORITE, fav55Chip?.tier)
    }

    @Test
    fun searchStopsWithFilter_reportsUnfilteredCountForFilterRecovery() {
        val entries = listOf(
            StopSearchEntry(
                stopId = "317",
                stopCode = "317",
                name = "SANTA RITA",
                lat = 45.0435,
                lon = 7.6382,
                lines = listOf("12", "58"),
                headsigns = listOf("Allason Cap"),
                lineHeadsigns = mapOf("12" to "Allason Cap"),
            ),
            StopSearchEntry(
                stopId = "318",
                stopCode = "318",
                name = "SANTA RITA",
                lat = 45.0438,
                lon = 7.6386,
                lines = listOf("5", "5B"),
                headsigns = listOf("Orbassano"),
                lineHeadsigns = mapOf("5" to "Orbassano"),
            ),
        )

        val activeFiltered = GtfsStaticScheduleAndSearch.searchStopsWithFilter(
            index = entries,
            query = "Santa Rita",
            preferredLine = "55",
            favoriteLines = setOf("5"),
            filterMode = StopSearchFilterMode.ACTIVE_LINE,
            userLat = null,
            userLon = null,
        )
        assertTrue(activeFiltered.results.isEmpty())
        assertEquals(2, activeFiltered.unfilteredMatchCount)

        val favFiltered = GtfsStaticScheduleAndSearch.searchStopsWithFilter(
            index = entries,
            query = "Santa Rita",
            preferredLine = "55",
            favoriteLines = setOf("5"),
            filterMode = StopSearchFilterMode.FAVORITE_LINES,
            userLat = null,
            userLon = null,
        )
        assertEquals(1, favFiltered.results.size)
        assertEquals("318", favFiltered.results.first().stopId)
        assertEquals(2, favFiltered.unfilteredMatchCount)
    }

    @Test
    fun filterHubPolesForLine_filtersMatchingPolesAndSpotlightsExactLineDirection() {
        val pnNord = StopSearchEntry(
            stopId = "40",
            stopCode = "40",
            name = "PORTA NUOVA",
            lat = 45.0622,
            lon = 7.6786,
            lines = listOf("4", "12", "55"),
            headsigns = listOf("Falchera", "Allason Cap"),
            lineHeadsigns = mapOf("4" to "Falchera", "12" to "Allason Cap", "55" to "Vanchiglia"),
        )
        val pnSud = StopSearchEntry(
            stopId = "41",
            stopCode = "41",
            name = "PORTA NUOVA",
            lat = 45.0616,
            lon = 7.6789,
            lines = listOf("12", "68"),
            headsigns = listOf("Allamano", "Cafasso"),
            lineHeadsigns = mapOf("12" to "Allamano", "68" to "Cafasso"),
        )
        val pnEst = StopSearchEntry(
            stopId = "42",
            stopCode = "42",
            name = "PORTA NUOVA",
            lat = 45.0619,
            lon = 7.6791,
            lines = listOf("55", "68"),
            headsigns = listOf("Cafasso"),
            lineHeadsigns = mapOf("55" to "Gerbido", "68" to "Cafasso"),
        )

        val hub = StopSearchGrouping.groupStopsIntoHubs(
            entries = listOf(pnNord, pnSud, pnEst),
            query = "Porta Nuova",
            selectedLine = "4",
            favoriteLines = emptySet(),
            favoriteStopIds = emptySet(),
        ).single()

        assertEquals(3, hub.poles.size)
        assertTrue(hub.allLineChips.map { it.code }.containsAll(listOf("4", "12", "55", "68")))

        // Filtering inside hub by line 55 keeps only poles 40 & 42 and spotlights line 55 headsigns
        val line55Poles = StopSearchGrouping.filterHubPolesForLine(hub, "55")
        assertEquals(listOf("40", "42"), line55Poles.map { it.entry.stopId })
        assertEquals("55", line55Poles[0].focusLineCode)
        assertEquals("Vanchiglia", line55Poles[0].primaryDirectionLabel)
        assertEquals("55", line55Poles[1].focusLineCode)
        assertEquals("Gerbido", line55Poles[1].primaryDirectionLabel)

        // Focus line badge is NOT duplicated in remainingLinesWithoutFocus
        val remaining40 = StopSearchGrouping.remainingLinesWithoutFocus(line55Poles[0])
        assertTrue(remaining40.none { it.code.equals("55", ignoreCase = true) })
        assertTrue(remaining40.any { it.code == "4" })
        assertTrue(remaining40.any { it.code == "12" })

        // Clearing filter restores all 3 poles
        assertEquals(3, StopSearchGrouping.filterHubPolesForLine(hub, null).size)
    }

    @Test
    fun groupStopsIntoHubs_groupKeyIsInvariantToFavoriteDistanceAndInputOrder() {
        val poleA = StopSearchEntry(
            stopId = "100",
            stopCode = "100",
            name = "PORTA SUSA",
            lat = 45.0721,
            lon = 7.6656,
            lines = listOf("10", "13"),
            headsigns = listOf("Massari"),
            lineHeadsigns = mapOf("10" to "Massari"),
        )
        val poleB = StopSearchEntry(
            stopId = "101",
            stopCode = "101",
            name = "PORTA SUSA",
            lat = 45.0718,
            lon = 7.6658,
            lines = listOf("10", "51"),
            headsigns = listOf("Settembrini"),
            lineHeadsigns = mapOf("10" to "Settembrini"),
        )

        val hubBefore = StopSearchGrouping.groupStopsIntoHubs(
            entries = listOf(poleA, poleB),
            query = "Porta Susa",
            selectedLine = "10",
            favoriteLines = emptySet(),
            favoriteStopIds = emptySet(),
            userLat = 45.0720,
            userLon = 7.6657,
        ).single()

        val hubAfter = StopSearchGrouping.groupStopsIntoHubs(
            entries = listOf(poleB, poleA),
            query = "Porta Susa",
            selectedLine = "10",
            favoriteLines = setOf("51"),
            favoriteStopIds = setOf("101"),
            userLat = 45.0500,
            userLon = 7.6400,
        ).single()

        assertEquals(hubBefore.groupKey, hubAfter.groupKey)
    }

    @Test
    fun groupStopsIntoHubs_hashPrefixedStopCodeDoesNotHighlightMatchingLineAsQueryMatch() {
        val stopWithLine42 = StopSearchEntry(
            stopId = "42",
            stopCode = "42",
            name = "PORTA NUOVA",
            lat = 45.0622,
            lon = 7.6786,
            lines = listOf("4", "42"),
            headsigns = listOf("Falchera", "Ventimiglia"),
            lineHeadsigns = mapOf("4" to "Falchera", "42" to "Ventimiglia"),
        )

        val hub = StopSearchGrouping.groupStopsIntoHubs(
            entries = listOf(stopWithLine42),
            query = "#42",
            selectedLine = "4",
            favoriteLines = emptySet(),
            favoriteStopIds = emptySet(),
        ).single()

        val line42Chip = hub.poles.single().visibleLines.first { it.code == "42" }
        assertTrue(
            "Pole code query '#42' must not mark line 42 as QUERY_MATCH (was ${line42Chip.tier})",
            line42Chip.tier != StopLineChipTier.QUERY_MATCH,
        )
    }
}
