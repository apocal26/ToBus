// Diagnostic telemetry snapshot model, full report formatter/clipboard export, line normalization audit, and alert category summary.
package com.tobus.ui.debug

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.size
import com.tobus.BuildConfig
import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.ui.state.ToBusUiState
import java.text.SimpleDateFormat
import java.util.Locale

internal data class DebugDiagnosticSnapshot(
    val permissionGranted: Boolean = false,
    val notifyEnabled: Boolean = false,
    val jobScheduled: Boolean = false,
    val alarmScheduled: Boolean = false,
    val lastAlertCheckMillis: Long = 0L,
    val baselineSeeded: Boolean = false,
    val seenFingerprintCount: Int = 0,
    val favoriteLines: List<String> = emptyList(),
    val runtime: GttRealtimeRepository.DebugRuntimeTelemetry? = null,
    val simulatedOutageEnabled: Boolean = false,
    val simulatedCrowdingEnabled: Boolean = false,
    val includeBetaUpdates: Boolean = false,
    val detourTrial: Boolean = false,
    val vehicleSources: Boolean = false,
)

internal fun buildFullDiagnosticReportText(
    context: Context,
    uiState: ToBusUiState,
    snapshot: DebugDiagnosticSnapshot,
    filter: DebugLogFilter = DebugLogFilter.ALL,
    maxEntries: Int = 220,
): String {
    val runtime = snapshot.runtime
    val outage = runtime?.outageSnapshot
    val mqtt = runtime?.mqtt
    val s = uiState.settings
    val dropTimeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.ITALY)
    val header = buildList {
        add("App: ToBus v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
        add("Linea attiva: ${s.selectedLine.ifBlank { "-" }} (${uiState.lineVehicles.size} mezzi UI) · Flotta rete: ${uiState.totalCityVehicles} · Modalità: ${s.dataSourceMode.id} · Poll: ${s.livePollInterval.seconds}s")
        add("Impostazioni: hideInactiveMap=${s.hideInactiveOnMap} hideInactiveWidget=${s.hideInactiveInWidget} showDepots=${s.showDepotsOnMap} showStops=${s.showStopsOnMap} showRoute=${s.showRouteLine} widgetRoute=${s.showRouteInWidget} widgetFavStops=${s.showFavoriteStopsInWidget} mapStyle=${s.mapStyle.id}${if (s.autoMapStyle) "(auto)" else ""} visualStyle=${s.appVisualStyle.id} palette=${s.routeColorPalette.id} notifyFav=${s.notifyFavoriteLineAlerts} notifyCats=${s.notifyAlertCategories.joinToString(",") { it.id }}")
        add("Catalogo: ${uiState.allActiveLines.count { it.activeVehicleCount > 0 }} attive, ${uiState.allActiveLines.count { it.activeVehicleCount == 0 }} inattive · Preferite: ${snapshot.favoriteLines.joinToString(",").ifBlank { "nessuna" }}")
        if (outage != null) {
            add("Rete: ${outage.connectivity.transportLabel} (conn=${outage.connectivity.isConnected}, valid=${outage.connectivity.isValidated}, captive=${outage.connectivity.isCaptivePortal})")
            add("Probe neutrale: ${outage.lastNeutralProbe?.let { "${if (it.reachable) "OK" else "FAIL"} ${it.detail}" } ?: "n/d"}")
            add("Outage: ${outage.activeOutage?.let { "${it.kind.id} (sim=${it.isSimulated})" } ?: "nessuno"} · fail=${outage.consecutiveTotalFailures} stale=${outage.consecutiveStalePolls} frozen=${outage.consecutiveFrozenPolls} · ${outage.lastEvaluationNote}")
        }
        if (mqtt != null) {
            add("MaTO MQTT: conn=${mqtt.isConnected} active=${mqtt.isActiveDesired} profile=${mqtt.profileLabel} line=${mqtt.focusedLine} raw=${mqtt.rawPublishCount} live=${mqtt.livePublishCount} ret=${mqtt.retainedPublishCount} parsed=${mqtt.parsedVehicleCount} cache=${mqtt.cachedVehicles} staged=${mqtt.stagedRetainedCount} subOk=${mqtt.subAckAccepted} subRej=${mqtt.subAckRejected} retry=${mqtt.reconnectAttempts} topic=${mqtt.lastSampleTopic ?: "-"} err=${mqtt.lastError ?: "-"}")
        }
        val liveAlertRulesCount = uiState.stopArrivalAlertRules.size
        val liveAlertEnabledCount = uiState.stopArrivalAlertRules.count { it.enabled }
        val liveAlertActiveCount = uiState.activeLiveAlertRuleIds.size
        val liveAlertSvcSummary = com.tobus.notifications.StopArrivalLiveTrackingService.diagnosticStatusSummary()
        val promotedOk = com.tobus.notifications.StopArrivalLiveNotifier.canPostPromotedLiveUpdates(context)
        val exactOk = com.tobus.notifications.StopArrivalLiveNotifier.canScheduleExactAlarms(context)
        add("Live Alerts: regole=$liveAlertRulesCount (attive=$liveAlertEnabledCount, tracking=$liveAlertActiveCount) promoted=$promotedOk exactAlarm=$exactOk · $liveAlertSvcSummary")
        if (uiState.sourceStatuses.isNotEmpty()) {
            add("Fonti: " + uiState.sourceStatuses.joinToString(" | ") { "${it.name}=${if (it.isOnline) "ON" else "OFF"}(${it.detail})" })
        }
        if (runtime != null) {
            add("Arrivi MaTO: ${runtime.matoArrivals ?: "-"}")
            if (runtime.sourceMotion.isNotEmpty()) {
                add("Motion: " + runtime.sourceMotion.joinToString(" | ") { "${it.sourceName}:${it.statusLabel} nonDep=${it.observedNonDepot} mov=${it.movingCount} stuck=${it.stuckCount}" })
            }
            add("Percorso: ${runtime.lastRouteLoadSummary} · Fermata: ${runtime.lastStopArrivalsSummary}")
            val depotDetailSuffix = runtime.lastDepotLoadSummary.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            add("Cache: RAM=${runtime.routeCacheRamCount} Disco=${runtime.routeCacheDiskCount} Track=${runtime.movementTrackedCount} Kin=${runtime.kinematicTrackedCount} Grace=${runtime.verifiedGraceCount} TU=${runtime.tripUpdatesCount} DepotsOSM=${runtime.depotPolygonsLoaded}/${runtime.depotTotalCount}$depotDetailSuffix · ${runtime.staticStoreSummary}")

            val traces = runtime.focusedLineBusTraces
            val keptCount = traces.count { it.isKeptByPipeline }
            val shownCount = traces.count { it.isKeptByPipeline && !it.isHiddenByMapFilter(s.hideInactiveOnMap) }
            add("--- Mezzi Linea Attiva (L.${s.selectedLine.ifBlank { "-" }}: $keptCount tenuti, $shownCount visibili UI, ${traces.size - keptCount} scartati/staged) ---")
            if (traces.isEmpty()) {
                add("(nessun mezzo tracciato sull'ultimo ciclo per questa linea)")
            } else {
                traces.forEach { trace ->
                    add(trace.formatForensicLine(hideInactiveOnMap = s.hideInactiveOnMap))
                }
            }

            val drops = runtime.recentDroppedBuses
            if (drops.isNotEmpty()) {
                add("--- Ultimi Mezzi Scartati/Rimossi (${drops.size}) ---")
                drops.forEach { drop ->
                    add(drop.formatLine(dropTimeFmt))
                }
            }
        }
        val crashSection = CrashDiagnosticsStore.buildCompactDiagnosticReportSection(
            context = context,
            maxCrashes = 3,
        )
        if (crashSection.isNotEmpty()) {
            addAll(crashSection)
        }
    }
    return ToBusDiagnosticsLog.formatReport(
        headerLines = header,
        categories = filter.categories,
        maxEntries = maxEntries,
    )
}

