package com.tobus.ui.debug

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.BuildConfig
import com.tobus.core.AppLocale
import com.tobus.core.DebugLocaleMode
import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.DiagnosticLogEntry
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.notifications.FavoriteAlertsScheduler
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.linepicker.icon
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.AccentCyan
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentOrange
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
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

internal enum class DebugLogFilter(
    val labelIt: String,
    val categories: Set<DiagCategory>?,
) {
    ALL("Tutti", null),
    VEHICLES("Mezzi", setOf(DiagCategory.VEHICLE)),
    WIDGETS("Widget", setOf(DiagCategory.WIDGET)),
    SOURCES("Fonti", setOf(DiagCategory.POLL, DiagCategory.SOURCE)),
    MQTT("MQTT", setOf(DiagCategory.MQTT)),
    ROUTES_STOPS("Percorsi/Fermate", setOf(DiagCategory.ROUTE, DiagCategory.STOP, DiagCategory.CACHE)),
    ALERTS("Avvisi", setOf(DiagCategory.ALERTS)),
    CRASH("Crash", setOf(DiagCategory.CRASH)),
    OUTAGE_NET("Disservizi/Rete", setOf(DiagCategory.OUTAGE, DiagCategory.NET, DiagCategory.DEBUG)),
}

@Composable
internal fun DebugStatusAndSourcesTab(
    uiState: ToBusUiState,
    snapshot: DebugDiagnosticSnapshot,
    activeLinesCount: Int,
    inactiveLinesCount: Int,
) {
    val runtime = snapshot.runtime
    val outageSnap = runtime?.outageSnapshot
    val conn = outageSnap?.connectivity
    val probe = outageSnap?.lastNeutralProbe
    val mqtt = runtime?.mqtt
    val okInk = ToBusThemeTokens.liveEmerald
    val amberInk = ToBusThemeTokens.amberInk
    val orangeInk = ToBusThemeTokens.orangeInk
    val cyanInk = ToBusThemeTokens.cyanInk
    val redInk = ToBusThemeTokens.redInk

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 1. Network & Outage Detector
        DebugSectionCard(title = "Rete & Rilevatore Disservizi GTT") {
            DebugStatusRow(
                label = "Rete dispositivo",
                value = if (conn != null) {
                    "${conn.transportLabel} · ${if (conn.isHealthyForOutageCheck) "validata" else if (!conn.isConnected) "offline" else if (conn.isCaptivePortal) "captive" else "non validata"}"
                } else {
                    "Lettura…"
                },
                accent = if (conn?.isHealthyForOutageCheck == true) okInk else orangeInk,
            )
            DebugStatusRow(
                label = "Probe internet neutrale",
                value = probe?.let { "${if (it.reachable) "OK" else "FAIL"} (${it.detail})" } ?: "Non ancora eseguito",
                accent = when {
                    probe == null -> TextSubtitle
                    probe.reachable -> okInk
                    else -> redInk
                },
            )
            val activeOutage = outageSnap?.activeOutage
            DebugStatusRow(
                label = "Stato disservizio GTT",
                value = when {
                    activeOutage == null -> "Regolare"
                    activeOutage.isSimulated -> "SIMULATO (${activeOutage.kind.id})"
                    else -> "ATTIVO · ${activeOutage.kind.labelIt}"
                },
                accent = when {
                    activeOutage == null -> okInk
                    activeOutage.isSimulated -> amberInk
                    else -> redInk
                },
            )
            if (outageSnap != null) {
                DebugStatusRow(
                    label = "Contatori conferma",
                    value = "fail=${outageSnap.consecutiveTotalFailures} · stale=${outageSnap.consecutiveStalePolls} · frozen=${outageSnap.consecutiveFrozenPolls}",
                    accent = TextBody,
                )
                DebugDetailNote(text = outageSnap.lastEvaluationNote)
            }
        }

        // 2. Live Sources & Motion Tracker
        DebugSectionCard(title = "Fonti Live & Movimento GPS") {
            DebugStatusRow(
                label = "Modalità / Polling",
                value = "${uiState.settings.dataSourceMode.labelIt} · ogni ${uiState.settings.livePollInterval.labelIt}",
                accent = cyanInk,
            )
            DebugStatusRow(
                label = "Flotta / Linea",
                value = "${uiState.totalCityVehicles} mezzi rete · L.${uiState.settings.selectedLine.ifBlank { "-" }} (${uiState.lineVehicles.size})",
                accent = TextPrimary,
            )
            if (uiState.sourceStatuses.isEmpty()) {
                DebugDetailNote(text = "Nessuna sorgente interrogata finora.")
            } else {
                uiState.sourceStatuses.forEach { src ->
                    DebugStatusRow(
                        label = src.name,
                        value = src.detail,
                        accent = if (src.isOnline) okInk else redInk,
                    )
                }
            }
            // "MaTO Live" above is the positions (MQTT): the stop boards come from another server
            runtime?.let {
                DebugStatusRow(
                    label = "Arrivi MaTO",
                    value = it.matoArrivals ?: "Nessuna fermata aperta",
                    accent = when {
                        it.isMatoArrivalsDown -> redInk
                        it.matoArrivals == null -> TextPrimary
                        else -> okInk
                    },
                )
            }
            runtime?.sourceMotion?.takeIf { it.isNotEmpty() }?.forEach { m ->
                DebugDetailNote(
                    text = "${m.sourceName}: ${m.statusLabel} · nonDep=${m.observedNonDepot} · moto=${m.movingCount} · fermi=${m.stuckCount}",
                )
            }
        }

        // 2b. Per-Vehicle Forensic Telemetry (Active Line)
        if (runtime != null) {
            val activeTraces = runtime.focusedLineBusTraces
            val recentDrops = runtime.recentDroppedBuses
            val hideMap = uiState.settings.hideInactiveOnMap
            val keptCount = activeTraces.count { it.isKeptByPipeline }
            val shownCount = activeTraces.count { it.isKeptByPipeline && !it.isHiddenByMapFilter(hideMap) }
            val dropTimeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.ITALY) }
            DebugSectionCard(title = "Telemetria Mezzi · Linea ${uiState.settings.selectedLine.ifBlank { "-" }}") {
                DebugStatusRow(
                    label = "Stato linea (tenuti / UI / scarti)",
                    value = "$keptCount tenuti · $shownCount in mappa · ${activeTraces.size - keptCount} esclusi",
                    accent = cyanInk,
                )
                DebugStatusRow(
                    label = "Depositi OSM / Grace / Kin",
                    value = "OSM ${runtime.depotPolygonsLoaded}/${runtime.depotTotalCount} · grace=${runtime.verifiedGraceCount} · kin=${runtime.kinematicTrackedCount}",
                    accent = if (runtime.depotPolygonsLoaded > 0) okInk else amberInk,
                )
                if (runtime.lastDepotLoadSummary.isNotBlank()) {
                    DebugDetailNote(
                        text = "Depositi OSM: ${runtime.lastDepotLoadSummary}",
                        color = if (runtime.depotPolygonsLoaded > 0) okInk else orangeInk,
                    )
                }
                DebugDetailNote(
                    text = "Filtri: hideInattiviMap=${uiState.settings.hideInactiveOnMap} · hideInattiviWidget=${uiState.settings.hideInactiveInWidget} · depositi=${uiState.settings.showDepotsOnMap} · fermate=${uiState.settings.showStopsOnMap}",
                )
                if (activeTraces.isEmpty()) {
                    DebugDetailNote(text = "Nessun mezzo tracciato sull'ultimo ciclo per questa linea.")
                } else {
                    activeTraces.take(18).forEach { trace ->
                        val color = when {
                            !trace.isKeptByPipeline && trace.verdictCode == "STAGED_RETAINED" -> amberInk
                            !trace.isKeptByPipeline -> redInk
                            trace.showBlockedWarningOnMap || trace.isHoldover -> amberInk
                            trace.depotName != null || trace.isOffRoute -> orangeInk
                            else -> okInk
                        }
                        DebugDetailNote(
                            text = trace.formatForensicLine(hideInactiveOnMap = hideMap),
                            color = color,
                        )
                    }
                    if (activeTraces.size > 18) {
                        DebugDetailNote(text = "… altri ${activeTraces.size - 18} mezzi nel Report completo.")
                    }
                }
                if (recentDrops.isNotEmpty()) {
                    DebugDetailNote(
                        text = "— Ultimi scarti/rimozioni (${recentDrops.size}) —",
                        color = amberInk,
                    )
                    recentDrops.take(6).forEach { drop ->
                        DebugDetailNote(
                            text = drop.formatLine(dropTimeFmt),
                            color = orangeInk,
                        )
                    }
                }
            }
        }

        // 3. MaTO MQTT WebSocket Stream
        DebugSectionCard(title = "Stream MaTO MQTT (5T /scre)") {
            if (mqtt == null) {
                DebugDetailNote(text = "Telemetria MQTT non disponibile.")
            } else {
                DebugStatusRow(
                    label = "Stato WS / Profilo",
                    value = "${if (mqtt.isConnected) "CONNESSO" else if (mqtt.isActiveDesired) "IN CONN." else "SPENTO"} · ${mqtt.profileLabel}",
                    accent = if (mqtt.isConnected) okInk else if (mqtt.isActiveDesired) amberInk else TextSubtitle,
                )
                DebugStatusRow(
                    label = "Messaggi / Parse / Cache",
                    value = "raw=${mqtt.rawPublishCount} · ok=${mqtt.parsedVehicleCount} · cache=${mqtt.cachedVehicles}",
                    accent = TextPrimary,
                )
                DebugStatusRow(
                    label = "SUBACK / Riconnessioni",
                    value = "ok=${mqtt.subAckAccepted} · rej=${mqtt.subAckRejected} · retry=${mqtt.reconnectAttempts}",
                    accent = if (mqtt.subAckRejected > 0 && mqtt.subAckAccepted == 0) redInk else TextBody,
                )
                DebugStatusRow(
                    label = "MaTO GraphQL ep/query",
                    value = "endpoint #${runtime.matoGqlPreferredEndpointIdx} · query #${runtime.matoGqlPreferredQueryIdx}",
                    accent = TextBody,
                )
                mqtt.lastSampleTopic?.let { topic ->
                    DebugDetailNote(text = "Ultimo topic: $topic")
                }
                mqtt.lastError?.let { err ->
                    DebugDetailNote(text = "Ultimo errore MQTT: $err", color = orangeInk)
                }
            }
        }

        // 4. Pipelines, Caches & Notifications
        DebugSectionCard(title = "Percorsi, Cache & Notifiche") {
            if (runtime != null) {
                DebugDetailNote(text = "Percorso: ${runtime.lastRouteLoadSummary}")
                DebugDetailNote(text = "Fermata: ${runtime.lastStopArrivalsSummary}")
                DebugStatusRow(
                    label = "Cache percorsi / GPS",
                    value = "RAM=${runtime.routeCacheRamCount} · Disco=${runtime.routeCacheDiskCount} · Track=${runtime.movementTrackedCount}",
                    accent = TextBody,
                )
                DebugDetailNote(text = runtime.staticStoreSummary)
            }
            DebugStatusRow(
                label = "Catalogo linee",
                value = "$activeLinesCount attive · $inactiveLinesCount a 0 mezzi",
                accent = cyanInk,
            )
            val lastCheckLabel = if (snapshot.lastAlertCheckMillis > 0L) {
                " · ultimo ${SimpleDateFormat("HH:mm", Locale.ITALY).format(java.util.Date(snapshot.lastAlertCheckMillis))}"
            } else {
                ""
            }
            DebugStatusRow(
                label = "Notifiche preferite",
                value = "${if (snapshot.permissionGranted) "Permesso OK" else "No perm."} · ${if (snapshot.notifyEnabled) "ON" else "OFF"} · Alarm ${if (snapshot.alarmScheduled) "OK" else "no"} · Job ${if (snapshot.jobScheduled) "#${FavoriteAlertsScheduler.JOB_ID}" else "no"}$lastCheckLabel",
                accent = if (snapshot.permissionGranted && snapshot.notifyEnabled) okInk else TextSubtitle,
            )
            DebugStatusRow(
                label = "Anti-ripetizione",
                value = "${snapshot.seenFingerprintCount} impronte · baseline ${if (snapshot.baselineSeeded) "OK" else "no"}",
                accent = TextBody,
            )
            DebugStatusRow(
                label = "Preferite (★)",
                value = if (snapshot.favoriteLines.isEmpty()) "Nessuna" else snapshot.favoriteLines.joinToString(", "),
                accent = if (snapshot.favoriteLines.isEmpty()) amberInk else TextPrimary,
            )
        }
    }
}

