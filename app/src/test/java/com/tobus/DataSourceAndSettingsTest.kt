package com.tobus

import com.tobus.data.realtime.merge.GttLineCatalogBuilder
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LivePollInterval
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataSourceAndSettingsTest {

    @Test
    fun defaultSettingsHaveNoHardcodedLineAndAutoDataSource() {
        val defaults = UserWidgetSettings()
        assertEquals("", defaults.selectedLine)
        assertFalse(defaults.hasSelectedLine)
        assertEquals(DataSourceMode.AUTO, defaults.dataSourceMode)
        assertFalse(defaults.dataSourceMode.isFixed)
        assertEquals(LivePollInterval.SEC_25, defaults.livePollInterval)
        assertEquals(25_000L, defaults.livePollInterval.millis)
        assertFalse(defaults.keepScreenOn)
        assertTrue(defaults.showServiceAlerts)
        assertFalse(defaults.hideInactiveOnMap)
        assertFalse(defaults.showVehicleLabels)
        assertTrue(defaults.showNearbyVehicles)
        assertTrue(defaults.showStopsOnMap)
        assertTrue(defaults.showDepotsOnMap)
        assertEquals(RouteColorPalette.TURIN_GOLD, defaults.routeColorPalette)
        assertTrue(defaults.showRouteInWidget)
        assertTrue(defaults.showFavoriteStopsInWidget)
    }

    @Test
    fun hasSelectedLineReflectsNonBlankUserChoice() {
        assertFalse(UserWidgetSettings(selectedLine = "   ").hasSelectedLine)
        assertTrue(UserWidgetSettings(selectedLine = "4").hasSelectedLine)
        assertTrue(UserWidgetSettings(selectedLine = "SF2").hasSelectedLine)
    }

    @Test
    fun dataSourceModeFromIdAndMatoStreamRoutingWork() {
        assertEquals(DataSourceMode.AUTO, DataSourceMode.fromId(null))
        assertEquals(DataSourceMode.AUTO, DataSourceMode.fromId("unknown"))
        assertEquals(DataSourceMode.MATO_LIVE, DataSourceMode.fromId("mato_live"))
        assertEquals(DataSourceMode.GTT_OFFICIAL, DataSourceMode.fromId("gtt_official"))
        assertEquals(DataSourceMode.BUSONE_PROXY, DataSourceMode.fromId("busone_proxy"))

        assertFalse(DataSourceMode.AUTO.isFixed)
        assertTrue(DataSourceMode.MATO_LIVE.isFixed)
        assertTrue(DataSourceMode.GTT_OFFICIAL.isFixed)
        assertTrue(DataSourceMode.BUSONE_PROXY.isFixed)

        assertTrue(GttRealtimeRepository.shouldRunMatoStream(DataSourceMode.AUTO))
        assertTrue(GttRealtimeRepository.shouldRunMatoStream(DataSourceMode.MATO_LIVE))
        assertFalse(GttRealtimeRepository.shouldRunMatoStream(DataSourceMode.GTT_OFFICIAL))
        assertFalse(GttRealtimeRepository.shouldRunMatoStream(DataSourceMode.BUSONE_PROXY))
    }

    @Test
    fun livePollIntervalFromSecondsResolvesCleanly() {
        assertEquals(LivePollInterval.SEC_15, LivePollInterval.fromSeconds(15))
        assertEquals(LivePollInterval.SEC_25, LivePollInterval.fromSeconds(25))
        assertEquals(LivePollInterval.SEC_45, LivePollInterval.fromSeconds(45))
        assertEquals(LivePollInterval.SEC_25, LivePollInterval.fromSeconds(999))
        assertEquals(15_000L, LivePollInterval.SEC_15.millis)
        assertEquals(45_000L, LivePollInterval.SEC_45.millis)
    }

    @Test
    fun routeColorPaletteFromIdResolvesAndFallsBack() {
        try {
            assertEquals(RouteColorPalette.TURIN_GOLD, RouteColorPalette.fromId(null))
            assertEquals(RouteColorPalette.TURIN_GOLD, RouteColorPalette.fromId("unknown"))

            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ITALIAN)
            assertEquals("Classico", RouteColorPalette.TURIN_GOLD.labelIt)
            assertEquals("Automatico", DataSourceMode.AUTO.labelIt)

            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.ENGLISH)
            assertEquals("Classic", RouteColorPalette.TURIN_GOLD.labelIt)
            assertEquals("Automatic", DataSourceMode.AUTO.labelIt)

            assertEquals(RouteColorPalette.COBALT_MAGENTA, RouteColorPalette.fromId("cobalt_amber"))
            assertEquals(
                com.tobus.data.model.servicealerts.ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES,
                UserWidgetSettings().notifyAlertCategories,
            )
            assertFalse(com.tobus.data.model.servicealerts.ServiceAlertCategory.INFO in UserWidgetSettings().notifyAlertCategories)

            val unorderedColorPairs = mutableSetOf<Set<Int>>()
            RouteColorPalette.entries.forEach { palette ->
                assertEquals(palette, RouteColorPalette.fromId(palette.id))
                assertTrue(palette.primaryHex.startsWith("#"))
                assertTrue(palette.secondaryHex.startsWith("#"))
                assertTrue(palette.labelIt.isNotBlank())
                assertTrue(
                    "Palette ${palette.id} must not duplicate another palette's color pair",
                    unorderedColorPairs.add(setOf(palette.primaryArgb, palette.secondaryArgb)),
                )
            }
        } finally {
            com.tobus.core.AppLocale.setOverrideMode(com.tobus.core.DebugLocaleMode.AUTO)
        }
    }

    @Test
    fun globalLineCountsUpstreamEmptyDetectsStrictUpstreamDropWithoutHidingRealErrors() {
        fun status(id: String, online: Boolean, count: Int) = DataSourceStatus(
            id = id,
            name = id,
            isOnline = online,
            latencyMs = 30L,
            itemCount = count,
            detail = "$count",
        )

        // Exact diagnostic scenario: GTT & BusOne return HTTP 200 with 0 vehicles, while TripUpdates & MaTO confirm active service
        assertTrue(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("mato_live", online = true, count = 4),
                    status("gtt_official", online = true, count = 0),
                    status("busone_proxy", online = true, count = 0),
                    status("gtt_trip_updates", online = true, count = 139),
                ),
                dataSourceMode = DataSourceMode.AUTO,
            ),
        )

        // TripUpdates alone (e.g. opened a 0-bus line so MaTO is 0) still proves upstream GTFS-RT empty vs night 0-service
        assertTrue(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("mato_live", online = true, count = 0),
                    status("gtt_official", online = true, count = 0),
                    status("busone_proxy", online = true, count = 0),
                    status("gtt_trip_updates", online = true, count = 140),
                ),
                dataSourceMode = DataSourceMode.AUTO,
            ),
        )

        // Must stay FALSE if GTT Official or BusOne failed (HTTP/network/parser error) -> NEVER hide real errors
        assertFalse(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("mato_live", online = true, count = 4),
                    status("gtt_official", online = false, count = 0),
                    status("busone_proxy", online = true, count = 0),
                    status("gtt_trip_updates", online = true, count = 139),
                ),
                dataSourceMode = DataSourceMode.AUTO,
            ),
        )
        assertFalse(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("mato_live", online = true, count = 4),
                    status("gtt_official", online = true, count = 0),
                    status("busone_proxy", online = false, count = 0),
                    status("gtt_trip_updates", online = true, count = 139),
                ),
                dataSourceMode = DataSourceMode.AUTO,
            ),
        )

        // Must stay FALSE at 3 AM when Torino genuinely has 0 active trips and 0 MaTO vehicles
        assertFalse(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("mato_live", online = true, count = 0),
                    status("gtt_official", online = true, count = 0),
                    status("busone_proxy", online = true, count = 0),
                    status("gtt_trip_updates", online = true, count = 0),
                ),
                dataSourceMode = DataSourceMode.AUTO,
            ),
        )

        // Must stay FALSE when any global source returns vehicles, when poll is incomplete, or in fixed MaTO mode
        assertFalse(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("mato_live", online = true, count = 4),
                    status("gtt_official", online = true, count = 12),
                    status("busone_proxy", online = true, count = 0),
                    status("gtt_trip_updates", online = true, count = 139),
                ),
                dataSourceMode = DataSourceMode.AUTO,
            ),
        )
        assertFalse(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("mato_live", online = true, count = 4),
                ),
                dataSourceMode = DataSourceMode.AUTO,
            ),
        )
        assertFalse(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("mato_live", online = true, count = 4),
                    status("gtt_official", online = true, count = 0),
                    status("busone_proxy", online = true, count = 0),
                    status("gtt_trip_updates", online = true, count = 139),
                ),
                dataSourceMode = DataSourceMode.MATO_LIVE,
            ),
        )

        // Fixed GTT Official mode triggers only when GTT Official is online with 0 and TripUpdates/MaTO is active
        assertTrue(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("gtt_official", online = true, count = 0),
                    status("gtt_trip_updates", online = true, count = 85),
                ),
                dataSourceMode = DataSourceMode.GTT_OFFICIAL,
            ),
        )
        assertFalse(
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf(
                    status("gtt_official", online = false, count = 0),
                    status("gtt_trip_updates", online = true, count = 85),
                ),
                dataSourceMode = DataSourceMode.GTT_OFFICIAL,
            ),
        )
    }

    /** GTT's whole position feed on 30/12/2026 at 23:37, with trams on the road: one bus of line 67, last heard 4 minutes before. */
    @Test
    fun aFeedLeftWithOneBusIsNotACountOfTheCity() {
        val feed = (
            "0a0d0a03322e30100018938fd6d90612560a0439353330224e0a260a09323837313436343255120832333a32383a30301a08" +
                "323032363132333020002a03363755120f0d02fa334215c6a7f6401d0000004128a88dd6d906420d0a053935333055120439" +
                "353330"
            ).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val vehicles = GtfsRtProtobufParser.parseFeedMessage(feed, "GTT Ufficiale", 1_798_670_227_000L).allVehicles
        assertEquals(listOf("67"), vehicles.map { it.lineCode })

        fun isEmpty(gtt: Int, busOne: Int, trips: Int, mode: DataSourceMode = DataSourceMode.AUTO) =
            GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = listOf("gtt_official" to gtt, "busone_proxy" to busOne, "gtt_trip_updates" to trips).map { (id, count) ->
                    DataSourceStatus(id = id, name = id, isOnline = true, latencyMs = 30L, itemCount = count, detail = "$count")
                },
                dataSourceMode = mode,
            )

        assertTrue(isEmpty(gtt = vehicles.size, busOne = vehicles.size, trips = 95))
        assertTrue(isEmpty(gtt = vehicles.size, busOne = 0, trips = 95))
        assertTrue(isEmpty(gtt = vehicles.size, busOne = 0, trips = 95, mode = DataSourceMode.GTT_OFFICIAL))

        // One of the two still sees the city: its counts are good
        assertFalse(isEmpty(gtt = vehicles.size, busOne = 118, trips = 95))
        // Lowest share of vehicles in 4820 recorded reads, and BusOne's longer list of trips late in the evening
        assertFalse(isEmpty(gtt = 219, busOne = 219, trips = 361))
        assertFalse(isEmpty(gtt = 117, busOne = 118, trips = 316))
        // Deep night: few vehicles for few trips, or no trips published at all
        assertFalse(isEmpty(gtt = 1, busOne = 1, trips = 3))
        assertFalse(isEmpty(gtt = 1, busOne = 1, trips = 0))
    }
}