internal fun copyFullDiagnosticReportToClipboard(
    context: Context,
    uiState: ToBusUiState,
    snapshot: DebugDiagnosticSnapshot,
    filter: DebugLogFilter,
): Int {
    val reportText = buildFullDiagnosticReportText(
        context = context,
        uiState = uiState,
        snapshot = snapshot,
        filter = filter,
        maxEntries = 220,
    )
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("ToBus Diagnostic Report", reportText))
    return reportText.length
}

internal fun runLineNormalizationAndDuplicateAudit(uiState: ToBusUiState): String {
    val checks = listOf(
        "17/" to "17B",
        "17B" to "17B",
        "17 B" to "17B",
        "17B U" to "17B",
        "13+" to "13B", // timetable name of the line the live feeds call 13B
        "04" to "4",
        "M1" to "METRO",
        "METRO" to "METRO",
        "M1S" to "M1S",
    )
    val failedRules = checks.mapNotNull { (input, expected) ->
        val actual = GtfsRtProtobufParser.normalizeGttLineCode(input)
        if (actual == expected) null else "$input→$actual(atteso $expected)"
    }
    val seen = HashMap<String, MutableList<String>>()
    uiState.allActiveLines.forEach { summary ->
        val key = GtfsRtProtobufParser.normalizeGttLineCode(summary.lineCode)
        seen.getOrPut(key) { mutableListOf() }.add(summary.lineCode)
    }
    val duplicates = seen.filterValues { it.size > 1 }
    val msg = buildString {
        append("Regole normalizzazione: ${checks.size - failedRules.size}/${checks.size} OK")
        if (failedRules.isNotEmpty()) append(" [FAIL: ${failedRules.joinToString()}]")
        append(" · Catalogo (${uiState.allActiveLines.size} linee): ")
        if (duplicates.isEmpty()) {
            append("0 duplicati rilevati")
        } else {
            append("${duplicates.size} duplicati: ${duplicates.entries.take(5).joinToString { "${it.key}=${it.value}" }}")
        }
    }
    ToBusDiagnosticsLog.record(
        category = DiagCategory.DEBUG,
        message = "Audit normalizzazione & duplicati",
        detail = msg,
        severity = if (failedRules.isEmpty() && duplicates.isEmpty()) DiagSeverity.OK else DiagSeverity.WARN,
    )
    return msg
}

internal fun summarizeAlertCategories(alerts: List<com.tobus.data.model.servicealerts.ServiceAlertInfo>): String {
    if (alerts.isEmpty()) return "0 categorie"
    val counts = alerts.groupingBy { it.classifyCategory() }.eachCount()
    return ServiceAlertCategory.entries
        .mapNotNull { cat -> counts[cat]?.let { "${cat.label}:$it" } }
        .joinToString(" · ")
}