@Composable
internal fun DebugTestsTab(
    targetTestLine: String,
    isRunningAction: Boolean,
    isSimulatedOutageEnabled: Boolean,
    isSimulatedCrowdingEnabled: Boolean = false,
    localeOverrideMode: DebugLocaleMode = AppLocale.currentOverrideMode(),
    onSelectLocaleOverride: (DebugLocaleMode) -> Unit = {},
    onRunFullSourcesProbe: () -> Unit,
    onReconnectMqtt: () -> Unit,
    onToggleSimulatedOutage: () -> Unit,
    onToggleSimulatedCrowding: () -> Unit = {},
    onPreviewHistoricTram: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    onResetTrackers: () -> Unit,
    onDiagnoseRouteFetch: () -> Unit,
    onRunLineNormalizationAudit: () -> Unit,
    onRefreshAllWidgets: () -> Unit,
    onSendTestNotification: () -> Unit,
    onRunAntiRepeatSelfTest: () -> Unit,
    onForceAlertsCheck: () -> Unit,
    onClearSeenAlerts: () -> Unit,
    currentGithubRepo: String = BuildConfig.GITHUB_REPO,
    onEditGithubRepo: () -> Unit = {},
    includeBetaUpdates: Boolean = false,
    onToggleIncludeBetaUpdates: (Boolean) -> Unit = {},
    detourTrial: Boolean = false,
    onToggleDetourTrial: (Boolean) -> Unit = {},
    vehicleSources: Boolean = false,
    onToggleVehicleSources: (Boolean) -> Unit = {},
    onGenerateTestCrash: () -> Unit = {},
) {
    val cyanInk = ToBusThemeTokens.cyanInk
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val orangeInk = ToBusThemeTokens.orangeInk
    val amberInk = ToBusThemeTokens.amberInk
    val redInk = ToBusThemeTokens.redInk
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DebugGroupHeader("LINGUA INTERFACCIA (TEST LOCALIZZAZIONE)")
        DebugLanguageOverrideSelector(
            selectedMode = localeOverrideMode,
            onSelectMode = onSelectLocaleOverride,
        )

        DebugGroupHeader("FONTI DATI & DISSERVIZI")
        DebugActionButton(
            title = "Test completo fonti + probe internet",
            subtitle = "Interroga in parallelo rete neutrale, GTT, BusOne, TripUpdates, Avvisi e MaTO",
            icon = ToBusIcons.Sensors,
            accent = cyanInk,
            enabled = !isRunningAction,
            testTag = "debug_full_sources_probe",
            onClick = onRunFullSourcesProbe,
        )
        DebugActionButton(
            title = "Riconnetti stream MaTO MQTT",
            subtitle = "Azzera il backoff e riapre il WebSocket 5T /scre sulla linea corrente",
            icon = Icons.Rounded.Refresh,
            accent = liveEmerald,
            enabled = !isRunningAction,
            testTag = "debug_reconnect_mqtt",
            onClick = onReconnectMqtt,
        )
        DebugActionButton(
            title = if (isSimulatedOutageEnabled) "Disattiva simulazione disservizio GTT" else "Simula avviso disservizio GTT",
            subtitle = if (isSimulatedOutageEnabled) "Rimuove subito il banner di test dalla mappa" else "Mostra il banner di disservizio GTT sulla mappa per testarne la grafica",
            icon = ToBusIcons.WarningAmber,
            accent = if (isSimulatedOutageEnabled) orangeInk else amberInk,
            enabled = !isRunningAction,
            testTag = "debug_toggle_simulated_outage",
            onClick = onToggleSimulatedOutage,
        )
        DebugActionButton(
            title = "Reset stato GPS fermi e disservizi",
            subtitle = "Azzera SourceHealthTracker, cronologia movimento e contatori outage",
            icon = Icons.Rounded.Delete,
            accent = orangeInk,
            enabled = !isRunningAction,
            testTag = "debug_reset_trackers",
            onClick = onResetTrackers,
        )

        DebugGroupHeader("PERCORSI, CATALOGO & WIDGET")
        DebugActionButton(
            title = "Forza ricarica percorso (Linea $targetTestLine)",
            subtitle = "Salta RAM/disco e registra provider, fallback, direzioni e fermate",
            icon = ToBusIcons.MapRounded,
            accent = cyanInk,
            enabled = !isRunningAction,
            testTag = "debug_diagnose_route",
            onClick = onDiagnoseRouteFetch,
        )
        DebugActionButton(
            title = "Verifica normalizzazione & duplicati linee",
            subtitle = "Controlla 17/ vs 17B, +, M1/METRO e scansiona il catalogo attivo",
            icon = Icons.Rounded.CheckCircle,
            accent = liveEmerald,
            enabled = !isRunningAction,
            testTag = "debug_audit_line_duplicates",
            onClick = onRunLineNormalizationAudit,
        )
        DebugActionButton(
            title = "Aggiorna tutti i widget Home ora",
            subtitle = "Forza il refresh di Mappa, Fermate e Avvisi preferite",
            icon = ToBusIcons.Widgets,
            accent = amberInk,
            enabled = !isRunningAction,
            testTag = "debug_refresh_widgets",
            onClick = onRefreshAllWidgets,
        )

        DebugGroupHeader("NOTIFICHE & AVVISI GTT")
        DebugActionButton(
            title = "Invia notifica di test (Linea $targetTestLine)",
            subtitle = "Usa il canale reale e apre gli avvisi al tocco",
            icon = Icons.Rounded.Notifications,
            accent = amberInk,
            enabled = !isRunningAction,
            testTag = "debug_send_test_notification",
            onClick = onSendTestNotification,
        )
        DebugActionButton(
            title = "Test anti-ripetizione (ID rigenerato)",
            subtitle = "Simula 3 giorni: nuovo → stesso testo con nuovo ID → ritocco",
            icon = Icons.Rounded.CheckCircle,
            accent = liveEmerald,
            enabled = !isRunningAction,
            testTag = "debug_test_antirepeat",
            onClick = onRunAntiRepeatSelfTest,
        )
        DebugActionButton(
            title = "Forza controllo avvisi GTT ora",
            subtitle = "Scarica feed GTFS-RT, classifica le 5 categorie e avvia notifiche",
            icon = Icons.Rounded.Refresh,
            accent = cyanInk,
            enabled = !isRunningAction,
            testTag = "debug_force_alerts_check",
            onClick = onForceAlertsCheck,
        )
        DebugActionButton(
            title = if (isSimulatedCrowdingEnabled) "Disattiva simulazione mezzo pieno" else "Simula mezzo pieno su mappa",
            subtitle = if (isSimulatedCrowdingEnabled) "Rimuove subito il badge capienza simulato dal bus" else "Mostra badge arancione e pillola capienza sul primo bus attivo",
            icon = ToBusIcons.Groups,
            accent = if (isSimulatedCrowdingEnabled) orangeInk else amberInk,
            enabled = !isRunningAction,
            testTag = "debug_toggle_simulated_crowding",
            onClick = onToggleSimulatedCrowding,
        )
        DebugActionButton(
            title = "Anteprima tram storico (vintage)",
            subtitle = "Apre una scheda di prova per serie 2800 e Linea 7 con campanello e livrea retrò",
            icon = ToBusIcons.Tram,
            accent = amberInk,
            enabled = !isRunningAction,
            testTag = "debug_preview_historic_tram",
            onClick = onPreviewHistoricTram,
        )
        DebugActionButton(
            title = "Riapri guida di benvenuto (onboarding)",
            subtitle = "Mostra di nuovo il pass Torino 3D e il flusso iniziale",
            icon = ToBusIcons.ConfirmationNumber,
            accent = cyanInk,
            enabled = !isRunningAction,
            testTag = "debug_replay_onboarding",
            onClick = onReplayOnboarding,
        )
        DebugActionButton(
            title = "Azzera impronte avvisi già visti",
            subtitle = "Permette di ricevere di nuovo gli avvisi reali al prossimo controllo",
            icon = Icons.Rounded.Delete,
            accent = redInk,
            enabled = !isRunningAction,
            testTag = "debug_reset_seen_alerts",
            onClick = onClearSeenAlerts,
        )

        // Once they are on for everyone the switch would do nothing
        if (!com.tobus.data.remote.DetourFeed.IS_ON) {
            DebugGroupHeader("DEVIAZIONI DISEGNATE (IN PROVA)")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .background(if (detourTrial) amberInk.copy(alpha = 0.14f) else GlassRowFill, RoundedCornerShape(14.dp))
                    .border(1.dp, if (detourTrial) amberInk.copy(alpha = 0.45f) else GlassRowBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Percorso stimato sulla mappa", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    Text(
                        text = "Ricavato dai mezzi, solo dove GTT annuncia la deviazione",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
                LiquidGlassSwitch(
                    checked = detourTrial,
                    onCheckedChange = onToggleDetourTrial,
                    accentColor = amberInk,
                    modifier = Modifier.testTag("debug_toggle_detours"),
                )
            }
        }

        DebugGroupHeader("FONTI DEI DATI")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .background(if (vehicleSources) amberInk.copy(alpha = 0.14f) else GlassRowFill, RoundedCornerShape(14.dp))
                .border(1.dp, if (vehicleSources) amberInk.copy(alpha = 0.45f) else GlassRowBorder, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Fonti sulla mappa e sui mezzi", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Text(
                    text = "Quali fonti conoscono il mezzo aperto, e quante rispondono",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
            LiquidGlassSwitch(
                checked = vehicleSources,
                onCheckedChange = onToggleVehicleSources,
                accentColor = amberInk,
                modifier = Modifier.testTag("debug_toggle_vehicle_sources"),
            )
        }

        if (!BuildConfig.IS_PLAY_STORE) {
            DebugGroupHeader("AGGIORNAMENTI & REPOSITORY")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .background(
                        if (includeBetaUpdates) amberInk.copy(alpha = 0.14f) else GlassRowFill,
                        RoundedCornerShape(14.dp),
                    )
                    .border(
                        1.dp,
                        if (includeBetaUpdates) amberInk.copy(alpha = 0.45f) else GlassRowBorder,
                        RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Ricevi versioni beta (pre-release)",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (includeBetaUpdates) {
                            "Include GitHub pre-release (alpha/beta/rc)"
                        } else {
                            "Solo release stabili GitHub (default utenti)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LiquidGlassSwitch(
                    checked = includeBetaUpdates,
                    onCheckedChange = onToggleIncludeBetaUpdates,
                    accentColor = amberInk,
                    modifier = Modifier.testTag("debug_toggle_beta_updates"),
                )
            }
            DebugActionButton(
                title = "Cambia repository GitHub",
                subtitle = "Attuale: ${currentGithubRepo.ifBlank { BuildConfig.GITHUB_REPO }}",
                icon = ToBusIcons.SystemUpdate,
                accent = cyanInk,
                enabled = !isRunningAction,
                testTag = "debug_edit_github_repo",
                onClick = onEditGithubRepo,
            )
        }

        DebugGroupHeader("STABILITÀ & DIAGNOSTICA CRASH")
        DebugActionButton(
            title = "Genera crash di test (sicuro, senza chiudere)",
            subtitle = "Salva un finto report [TEST] su disco per verificare copia, visualizzazione e file .txt",
            icon = ToBusIcons.WarningAmber,
            accent = redInk,
            enabled = !isRunningAction,
            testTag = "debug_generate_test_crash",
            onClick = onGenerateTestCrash,
        )
    }
}

