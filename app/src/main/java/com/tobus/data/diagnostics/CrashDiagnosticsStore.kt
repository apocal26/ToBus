package com.tobus.data.diagnostics

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Process
import androidx.core.content.FileProvider
import com.tobus.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class CrashKind(
    val id: String,
    val labelIt: String,
    val labelEn: String,
    val isRealCrash: Boolean = true,
) {
    JVM_UNCAUGHT("jvm", "Crash JVM", "JVM Crash"),
    NATIVE_CRASH("native", "Crash nativo", "Native Crash"),
    ANR("anr", "ANR / Blocco", "ANR / Freeze"),
    LOW_MEMORY("oom", "Memoria / OOM", "Memory / OOM"),
    SYSTEM_CRASH("system", "Crash OS", "OS Crash"),
    TEST_SIMULATED("test", "Test", "Test", isRealCrash = false);

    companion object {
        fun fromId(id: String?): CrashKind = entries.firstOrNull { it.id == id } ?: SYSTEM_CRASH
    }
}

data class CrashRecord(
    val id: String,
    val timestampMillis: Long,
    val kind: CrashKind,
    val appVersion: String,
    val androidInfo: String,
    val threadName: String,
    val summary: String,
    val memorySummary: String,
    val stateSummary: String,
    val stackTrace: String,
    val breadcrumbs: String,
    val recentLogs: String,
    val isUnread: Boolean = true,
)

data class OsProcessExitSummary(
    val timestampMillis: Long,
    val pid: Int,
    val reasonCode: Int,
    val reasonLabel: String,
    val importanceLabel: String,
    val pssMb: Long,
    val rssMb: Long,
    val description: String,
) {
    fun formatLine(fmt: SimpleDateFormat): String {
        val descPart = description.takeIf { it.isNotBlank() }?.let { " · ${it.take(140)}" }.orEmpty()
        return "[${fmt.format(Date(timestampMillis))}] $reasonLabel (pid=$pid, $importanceLabel, PSS=${pssMb}MB, RSS=${rssMb}MB)$descPart"
    }
}

/**
 * Local, zero-permission crash & abnormal-exit diagnostics engine for ToBus:
 * 1. Captures uncaught Java/Kotlin exceptions synchronously to disk before process termination.
 * 2. Ingests Android 11+ `ApplicationExitInfo` records on next startup to catch native C++/OpenGL/
 *    MapLibre crashes (`REASON_CRASH_NATIVE`), ANRs (`REASON_ANR` + full thread trace), and
 *    foreground OOM/signal kills (`REASON_LOW_MEMORY`, `REASON_EXCESSIVE_RESOURCE_USAGE`).
 * 3. Maintains a lightweight rolling breadcrumb & state file (`session_current.txt` rotated to
 *    `session_previous.txt` on startup) so even sudden native kills have pre-crash context.
 */
object CrashDiagnosticsStore {

    private const val DIR_NAME = "crash_diagnostics"
    private const val CRASHES_FILE = "crashes.json"
    private const val SESSION_CURRENT_FILE = "session_current.txt"
    private const val SESSION_PREVIOUS_FILE = "session_previous.txt"
    private const val MAX_RECORDS = 20
    private const val MAX_BREADCRUMBS = 65
    private const val MAX_STACK_CHARS = 18_000
    private const val MAX_TRACE_STREAM_BYTES = 18_000
    private const val BREADCRUMB_FLUSH_THROTTLE_MS = 3_000L
    private const val JVM_OS_DEDUP_WINDOW_MS = 20_000L

    private val installed = AtomicBoolean(false)
    private val ioLock = Any()
    private val breadcrumbLock = Any()
    private val bgExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ToBusCrashDiagIO").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var previousDefaultHandler: Thread.UncaughtExceptionHandler? = null

    @Volatile
    private var currentScreen: String = "STARTUP"

    @Volatile
    private var currentLine: String = "-"

    @Volatile
    private var currentStop: String = "-"

    @Volatile
    private var currentVehicle: String = "-"

    @Volatile
    private var currentMapReady: Boolean = false

    @Volatile
    private var currentForeground: Boolean = true

    @Volatile
    private var lastTrimLevel: String = "none"

    @Volatile
    private var previousSessionSnapshot: String = ""

    @Volatile
    private var lastBreadcrumbFlushMillis: Long = 0L

    @Volatile
    private var recentOsExits: List<OsProcessExitSummary> = emptyList()

