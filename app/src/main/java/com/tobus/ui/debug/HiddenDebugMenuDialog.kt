package com.tobus.ui.debug

import com.tobus.data.preferences.clearSeenAlertFingerprints
import com.tobus.data.preferences.getLastFavoriteAlertCheckMillis
import com.tobus.data.preferences.getSeenAlertFingerprints
import com.tobus.data.preferences.isAlertBaselineSeeded
import com.tobus.data.preferences.isDetourTrialEnabled
import com.tobus.data.preferences.isIncludeBetaUpdatesEnabled
import com.tobus.data.preferences.isVehicleSourcesShown
import com.tobus.data.preferences.setDetourTrialEnabled
import com.tobus.data.preferences.setDismissedUpdateTag
import com.tobus.data.preferences.setIncludeBetaUpdatesEnabled
import com.tobus.data.preferences.setLastUpdateCheckMillis
import com.tobus.data.preferences.setVehicleSourcesShown
import com.tobus.core.hasNotificationPermission

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tobus.BuildConfig
import com.tobus.core.AppLocale
import com.tobus.core.DebugLocaleMode
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.DiagnosticLogEntry
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.notifications.FavoriteAlertsScheduler
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.linepicker.icon
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.AccentCyan
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.update.ConfigureGithubRepoDialog
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.StopArrivalsWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DebugMenuTab(val labelIt: String, val tag: String) {
    STATUS("Stato", "debug_tab_status"),
    CRASH("Crash", "debug_tab_crash"),
    TESTS("Test", "debug_tab_tests"),
    LOGS("Log", "debug_tab_logs"),
}

/**
 * Hidden diagnostics and test console unlocked via 7 rapid taps on the app version label inside
 * Settings. Exposes live source/MQTT/route/outage telemetry, comprehensive interactive test
 * actions, and a filterable diagnostic event log with one-tap clipboard report export.
 */
