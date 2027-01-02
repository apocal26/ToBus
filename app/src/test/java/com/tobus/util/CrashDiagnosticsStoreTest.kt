package com.tobus.util

import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.data.diagnostics.CrashKind
import com.tobus.data.diagnostics.CrashRecord
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrashDiagnosticsStoreTest {

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        CrashDiagnosticsStore.resetForTest()
        CrashDiagnosticsStore.clearAll(context)
    }

    @After
    fun tearDown() {
        val context = RuntimeEnvironment.getApplication()
        CrashDiagnosticsStore.clearAll(context)
        CrashDiagnosticsStore.resetForTest()
    }

    /** 01/01/2027: the report of a graphics crash had the steps of the new process in place of the ones before the crash. */
    @Test
    fun startingAgainKeepsTheLastStepsOfTheSessionThatCrashed() {
        val app = RuntimeEnvironment.getApplication()
        CrashDiagnosticsStore.awaitWritesForTest() // those of the real start of the test app
        val dir = app.filesDir.walkTopDown().first { it.name == "session_current.txt" }.parentFile!!
        dir.resolve("session_current.txt").writeText("[21:57:30.000] UI_LINE: 58")
        CrashDiagnosticsStore.resetForTest()

        val systemHandler = Thread.getDefaultUncaughtExceptionHandler()
        try {
            CrashDiagnosticsStore.install(app)
            CrashDiagnosticsStore.awaitWritesForTest()
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(systemHandler)
        }

        assertEquals("[21:57:30.000] UI_LINE: 58", dir.resolve("session_previous.txt").readText())
        assertTrue("APP_START" in dir.resolve("session_current.txt").readText())
    }

    @Test
    fun encodeAndDecodeRecordsJson_preservesAllFieldsAndSortsDescending() {
        val older = CrashRecord(
            id = "jvm_1000",
            timestampMillis = 1_700_000_000_000L,
            kind = CrashKind.JVM_UNCAUGHT,
            appVersion = "ToBus v1.0.2_beta_4 (10002204)",
            androidInfo = "Android 17 (SDK 37) · samsung SM-X710 · arm64-v8a",
            threadName = "main (id=2, pid=1234)",
            summary = "IllegalStateException: Boom",
            memorySummary = "Heap 42/256MB · Native 18MB",
            stateSummary = "screen=MAP · line=5 · stop=317 · bus=9301 · mapReady=true · fg=true · trim=none",
            stackTrace = "java.lang.IllegalStateException: Boom\n\tat com.tobus.MainActivity.onCreate(MainActivity.kt:132)",
            breadcrumbs = "[13:05:00.123] UI_LINE: 5\n[13:05:01.000] MAP_RESUME",
            recentLogs = "[13:05:01] ✓ POLL · OK",
            isUnread = true,
        )
        val newer = older.copy(
            id = "exit_2000",
            timestampMillis = 1_700_000_050_000L,
            kind = CrashKind.NATIVE_CRASH,
            summary = "REASON_CRASH_NATIVE · signal=SIGSEGV (11)",
            isUnread = false,
        )

        val json = CrashDiagnosticsStore.encodeRecordsJson(listOf(older, newer))
        val decoded = CrashDiagnosticsStore.decodeRecordsJson(json)

        assertEquals(2, decoded.size)
        assertEquals("exit_2000", decoded[0].id)
        assertEquals(CrashKind.NATIVE_CRASH, decoded[0].kind)
        assertFalse(decoded[0].isUnread)

        assertEquals("jvm_1000", decoded[1].id)
        assertEquals(CrashKind.JVM_UNCAUGHT, decoded[1].kind)
        assertTrue(decoded[1].isUnread)
        assertEquals(older.stackTrace, decoded[1].stackTrace)
        assertEquals(older.breadcrumbs, decoded[1].breadcrumbs)
        assertEquals(older.recentLogs, decoded[1].recentLogs)
    }

    @Test
    fun formatSingleCrashReport_containsKeyDiagnosticSections() {
        val record = CrashRecord(
            id = "jvm_99",
            timestampMillis = 1_700_000_000_000L,
            kind = CrashKind.JVM_UNCAUGHT,
            appVersion = "ToBus v1.0.2_beta_4 (10002204)",
            androidInfo = "Android 17 (SDK 37) · samsung SM-X710",
            threadName = "main (id=2)",
            summary = "NullPointerException: test",
            memorySummary = "Heap 60/256MB · Native 24MB",
            stateSummary = "screen=MAP · line=4",
            stackTrace = "java.lang.NullPointerException: test\n\tat com.tobus.MapScreenKt.MapScreen(MapScreen.kt:42)",
            breadcrumbs = "[12:00:00.000] UI_SCREEN: MAP",
            recentLogs = "[12:00:00] ✕ MQTT · disconnected",
            isUnread = true,
        )

        val formatted = CrashDiagnosticsStore.formatSingleCrashReport(record)

        assertTrue(formatted.contains("=== ToBus Crash Report"))
        assertTrue(formatted.contains("Crash JVM"))
        assertTrue(formatted.contains("ToBus v1.0.2_beta_4"))
        assertTrue(formatted.contains("Heap 60/256MB"))
        assertTrue(formatted.contains("screen=MAP · line=4"))
        assertTrue(formatted.contains("MapScreen.kt:42"))
        assertTrue(formatted.contains("--- Breadcrumbs pre-crash ---"))
        assertTrue(formatted.contains("UI_SCREEN: MAP"))
        assertTrue(formatted.contains("--- Ultimi eventi diagnostici ---"))
    }

    @Test
    fun recordSyntheticTestCrash_persistsAndDoesNotTriggerUnreadBanner() {
        val context = RuntimeEnvironment.getApplication()
        CrashDiagnosticsStore.updateRuntimeState(screen = "WIDGET", line = "4", mapReady = true)
        CrashDiagnosticsStore.recordBreadcrumb("UI_LINE", "4")

        val created = CrashDiagnosticsStore.recordSyntheticTestCrash(context)

        assertEquals(CrashKind.TEST_SIMULATED, created.kind)
        assertFalse(created.kind.isRealCrash)
        assertFalse(created.isUnread)
        assertNull("Synthetic test crash should not pop the real-crash alert banner", CrashDiagnosticsStore.unreadCrashFlow.value)

        // Verify persistence round-trip from disk after clearing in-memory state
        CrashDiagnosticsStore.resetForTest()
        val reloaded = CrashDiagnosticsStore.getRecords(context)
        assertEquals(1, reloaded.size)
        assertEquals(created.id, reloaded.first().id)
        assertTrue(reloaded.first().stateSummary.contains("line=4"))
        assertTrue(reloaded.first().breadcrumbs.contains("UI_LINE: 4"))

        // Verify compact diagnostic report section includes the record
        val section = CrashDiagnosticsStore.buildCompactDiagnosticReportSection(context)
        assertTrue(section.any { it.contains("Crash & Stabilità") })
        assertTrue(section.any { it.contains("[TEST]") })

        // Verify clearing removes from memory and disk
        CrashDiagnosticsStore.clearAll(context)
        assertTrue(CrashDiagnosticsStore.recordsFlow.value.isEmpty())
        assertTrue(CrashDiagnosticsStore.getRecords(context).isEmpty())
    }

    @Test
    fun formatThrowableWithCauses_capturesNestedCauseChain() {
        val root = IllegalArgumentException("root-cause-token")
        val wrapper = RuntimeException("outer-wrapper", root)

        val trace = CrashDiagnosticsStore.formatThrowableWithCauses(wrapper)

        assertNotNull(trace)
        assertTrue(trace.contains("RuntimeException: outer-wrapper"))
        assertTrue(trace.contains("Caused by: java.lang.IllegalArgumentException: root-cause-token"))
    }
}