    private val breadcrumbs = ArrayDeque<String>(MAX_BREADCRUMBS)
    private val _records = MutableStateFlow<List<CrashRecord>>(emptyList())
    val recordsFlow: StateFlow<List<CrashRecord>> = _records.asStateFlow()

    private val _unreadCrash = MutableStateFlow<CrashRecord?>(null)
    val unreadCrashFlow: StateFlow<CrashRecord?> = _unreadCrash.asStateFlow()

    fun install(application: Application) {
        val ctx = application.applicationContext ?: application
        appContext = ctx
        if (!installed.compareAndSet(false, true)) return

        // 1. Install global uncaught JVM exception handler immediately
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        previousDefaultHandler = prevHandler
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                handleUncaughtException(ctx, thread, throwable)
            } catch (_: Throwable) {
                // Never mask the original crash
            } finally {
                if (prevHandler != null) {
                    prevHandler.uncaughtException(thread, throwable)
                } else {
                    Process.killProcess(Process.myPid())
                }
            }
        }

        // 2. Track every Activity lifecycle transition automatically
        runCatching {
            application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                    recordBreadcrumb("ACT_CREATE", "${activity.javaClass.simpleName}(restored=${savedInstanceState != null})", flushSoon = true)
                }

                override fun onActivityStarted(activity: Activity) {
                    recordBreadcrumb("ACT_START", activity.javaClass.simpleName)
                }

                override fun onActivityResumed(activity: Activity) {
                    currentForeground = true
                    recordBreadcrumb("ACT_RESUME", activity.javaClass.simpleName, flushSoon = true)
                }

                override fun onActivityPaused(activity: Activity) {
                    recordBreadcrumb("ACT_PAUSE", activity.javaClass.simpleName, flushSoon = true)
                }

                override fun onActivityStopped(activity: Activity) {
                    currentForeground = false
                    recordBreadcrumb("ACT_STOP", activity.javaClass.simpleName, flushSoon = true)
                }

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

                override fun onActivityDestroyed(activity: Activity) {
                    recordBreadcrumb("ACT_DESTROY", "${activity.javaClass.simpleName}(finishing=${activity.isFinishing})", flushSoon = true)
                }
            })
        }

        // 3. Rotate previous session breadcrumbs + load persisted crashes + ingest Android 11+ OS exit reasons off main thread
        bgExecutor.execute {
            runCatching {
                rotateSessionBreadcrumbsLocked(ctx)
                val loaded = loadRecordsLocked(ctx)
                val merged = ingestHistoricalExitReasonsLocked(ctx, loaded)
                publishRecords(merged)
                flushBreadcrumbsToDiskLocked(ctx)
            }
        }
        // Only now: a breadcrumb may queue a save, and queued before the rotation it overwrote the last steps of the
        // session that had crashed (01/01/2027: a graphics crash reported with the steps of the wrong process)
        recordBreadcrumb("APP_START", "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) pid=${Process.myPid()}")
    }

    fun updateRuntimeState(
        screen: String? = null,
        line: String? = null,
        stop: String? = null,
        vehicle: String? = null,
        mapReady: Boolean? = null,
        isForeground: Boolean? = null,
    ) {
        var changed = false
        if (screen != null && screen != currentScreen) {
            currentScreen = screen
            changed = true
        }
        if (line != null && line != currentLine) {
            currentLine = line
            changed = true
        }
        if (stop != null && stop != currentStop) {
            currentStop = stop
            changed = true
        }
        if (vehicle != null && vehicle != currentVehicle) {
            currentVehicle = vehicle
            changed = true
        }
        if (mapReady != null && mapReady != currentMapReady) {
            currentMapReady = mapReady
            changed = true
        }
        if (isForeground != null && isForeground != currentForeground) {
            currentForeground = isForeground
            changed = true
        }
        if (changed) {
            scheduleBreadcrumbFlush(forceImmediate = false)
        }
    }

    fun recordTrimMemory(level: Int) {
        lastTrimLevel = trimLevelLabel(level)
        recordBreadcrumb("TRIM_MEM", "$lastTrimLevel ($level)", flushSoon = true)
    }

    fun recordLowMemory() {
        lastTrimLevel = "ON_LOW_MEMORY"
        recordBreadcrumb("LOW_MEM", buildMemorySummary(appContext), flushSoon = true)
    }

    fun recordBreadcrumb(
        tag: String,
        detail: String = "",
        flushSoon: Boolean = false,
    ) {
        val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = if (detail.isBlank()) "[$stamp] $tag" else "[$stamp] $tag: ${detail.take(180)}"
        synchronized(breadcrumbLock) {
            if (breadcrumbs.size >= MAX_BREADCRUMBS) {
                breadcrumbs.removeFirst()
            }
            breadcrumbs.addLast(line)
        }
        scheduleBreadcrumbFlush(forceImmediate = flushSoon)
    }

    fun getRecords(context: Context): List<CrashRecord> {
        val current = _records.value
        if (current.isNotEmpty()) return current
        val loaded = synchronized(ioLock) { loadRecordsLocked(context.applicationContext ?: context) }
        publishRecords(loaded)
        return loaded
    }

    fun getRecentOsExits(context: Context): List<OsProcessExitSummary> {
        if (recentOsExits.isNotEmpty()) return recentOsExits
        val exits = readOsExitSummaries(context.applicationContext ?: context)
        recentOsExits = exits
        return exits
    }

    fun refreshFromDiskAndSystem(context: Context): List<CrashRecord> {
        val ctx = context.applicationContext ?: context
        val merged = synchronized(ioLock) {
            val loaded = loadRecordsLocked(ctx)
            ingestHistoricalExitReasonsLocked(ctx, loaded)
        }
        publishRecords(merged)
        return merged
    }

    fun markAllRead(context: Context) {
        val ctx = context.applicationContext ?: context
        val updated = synchronized(ioLock) {
            val current = loadRecordsLocked(ctx)
            if (current.none { it.isUnread }) return@synchronized current
            val next = current.map { if (it.isUnread) it.copy(isUnread = false) else it }
            saveRecordsLocked(ctx, next)
            next
        }
        publishRecords(updated)
    }

    fun clearAll(context: Context) {
        val ctx = context.applicationContext ?: context
        synchronized(ioLock) {
            runCatching { File(crashDir(ctx), CRASHES_FILE).delete() }
        }
        publishRecords(emptyList())
        ToBusDiagnosticsLog.record(
            category = DiagCategory.CRASH,
            message = "Cronologia crash svuotata",
            severity = DiagSeverity.INFO,
        )
    }

    /**
     * Writes a safe synthetic `[TEST]` crash entry without terminating the app, so the user can
     * immediately verify the crash viewer, clipboard copy, and `.txt` export flow.
     */
    fun recordSyntheticTestCrash(context: Context): CrashRecord {
        val ctx = context.applicationContext ?: context
        val now = System.currentTimeMillis()
        val syntheticException = IllegalStateException("Test diagnostica crash ToBus (nessun crash reale)")
        val record = CrashRecord(
            id = "test_$now",
            timestampMillis = now,
            kind = CrashKind.TEST_SIMULATED,
            appVersion = buildAppVersionLabel(),
            androidInfo = buildAndroidInfoLabel(),
            threadName = Thread.currentThread().name,
            summary = "[TEST] ${syntheticException.javaClass.simpleName}: ${syntheticException.message}",
            memorySummary = buildMemorySummary(ctx),
            stateSummary = buildCurrentStateSummary(),
            stackTrace = formatThrowableWithCauses(syntheticException),
            breadcrumbs = snapshotBreadcrumbsText(),
            recentLogs = snapshotRecentLogsText(maxEntries = 20),
            isUnread = false,
        )
        val updated = synchronized(ioLock) {
            val next = (listOf(record) + loadRecordsLocked(ctx))
                .distinctBy { it.id }
                .sortedByDescending { it.timestampMillis }
                .take(MAX_RECORDS)
            saveRecordsLocked(ctx, next)
            next
        }
        publishRecords(updated)
        ToBusDiagnosticsLog.record(
            category = DiagCategory.CRASH,
            message = "Generato report crash di test (safe)",
            severity = DiagSeverity.INFO,
        )
        return record
    }

    fun formatSingleCrashReport(record: CrashRecord): String {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ITALY)
        return buildString {
            appendLine("=== ToBus Crash Report (${dateFmt.format(Date(record.timestampMillis))}) ===")
            appendLine("Tipo: ${record.kind.labelIt} (${record.kind.id})")
            appendLine("App: ${record.appVersion}")
            appendLine("Dispositivo: ${record.androidInfo}")
            appendLine("Thread/Processo: ${record.threadName}")
            appendLine("Sintesi: ${record.summary}")
            appendLine("Memoria: ${record.memorySummary}")
            appendLine("Stato UI: ${record.stateSummary}")
            appendLine()
            appendLine("--- Stack Trace / Dettagli OS ---")
            appendLine(record.stackTrace.ifBlank { "(nessuno stack trace disponibile)" })
            if (record.breadcrumbs.isNotBlank()) {
                appendLine()
                appendLine("--- Breadcrumbs pre-crash ---")
                appendLine(record.breadcrumbs)
            }
            if (record.recentLogs.isNotBlank()) {
                appendLine()
                appendLine("--- Ultimi eventi diagnostici ---")
                appendLine(record.recentLogs)
            }
        }.trimEnd()
    }

    fun formatAllCrashesReport(
        context: Context,
        maxRecords: Int = 5,
    ): String {
        val records = getRecords(context).take(maxRecords)
        val osExits = getRecentOsExits(context).take(8)
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ITALY)
        return buildString {
            appendLine("=== ToBus Crash Diagnostics Bundle (${dateFmt.format(Date())}) ===")
            appendLine("App: ${buildAppVersionLabel()} · ${buildAndroidInfoLabel()}")
            appendLine("Crash salvati: ${records.size} (mostrati max $maxRecords)")
            if (osExits.isNotEmpty()) {
                appendLine()
                appendLine("--- Ultimi exit di processo Android (ApplicationExitInfo) ---")
                osExits.forEach { appendLine(it.formatLine(dateFmt)) }
            }
            if (records.isEmpty()) {
                appendLine()
                appendLine("(nessun crash registrato)")
            } else {
                records.forEachIndexed { idx, rec ->
                    appendLine()
                    appendLine("################ CRASH #${idx + 1} ################")
                    appendLine(formatSingleCrashReport(rec))
                }
            }
        }.trimEnd()
    }

    fun buildCompactDiagnosticReportSection(
        context: Context,
        maxCrashes: Int = 3,
    ): List<String> {
        val records = getRecords(context)
        val osExits = getRecentOsExits(context).take(5)
        if (records.isEmpty() && osExits.isEmpty()) return emptyList()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ITALY)
        return buildList {
            add("--- Crash & Stabilità (${records.size} registrati, ${osExits.size} OS exits) ---")
            if (osExits.isNotEmpty()) {
                osExits.forEach { add("OS_EXIT: ${it.formatLine(fmt)}") }
            }
            records.take(maxCrashes).forEachIndexed { idx, rec ->
                add("CRASH#${idx + 1} [${fmt.format(Date(rec.timestampMillis))}] ${rec.kind.labelIt} · ${rec.threadName} · ${rec.summary}")
                add("  mem=[${rec.memorySummary}] state=[${rec.stateSummary}]")
                rec.stackTrace.lineSequence().take(18).forEach { line ->
                    add("  $line")
                }
                if (rec.breadcrumbs.isNotBlank()) {
                    add("  breadcrumbs(last 8): " + rec.breadcrumbs.lineSequence().toList().takeLast(8).joinToString(" | "))
                }
            }
        }
    }

    fun createShareableCrashReportUri(
        context: Context,
        reportText: String,
    ): Uri? = runCatching {
        val dir = File(context.cacheDir, "bug_reports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "tobus_crash_report_$stamp.txt")
        file.writeText(reportText)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()

    // ─────────────────────────────────────────────────────────────────────────
    // Internal capture, OS exit ingestion & atomic JSON persistence
    // ─────────────────────────────────────────────────────────────────────────

    private fun handleUncaughtException(
        context: Context,
        thread: Thread,
        throwable: Throwable,
    ) {
        val now = System.currentTimeMillis()
        val rootCause = generateSequence(throwable) { it.cause }.last()
        val summary = "${rootCause.javaClass.simpleName}: ${rootCause.message?.take(220) ?: "(senza messaggio)"}"
        val stack = buildString {
            append(formatThrowableWithCauses(throwable))
            if (!thread.name.equals("main", ignoreCase = true)) {
                val mainTrace = runCatching {
                    Thread.getAllStackTraces().entries
                        .firstOrNull { it.key.name.equals("main", ignoreCase = true) }
                        ?.value
                        ?.take(24)
                        ?.joinToString("\n") { "    at $it" }
                }.getOrNull()
                if (!mainTrace.isNullOrBlank()) {
                    appendLine()
                    appendLine("--- Main Thread Snapshot ---")
                    appendLine(mainTrace)
                }
            }
        }.take(MAX_STACK_CHARS)

        val record = CrashRecord(
            id = "jvm_${now}_${abs(summary.hashCode())}",
            timestampMillis = now,
            kind = CrashKind.JVM_UNCAUGHT,
            appVersion = buildAppVersionLabel(),
            androidInfo = buildAndroidInfoLabel(),
            threadName = "${thread.name} (id=${thread.id}, pid=${Process.myPid()})",
            summary = summary,
            memorySummary = buildMemorySummary(context),
            stateSummary = buildCurrentStateSummary(),
            stackTrace = stack,
            breadcrumbs = snapshotBreadcrumbsText(),
            recentLogs = snapshotRecentLogsText(maxEntries = 35),
            isUnread = true,
        )

        synchronized(ioLock) {
            val existing = loadRecordsLocked(context)
            val merged = (listOf(record) + existing)
                .distinctBy { it.id }
                .sortedByDescending { it.timestampMillis }
                .take(MAX_RECORDS)
            saveRecordsLocked(context, merged, forceSync = true)
            flushBreadcrumbsToDiskLocked(context)
        }
        ToBusDiagnosticsLog.record(
            category = DiagCategory.CRASH,
            message = "CRASH JVM su ${thread.name}: $summary",
            severity = DiagSeverity.ERROR,
            timestampMillis = now,
        )
    }

    private fun ingestHistoricalExitReasonsLocked(
        context: Context,
        existing: List<CrashRecord>,
    ): List<CrashRecord> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return existing
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return existing
        val exitList = runCatching {
            am.getHistoricalProcessExitReasons(context.packageName, 0, 15)
        }.getOrNull().orEmpty()

        val summaries = ArrayList<OsProcessExitSummary>(exitList.size)
        val discovered = mutableListOf<CrashRecord>()
        val existingIds = existing.map { it.id }.toHashSet()
        val prevBreadcrumbs = previousSessionSnapshot.ifBlank { readPreviousSessionBreadcrumbsLocked(context) }

        for (info in exitList) {
            val reasonLabel = exitReasonLabel(info.reason)
            val importanceLabel = importanceLabel(info.importance)
            val pssMb = info.pss / 1024L
            val rssMb = info.rss / 1024L
            val desc = info.description?.trim().orEmpty()
            summaries.add(
                OsProcessExitSummary(
                    timestampMillis = info.timestamp,
                    pid = info.pid,
                    reasonCode = info.reason,
                    reasonLabel = reasonLabel,
                    importanceLabel = importanceLabel,
                    pssMb = pssMb,
                    rssMb = rssMb,
                    description = desc,
                ),
            )

            val mappedKind = classifyAbnormalExit(info) ?: continue
            val recordId = "exit_${info.timestamp}_${info.pid}_${info.reason}"
            if (recordId in existingIds) continue

            // Avoid duplicating a JVM crash already captured with a richer stack trace by our handler
            if (mappedKind == CrashKind.SYSTEM_CRASH &&
                existing.any {
                    it.kind == CrashKind.JVM_UNCAUGHT &&
                        abs(it.timestampMillis - info.timestamp) <= JVM_OS_DEDUP_WINDOW_MS
                }
            ) {
                continue
            }

            val traceText = readBoundedTraceStream(info)
            val signalSuffix = if (info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                info.reason == ApplicationExitInfo.REASON_SIGNALED
            ) {
                " · signal=${signalName(info.status)} (${info.status})"
            } else {
                ""
            }
            val summary = buildString {
                append(reasonLabel)
                append(signalSuffix)
                if (desc.isNotBlank()) {
                    append(" · ")
                    append(desc.take(180))
                } else {
                    append(" · $importanceLabel · PSS ${pssMb}MB")
                }
            }
            val details = buildString {
                appendLine("OS Exit Reason: $reasonLabel (code=${info.reason}, status=${info.status}${if (signalSuffix.isNotBlank()) signalSuffix else ""})")
                appendLine("Process: ${info.processName} (pid=${info.pid}, importance=$importanceLabel/${info.importance})")
                if (desc.isNotBlank()) {
                    appendLine("Description: $desc")
                }
                if (traceText.isNotBlank()) {
                    appendLine()
                    appendLine("--- Android System Trace / Tombstone ---")
                    appendLine(traceText)
                }
            }.trimEnd().take(MAX_STACK_CHARS)

            // Attach previous session breadcrumbs only to the most recent matching exit
            val attachedBreadcrumbs = if (discovered.isEmpty() && prevBreadcrumbs.isNotBlank()) {
                prevBreadcrumbs
            } else {
                ""
            }

            discovered.add(
                CrashRecord(
                    id = recordId,
                    timestampMillis = info.timestamp,
                    kind = mappedKind,
                    appVersion = buildAppVersionLabel(),
                    androidInfo = buildAndroidInfoLabel(),
                    threadName = "${info.processName} (pid=${info.pid}, $importanceLabel)",
                    summary = summary,
                    memorySummary = "PSS ${pssMb} MB · RSS ${rssMb} MB (exit snapshot)",
                    stateSummary = "Android ApplicationExitInfo ($importanceLabel)",
                    stackTrace = details,
                    breadcrumbs = attachedBreadcrumbs,
                    recentLogs = "",
                    isUnread = true,
                ),
            )
            existingIds.add(recordId)
        }

        recentOsExits = summaries
        if (discovered.isEmpty()) return existing

        val merged = (discovered + existing)
            .distinctBy { it.id }
            .sortedByDescending { it.timestampMillis }
            .take(MAX_RECORDS)
        saveRecordsLocked(context, merged)
        discovered.forEach { rec ->
            ToBusDiagnosticsLog.record(
                category = DiagCategory.CRASH,
                message = "Rilevato ${rec.kind.labelIt} (Android OS): ${rec.summary}",
                severity = DiagSeverity.ERROR,
                timestampMillis = rec.timestampMillis,
            )
        }
        return merged
    }

    private fun readOsExitSummaries(context: Context): List<OsProcessExitSummary> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return emptyList()
        val exitList = runCatching {
            am.getHistoricalProcessExitReasons(context.packageName, 0, 12)
        }.getOrNull().orEmpty()
        return exitList.map { info ->
            OsProcessExitSummary(
                timestampMillis = info.timestamp,
                pid = info.pid,
                reasonCode = info.reason,
                reasonLabel = exitReasonLabel(info.reason),
                importanceLabel = importanceLabel(info.importance),
                pssMb = info.pss / 1024L,
                rssMb = info.rss / 1024L,
                description = info.description?.trim().orEmpty(),
            )
        }
    }

    private fun classifyAbnormalExit(info: ApplicationExitInfo): CrashKind? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val isActiveImportance = info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
        return when (info.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> CrashKind.NATIVE_CRASH
            ApplicationExitInfo.REASON_ANR -> CrashKind.ANR
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
            -> CrashKind.SYSTEM_CRASH
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> CrashKind.LOW_MEMORY
            ApplicationExitInfo.REASON_LOW_MEMORY -> if (isActiveImportance) CrashKind.LOW_MEMORY else null
            ApplicationExitInfo.REASON_SIGNALED -> if (isActiveImportance && info.status != 9) CrashKind.NATIVE_CRASH else null
            else -> null
        }
    }

    private fun readBoundedTraceStream(info: ApplicationExitInfo): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ""
        return runCatching {
            info.traceInputStream?.use { stream ->
                val buf = ByteArray(MAX_TRACE_STREAM_BYTES)
                var total = 0
                while (total < buf.size) {
                    val read = stream.read(buf, total, buf.size - total)
                    if (read <= 0) break
                    total += read
                }
                if (total <= 0) {
                    ""
                } else {
                    val text = String(buf, 0, total, Charsets.UTF_8)
                    // Filter out binary protobuf tombstones if non-printable bytes dominate
                    val printable = text.count { it == '\n' || it == '\r' || it == '\t' || it.code in 32..126 }
                    if (printable * 100 / text.length.coerceAtLeast(1) < 70) {
                        "(tombstone binario nativo ${total}B — segnale ${signalName(info.status)})"
                    } else {
                        text.trim()
                    }
                }
            }.orEmpty()
        }.getOrDefault("")
    }

    private fun scheduleBreadcrumbFlush(forceImmediate: Boolean) {
        val ctx = appContext ?: return
        val now = System.currentTimeMillis()
        if (!forceImmediate && (now - lastBreadcrumbFlushMillis) < BREADCRUMB_FLUSH_THROTTLE_MS) {
            return
        }
        lastBreadcrumbFlushMillis = now
        bgExecutor.execute {
            synchronized(ioLock) {
                flushBreadcrumbsToDiskLocked(ctx)
            }
        }
    }

    private fun rotateSessionBreadcrumbsLocked(context: Context) {
        val dir = crashDir(context)
        val currentFile = File(dir, SESSION_CURRENT_FILE)
        val previousFile = File(dir, SESSION_PREVIOUS_FILE)
        if (currentFile.exists()) {
            val content = runCatching { currentFile.readText() }.getOrDefault("")
            previousSessionSnapshot = content
            runCatching { previousFile.writeText(content) }
        } else if (previousFile.exists()) {
            previousSessionSnapshot = runCatching { previousFile.readText() }.getOrDefault("")
        }
    }

    private fun readPreviousSessionBreadcrumbsLocked(context: Context): String {
        val file = File(crashDir(context), SESSION_PREVIOUS_FILE)
        return if (file.exists()) runCatching { file.readText() }.getOrDefault("") else ""
    }

    private fun flushBreadcrumbsToDiskLocked(context: Context) {
        val payload = buildString {
            appendLine("state: ${buildCurrentStateSummary()}")
            appendLine("memory: ${buildMemorySummary(context)}")
            append(snapshotBreadcrumbsText())
        }
        runCatching {
            val dir = crashDir(context)
            val tmp = File(dir, "$SESSION_CURRENT_FILE.tmp")
            val target = File(dir, SESSION_CURRENT_FILE)
            tmp.writeText(payload)
            if (!tmp.renameTo(target)) {
                target.writeText(payload)
                tmp.delete()
            }
        }
    }

    private fun publishRecords(records: List<CrashRecord>) {
        _records.value = records
        _unreadCrash.value = records.firstOrNull { it.isUnread && it.kind.isRealCrash }
    }

    private fun crashDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    private fun loadRecordsLocked(context: Context): List<CrashRecord> {
        val file = File(crashDir(context), CRASHES_FILE)
        if (!file.exists()) return emptyList()
        return runCatching { decodeRecordsJson(file.readText()) }.getOrDefault(emptyList())
    }

    private fun saveRecordsLocked(
        context: Context,
        records: List<CrashRecord>,
        forceSync: Boolean = false,
    ) {
        runCatching {
            val dir = crashDir(context)
            val json = encodeRecordsJson(records)
            val tmp = File(dir, "$CRASHES_FILE.tmp")
            val target = File(dir, CRASHES_FILE)
            FileOutputStream(tmp).use { fos ->
                fos.write(json.toByteArray(Charsets.UTF_8))
                fos.flush()
                if (forceSync) {
                    runCatching { fos.fd.sync() }
                }
            }
            if (!tmp.renameTo(target)) {
                FileOutputStream(target).use { fos ->
                    fos.write(json.toByteArray(Charsets.UTF_8))
                    fos.flush()
                    if (forceSync) {
                        runCatching { fos.fd.sync() }
                    }
                }
                tmp.delete()
            }
        }
    }

    internal fun encodeRecordsJson(records: List<CrashRecord>): String {
        val arr = JSONArray()
        for (r in records.take(MAX_RECORDS)) {
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("ts", r.timestampMillis)
                    put("kind", r.kind.id)
                    put("app", r.appVersion)
                    put("android", r.androidInfo)
                    put("thread", r.threadName)
                    put("summary", r.summary)
                    put("mem", r.memorySummary)
                    put("state", r.stateSummary)
                    put("stack", r.stackTrace)
                    put("crumbs", r.breadcrumbs)
                    put("logs", r.recentLogs)
                    put("unread", r.isUnread)
                },
            )
        }
        return arr.toString()
    }

    internal fun decodeRecordsJson(raw: String): List<CrashRecord> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val arr = JSONArray(trimmed)
        val out = ArrayList<CrashRecord>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").ifBlank { continue }
            out.add(
                CrashRecord(
                    id = id,
                    timestampMillis = o.optLong("ts", 0L),
                    kind = CrashKind.fromId(o.optString("kind")),
                    appVersion = o.optString("app"),
                    androidInfo = o.optString("android"),
                    threadName = o.optString("thread"),
                    summary = o.optString("summary"),
                    memorySummary = o.optString("mem"),
                    stateSummary = o.optString("state"),
                    stackTrace = o.optString("stack"),
                    breadcrumbs = o.optString("crumbs"),
                    recentLogs = o.optString("logs"),
                    isUnread = o.optBoolean("unread", false),
                ),
            )
        }
        return out.sortedByDescending { it.timestampMillis }.take(MAX_RECORDS)
    }

    private fun snapshotBreadcrumbsText(): String = synchronized(breadcrumbLock) {
        breadcrumbs.joinToString("\n")
    }

    private fun snapshotRecentLogsText(maxEntries: Int): String {
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.ITALY)
        return ToBusDiagnosticsLog.snapshot(maxEntries = maxEntries)
            .asReversed()
            .joinToString("\n") { it.formatLine(fmt) }
    }

    private fun buildCurrentStateSummary(): String =
        "screen=$currentScreen · line=$currentLine · stop=$currentStop · bus=$currentVehicle · mapReady=$currentMapReady · fg=$currentForeground · trim=$lastTrimLevel"

    private fun buildAppVersionLabel(): String =
        "ToBus v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    private fun buildAndroidInfoLabel(): String {
        val abis = Build.SUPPORTED_ABIS?.take(2)?.joinToString(",").orEmpty().ifBlank { "n/d" }
        return "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL} · $abis"
    }

    private fun buildMemorySummary(context: Context?): String = runCatching {
        val rt = Runtime.getRuntime()
        val usedHeapMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxHeapMb = rt.maxMemory() / (1024L * 1024L)
        val nativeMb = Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
        val am = context?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val availMb = mi.availMem / (1024L * 1024L)
            "Heap ${usedHeapMb}/${maxHeapMb}MB · Native ${nativeMb}MB · RAM lib ${availMb}MB (lowMem=${mi.lowMemory})"
        } else {
            "Heap ${usedHeapMb}/${maxHeapMb}MB · Native ${nativeMb}MB"
        }
    }.getOrDefault("n/d")

    internal fun formatThrowableWithCauses(throwable: Throwable): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        return sw.toString().trim().take(MAX_STACK_CHARS)
    }

    private fun exitReasonLabel(reason: Int): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        when (reason) {
            ApplicationExitInfo.REASON_CRASH -> "REASON_CRASH"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "REASON_CRASH_NATIVE"
            ApplicationExitInfo.REASON_ANR -> "REASON_ANR"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "REASON_LOW_MEMORY"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "REASON_EXCESSIVE_RESOURCE_USAGE"
            ApplicationExitInfo.REASON_SIGNALED -> "REASON_SIGNALED"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "REASON_INITIALIZATION_FAILURE"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "REASON_USER_REQUESTED"
            ApplicationExitInfo.REASON_USER_STOPPED -> "REASON_USER_STOPPED"
            ApplicationExitInfo.REASON_EXIT_SELF -> "REASON_EXIT_SELF"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "REASON_PERMISSION_CHANGE"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "REASON_DEPENDENCY_DIED"
            ApplicationExitInfo.REASON_OTHER -> "REASON_OTHER"
            else -> "REASON_$reason"
        }
    } else {
        "REASON_$reason"
    }

    private fun importanceLabel(importance: Int): String = when {
        importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "FOREGROUND"
        importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "FG_SERVICE"
        importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "VISIBLE"
        importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "SERVICE"
        importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "CACHED"
        else -> "IMP_$importance"
    }

    private fun signalName(sig: Int): String = when (sig) {
        4 -> "SIGILL"
        6 -> "SIGABRT"
        7 -> "SIGBUS"
        8 -> "SIGFPE"
        9 -> "SIGKILL"
        11 -> "SIGSEGV"
        15 -> "SIGTERM"
        else -> "SIG_$sig"
    }

    @Suppress("DEPRECATION")
    private fun trimLevelLabel(level: Int): String = when (level) {
        android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "RUNNING_MODERATE"
        android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "RUNNING_LOW"
        android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "RUNNING_CRITICAL"
        android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "UI_HIDDEN"
        android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "BACKGROUND"
        android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "MODERATE"
        android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "COMPLETE"
        else -> "LEVEL_$level"
    }

    /** Returns when everything queued so far is on disk. */
    internal fun awaitWritesForTest() {
        bgExecutor.submit {}.get()
    }

    internal fun resetForTest() {
        installed.set(false)
        lastBreadcrumbFlushMillis = 0L
        synchronized(breadcrumbLock) {
            breadcrumbs.clear()
        }
        _records.value = emptyList()
        _unreadCrash.value = null
        recentOsExits = emptyList()
        previousSessionSnapshot = ""
        currentScreen = "STARTUP"
        currentLine = "-"
        currentStop = "-"
        currentVehicle = "-"
        currentMapReady = false
        currentForeground = true
        lastTrimLevel = "none"
    }
}
