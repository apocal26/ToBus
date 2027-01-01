package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.model.transit.GTT_TIMETABLE_LABEL
import java.util.Calendar
import java.util.TimeZone
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Deterministic regression tests driven by anonymized weekday boards recorded on 28/12/2026
 * (`20261228-0838`), verifying GTT Palina parsing, deduplication, `G`-suffix handling,
 * extraurban `Bacino: E` boards, and empty boards.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RealRecordingPalinaAndDedupTest {

    private fun readResource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("real_recordings/$name")!!
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    @Test
    fun `real weekday multi-line board 1216 preserves bunched live arrivals and deduplicates cleanly`() {
        val fixture = JSONObject(readResource("palina_weekday_1216_20261228.json"))
        val tMillis = fixture.getLong("t") * 1000L
        val body = fixture.getString("body")

        val parsed = GttStopArrivalsParser.parseGttPalinaJson(body, tMillis)
        assertTrue("Expected non-empty parsed arrivals from stop 1216", parsed.isNotEmpty())

        val line4Rt = parsed.filter { it.lineCode == "4" && it.isRealtime }
        assertTrue("Expected multiple live tram 4 arrivals on weekday peak board 1216", line4Rt.size >= 3)
        assertTrue("All line 4 RT rows must come from GTT Palina", line4Rt.all { it.sourceLabel == "GTT Palina" })

        val deduped = GttStopArrivalsParser.deduplicateArrivals(parsed)
        assertEquals(
            "Bunched distinct live minutes on line 4 must never collapse",
            line4Rt.map { it.arrivalEpochSeconds }.distinct().size,
            deduped.count { it.lineCode == "4" && it.isRealtime },
        )
        assertTrue("Expected crossing lines (11, 51) preserved on stop 1216", deduped.any { it.lineCode == "51" })
        assertTrue("Expected crossing line 11 preserved on stop 1216", deduped.any { it.lineCode == "11" })
    }

    @Test
    fun `real suffix G scheduled row, extraurban Bacino E board, and empty board parse safely`() {
        val fixture = JSONObject(readResource("palina_suffix_and_extraurban_20261228.json"))

        // 1. Line 55 board with "09:22G" scheduled suffix
        val b1295 = fixture.getJSONObject("suffix_g_1295")
        val parsed1295 = GttStopArrivalsParser.parseGttPalinaJson(b1295.getString("body"), b1295.getLong("t") * 1000L)
        assertTrue("Line 55 board 1295 must parse cleanly with G-suffixed passage", parsed1295.any { it.lineCode == "55" })
        assertTrue("Line 55 live passages must be retained", parsed1295.any { it.lineCode == "55" && it.isRealtime })
        val romeTz = TimeZone.getTimeZone("Europe/Rome")
        val sched0922 = parsed1295.firstOrNull { arrival ->
            val cal = Calendar.getInstance(romeTz).apply { timeInMillis = arrival.arrivalEpochSeconds * 1000L }
            arrival.lineCode == "55" &&
                !arrival.isRealtime &&
                cal.get(Calendar.HOUR_OF_DAY) == 9 &&
                cal.get(Calendar.MINUTE) == 22
        }
        assertNotNull("Expected '09:22G' to parse as scheduled (Stimato) arrival at 09:22 Europe/Rome", sched0922)
        assertEquals(GTT_TIMETABLE_LABEL, sched0922!!.sourceLabel)

        // 2. Extraurban stop 10469 (Bacino E, no GPS)
        val b10469 = fixture.getJSONObject("extraurban_10469")
        val parsed10469 = GttStopArrivalsParser.parseGttPalinaJson(b10469.getString("body"), b10469.getLong("t") * 1000L)
        assertTrue("Extraurban stop 10469 must emit scheduled rows without crashing", parsed10469.isNotEmpty())
        assertFalse("Extraurban stop 10469 without PassaggiRT must remain scheduled", parsed10469.any { it.isRealtime })
        assertTrue(parsed10469.all { it.sourceLabel == GTT_TIMETABLE_LABEL })

        // 3. Empty board 14732 (`[{"PassaggiRT":[],"PassaggiPR":[]}]`)
        val b14732 = fixture.getJSONObject("empty_14732")
        val parsed14732 = GttStopArrivalsParser.parseGttPalinaJson(b14732.getString("body"), b14732.getLong("t") * 1000L)
        assertTrue("Empty board 14732 must produce zero arrivals", parsed14732.isEmpty())
    }

    @Test
    fun `parsing real board is invariant to phone default timezone`() {
        val fixture = JSONObject(readResource("palina_weekday_1216_20261228.json"))
        val tMillis = fixture.getLong("t") * 1000L
        val body = fixture.getString("body")

        val prev = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Rome"))
            val inRome = GttStopArrivalsParser.parseGttPalinaJson(body, tMillis)
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            val inLa = GttStopArrivalsParser.parseGttPalinaJson(body, tMillis)
            assertEquals("Europe/Rome timestamps must not depend on device timezone", inRome, inLa)
        } finally {
            TimeZone.setDefault(prev)
        }
    }
}