@Composable
internal fun DebugLogViewerTab(
    entries: List<DiagnosticLogEntry>,
    selectedFilter: DebugLogFilter,
    onSelectFilter: (DebugLogFilter) -> Unit,
    onCopyReport: () -> Unit,
    onRefreshLogs: () -> Unit,
    onClearLogs: () -> Unit,
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.ITALY) }
    val isExpressive = ToBusThemeTokens.isExpressive
    val okInk = ToBusThemeTokens.liveEmerald
    val amberInk = ToBusThemeTokens.amberInk
    val cyanInk = ToBusThemeTokens.cyanInk
    val redInk = ToBusThemeTokens.redInk
    val logBoxBg = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xD6080C15)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Filter chips row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DebugLogFilter.entries.forEach { filter ->
                val selected = filter == selectedFilter
                val interaction = remember(filter) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .glassInteractive(interaction, enableHoverScale = false) {
                            onSelectFilter(filter)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .background(
                                if (selected) cyanInk.copy(alpha = 0.22f) else GlassPillFill,
                                RoundedCornerShape(999.dp),
                            )
                            .border(
                                1.dp,
                                if (selected) cyanInk.copy(alpha = 0.65f) else GlassPillBorder,
                                RoundedCornerShape(999.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = filter.labelIt,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) cyanInk else TextBody,
                        )
                    }
                }
            }
        }

        // Toolbar: Copy full report + Refresh + Clear
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DebugSmallActionPill(
                label = "Copia report",
                icon = ToBusIcons.ContentCopy,
                accent = amberInk,
                modifier = Modifier
                    .weight(1f)
                    .testTag("debug_copy_report_button"),
                onClick = onCopyReport,
            )
            DebugSmallActionPill(
                label = "Aggiorna",
                icon = Icons.Rounded.Refresh,
                accent = cyanInk,
                modifier = Modifier.testTag("debug_refresh_logs_button"),
                onClick = onRefreshLogs,
            )
            DebugSmallActionPill(
                label = "Pulisci",
                icon = Icons.Rounded.Delete,
                accent = redInk,
                modifier = Modifier.testTag("debug_clear_logs_button"),
                onClick = onClearLogs,
            )
        }

        // Event log feed
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(logBoxBg, RoundedCornerShape(14.dp))
                .border(1.dp, GlassPillBorder, RoundedCornerShape(14.dp))
                .padding(10.dp)
                .testTag("debug_event_log_list"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (entries.isEmpty()) {
                Text(
                    text = "Nessun evento registrato per questo filtro. Avvia un test o attendi il prossimo poll.",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    ),
                    color = TextSubtitle,
                )
            } else {
                entries.take(160).forEach { entry ->
                    val severityColor = when (entry.severity) {
                        DiagSeverity.OK -> okInk
                        DiagSeverity.WARN -> amberInk
                        DiagSeverity.ERROR -> redInk
                        DiagSeverity.INFO -> cyanInk
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "[${timeFmt.format(entry.timestampMillis)}] ${entry.severity.symbol} ${entry.category.tag} · ${entry.message}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                            ),
                            color = severityColor,
                        )
                        if (!entry.detail.isNullOrBlank()) {
                            Text(
                                text = "   ${entry.detail}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    lineHeight = 13.5.sp,
                                ),
                                color = TextSubtitle,
                            )
                        }
                    }
                }
            }
        }
    }
}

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

