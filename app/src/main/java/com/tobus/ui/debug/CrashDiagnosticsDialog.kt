package com.tobus.ui.debug

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tobus.core.tr
import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.data.diagnostics.CrashKind
import com.tobus.data.diagnostics.CrashRecord
import com.tobus.data.diagnostics.OsProcessExitSummary
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.AccentCyan
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentOrange
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CrashDiagnosticsDialog(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val records by CrashDiagnosticsStore.recordsFlow.collectAsStateWithLifecycle()
    var statusBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            CrashDiagnosticsStore.refreshFromDiskAndSystem(context)
            CrashDiagnosticsStore.markAllRead(context)
        }
    }

    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = ToBusThemeTokens.redInk,
        maxWidth = 560.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("crash_diagnostics_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Diagnostica crash", "Crash diagnostics"),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextHero,
                    )
                    val realCount = records.count { it.kind.isRealCrash }
                    Text(
                        text = if (realCount > 0) {
                            tr(
                                "$realCount crash reali registrati · JVM, nativi, ANR & OOM",
                                "$realCount real crashes recorded · JVM, native, ANR & OOM",
                            )
                        } else {
                            tr(
                                "Monitoraggio attivo · JVM, nativi, ANR & memoria",
                                "Monitoring active · JVM, native, ANR & memory",
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (realCount > 0) ToBusThemeTokens.redInk else ToBusThemeTokens.liveEmerald,
                    )
                }
                val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi diagnostica crash", "Close crash diagnostics"),
                    onClick = dismissModal,
                    modifier = Modifier.testTag("close_crash_diagnostics_dialog"),
                )
            }

            HorizontalDivider(color = GlassBandBorder)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CrashDiagnosticsContent(
                    onStatusMessage = { statusBanner = it },
                )
            }

            if (!statusBanner.isNullOrBlank()) {
                val isExpressive = ToBusThemeTokens.isExpressive
                val bannerShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)
                val bannerBg = if (isExpressive) MaterialTheme.colorScheme.secondaryContainer else Color(0xCC0A0E17)
                val bannerInk = if (isExpressive) MaterialTheme.colorScheme.onSecondaryContainer else TextBody
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bannerBg, bannerShape)
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, ToBusThemeTokens.cyanInk.copy(alpha = 0.35f), bannerShape)
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("crash_diagnostics_status"),
                ) {
                    Text(
                        text = statusBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                        ),
                        color = bannerInk,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CrashDiagnosticsContent(
    modifier: Modifier = Modifier,
    onStatusMessage: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val records by CrashDiagnosticsStore.recordsFlow.collectAsStateWithLifecycle()
    var osExits by remember { mutableStateOf<List<OsProcessExitSummary>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var expandedRecordId by remember { mutableStateOf<String?>(null) }
    var showOsExits by remember { mutableStateOf(false) }

    val dateTimeFmt = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.ITALY) }
    val fullDateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ITALY) }

    LaunchedEffect(refreshTick) {
        val exits = withContext(Dispatchers.IO) {
            CrashDiagnosticsStore.refreshFromDiskAndSystem(context)
            CrashDiagnosticsStore.getRecentOsExits(context)
        }
        osExits = exits
    }

    LaunchedEffect(records) {
        if (expandedRecordId == null && records.isNotEmpty()) {
            expandedRecordId = records.first().id
        } else if (expandedRecordId != null && records.none { it.id == expandedRecordId }) {
            expandedRecordId = records.firstOrNull()?.id
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Primary action toolbar (Copy latest + Share .txt)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CrashActionPill(
                label = tr("Copia ultimo", "Copy latest"),
                icon = ToBusIcons.ContentCopy,
                accent = ToBusThemeTokens.amberInk,
                enabled = records.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("crash_copy_latest_button"),
                onClick = {
                    val latest = records.firstOrNull() ?: return@CrashActionPill
                    val text = CrashDiagnosticsStore.formatSingleCrashReport(latest)
                    copyTextToClipboard(context, "ToBus Crash Report", text)
                    onStatusMessage(
                        tr(
                            "Ultimo crash copiato (${text.length} caratteri).",
                            "Latest crash copied (${text.length} chars).",
                        ),
                    )
                },
            )
            CrashActionPill(
                label = tr("Condividi .txt", "Share .txt"),
                icon = Icons.Rounded.Share,
                accent = ToBusThemeTokens.cyanInk,
                enabled = records.isNotEmpty() || osExits.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("crash_share_txt_button"),
                onClick = {
                    scope.launch {
                        val bundleText = withContext(Dispatchers.IO) {
                            CrashDiagnosticsStore.formatAllCrashesReport(context, maxRecords = 5)
                        }
                        val uri = withContext(Dispatchers.IO) {
                            CrashDiagnosticsStore.createShareableCrashReportUri(context, bundleText)
                        }
                        if (uri != null) {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "ToBus Crash Report")
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            val chooser = Intent.createChooser(
                                shareIntent,
                                tr("Condividi report crash", "Share crash report"),
                            )
                            runCatching { context.startActivity(chooser) }
                                .onSuccess {
                                    onStatusMessage(tr("File .txt pronto per la condivisione.", "Crash .txt ready to share."))
                                }
                                .onFailure {
                                    copyTextToClipboard(context, "ToBus Crash Bundle", bundleText)
                                    onStatusMessage(tr("Condivisione non disponibile: copiato negli appunti.", "Share unavailable: copied to clipboard."))
                                }
                        } else {
                            copyTextToClipboard(context, "ToBus Crash Bundle", bundleText)
                            onStatusMessage(tr("Impossibile creare file: report copiato negli appunti.", "Could not create file: copied to clipboard."))
                        }
                    }
                },
            )
        }

        // Secondary action toolbar (Copy all + Refresh + Clear)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CrashActionPill(
                label = tr("Copia tutto", "Copy all"),
                icon = ToBusIcons.ContentCopy,
                accent = ToBusThemeTokens.liveEmerald,
                enabled = records.isNotEmpty() || osExits.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("crash_copy_all_button"),
                onClick = {
                    scope.launch {
                        val text = withContext(Dispatchers.IO) {
                            CrashDiagnosticsStore.formatAllCrashesReport(context, maxRecords = 5)
                        }
                        copyTextToClipboard(context, "ToBus Crash Bundle", text)
                        onStatusMessage(
                            tr(
                                "Bundle crash + exit OS copiato (${text.length} caratteri).",
                                "Crash + OS exit bundle copied (${text.length} chars).",
                            ),
                        )
                    }
                },
            )
            CrashActionPill(
                label = tr("Aggiorna", "Refresh"),
                icon = Icons.Rounded.Refresh,
                accent = ToBusThemeTokens.cyanInk,
                enabled = true,
                modifier = Modifier.testTag("crash_refresh_button"),
                onClick = {
                    refreshTick++
                    onStatusMessage(tr("Diagnostica crash aggiornata.", "Crash diagnostics refreshed."))
                },
            )
            CrashActionPill(
                label = tr("Svuota", "Clear"),
                icon = Icons.Rounded.Delete,
                accent = ToBusThemeTokens.redInk,
                enabled = records.isNotEmpty(),
                modifier = Modifier.testTag("crash_clear_button"),
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            CrashDiagnosticsStore.clearAll(context)
                        }
                        expandedRecordId = null
                        onStatusMessage(tr("Cronologia crash svuotata.", "Crash history cleared."))
                    }
                },
            )
        }

        // Crash cards or empty state
        if (records.isEmpty()) {
            val okInk = ToBusThemeTokens.liveEmerald
            val emptyShape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isExpressive) colorScheme.surfaceContainerLow else GlassRowFill,
                        emptyShape,
                    )
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, okInk.copy(alpha = 0.35f), emptyShape)
                        },
                    )
                    .padding(14.dp)
                    .testTag("crash_empty_state"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = okInk,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = tr("Nessun crash registrato finora", "No crashes recorded yet"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                }
                Text(
                    text = tr(
                        "Il sistema cattura automaticamente eccezioni Kotlin/Java con file e riga, crash nativi MapLibre/OpenGL, ANR e uccisioni OOM Android 11+, insieme agli ultimi eventi prima del crash. Alla prossima riapertura apparirà un banner rapido in alto.",
                        "Automatically captures Kotlin/Java exceptions with file and line numbers, native MapLibre/OpenGL crashes, ANRs, and Android 11+ OOM kills with pre-crash breadcrumbs. A quick alert banner will appear on next launch.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        } else {
            records.forEach { record ->
                val isExpanded = expandedRecordId == record.id
                CrashRecordCard(
                    record = record,
                    dateLabel = dateTimeFmt.format(Date(record.timestampMillis)),
                    isExpanded = isExpanded,
                    onToggleExpand = {
                        expandedRecordId = if (isExpanded) null else record.id
                    },
                    onCopyRecord = {
                        val text = CrashDiagnosticsStore.formatSingleCrashReport(record)
                        copyTextToClipboard(context, "ToBus Crash ${record.id}", text)
                        onStatusMessage(
                            tr(
                                "Report ${record.kind.labelIt} copiato (${text.length} caratteri).",
                                "${record.kind.labelEn} report copied (${text.length} chars).",
                            ),
                        )
                    },
                )
            }
        }

        // Android OS Historical Process Exits (ApplicationExitInfo)
        val exitsInteraction = remember { MutableInteractionSource() }
        val exitsCardShape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isExpressive) colorScheme.surfaceContainerLow else GlassRowFill,
                    exitsCardShape,
                )
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier.border(1.dp, GlassRowBorder, exitsCardShape)
                    },
                )
                .padding(12.dp)
                .testTag("crash_os_exits_card"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .glassInteractive(exitsInteraction, enableHoverScale = false) {
                        showOsExits = !showOsExits
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(
                            "STORICO CHIUSURE PROCESSO ANDROID (${osExits.size})",
                            "ANDROID PROCESS EXIT HISTORY (${osExits.size})",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = ToBusThemeTokens.cyanInk,
                    )
                    Text(
                        text = tr(
                            "ApplicationExitInfo · utile per crash nativi C++/GPU o kill di memoria",
                            "ApplicationExitInfo · useful for native C++/GPU crashes or memory kills",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
                Icon(
                    imageVector = if (showOsExits) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (showOsExits) {
                        tr("Comprimi storico exit Android", "Collapse Android exit history")
                    } else {
                        tr("Espandi storico exit Android", "Expand Android exit history")
                    },
                    tint = TextSubtitle,
                    modifier = Modifier.size(20.dp),
                )
            }
            AnimatedVisibility(
                visible = showOsExits,
                enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
                exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
            ) {
                val isExpressiveExits = ToBusThemeTokens.isExpressive
                val exitLogBg = if (isExpressiveExits) {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                } else {
                    Color(0xD6080C15)
                }
                val redInk = ToBusThemeTokens.redInk
                val orangeInk = ToBusThemeTokens.orangeInk
                val exitLogShape = RoundedCornerShape(if (isExpressiveExits) 16.dp else 12.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(exitLogBg, exitLogShape)
                        .then(
                            if (isExpressiveExits) Modifier else Modifier.border(1.dp, GlassPillBorder, exitLogShape),
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (osExits.isEmpty()) {
                        Text(
                            text = tr(
                                "Nessun exit registrato dal sistema Android.",
                                "No process exits reported by Android.",
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                            ),
                            color = TextSubtitle,
                        )
                    } else {
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                osExits.take(10).forEach { exit ->
                                    val color = when {
                                        exit.reasonLabel.contains("CRASH") ||
                                            exit.reasonLabel.contains("ANR") ||
                                            exit.reasonLabel.contains("SIGNALED") -> redInk
                                        exit.reasonLabel.contains("LOW_MEMORY") ||
                                            exit.reasonLabel.contains("EXCESSIVE") -> orangeInk
                                        else -> TextBody
                                    }
                                    Text(
                                        text = exit.formatLine(fullDateFmt),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            lineHeight = 14.sp,
                                        ),
                                        color = color,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CrashRecordCard(
    record: CrashRecord,
    dateLabel: String,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onCopyRecord: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val accent = crashKindAccent(record.kind)
    val toggleInteraction = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isExpressive) colorScheme.surfaceContainerLow else GlassRowFill,
                cardShape,
            )
            .then(
                if (isExpressive) {
                    Modifier.border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f), cardShape)
                } else {
                    Modifier.border(
                        1.dp,
                        if (isExpanded) accent.copy(alpha = 0.55f) else GlassRowBorder,
                        cardShape,
                    )
                },
            )
            .padding(12.dp)
            .testTag("crash_record_card_${record.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .glassInteractive(toggleInteraction, enableHoverScale = false, onClick = onToggleExpand),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .background(
                                accent.copy(alpha = if (isExpressive) 0.16f else 0.20f),
                                RoundedCornerShape(999.dp),
                            )
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier.border(1.dp, accent.copy(alpha = 0.50f), RoundedCornerShape(999.dp))
                                },
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = tr(record.kind.labelIt, record.kind.labelEn).uppercase(Locale.ITALY),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = accent,
                        )
                    }
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSubtitle,
                    )
                }
                Text(
                    text = record.summary,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = if (isExpanded) 5 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${record.threadName} · ${record.appVersion}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = TextSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (isExpanded) {
                    tr("Comprimi dettagli crash", "Collapse crash details")
                } else {
                    tr("Espandi dettagli crash", "Expand crash details")
                },
                tint = TextSubtitle,
                modifier = Modifier.size(20.dp),
            )
        }

        val isReducedMotion = LocalToBusReducedMotion.current
        AnimatedVisibility(
            visible = isExpanded,
            enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
            exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${tr("Memoria", "Memory")}: ${record.memorySummary}\n${tr("Stato", "State")}: ${record.stateSummary}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                    ),
                    color = ToBusThemeTokens.cyanInk,
                )
                val traceBg = if (isExpressive) {
                    colorScheme.surfaceContainerLowest
                } else {
                    Color(0xD9080C15)
                }
                val traceShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(traceBg, traceShape)
                        .then(
                            if (isExpressive) Modifier else Modifier.border(1.dp, GlassPillBorder, traceShape),
                        )
                        .padding(10.dp),
                ) {
                    SelectionContainer {
                        val fullTraceText = remember(record) {
                            buildString {
                                append(record.stackTrace.ifBlank { tr("(nessuno stack trace)", "(no stack trace)") })
                                if (record.breadcrumbs.isNotBlank()) {
                                    appendLine()
                                    appendLine()
                                    appendLine(tr("--- Breadcrumbs pre-crash ---", "--- Pre-crash breadcrumbs ---"))
                                    append(record.breadcrumbs)
                                }
                                if (record.recentLogs.isNotBlank()) {
                                    appendLine()
                                    appendLine()
                                    appendLine(tr("--- Ultimi log diagnostici ---", "--- Recent diagnostic logs ---"))
                                    append(record.recentLogs)
                                }
                            }
                        }
                        Text(
                            text = fullTraceText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 13.5.sp,
                            ),
                            color = TextBody,
                        )
                    }
                }
                CrashActionPill(
                    label = tr("Copia questo crash completo", "Copy full crash report"),
                    icon = ToBusIcons.ContentCopy,
                    accent = accent,
                    enabled = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crash_copy_item_${record.id}"),
                    onClick = onCopyRecord,
                )
            }
        }
    }
}