@Composable
fun HiddenDebugMenuDialog(
    uiState: ToBusUiState,
    onDebugStateChanged: (Boolean) -> Unit = {},
    onSaveGithubRepo: (String) -> Unit = {},
    onBetaUpdatesToggled: (Boolean) -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf(DebugMenuTab.STATUS) }
    var selectedLogFilter by remember { mutableStateOf(DebugLogFilter.ALL) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf(DebugDiagnosticSnapshot()) }
    var logEntries by remember { mutableStateOf<List<DiagnosticLogEntry>>(emptyList()) }
    var isRunningAction by remember { mutableStateOf(false) }
    var showGithubRepoDialog by remember { mutableStateOf(false) }
    var showHistoricPreview by remember { mutableStateOf(false) }
    val crashRecords by CrashDiagnosticsStore.recordsFlow.collectAsStateWithLifecycle()
    val realCrashCount = remember(crashRecords) { crashRecords.count { it.kind.isRealCrash } }
    var lastActionOutput by remember {
        mutableStateOf("Pronto. Apri Stato, Crash, esegui Test o copia il Report dalla scheda Log.")
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.ITALY) }
    fun recordConsoleOutput(message: String) {
        val stamp = timeFormat.format(Date())
        lastActionOutput = "[$stamp] $message"
    }

    LaunchedEffect(
        refreshTick,
        selectedTab,
        selectedLogFilter,
        uiState.favoriteLines,
        uiState.settings.notifyFavoriteLineAlerts,
        uiState.lastUpdatedMillis,
        uiState.gttDataOutage,
    ) {
        snapshot = withContext(Dispatchers.IO) {
            val prefs = ToBusPreferences.getInstance(context)
            val repo = GttRealtimeRepository.getInstance(context)
            DebugDiagnosticSnapshot(
                permissionGranted = hasNotificationPermission(context),
                notifyEnabled = prefs.currentSettings().notifyFavoriteLineAlerts,
                jobScheduled = FavoriteAlertsScheduler.isJobScheduled(context),
                alarmScheduled = FavoriteAlertsScheduler.isAlarmScheduled(context),
                lastAlertCheckMillis = prefs.getLastFavoriteAlertCheckMillis(),
                baselineSeeded = prefs.isAlertBaselineSeeded(),
                seenFingerprintCount = prefs.getSeenAlertFingerprints().size,
                favoriteLines = prefs.currentFavoriteLines(),
                runtime = repo.getDebugRuntimeTelemetry(),
                simulatedOutageEnabled = repo.isSimulatedOutageEnabled(),
                simulatedCrowdingEnabled = repo.isSimulatedVehicleCrowdingEnabled(),
                includeBetaUpdates = prefs.isIncludeBetaUpdatesEnabled(),
                detourTrial = prefs.isDetourTrialEnabled(),
                vehicleSources = prefs.isVehicleSourcesShown(),
            )
        }
        logEntries = ToBusDiagnosticsLog.snapshot(categories = selectedLogFilter.categories)
    }

    val targetTestLine = remember(uiState.settings.selectedLine, uiState.favoriteLines) {
        uiState.settings.selectedLine.takeIf { it.isNotBlank() }
            ?: uiState.favoriteLines.firstOrNull()
            ?: "4"
    }
    val activeLinesCount = remember(uiState.allActiveLines) {
        uiState.allActiveLines.count { it.activeVehicleCount > 0 }
    }
    val inactiveLinesCount = remember(uiState.allActiveLines) {
        uiState.allActiveLines.count { it.activeVehicleCount == 0 }
    }

    if (showGithubRepoDialog) {
        ConfigureGithubRepoDialog(
            initialRepo = uiState.githubRepoSlug,
            onSave = { slug ->
                showGithubRepoDialog = false
                onSaveGithubRepo(slug)
                val target = slug.ifBlank { BuildConfig.GITHUB_REPO }
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.DEBUG,
                    message = "Repository GitHub aggiornato",
                    detail = target,
                    severity = DiagSeverity.INFO,
                )
                recordConsoleOutput("Repository GitHub aggiornato: $target")
                refreshTick++
            },
            onDismiss = { showGithubRepoDialog = false },
        )
    }

    if (showHistoricPreview) {
        HistoricTramDebugPreviewDialog(
            routeColorPalette = uiState.settings.routeColorPalette,
            colorByDirection = uiState.settings.colorByDirection,
            onDismiss = { showHistoricPreview = false },
        )
    }

    val amberInk = ToBusThemeTokens.amberInk
    val redInk = ToBusThemeTokens.redInk
    val cyanInk = ToBusThemeTokens.cyanInk
    val isExpressive = ToBusThemeTokens.isExpressive

    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = amberInk,
        maxWidth = 560.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("hidden_debug_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Debug ToBus",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextHero,
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} · ${ToBusDiagnosticsLog.count()} eventi in memoria",
                        style = MaterialTheme.typography.labelSmall,
                        color = amberInk,
                    )
                }
                val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi menu debug", "Close debug menu"),
                    onClick = dismissModal,
                    modifier = Modifier.testTag("close_debug_dialog"),
                )
            }

            // Segmented tab selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DebugMenuTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val isCrashTabWithCrashes = tab == DebugMenuTab.CRASH && realCrashCount > 0
                    val tabAccent = if (isCrashTabWithCrashes) redInk else amberInk
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .glassInteractive(interaction, enableHoverScale = false) {
                                selectedTab = tab
                                refreshTick++
                            }
                            .background(
                                when {
                                    selected -> tabAccent.copy(alpha = 0.22f)
                                    isCrashTabWithCrashes -> redInk.copy(alpha = 0.12f)
                                    else -> GlassPillFill
                                },
                                RoundedCornerShape(12.dp),
                            )
                            .border(
                                1.dp,
                                when {
                                    selected -> tabAccent.copy(alpha = 0.65f)
                                    isCrashTabWithCrashes -> redInk.copy(alpha = 0.45f)
                                    else -> GlassPillBorder
                                },
                                RoundedCornerShape(12.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                            .testTag(tab.tag),
                        contentAlignment = Alignment.Center,
                    ) {
                        val tabLabel = when (tab) {
                            DebugMenuTab.LOGS -> "${tab.labelIt} (${logEntries.size})"
                            DebugMenuTab.CRASH -> if (crashRecords.isNotEmpty()) "${tab.labelIt} (${crashRecords.size})" else tab.labelIt
                            else -> tab.labelIt
                        }
                        Text(
                            text = tabLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                selected -> tabAccent
                                isCrashTabWithCrashes -> redInk
                                else -> TextPrimary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(color = GlassBandBorder)

            // Scrollable tab body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (selectedTab) {
                    DebugMenuTab.STATUS -> DebugStatusAndSourcesTab(
                        uiState = uiState,
                        snapshot = snapshot,
                        activeLinesCount = activeLinesCount,
                        inactiveLinesCount = inactiveLinesCount,
                    )

                    DebugMenuTab.CRASH -> CrashDiagnosticsContent(
                        onStatusMessage = ::recordConsoleOutput,
                    )

                    DebugMenuTab.TESTS -> {
                        val localeOverrideMode by AppLocale.overrideModeFlow.collectAsStateWithLifecycle()
                        DebugTestsTab(
                        targetTestLine = targetTestLine,
                        isRunningAction = isRunningAction,
                        isSimulatedOutageEnabled = snapshot.simulatedOutageEnabled,
                        isSimulatedCrowdingEnabled = snapshot.simulatedCrowdingEnabled,
                        localeOverrideMode = localeOverrideMode,
                        onSelectLocaleOverride = { mode ->
                            AppLocale.setOverrideMode(mode)
                            onDebugStateChanged(false)
                            scope.launch(Dispatchers.IO) {
                                BusMapWidgetProvider.requestUpdateAllWidgets(context)
                                StopArrivalsWidgetProvider.requestUpdateAll(context)
                                FavoriteAlertsWidgetProvider.requestUpdateAll(context)
                            }
                            val activeLang = if (AppLocale.isItalian()) "Italiano" else "English"
                            val msg = when (mode) {
                                DebugLocaleMode.AUTO -> "Lingua UI: Automatica da sistema ($activeLang attivo)."
                                DebugLocaleMode.ITALIAN -> "Lingua UI forzata su ITALIANO."
                                DebugLocaleMode.ENGLISH -> "Lingua UI forzata su ENGLISH."
                            }
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.DEBUG,
                                message = msg,
                                severity = DiagSeverity.OK,
                            )
                            recordConsoleOutput(msg)
                            refreshTick++
                        },
                        onRunFullSourcesProbe = {
                            if (isRunningAction) return@DebugTestsTab
                            isRunningAction = true
                            recordConsoleOutput("Eseguo probe internet neutrale e test parallelo di tutte le fonti…")
                            scope.launch {
                                val report = GttRealtimeRepository.getInstance(context)
                                    .runFullSourcesProbeNow(targetTestLine)
                                recordConsoleOutput(report)
                                isRunningAction = false
                                refreshTick++
                            }
                        },
                        onReconnectMqtt = {
                            val msg = GttRealtimeRepository.getInstance(context)
                                .forceReconnectMatoMqtt(targetTestLine)
                            recordConsoleOutput(msg)
                            refreshTick++
                        },
                        onToggleSimulatedOutage = {
                            val report = GttRealtimeRepository.getInstance(context).toggleSimulatedOutage()
                            onDebugStateChanged(true)
                            recordConsoleOutput(
                                if (report != null && report.isSimulated) {
                                    "Simulazione disservizio GTT ATTIVA: chiudi il menu e torna in Mappa per vedere il banner."
                                } else {
                                    "Simulazione disservizio GTT disattivata."
                                },
                            )
                            refreshTick++
                        },
                        onToggleSimulatedCrowding = {
                            val enabled = GttRealtimeRepository.getInstance(context).toggleSimulatedVehicleCrowding()
                            onDebugStateChanged(false)
                            val targetBus = uiState.lineVehicles.firstOrNull { it.bearing != null }
                                ?: uiState.lineVehicles.firstOrNull()
                            recordConsoleOutput(
                                if (enabled) {
                                    if (targetBus != null) {
                                        "Simulazione mezzo pieno ATTIVA su #${targetBus.label} (L.${targetBus.lineCode}): torna in Mappa."
                                    } else {
                                        "Simulazione mezzo pieno ATTIVA: seleziona una linea con bus attivi in Mappa."
                                    }
                                } else {
                                    "Simulazione mezzo pieno disattivata."
                                },
                            )
                            refreshTick++
                        },
                        onPreviewHistoricTram = {
                            showHistoricPreview = true
                            recordConsoleOutput("Anteprima tram storico aperta (2800 / Linea 7).")
                        },
                        onReplayOnboarding = {
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.DEBUG,
                                message = "Riapertura guida di benvenuto / onboarding",
                                severity = DiagSeverity.INFO,
                            )
                            onReplayOnboarding()
                        },
                        onResetTrackers = {
                            GttRealtimeRepository.getInstance(context).resetHealthAndOutageTrackers()
                            onDebugStateChanged(true)
                            recordConsoleOutput("Tracker GPS bloccati, movimento e rilevatore disservizi azzerati.")
                            refreshTick++
                        },
                        onDiagnoseRouteFetch = {
                            if (isRunningAction) return@DebugTestsTab
                            isRunningAction = true
                            recordConsoleOutput("Ricarico percorso L.$targetTestLine saltando cache RAM/disco…")
                            scope.launch {
                                val result = GttRealtimeRepository.getInstance(context)
                                    .diagnoseRouteFetch(targetTestLine)
                                recordConsoleOutput(result)
                                isRunningAction = false
                                refreshTick++
                            }
                        },
                        onRunLineNormalizationAudit = {
                            val audit = runLineNormalizationAndDuplicateAudit(uiState)
                            recordConsoleOutput(audit)
                            refreshTick++
                        },
                        onRefreshAllWidgets = {
                            scope.launch(Dispatchers.IO) {
                                BusMapWidgetProvider.requestUpdateAllWidgets(context)
                                StopArrivalsWidgetProvider.requestUpdateAll(context)
                                FavoriteAlertsWidgetProvider.requestUpdateAll(context)
                                ToBusDiagnosticsLog.record(
                                    category = DiagCategory.DEBUG,
                                    message = "Richiesto aggiornamento immediato di tutti i widget Home",
                                    severity = DiagSeverity.OK,
                                )
                            }
                            recordConsoleOutput("Aggiornamento inviato ai widget Mappa, Fermate e Avvisi.")
                            refreshTick++
                        },
                        onSendTestNotification = {
                            val (_, msg) = FavoriteAlertNotifier.sendDebugTestNotification(context, targetTestLine)
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.DEBUG,
                                message = "Notifica test L.$targetTestLine",
                                detail = msg,
                                severity = DiagSeverity.INFO,
                            )
                            recordConsoleOutput(msg)
                            refreshTick++
                        },
                        onRunAntiRepeatSelfTest = {
                            val report = FavoriteAlertNotifier.runDebugAntiRepeatSelfTest(targetTestLine)
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.DEBUG,
                                message = "Self-test anti-ripetizione",
                                detail = report,
                                severity = DiagSeverity.OK,
                            )
                            recordConsoleOutput(report)
                            refreshTick++
                        },
                        onForceAlertsCheck = {
                            if (isRunningAction) return@DebugTestsTab
                            isRunningAction = true
                            recordConsoleOutput("Scarico avvisi GTT live…")
                            scope.launch {
                                val summary = withContext(Dispatchers.IO) {
                                    val prefs = ToBusPreferences.getInstance(context)
                                    val favs = prefs.currentFavoriteLines()
                                    val settings = prefs.currentSettings()
                                    FavoriteAlertsScheduler.syncSchedule(
                                        context = context,
                                        enabled = settings.notifyFavoriteLineAlerts,
                                        hasFavoriteLines = favs.isNotEmpty(),
                                    )
                                    val alerts = runSuspendCatching {
                                        GttRealtimeRepository.getInstance(context).fetchServiceAlertsNow()
                                    }.getOrNull()
                                    if (alerts != null) {
                                        FavoriteAlertsWidgetProvider.syncWithAlerts(context, alerts)
                                    }
                                    when {
                                        alerts == null -> "Feed avvisi GTT non raggiungibile in questo momento."
                                        else -> {
                                            val breakdown = summarizeAlertCategories(alerts)
                                            when {
                                                !settings.notifyFavoriteLineAlerts ->
                                                    "Scaricati ${alerts.size} avvisi ($breakdown), ma il toggle notifiche è spento."
                                                favs.isEmpty() ->
                                                    "Scaricati ${alerts.size} avvisi ($breakdown), ma non hai linee preferite (★)."
                                                else -> {
                                                    val favSet = favs.map { it.uppercase(Locale.ROOT) }.toSet()
                                                    val matchingNow = alerts.count { a ->
                                                        a.isCurrentOrUpcoming() && a.affectedLines.any { it.uppercase(Locale.ROOT) in favSet }
                                                    }
                                                    val posted = FavoriteAlertNotifier.processFetchedAlerts(
                                                        context = context,
                                                        alerts = alerts,
                                                        postNotifications = true,
                                                    )
                                                    "Scaricati ${alerts.size} avvisi ($breakdown) · $matchingNow sulle preferite · $posted nuove notifiche."
                                                }
                                            }
                                        }
                                    }
                                }
                                recordConsoleOutput(summary)
                                isRunningAction = false
                                refreshTick++
                            }
                        },
                        onClearSeenAlerts = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    ToBusPreferences.getInstance(context)
                                        .clearSeenAlertFingerprints(keepBaselineSeeded = true)
                                    ToBusDiagnosticsLog.record(
                                        category = DiagCategory.DEBUG,
                                        message = "Azzerate impronte avvisi già visti",
                                        severity = DiagSeverity.INFO,
                                    )
                                }
                                recordConsoleOutput("Cronologia impronte azzerata (baseline mantenuta).")
                                refreshTick++
                            }
                        },
                        currentGithubRepo = uiState.githubRepoSlug,
                        onEditGithubRepo = { showGithubRepoDialog = true },
                        detourTrial = snapshot.detourTrial,
                        onToggleDetourTrial = { enabled ->
                            ToBusPreferences.getInstance(context).setDetourTrialEnabled(enabled)
                            onDebugStateChanged(true)
                            recordConsoleOutput("Deviazioni disegnate ${if (enabled) "ATTIVE" else "disattivate"}: torna in Mappa.")
                            refreshTick++
                        },
                        vehicleSources = snapshot.vehicleSources,
                        onToggleVehicleSources = { shown ->
                            ToBusPreferences.getInstance(context).setVehicleSourcesShown(shown)
                            recordConsoleOutput("Fonti dei dati ${if (shown) "visibili" else "nascoste"}: torna in Mappa.")
                            refreshTick++
                        },
                        includeBetaUpdates = snapshot.includeBetaUpdates,
                        onToggleIncludeBetaUpdates = { enabled ->
                            val prefs = ToBusPreferences.getInstance(context)
                            prefs.setIncludeBetaUpdatesEnabled(enabled)
                            prefs.setLastUpdateCheckMillis(0L)
                            if (enabled) {
                                prefs.setDismissedUpdateTag(null)
                            }
                            onBetaUpdatesToggled(enabled)
                            val msg = if (enabled) {
                                "Canale aggiornamenti beta ATTIVATO (include GitHub pre-release)."
                            } else {
                                "Canale aggiornamenti beta disattivato (solo release stabili)."
                            }
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.DEBUG,
                                message = msg,
                                severity = DiagSeverity.INFO,
                            )
                            recordConsoleOutput(msg)
                            refreshTick++
                        },
                        onGenerateTestCrash = {
                            scope.launch {
                                val rec = withContext(Dispatchers.IO) {
                                    CrashDiagnosticsStore.recordSyntheticTestCrash(context)
                                }
                                recordConsoleOutput("Generato report crash di test (${rec.id}). Apro la scheda Crash.")
                                selectedTab = DebugMenuTab.CRASH
                                refreshTick++
                            }
                        },
                    )
                    }

                    DebugMenuTab.LOGS -> DebugLogViewerTab(
                        entries = logEntries,
                        selectedFilter = selectedLogFilter,
                        onSelectFilter = { selectedLogFilter = it },
                        onCopyReport = {
                            val chars = copyFullDiagnosticReportToClipboard(
                                context = context,
                                uiState = uiState,
                                snapshot = snapshot,
                                filter = selectedLogFilter,
                            )
                            recordConsoleOutput("Report diagnostico completo copiato negli appunti ($chars caratteri).")
                        },
                        onRefreshLogs = {
                            refreshTick++
                            recordConsoleOutput("Log aggiornati (${ToBusDiagnosticsLog.count()} eventi).")
                        },
                        onClearLogs = {
                            ToBusDiagnosticsLog.clear()
                            refreshTick++
                            recordConsoleOutput("Buffer log svuotato.")
                        },
                    )
                }
            }

            // Compact live console output footer
            val consoleBg = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xCC0A0E17)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(consoleBg, RoundedCornerShape(14.dp))
                    .border(1.dp, cyanInk.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                    .padding(10.dp)
                    .testTag("debug_console_output"),
            ) {
                Text(
                    text = lastActionOutput,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                    ),
                    color = TextBody,
                )
            }
        }
    }
}
