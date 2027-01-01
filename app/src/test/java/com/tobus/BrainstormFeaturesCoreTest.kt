package com.tobus

import com.tobus.data.preferences.clearStopWidgetPrefs
import com.tobus.data.preferences.consumePendingPinStopWidgetConfigIfFresh
import com.tobus.data.preferences.getStopWidgetConfig
import com.tobus.data.preferences.removeFavoriteStop
import com.tobus.data.preferences.reorderFavoriteLines
import com.tobus.data.preferences.setPendingPinStopWidgetConfig
import com.tobus.data.preferences.setStopWidgetConfig
import com.tobus.data.preferences.toggleFavoriteLine
import com.tobus.data.preferences.toggleFavoriteStop
import com.tobus.data.timetable.GtfsStaticTerminusDepartures
import android.content.Context
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ApplicationProvider
import com.tobus.core.EXTRA_OPEN_STOP_ID
import com.tobus.core.EXTRA_OPEN_WIDGET_LINE
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopTimePrediction
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.launcher.AppShortcutKind
import com.tobus.launcher.AppShortcutsManager
import com.tobus.ui.linepicker.moveFavoriteLineByStep
import com.tobus.ui.map.computeFavoritePillDots
import com.tobus.ui.map.resolveNextFavoriteLineOnSwipe
import com.tobus.ui.vehiclecard.formatTerminusDepartureHint
import com.tobus.core.sortStopWidgetLineCodes
import com.tobus.widget.StopArrivalsWidgetProvider
import java.io.File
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrainstormFeaturesCoreTest {

    // -------------------------------------------------------------------------
    // Idea 1.1: Swipe favorite-line cycling on top pill
    // -------------------------------------------------------------------------

    @Test
    fun resolveNextFavoriteLineOnSwipe_cyclesWrapAroundAndHandlesEdgeCases() {
        val favs = listOf("12", "55", "5B", "12", "  ")
        assertEquals("55", resolveNextFavoriteLineOnSwipe(favs, "12", step = +1))
        assertEquals("5B", resolveNextFavoriteLineOnSwipe(favs, "12", step = -1))
        assertEquals("12", resolveNextFavoriteLineOnSwipe(favs, "5B", step = +1))
        // Current line not in favorites: +1 picks first, -1 picks last
        assertEquals("12", resolveNextFavoriteLineOnSwipe(favs, "4", step = +1))
        assertEquals("5B", resolveNextFavoriteLineOnSwipe(favs, "4", step = -1))
        // Single favorite: switches if on a different line, null if already on it
        assertEquals("12", resolveNextFavoriteLineOnSwipe(listOf("12"), "4", step = +1))
        assertNull(resolveNextFavoriteLineOnSwipe(listOf("12"), "12", step = +1))
        // Empty favorites -> null
        assertNull(resolveNextFavoriteLineOnSwipe(emptyList(), "12", step = +1))
    }

    @Test
    fun computeFavoritePillDots_andFavoriteLineReordering_workCleanly() {
        // Fewer than 2 distinct favorites -> no dots
        assertEquals(0 to -1, computeFavoritePillDots(emptyList(), "12"))
        assertEquals(0 to -1, computeFavoritePillDots(listOf("12", "12"), "12"))

        // 3 favorites -> exact dot count & active index
        assertEquals(3 to 0, computeFavoritePillDots(listOf("12", "55", "5B"), "12"))
        assertEquals(3 to 2, computeFavoritePillDots(listOf("12", "55", "5B"), "5b"))
        assertEquals(3 to -1, computeFavoritePillDots(listOf("12", "55", "5B"), "4"))

        // > 5 favorites -> capped at 5 dots with clamped mapped position
        val sevenFavs = listOf("4", "5", "5B", "12", "15", "55", "68")
        assertEquals(5 to 0, computeFavoritePillDots(sevenFavs, "4"))
        assertEquals(5 to 4, computeFavoritePillDots(sevenFavs, "68"))

        // Step helper boundaries & moves
        assertNull(moveFavoriteLineByStep(listOf("12", "55", "5B"), "12", delta = -1))
        assertNull(moveFavoriteLineByStep(listOf("12", "55", "5B"), "5B", delta = +1))
        assertEquals(
            listOf("55", "12", "5B"),
            moveFavoriteLineByStep(listOf("12", "55", "5B"), "12", delta = +1),
        )
        assertEquals(
            listOf("12", "5B", "55"),
            moveFavoriteLineByStep(listOf("12", "55", "5B"), "5B", delta = -1),
        )

        // Preferences persistence preserves reordered sequence and never drops omitted lines
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ToBusPreferences.getInstance(context)
        prefs.currentFavoriteLines().forEach { prefs.toggleFavoriteLine(it) }
        prefs.toggleFavoriteLine("5B")
        prefs.toggleFavoriteLine("55")
        prefs.toggleFavoriteLine("12")
        // Most recent added is first -> [12, 55, 5B]
        assertEquals(listOf("12", "55", "5B"), prefs.currentFavoriteLines())

        val reordered = prefs.reorderFavoriteLines(listOf("5B", "12"))
        assertEquals(listOf("5B", "12", "55"), reordered)
        assertEquals(listOf("5B", "12", "55"), prefs.currentFavoriteLines())

        // At the limit a new line is refused: it used to push the last favourite out in silence
        (60..68).forEach { prefs.toggleFavoriteLine(it.toString()) }
        val full = prefs.currentFavoriteLines()
        assertEquals(ToBusPreferences.MAX_FAVORITE_LINES, full.size)
        assertEquals(full to false, prefs.toggleFavoriteLine("14"))
        assertEquals(full, prefs.currentFavoriteLines())
        full.forEach { prefs.toggleFavoriteLine(it) }

        // The first run keeps the order of the taps
        listOf("3", "16CD", "18").forEach { prefs.toggleFavoriteLine(it, atEnd = true) }
        assertEquals(listOf("3", "16CD", "18"), prefs.currentFavoriteLines())
        prefs.currentFavoriteLines().forEach { prefs.toggleFavoriteLine(it) }
    }

    /** Stops had the same defect as lines: the 7th pushed the oldest out without a word. */
    @Test
    fun favoriteStops_overTheLimit_refuseTheNewOneAndKeepTheOldest() {
        val prefs = ToBusPreferences.getInstance(ApplicationProvider.getApplicationContext<Context>())
        prefs.currentFavoriteStops().forEach { prefs.removeFavoriteStop(it.stopId) }
        fun stop(id: Int) = FavoriteStop("$id", "$id", "Fermata $id", 45.04, 7.64, "4", 0)
        (1..ToBusPreferences.MAX_FAVORITES).forEach { prefs.toggleFavoriteStop(stop(it)) }
        val full = prefs.currentFavoriteStops()

        assertEquals(full to false, prefs.toggleFavoriteStop(stop(99)))
        assertEquals(full, prefs.currentFavoriteStops())
        assertEquals("1", prefs.currentFavoriteStops().last().stopId)

        // Removing one makes room again
        prefs.toggleFavoriteStop(stop(1))
        assertEquals(true, prefs.toggleFavoriteStop(stop(99)).second)
        prefs.currentFavoriteStops().forEach { prefs.removeFavoriteStop(it.stopId) }
    }

    // -------------------------------------------------------------------------
    // Idea 1.2: Dynamic launcher App Shortcuts
    // -------------------------------------------------------------------------

    @Test
    fun appShortcuts_buildShortcutSpecs_balancesStopsAndLinesWithinQuota() {
        val stops = listOf(
            FavoriteStop("310", "310", "Fermata 310 - OMEGNA", 45.04, 7.64, "12", 0),
            FavoriteStop("400", "400", "Politecnico", 45.06, 7.66, "55", 1),
            FavoriteStop("500", "500", "Porta Nuova", 45.06, 7.67, "4", 0),
        )
        val lines = listOf("4", "12", "55", "5B")

        val specs = AppShortcutsManager.buildShortcutSpecs(stops, lines, maxCount = 4)
        assertEquals(4, specs.size)
        // Balanced: 2 stops + 2 lines
        assertEquals(AppShortcutKind.STOP, specs[0].kind)
        assertEquals("310", specs[0].targetValue)
        assertEquals("Omegna", specs[0].shortLabel)
        assertEquals("Omegna (#310)", specs[0].longLabel)
        assertTrue(specs[0].shortLabel.length <= 18)
        assertEquals(AppShortcutKind.STOP, specs[1].kind)
        assertEquals("400", specs[1].targetValue)
        assertEquals(AppShortcutKind.LINE, specs[2].kind)
        assertEquals("4", specs[2].targetValue)
        assertTrue(specs[2].isTram)
        assertEquals("Tram 4", specs[2].longLabel)
        assertEquals(AppShortcutKind.LINE, specs[3].kind)
        assertEquals("12", specs[3].targetValue)
        assertFalse(specs[3].isTram)
        assertFalse(specs[3].longLabel.contains("live", ignoreCase = true))
        assertFalse(specs[3].longLabel.contains("tempo reale", ignoreCase = true))

        // 1 stop + 4 lines -> 1 stop + 3 lines (no wasted slot)
        val oneStopSpecs = AppShortcutsManager.buildShortcutSpecs(stops.take(1), lines, maxCount = 4)
        assertEquals(4, oneStopSpecs.size)
        assertEquals(1, oneStopSpecs.count { it.kind == AppShortcutKind.STOP })
        assertEquals(3, oneStopSpecs.count { it.kind == AppShortcutKind.LINE })

        // Empty -> empty
        assertTrue(AppShortcutsManager.buildShortcutSpecs(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun appShortcuts_syncDynamicShortcuts_publishesAndClearsShortcutsWithProperIntents() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val stops = listOf(
            FavoriteStop("317", "317", "Santa Rita", 45.04, 7.64, "12", 0),
        )
        val lines = listOf("4", "12")

        AppShortcutsManager.syncDynamicShortcuts(context, stops, lines)
        val published = ShortcutManagerCompat.getDynamicShortcuts(context).sortedBy { it.rank }
        assertEquals(3, published.size)
        assertEquals(
            "317",
            published[0].intent.getStringExtra(EXTRA_OPEN_STOP_ID),
        )
        assertEquals(
            "4",
            published[1].intent.getStringExtra(EXTRA_OPEN_WIDGET_LINE),
        )
        assertEquals(
            "12",
            published[2].intent.getStringExtra(EXTRA_OPEN_WIDGET_LINE),
        )

        // Clearing favorites removes all dynamic shortcuts
        AppShortcutsManager.syncDynamicShortcuts(context, emptyList(), emptyList())
        assertTrue(ShortcutManagerCompat.getDynamicShortcuts(context).isEmpty())
    }

    // -------------------------------------------------------------------------
    // Idea 3.2: Honest Terminus Departure Resolution
    // -------------------------------------------------------------------------

    @Test
    fun findDepartingTerminusStop_matchesReverseTurnaroundStopNearBus() {
        val dir0Start = TransitStop("100", "100", "Allamano", 45.0380, 7.6150, directionId = 0)
        val dir0End = TransitStop("200", "200", "Vittorio Emanuele", 45.0650, 7.6850, directionId = 0)
        val dir1Start = TransitStop("201", "201", "Vittorio Emanuele Cap", 45.0652, 7.6851, directionId = 1)
        val dir1End = TransitStop("101", "101", "Allamano Cap", 45.0382, 7.6152, directionId = 1)

        val patterns = listOf(
            RoutePattern("p0", "Dir 0", 0, listOf(listOf(GeoPoint(45.0380, 7.6150), GeoPoint(45.0650, 7.6850))), listOf(dir0Start, dir0End)),
            RoutePattern("p1", "Dir 1", 1, listOf(listOf(GeoPoint(45.0652, 7.6851), GeoPoint(45.0382, 7.6152))), listOf(dir1Start, dir1End)),
        )
        // Bus arrived on dir 0 at Vittorio Emanuele (~20m from dir1Start)
        val busAtEndOfDir0 = BusVehicle(
            entityId = "e1",
            vehicleId = "9007",
            label = "9007",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 0,
            latitude = 45.0651,
            longitude = 7.6850,
            bearing = 180f,
            speedKmh = 0f,
            timestampSeconds = 1_700_000_000L,
            tripId = "T_TURN",
            stopId = "200",
            status = VehicleStopStatus.STOPPED_AT,
        )
        val departing = GttFleetAnalyzer.findDepartingTerminusStop(busAtEndOfDir0, patterns, resolvedDirectionId = 0)
        assertNotNull(departing)
        assertEquals("201", departing!!.stopId)

        // Bus far from any terminus -> null
        val busMidRoute = busAtEndOfDir0.copy(latitude = 45.0500, longitude = 7.6500)
        assertNull(GttFleetAnalyzer.findDepartingTerminusStop(busMidRoute, patterns, resolvedDirectionId = 0))
    }

    @Test
    fun extractTerminusDepartureFromZip_resolvesExactTripFallbackAndRejectsExpiredCalendar() {
        val rome = TimeZone.getTimeZone("Europe/Rome")
        val nowMillis = Calendar.getInstance(rome).apply {
            set(2026, Calendar.NOVEMBER, 24, 10, 10, 0) // Tuesday
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val zipFile = File.createTempFile("gtt_term_dep_", ".zip")
        try {
            ZipOutputStream(zipFile.outputStream()).use { zos ->
                fun put(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                put(
                    "calendar.txt",
                    """
                    service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date
                    WD,1,1,1,1,1,0,0,20260101,20261231
                    SUN,0,0,0,0,0,0,1,20260101,20261231
                    """.trimIndent(),
                )
                put(
                    "routes.txt",
                    """
                    route_id,route_short_name
                    12U,12
                    """.trimIndent(),
                )
                put(
                    "trips.txt",
                    """
                    route_id,service_id,trip_id
                    12U,WD,T_EXACT
                    12U,WD,T_NEXT
                    12U,WD,T_DROPOFF
                    12U,SUN,T_SUNDAY
                    """.trimIndent(),
                )
                put(
                    "stop_times.txt",
                    """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type
                    T_DROPOFF,10:12:00,10:12:00,3428,1,1
                    T_SUNDAY,10:13:00,10:13:00,3428,1,0
                    T_NEXT,10:18:00,10:18:00,3428,1,0
                    T_EXACT,10:22:00,10:22:00,3428,1,0
                    """.trimIndent(),
                )
            }

            // 1. Exact tripId match -> isExactVehicleTrip = true at 10:22 (12 min away)
            val exact = GtfsStaticTerminusDepartures.extractTerminusDepartureFromZip(
                zipFile = zipFile,
                departingStopId = "3428",
                lineCode = "12",
                tripId = "T_EXACT",
                nowMillis = nowMillis,
            )
            assertNotNull(exact)
            assertTrue(exact!!.isExactVehicleTrip)
            assertFalse(exact.isRealtime)
            assertEquals(12, exact.minutesUntil(nowMillis))

            // 2. Unknown tripId -> falls back to earliest active non-dropoff departure (T_NEXT at 10:18, skipping T_DROPOFF & T_SUNDAY)
            val fallback = GtfsStaticTerminusDepartures.extractTerminusDepartureFromZip(
                zipFile = zipFile,
                departingStopId = "3428",
                lineCode = "12",
                tripId = "T_OTHER",
                nowMillis = nowMillis,
            )
            assertNotNull(fallback)
            assertFalse(fallback!!.isExactVehicleTrip)
            assertEquals(8, fallback.minutesUntil(nowMillis))

            // 3. Cached LineTerminusScheduleIndex resolves multiple stops in-memory with identical honesty
            val index = GtfsStaticTerminusDepartures.extractLineTerminusScheduleFromZip(
                zipFile = zipFile,
                lineCode = "12",
                nowMillis = nowMillis,
            )
            assertNotNull(index)
            val fromIndexExact = index!!.resolve("3428", "T_EXACT", nowMillis)
            assertNotNull(fromIndexExact)
            assertTrue(fromIndexExact!!.isExactVehicleTrip)
            assertEquals(12, fromIndexExact.minutesUntil(nowMillis))
            val fromIndexFallback = index.resolve("3428", null, nowMillis)
            assertNotNull(fromIndexFallback)
            assertFalse(fromIndexFallback!!.isExactVehicleTrip)
            assertEquals(8, fromIndexFallback.minutesUntil(nowMillis))

            // 4. Expired calendar year (2027) -> must return null
            val expiredNow = Calendar.getInstance(rome).apply {
                set(2027, Calendar.JANUARY, 12, 10, 10, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            assertNull(
                GtfsStaticTerminusDepartures.extractTerminusDepartureFromZip(
                    zipFile = zipFile,
                    departingStopId = "3428",
                    lineCode = "12",
                    tripId = "T_EXACT",
                    nowMillis = expiredNow,
                ),
            )
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun resolveRealtimeTerminusDeparture_prefersExactTripAndFormatsHonestly() {
        val nowMillis = 1_764_000_000_000L
        val nowSec = nowMillis / 1000L
        val bus = BusVehicle(
            entityId = "e1",
            vehicleId = "9007",
            label = "9007",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 0,
            latitude = 45.0385,
            longitude = 7.6158,
            bearing = 175f,
            speedKmh = 0f,
            timestampSeconds = nowSec,
            tripId = "TRIP_LIVE_1",
            stopId = "3428",
            status = VehicleStopStatus.STOPPED_AT,
        )
        val updates = listOf(
            TripDelayInfo(
                tripId = "TRIP_LIVE_1",
                vehicleId = "9007",
                routeId = "12U",
                delaySeconds = 60,
                nextStopId = "3428",
                timestampSeconds = nowSec,
                stopPredictions = listOf(
                    StopTimePrediction(
                        stopId = "3428",
                        arrivalEpochSeconds = nowSec + 300L,
                        departureEpochSeconds = nowSec + 360L,
                        delaySeconds = 60,
                    ),
                ),
            ),
        )
        val resolved = GttRealtimeRepository.resolveRealtimeTerminusDeparture(
            bus = bus,
            departingStopId = "3428",
            tripUpdates = updates,
            nowMillis = nowMillis,
        )
        assertNotNull(resolved)
        assertTrue(resolved!!.isRealtime)
        assertTrue(resolved.isExactVehicleTrip)
        assertEquals(6, resolved.minutesUntil(nowMillis))

        val hint = formatTerminusDepartureHint(resolved, nowMillis)
        assertNotNull(hint)
        assertTrue(hint!!.contains("6 min"))
        assertTrue(hint.startsWith("Partenza live") || hint.startsWith("Live departure"))

        val assignedStatic = resolved.copy(isRealtime = false, isExactVehicleTrip = true)
        val assignedHint = formatTerminusDepartureHint(assignedStatic, nowMillis)
        assertNotNull(assignedHint)
        assertTrue(assignedHint!!.startsWith("Corsa assegnata") || assignedHint.startsWith("Assigned trip"))

        val scheduledOnly = resolved.copy(isRealtime = false, isExactVehicleTrip = false)
        val scheduledHint = formatTerminusDepartureHint(scheduledOnly, nowMillis)
        assertNotNull(scheduledHint)
        assertTrue(
            scheduledHint!!.startsWith("Prossima da orario") ||
                scheduledHint.startsWith("Next on timetable"),
        )

        // Out-of-window departure (>60m) produces null hint
        val farAway = resolved.copy(departureEpochSeconds = nowSec + 7200L)
        assertNull(formatTerminusDepartureHint(farAway, nowMillis))
    }

    @Test
    fun terminusDepartureOverdueGrace_holdsBrieflyDelayedSlotUnlessAnotherBusDeparted() {
        val nowMillis = 1_764_000_000_000L
        val nowSec = nowMillis / 1000L
        val dep1913 = nowSec - 120L // 2 minutes past scheduled departure
        val dep1932 = nowSec + 1020L // next scheduled departure (+17 min)

        val index = GtfsStaticTerminusDepartures.LineTerminusScheduleIndex(
            departuresByStopId = mapOf(
                "3428" to listOf(
                    GtfsStaticTerminusDepartures.ScheduledTerminusDeparture("T_1913", dep1913),
                    GtfsStaticTerminusDepartures.ScheduledTerminusDeparture("T_1932", dep1932),
                ),
            ),
        )

        // 1. Generic schedule with NO other bus departed -> holds 19:13 (2 min overdue) instead of jumping to 19:32
        val heldGeneric = index.resolve("3428", tripId = null, nowMillis = nowMillis, allowGenericOverdueGrace = true)
        assertNotNull(heldGeneric)
        assertEquals(dep1913, heldGeneric!!.departureEpochSeconds)
        assertFalse(heldGeneric.isExactVehicleTrip)
        val delayedGenericHint = formatTerminusDepartureHint(heldGeneric, nowMillis)
        assertNotNull(delayedGenericHint)
        assertTrue(delayedGenericHint!!.contains("in ritardo") || delayedGenericHint.contains("delayed"))

        // 2. Generic schedule when another bus ALREADY departed -> skips 19:13 and advances cleanly to 19:32
        val advancedGeneric = index.resolve("3428", tripId = null, nowMillis = nowMillis, allowGenericOverdueGrace = false)
        assertNotNull(advancedGeneric)
        assertEquals(dep1932, advancedGeneric!!.departureEpochSeconds)

        // 3. Exact tripId stays valid up to 6 minutes overdue (e.g. 5 min late)
        val fiveMinLaterMillis = (dep1913 + 300L) * 1000L
        val heldExact = index.resolve("3428", tripId = "T_1913", nowMillis = fiveMinLaterMillis, allowGenericOverdueGrace = false)
        assertNotNull(heldExact)
        assertTrue(heldExact!!.isExactVehicleTrip)
        assertEquals(dep1913, heldExact.departureEpochSeconds)
        val delayedExactHint = formatTerminusDepartureHint(heldExact, fiveMinLaterMillis)
        assertNotNull(delayedExactHint)
        assertTrue(delayedExactHint!!.contains("in ritardo") || delayedExactHint.contains("delayed"))

        // Generic schedule is NOT held at 5 min overdue (> 4 min grace) -> advances to 19:32
        val expiredGeneric = index.resolve("3428", tripId = null, nowMillis = fiveMinLaterMillis, allowGenericOverdueGrace = true)
        assertNotNull(expiredGeneric)
        assertEquals(dep1932, expiredGeneric!!.departureEpochSeconds)
        assertNull(formatTerminusDepartureHint(heldGeneric, fiveMinLaterMillis))

        // 4. Exact trip beyond 6 min overdue (7 min late) -> advances to 19:32 and old hint returns null
        val sevenMinLaterMillis = (dep1913 + 420L) * 1000L
        val expiredExact = index.resolve("3428", tripId = "T_1913", nowMillis = sevenMinLaterMillis, allowGenericOverdueGrace = true)
        assertNotNull(expiredExact)
        assertEquals(dep1932, expiredExact!!.departureEpochSeconds)
        assertNull(formatTerminusDepartureHint(heldExact, sevenMinLaterMillis))

        // 5. Realtime TripUpdate slightly overdue (-2 min) is still retained while bus sits at capolinea
        val parkedBus = BusVehicle(
            entityId = "e1",
            vehicleId = "3426",
            label = "3426",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 1,
            latitude = 45.0385,
            longitude = 7.6158,
            bearing = 90f,
            speedKmh = 0f,
            timestampSeconds = nowSec,
            tripId = "T_1913",
            stopId = "3428",
            status = VehicleStopStatus.STOPPED_AT,
        )
        val rtOverdue = GttRealtimeRepository.resolveRealtimeTerminusDeparture(
            bus = parkedBus,
            departingStopId = "3428",
            tripUpdates = listOf(
                TripDelayInfo(
                    tripId = "T_1913",
                    vehicleId = "3426",
                    routeId = "12U",
                    delaySeconds = 0,
                    nextStopId = "3428",
                    timestampSeconds = nowSec,
                    stopPredictions = listOf(
                        StopTimePrediction(
                            stopId = "3428",
                            arrivalEpochSeconds = dep1913,
                            departureEpochSeconds = dep1913,
                            delaySeconds = 0,
                        ),
                    ),
                ),
            ),
            nowMillis = nowMillis,
        )
        assertNotNull(rtOverdue)
        assertEquals(dep1913, rtOverdue!!.departureEpochSeconds)
        val rtHint = formatTerminusDepartureHint(rtOverdue, nowMillis)
        assertNotNull(rtHint)
        assertTrue(rtHint!!.contains("in ritardo") || rtHint.contains("delayed"))
    }

    @Test
    fun hasOtherBusRecentlyDepartedFromTerminus_detectsOutboundDepartureAndIgnoresInboundAndParkedBuses() {
        val nowMillis = 1_764_000_000_000L
        val nowSec = nowMillis / 1000L
        val terminusStop = TransitStop("3428", "3428", "Allason Cap", 45.0385, 7.6158, directionId = 1)
        val outboundPattern = RoutePattern(
            id = "12_1",
            name = "12 -> Porta Nuova",
            directionId = 1,
            segments = listOf(
                listOf(
                    GeoPoint(45.0385, 7.6158),
                    GeoPoint(45.0385, 7.6285), // ~1 km East
                    GeoPoint(45.0385, 7.6412), // ~2 km East
                ),
            ),
            stops = listOf(
                terminusStop,
                TransitStop("3429", "3429", "Mid", 45.0385, 7.6285, directionId = 1),
                TransitStop("3430", "3430", "Porta Nuova", 45.0385, 7.6412, directionId = 1),
            ),
        )
        val inboundPattern = RoutePattern(
            id = "12_0",
            name = "12 -> Allason Cap",
            directionId = 0,
            segments = listOf(
                listOf(
                    GeoPoint(45.0385, 7.6412),
                    GeoPoint(45.0385, 7.6285),
                    GeoPoint(45.0385, 7.6158),
                ),
            ),
            stops = listOf(
                TransitStop("3430", "3430", "Porta Nuova", 45.0385, 7.6412, directionId = 0),
                TransitStop("999", "999", "Cimabue", 45.0385, 7.6220, directionId = 0),
                TransitStop("3428", "3428", "Allason Cap", 45.0385, 7.6158, directionId = 0),
            ),
        )
        val patterns = listOf(inboundPattern, outboundPattern)

        val waitingBus = BusVehicle(
            entityId = "b1",
            vehicleId = "3426",
            label = "3426",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 1,
            latitude = 45.0385,
            longitude = 7.6158,
            bearing = 90f,
            speedKmh = 0f,
            timestampSeconds = nowSec,
            tripId = null,
            stopId = "3428",
            status = VehicleStopStatus.STOPPED_AT,
            stationarySinceMillis = nowMillis - 60_000L,
        )
        val incomingOppositeDirBus = waitingBus.copy(
            entityId = "b_in",
            vehicleId = "3431",
            label = "3431",
            directionId = 0,
            longitude = 7.6220, // ~500m away, heading WEST (inbound)
            bearing = 270f,
            speedKmh = 25f,
            stationarySinceMillis = null,
        )
        val secondParkedBus = waitingBus.copy(
            entityId = "b_parked",
            vehicleId = "9067",
            label = "9067",
            longitude = 7.6162, // ~30m away, still parked at terminus
        )
        val recentlyDepartedOutboundBus = waitingBus.copy(
            entityId = "b_out",
            vehicleId = "9018",
            label = "9018",
            directionId = 1,
            longitude = 7.6230, // ~560m East along outbound branch
            bearing = 90f,
            speedKmh = 24f,
            stationarySinceMillis = null,
        )

        // Inbound bus + second parked bus must NOT count as a departed outbound run
        assertFalse(
            GttFleetAnalyzer.hasOtherBusRecentlyDepartedFromTerminus(
                bus = waitingBus,
                departingStop = terminusStop,
                fleetVehicles = listOf(waitingBus, incomingOppositeDirBus, secondParkedBus),
                routePatterns = patterns,
                nowMillis = nowMillis,
            ),
        )

        // Active outbound bus 560m down-route MUST count as a recently departed run
        assertTrue(
            GttFleetAnalyzer.hasOtherBusRecentlyDepartedFromTerminus(
                bus = waitingBus,
                departingStop = terminusStop,
                fleetVehicles = listOf(waitingBus, incomingOppositeDirBus, recentlyDepartedOutboundBus),
                routePatterns = patterns,
                nowMillis = nowMillis,
            ),
        )
    }

    // -------------------------------------------------------------------------
    // Idea 4.1: Stops Widget Configuration & Line Filter
    // -------------------------------------------------------------------------

    @Test
    fun stopWidgetConfig_persistsRoundTripAndFiltersArrivalsCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ToBusPreferences.getInstance(context)
        val widgetId = 7781

        val saved = WidgetStopConfig(
            stopId = "317",
            selectedLines = setOf("12", "55", "5b"),
        )
        prefs.setStopWidgetConfig(widgetId, saved)

        val restored = prefs.getStopWidgetConfig(widgetId)
        assertNotNull(restored)
        assertEquals("317", restored!!.stopId)
        assertEquals(setOf("12", "55", "5B"), restored.selectedLines)

        // Pending pin bridge fresh vs expired
        val baseNow = 1_764_000_000_000L
        prefs.setPendingPinStopWidgetConfig(saved, nowMillis = baseNow)
        val fresh = prefs.consumePendingPinStopWidgetConfigIfFresh(nowMillis = baseNow + 2_000L)
        assertEquals(restored, fresh)
        // Consumed once -> second call returns null
        assertNull(prefs.consumePendingPinStopWidgetConfigIfFresh(nowMillis = baseNow + 3_000L))

        // Expired pending pin -> null
        prefs.setPendingPinStopWidgetConfig(saved, nowMillis = baseNow)
        assertNull(prefs.consumePendingPinStopWidgetConfigIfFresh(nowMillis = baseNow + 60_000L))

        // Cleanup on delete
        prefs.clearStopWidgetPrefs(widgetId)
        assertNull(prefs.getStopWidgetConfig(widgetId))

        // Arrival filtering
        val arrivals = listOf(
            StopArrival("12", "Allamano", 1000L, true),
            StopArrival("55", "Vanchiglia", 1100L, true),
            StopArrival("5B", "Cittadella", 1200L, false),
            StopArrival("4", "Falchera", 1300L, true),
        )
        assertEquals(4, StopArrivalsWidgetProvider.filterArrivalsForWidgetConfig(arrivals, emptySet()).size)
        val filtered = StopArrivalsWidgetProvider.filterArrivalsForWidgetConfig(arrivals, setOf("12", "5b"))
        assertEquals(listOf("12", "5B"), filtered.map { it.lineCode })

        // Natural numeric line sorting
        assertEquals(
            listOf("4", "5", "5B", "12", "55", "VE1"),
            sortStopWidgetLineCodes(listOf("55", "VE1", "5b", "12", "4", "5")),
        )
    }
}