/**
 * Compact, non-blocking Liquid Glass alert banner displayed at the top of the app right after
 * reopening from a real uncaught JVM exception, native crash, ANR, or foreground OOM kill.
 */
@Composable
fun PostCrashAlertBanner(
    record: CrashRecord,
    onCopy: () -> Unit,
    onOpenDetails: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = crashKindAccent(record.kind)
    val copyInteraction = remember { MutableInteractionSource() }
    val openInteraction = remember { MutableInteractionSource() }
    val dismissInteraction = remember { MutableInteractionSource() }

    val isExpressive = ToBusThemeTokens.isExpressive
    val bannerBg = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xF0160B11)
    val bannerShape = RoundedCornerShape(if (isExpressive) 24.dp else 20.dp)
    Column(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .background(bannerBg, bannerShape)
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.border(1.1.dp, accent.copy(alpha = 0.62f), bannerShape)
                },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("post_crash_banner"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(accent.copy(alpha = if (isExpressive) 0.16f else 0.22f), CircleShape)
                    .then(
                        if (isExpressive) Modifier else Modifier.border(1.dp, accent.copy(alpha = 0.50f), CircleShape),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.WarningAmber,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr(
                        "Crash rilevato · ${record.kind.labelIt}",
                        "Crash detected · ${record.kind.labelEn}",
                    ),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextHero,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = record.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextBody,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .glassInteractive(dismissInteraction, enableHoverScale = false, onClick = onDismiss)
                    .testTag("post_crash_dismiss_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Ignora avviso crash", "Dismiss crash alert"),
                    tint = TextSubtitle,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        val isExpressiveBanner = ToBusThemeTokens.isExpressive
        val bannerScheme = MaterialTheme.colorScheme
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .glassInteractive(copyInteraction, enableHoverScale = false, onClick = onCopy)
                    .background(
                        if (isExpressiveBanner) bannerScheme.errorContainer else accent.copy(alpha = 0.22f),
                        RoundedCornerShape(999.dp),
                    )
                    .then(
                        if (isExpressiveBanner) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("post_crash_copy_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.ContentCopy,
                    contentDescription = null,
                    tint = if (isExpressiveBanner) bannerScheme.onErrorContainer else TextHero,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Copia crash", "Copy crash"),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isExpressiveBanner) bannerScheme.onErrorContainer else TextHero,
                    maxLines = 1,
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .glassInteractive(openInteraction, enableHoverScale = false, onClick = onOpenDetails)
                    .background(
                        if (isExpressiveBanner) bannerScheme.surfaceContainerHighest else GlassPillFill,
                        RoundedCornerShape(999.dp),
                    )
                    .then(
                        if (isExpressiveBanner) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("post_crash_open_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = tr("Apri dettagli", "View details"),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isExpressiveBanner) bannerScheme.onSurface else TextPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CrashActionPill(
    label: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pillShape = RoundedCornerShape(if (isExpressive) 999.dp else 14.dp)
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (enabled) {
                    Modifier.glassInteractive(interaction, enableHoverScale = false, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .background(
                if (isExpressive) colorScheme.secondaryContainer else GlassPillFill,
                pillShape,
            )
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.border(1.dp, accent.copy(alpha = 0.42f), pillShape)
                },
            )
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
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun crashKindAccent(kind: CrashKind): Color = when (kind) {
    CrashKind.JVM_UNCAUGHT,
    CrashKind.NATIVE_CRASH,
    CrashKind.SYSTEM_CRASH,
    -> ToBusThemeTokens.redInk
    CrashKind.ANR -> ToBusThemeTokens.amberInk
    CrashKind.LOW_MEMORY -> ToBusThemeTokens.orangeInk
    CrashKind.TEST_SIMULATED -> ToBusThemeTokens.cyanInk
}

private fun copyTextToClipboard(
    context: Context,
    label: String,
    text: String,
) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}
