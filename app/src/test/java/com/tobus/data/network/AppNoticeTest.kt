package com.tobus.data.network

import com.tobus.data.preferences.dismissNotice
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.remote.AppNotice
import com.tobus.data.remote.AppNoticeText
import com.tobus.data.remote.RemoteSource
import com.tobus.data.remote.SourceSwitch
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AppNoticeTest {
    @get:Rule val folder = TemporaryFolder()

    @After fun clean() = SourceSwitch.resetForTest()

    private val until = 1_805_000_000L

    private fun words(title: String, vararg lines: String) = JSONObject().put("title", title).put("lines", JSONArray(lines.toList()))

    private fun file(change: JSONObject.() -> Unit = {}): String {
        val notice = JSONObject().put("id", "2027-03-palina-off").put("until", until)
            .put("it", words("Titolo", "Testo.", "", "- Voce")).put("en", words("Title", "Text."))
        notice.change()
        return JSONObject().put("off", JSONArray(listOf("mato"))).put("notice", notice).toString()
    }

    private val mato = setOf(RemoteSource.MATO)

    @Test fun `a file without a notice has none`() {
        assertNull(AppNotice.parse("""{"off": []}"""))
        assertEquals(emptySet<RemoteSource>(), SourceSwitch.parse("""{"off": []}"""))
    }

    @Test fun `a notice is read with the list, and again at the next start`() {
        File(folder.root, "sources.json").writeText(file())
        SourceSwitch.attach(folder.root)
        assertTrue(SourceSwitch.isOff(RemoteSource.MATO))
        val notice = checkNotNull(SourceSwitch.notice.value)
        assertEquals("2027-03-palina-off", notice.id)
        assertEquals(AppNoticeText("Titolo", listOf("Testo.", "", "- Voce")), notice.italian)
        assertEquals("Title", notice.english.title)
    }

    @Test fun `a wrong notice is dropped and the sources still go off`() {
        val wrong = mapOf<String, JSONObject.() -> Unit>(
            "no id" to { remove("id") },
            "empty id" to { put("id", "  ") },
            "no end" to { remove("until") },
            "end is a word" to { put("until", "domani") },
            "end in milliseconds" to { put("until", until * 1000) },
            "a language is missing" to { remove("en") },
            "a language is a word" to { put("it", "ciao") },
            "no title" to { getJSONObject("it").remove("title") },
            "lines is not a list" to { getJSONObject("it").put("lines", "ciao") },
            "nothing to say" to { put("it", words("Titolo", "", " ")) },
            "version is a word" to { put("minVersionCode", "x") },
            "title too long" to { put("it", words("t".repeat(101), "Testo")) },
            "text too long" to { put("it", words("Titolo", "t".repeat(500), "t".repeat(500))) },
        )
        wrong.forEach { (why, change) ->
            assertNull(why, AppNotice.parse(file(change)))
            assertEquals(why, mato, SourceSwitch.parse(file(change)))
        }
        for (notice in listOf("null", "[]", "3", "\"x\"")) {
            val text = """{"off": ["mato"], "notice": $notice}"""
            assertNull(AppNotice.parse(text))
            assertEquals(mato, SourceSwitch.parse(text))
        }
        assertNotNull(AppNotice.parse(file { put("it", words("t".repeat(100), "t".repeat(499), "t".repeat(500))) }))
    }

    @Test fun `a syntax error in the notice does not touch the sources`() {
        val broken = listOf(
            """{"off": ["mato"], "notice": {"id": "a" "until": 1}}""",
            """{"off": ["mato"], "notice": {"id": "a", "it": {"title": "x""",
            """{"notice": {"id": "a" "until": 1}, "off": [ "mato" ]}""",
            // Words that look like the list are not the list
            """{"notice": {"id": "a" "x": "{\"off\": []}"}, "off": ["mato"]}""",
        )
        broken.forEach {
            assertNull(it, AppNotice.parse(it))
            assertEquals(it, mato, SourceSwitch.parse(it))
        }
        assertNull(SourceSwitch.parse("<html>"))
    }

    @Test fun `a notice is current until its end and only for its versions`() {
        val always = checkNotNull(AppNotice.parse(file()))
        assertTrue(always.isCurrent((until - 1) * 1000, 1))
        assertFalse(always.isCurrent(until * 1000, 1))
        assertFalse(always.isCurrent((until + 1) * 1000, 1))
        val some = checkNotNull(AppNotice.parse(file { put("minVersionCode", 10).put("maxVersionCode", 20) }))
        assertEquals(listOf(false, true, true, false), listOf(9, 10, 20, 21).map { some.isCurrent(0, it) })
        val old = checkNotNull(AppNotice.parse(file { put("maxVersionCode", 20) }))
        assertEquals(listOf(true, false), listOf(1, 21).map { old.isCurrent(0, it) })
    }

    @Test fun `a notice already read is remembered, a new one is not`() {
        val context = RuntimeEnvironment.getApplication()
        // A new one, not getInstance: that one may still write to the files of the test that ran before in the same process
        val preferences = ToBusPreferences::class.java.declaredConstructors.first { it.parameterCount == 1 }
            .apply { isAccessible = true }.newInstance(context) as ToBusPreferences
        preferences.dismissNotice("a")
        preferences.dismissNotice("b")
        assertTrue(preferences.dismissedNoticeIds.value.containsAll(listOf("a", "b")))
        assertFalse("c" in preferences.dismissedNoticeIds.value)
        // On disk, in the preferences left out of the backup
        val saved = context.getSharedPreferences("tobus_device_local_prefs", 0).getStringSet("dismissed_notice_ids", null)
        assertEquals(preferences.dismissedNoticeIds.value, saved)
    }
}
