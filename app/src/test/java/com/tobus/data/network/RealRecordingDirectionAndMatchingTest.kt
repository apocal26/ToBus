package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsMatching
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.timetable.GtfsStaticRouteExtractor
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Deterministic real-data regression test using `mini_gtfs_weekday_20261228.zip` and a real
 * terminus stop snapshot extracted from `20261228-0838`. Exercises [GttStopArrivalsMatching]
 * strictly as a read-only consumer without modifying it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RealRecordingDirectionAndMatchingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun copyResourceToTemp(resourceName: String): File {
        val out = tempFolder.newFile(resourceName)
        javaClass.classLoader!!.getResourceAsStream("real_recordings/$resourceName")!!.use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        return out
    }

    private fun readJson(name: String): JSONObject =
        JSONObject(javaClass.classLoader!!.getResourceAsStream("real_recordings/$name")!!.bufferedReader().use { it.readText() })

    @Test
    fun `real terminus stop 1083 on line 18 serves only outbound boarding direction`() {
        val zip = copyResourceToTemp("mini_gtfs_weekday_20261228.zip")
        val dw = readJson("double_way_stop_real_20261228.json")
        val line = dw.getString("line")
        val stopJson = dw.getJSONObject("stop")
        val stop = TransitStop(
            stopId = stopJson.getString("stop_id"),
            stopCode = stopJson.getString("stop_code"),
            name = stopJson.getString("stop_name"),
            lat = stopJson.getDouble("stop_lat"),
            lon = stopJson.getDouble("stop_lon"),
            directionId = 0,
        )
        val nowMillis = 1_798_443_521_000L
        val patterns = GtfsStaticRouteExtractor.extractPatternsBatchFromZip(zip, setOf(line), nowMillis)[line].orEmpty()
        assertTrue("Expected both directions in real mini GTFS for line $line", patterns.map { it.directionId }.distinct().size >= 2)

        // Real stop 1083 is the final alighting stop (seq 50) of dir 1 and the origin (seq 1) of dir 0:
        // directionsCallingAt drops each pattern's final stop so only boarding direction 0 is served.
        val served = GttStopArrivalsMatching.directionsCallingAt(stop, patterns)
        assertEquals("Real terminus ${stop.stopCode} on line $line should only count boarding direction 0", listOf(0), served)
    }
}