@Composable
private fun DebugSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GlassRowFill, RoundedCornerShape(16.dp))
            .border(1.dp, GlassRowBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title.uppercase(Locale.ITALY),
            style = MaterialTheme.typography.labelSmall,
            color = ToBusThemeTokens.amberInk,
        )
        content()
    }
}

@Composable
private fun DebugGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = TextSubtitle,
        modifier = Modifier.padding(top = 4.dp, start = 2.dp),
    )
}

@Composable
private fun DebugDetailNote(
    text: String,
    color: Color = TextSubtitle,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
        ),
        color = color,
    )
}

@Composable
private fun DebugStatusRow(
    label: String,
    value: String,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DebugSmallActionPill(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .glassInteractive(interaction, enableHoverScale = false, onClick = onClick)
            .background(GlassPillFill, RoundedCornerShape(14.dp))
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
internal fun DebugActionButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .glassInteractive(interaction, enableHoverScale = false) {
                if (enabled) onClick()
            }
            .background(GlassPillFill, RoundedCornerShape(16.dp))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = accent,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
        }
    }
}

@Composable
private fun DebugLanguageOverrideSelector(
    selectedMode: DebugLocaleMode,
    onSelectMode: (DebugLocaleMode) -> Unit,
) {
    val activeLabel = if (AppLocale.isItalian()) "Italiano" else "English"
    val systemLabel = if (AppLocale.isSystemItalian()) "Italiano" else "English (${Locale.getDefault().language})"
    val amberInk = ToBusThemeTokens.amberInk
    val cyanInk = ToBusThemeTokens.cyanInk
    val okInk = ToBusThemeTokens.liveEmerald
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GlassPillFill, RoundedCornerShape(16.dp))
            .border(1.dp, amberInk.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("debug_language_override_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Forza lingua UI (Italiano / English)",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = "Attiva: $activeLabel",
                style = MaterialTheme.typography.labelSmall,
                color = amberInk,
            )
        }
        Text(
            text = "Sistema rilevato: $systemLabel · Cambia al volo senza riavviare",
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DebugLocaleMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                val interaction = remember(mode.id) { MutableInteractionSource() }
                val accent = when (mode) {
                    DebugLocaleMode.AUTO -> cyanInk
                    DebugLocaleMode.ITALIAN -> okInk
                    DebugLocaleMode.ENGLISH -> amberInk
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .glassInteractive(interaction, enableHoverScale = false) {
                            onSelectMode(mode)
                        }
                        .background(
                            if (isSelected) accent.copy(alpha = 0.24f) else GlassRowFill,
                            RoundedCornerShape(12.dp),
                        )
                        .border(
                            1.dp,
                            if (isSelected) accent.copy(alpha = 0.72f) else GlassRowBorder,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("debug_locale_${mode.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when (mode) {
                            DebugLocaleMode.AUTO -> "Auto"
                            DebugLocaleMode.ITALIAN -> "🇮🇹 Italiano"
                            DebugLocaleMode.ENGLISH -> "🇬🇧 English"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) accent else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

