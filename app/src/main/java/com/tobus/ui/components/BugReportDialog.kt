package com.tobus.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.tobus.BuildConfig
import com.tobus.R
import com.tobus.data.model.tr
import com.tobus.data.network.AppUpdateChecker
import com.tobus.data.network.GttRealtimeRepository
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.notifications.FavoriteAlertsScheduler
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SUPPORT_EMAIL = "tobus.support@gmail.com"
private const val DEFAULT_GITHUB_REPO_SLUG = "apocal26/ToBus"
private const val GITHUB_URL_BODY_LIMIT = 2_800

@Composable
fun BugReportDialog(
    uiState: ToBusUiState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shortTitle by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var includeLogs by rememberSaveable { mutableStateOf(true) }
    var diagnosticReportText by remember { mutableStateOf<String?>(null) }
    var isSendingEmail by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        diagnosticReportText = withContext(Dispatchers.IO) {
            val prefs = ToBusPreferences.getInstance(context)
            val repo = GttRealtimeRepository.getInstance(context)
            val snapshot = DebugDiagnosticSnapshot(
                permissionGranted = FavoriteAlertNotifier.hasNotificationPermission(context),
                notifyEnabled = prefs.currentSettings().notifyFavoriteLineAlerts,
                jobScheduled = FavoriteAlertsScheduler.isJobScheduled(context),
                baselineSeeded = prefs.isAlertBaselineSeeded(),
                seenFingerprintCount = prefs.getSeenAlertFingerprints().size,
                favoriteLines = prefs.currentFavoriteLines(),
                runtime = repo.getDebugRuntimeTelemetry(),
                simulatedOutageEnabled = repo.isSimulatedOutageEnabled(),
            )
            buildFullDiagnosticReportText(
                context = context,
                uiState = uiState,
                snapshot = snapshot,
                filter = DebugLogFilter.ALL,
                maxEntries = 140,
            )
        }
    }

    val isWaitingForLogs = includeLogs && diagnosticReportText == null
    val canSubmit = (description.isNotBlank() || shortTitle.isNotBlank() || includeLogs) &&
        !isWaitingForLogs &&
        !isSendingEmail
    val repoSlug = remember(uiState.githubRepoSlug) {
        AppUpdateChecker.normalizeRepoSlug(uiState.githubRepoSlug) ?: DEFAULT_GITHUB_REPO_SLUG
    }

    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = secondaryAccent,
        maxWidth = 480.dp,
        modifier = Modifier.testTag("bug_report_dialog"),
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconBadge(
                    icon = ToBusIcons.WarningAmber,
                    accent = secondaryAccent,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Segnala un problema", "Report a problem"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextHero,
                    )
                    Text(
                        text = tr(
                            "Invia a $SUPPORT_EMAIL o su GitHub",
                            "Send to $SUPPORT_EMAIL or on GitHub",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    onClick = dismissModal,
                )
            }

            OutlinedTextField(
                value = shortTitle,
                onValueChange = {
                    shortTitle = it
                    feedbackMessage = null
                },
                singleLine = true,
                label = {
                    Text(
                        text = tr("Titolo breve (opzionale)", "Short title (optional)"),
                        color = TextSubtitle,
                    )
                },
                placeholder = {
                    Text(
                        text = tr("Es. Bus linea 12 non visibile", "E.g. Line 12 buses missing"),
                        color = TextSubtitle.copy(alpha = 0.72f),
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = secondaryAccent,
                    unfocusedBorderColor = GlassPillBorder,
                    cursorColor = secondaryAccent,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bug_report_title_input"),
            )

            OutlinedTextField(
                value = description,
                onValueChange = {
                    description = it
                    feedbackMessage = null
                },
                minLines = 3,
                maxLines = 6,
                label = {
                    Text(
                        text = tr("Spiega cosa è successo", "Explain what happened"),
                        color = TextSubtitle,
                    )
                },
                placeholder = {
                    Text(
                        text = tr(
                            "Indica linea, fermata, schermata e cosa ti aspettavi...",
                            "Mention the line, stop, screen, and what you expected...",
                        ),
                        color = TextSubtitle.copy(alpha = 0.72f),
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = secondaryAccent,
                    unfocusedBorderColor = GlassPillBorder,
                    cursorColor = secondaryAccent,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bug_report_desc_input"),
            )

            val view = LocalView.current
            val logsInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GlassRowFill, RoundedCornerShape(16.dp))
                    .border(1.dp, GlassRowBorder, RoundedCornerShape(16.dp))
                    .semantics(mergeDescendants = true) {}
                    .toggleable(
                        value = includeLogs,
                        interactionSource = logsInteraction,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = { next ->
                            performLightHaptic(
                                view,
                                if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                            )
                            includeLogs = next
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("bug_report_logs_switch"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Allega log diagnostici", "Attach diagnostic logs"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tr(
                            "Include versione app, Android, modello dispositivo, stato fonti ed eventi tecnici. Nessun dato personale o posizione GPS utente.",
                            "Includes app/Android version, device model, feed status & technical events. No personal data or user GPS location.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
                LiquidGlassSwitch(
                    checked = includeLogs,
                    onCheckedChange = null,
                )
            }

            if (feedbackMessage != null) {
                Text(
                    text = feedbackMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ToBusThemeTokens.liveEmerald,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                        .clickable(enabled = canSubmit) {
                            val issueTitle = resolveBugIssueTitle(shortTitle, description)
                            val fullMarkdown = buildBugReportMarkdown(
                                description = description,
                                uiState = uiState,
                                diagnosticLogs = if (includeLogs) diagnosticReportText else null,
                            )
                            copyReportToClipboard(context, fullMarkdown)
                            val opened = openBugReportOnGithub(
                                context = context,
                                repoSlug = repoSlug,
                                issueTitle = issueTitle,
                                description = description,
                                uiState = uiState,
                                diagnosticLogs = if (includeLogs) diagnosticReportText else null,
                            )
                            feedbackMessage = if (opened) {
                                tr(
                                    "Report completo copiato negli appunti e aperto su GitHub.",
                                    "Full report copied to clipboard and opened on GitHub.",
                                )
                            } else {
                                tr(
                                    "Report copiato negli appunti. Apri github.com/$repoSlug/issues.",
                                    "Report copied to clipboard. Open github.com/$repoSlug/issues.",
                                )
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("bug_report_github_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Apri su GitHub", "Open on GitHub"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (canSubmit) TextBody else TextSubtitle,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1.1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (canSubmit) secondaryAccent else GlassPillFill, RoundedCornerShape(999.dp))
                        .clickable(enabled = canSubmit) {
                            val issueTitle = resolveBugIssueTitle(shortTitle, description)
                            val logsToAttach = if (includeLogs) diagnosticReportText else null
                            val fullPlainText = buildBugReportPlainText(
                                title = shortTitle,
                                description = description,
                                uiState = uiState,
                                diagnosticLogs = logsToAttach,
                            )
                            copyReportToClipboard(context, fullPlainText)
                            val shouldAttachFile = includeLogs && !logsToAttach.isNullOrBlank()
                            isSendingEmail = true
                            scope.launch {
                                try {
                                    val attachmentUri = if (shouldAttachFile) {
                                        withContext(Dispatchers.IO) {
                                            runCatching { createBugReportTxtUri(context, fullPlainText) }.getOrNull()
                                        }
                                    } else {
                                        null
                                    }
                                    val opened = sendBugReportByEmail(
                                        context = context,
                                        issueTitle = issueTitle,
                                        description = description,
                                        uiState = uiState,
                                        fullPlainText = fullPlainText,
                                        attachLogsFile = shouldAttachFile,
                                        attachmentUri = attachmentUri,
                                    )
                                    feedbackMessage = if (opened) {
                                        tr(
                                            "Bozza email pronta per $SUPPORT_EMAIL (report anche copiato negli appunti).",
                                            "Email draft ready for $SUPPORT_EMAIL (report also copied to clipboard).",
                                        )
                                    } else {
                                        tr(
                                            "Nessuna app email trovata: report copiato negli appunti per $SUPPORT_EMAIL.",
                                            "No email app found: report copied to clipboard for $SUPPORT_EMAIL.",
                                        )
                                    }
                                } finally {
                                    isSendingEmail = false
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("bug_report_email_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isWaitingForLogs || isSendingEmail) {
                            tr("Preparazione…", "Preparing…")
                        } else {
                            tr("Invia email", "Send email")
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (canSubmit) onSecondaryAccent else TextSubtitle,
                    )
                }
            }
        }
    }
}

private fun resolveBugIssueTitle(
    shortTitle: String,
    description: String,
): String {
    val cleanedTitle = shortTitle.trim()
    if (cleanedTitle.isNotBlank()) return "[ToBus Bug] $cleanedTitle"
    val firstLine = description.trim().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    val snippet = if (firstLine.length > 54) firstLine.take(54).trimEnd() + "…" else firstLine
    return if (snippet.isNotBlank()) {
        "[ToBus Bug] $snippet"
    } else {
        tr("[ToBus Bug] Segnalazione da app", "[ToBus Bug] In-app report")
    }
}

private fun buildBugReportMarkdown(
    description: String,
    uiState: ToBusUiState,
    diagnosticLogs: String?,
): String = buildString {
    val cleanDesc = description.trim().ifBlank {
        tr("(Nessuna descrizione aggiuntiva inserita)", "(No additional description provided)")
    }
    appendLine("### ${tr("Descrizione del problema", "Problem description")}")
    appendLine(cleanDesc)
    appendLine()
    appendLine("### ${tr("Dispositivo e App", "Device & App")}")
    appendLine("- **App:** ToBus v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    appendLine("- **Android:** ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
    appendLine("- **${tr("Dispositivo", "Device")}:** ${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("- **${tr("Linea attiva", "Active line")}:** ${uiState.settings.selectedLine.ifBlank { "-" }}")
    appendLine("- **${tr("Modalità fonti", "Source mode")}:** ${uiState.settings.dataSourceMode.id}")
    if (!diagnosticLogs.isNullOrBlank()) {
        appendLine()
        appendLine("<details>")
        appendLine("<summary>${tr("Log diagnostici ToBus", "ToBus diagnostic logs")}</summary>")
        appendLine()
        appendLine("```text")
        appendLine(diagnosticLogs.trim())
        appendLine("```")
        appendLine()
        appendLine("</details>")
    }
}

private fun buildBugReportPlainText(
    title: String,
    description: String,
    uiState: ToBusUiState,
    diagnosticLogs: String?,
): String = buildString {
    val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
    appendLine("ToBus Bug Report · $timestamp")
    if (title.isNotBlank()) {
        appendLine("${tr("Titolo", "Title")}: ${title.trim()}")
    }
    appendLine()
    appendLine("=== ${tr("Descrizione", "Description")} ===")
    appendLine(description.trim().ifBlank { tr("(Nessuna descrizione aggiuntiva)", "(No additional description)") })
    appendLine()
    appendLine("=== ${tr("Dispositivo & App", "Device & App")} ===")
    appendLine("App: ToBus v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
    appendLine("${tr("Dispositivo", "Device")}: ${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("${tr("Linea attiva", "Active line")}: ${uiState.settings.selectedLine.ifBlank { "-" }}")
    appendLine("${tr("Modalità fonti", "Source mode")}: ${uiState.settings.dataSourceMode.id}")
    if (!diagnosticLogs.isNullOrBlank()) {
        appendLine()
        appendLine("=== ${tr("Log diagnostici", "Diagnostic logs")} ===")
        appendLine(diagnosticLogs.trim())
    }
}

private fun copyReportToClipboard(
    context: Context,
    text: String,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("ToBus Bug Report", text))
}

private fun createBugReportTxtUri(
    context: Context,
    reportText: String,
): Uri {
    val dir = File(context.cacheDir, "bug_reports").apply { mkdirs() }
    val reportFile = File(dir, "tobus_bug_report.txt")
    reportFile.writeText(reportText)
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        reportFile,
    )
}

private fun sendBugReportByEmail(
    context: Context,
    issueTitle: String,
    description: String,
    uiState: ToBusUiState,
    fullPlainText: String,
    attachLogsFile: Boolean,
    attachmentUri: Uri?,
): Boolean {
    val emailBodySummary = buildString {
        appendLine(
            description.trim().ifBlank {
                tr("(Descrivi qui il problema riscontrato)", "(Describe the issue here)")
            },
        )
        appendLine()
        appendLine("---")
        appendLine("App: ToBus v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("${tr("Linea attiva", "Active line")}: ${uiState.settings.selectedLine.ifBlank { "-" }} · ${tr("Modalità", "Mode")}: ${uiState.settings.dataSourceMode.id}")
        if (attachLogsFile) {
            appendLine(
                tr(
                    "Log diagnostici allegati in tobus_bug_report.txt.",
                    "Diagnostic logs attached in tobus_bug_report.txt.",
                ),
            )
        }
    }

    val emailSelector = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("mailto:")
    }
    val emailIntent = Intent(Intent.ACTION_SEND).apply {
        selector = emailSelector
        putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
        putExtra(Intent.EXTRA_SUBJECT, issueTitle)
        putExtra(Intent.EXTRA_TEXT, emailBodySummary)
        if (attachmentUri != null) {
            putExtra(Intent.EXTRA_STREAM, attachmentUri)
            clipData = ClipData.newRawUri("ToBus Bug Report", attachmentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(emailIntent)
        return true
    } catch (_: ActivityNotFoundException) {
        // Fallback: plain mailto: intent if selector is unsupported by device ROM
    }

    val mailtoUri = Uri.parse("mailto:$SUPPORT_EMAIL").buildUpon()
        .appendQueryParameter("subject", issueTitle)
        .appendQueryParameter(
            "body",
            if (attachLogsFile) fullPlainText.take(3_600) else emailBodySummary,
        )
        .build()
    val fallbackIntent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(fallbackIntent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private fun openBugReportOnGithub(
    context: Context,
    repoSlug: String,
    issueTitle: String,
    description: String,
    uiState: ToBusUiState,
    diagnosticLogs: String?,
): Boolean {
    val fullBody = buildBugReportMarkdown(description, uiState, diagnosticLogs)
    val urlBody = if (fullBody.length <= GITHUB_URL_BODY_LIMIT) {
        fullBody
    } else {
        val compactPrefix = buildBugReportMarkdown(description, uiState, diagnosticLogs = null)
        val remaining = (GITHUB_URL_BODY_LIMIT - compactPrefix.length - 180).coerceAtLeast(450)
        val logExcerpt = diagnosticLogs.orEmpty().trim().take(remaining)
        buildString {
            append(compactPrefix)
            appendLine()
            appendLine("```text")
            appendLine(logExcerpt)
            appendLine("```")
            appendLine()
            append(
                tr(
                    "_Log troncato per limite URL: il report completo è già stato copiato negli appunti, incollalo qui se serve._",
                    "_Log truncated due to URL length limit: full report is already copied to your clipboard, paste it here if needed._",
                ),
            )
        }
    }
    val uri = Uri.parse("https://github.com/$repoSlug/issues/new")
        .buildUpon()
        .appendQueryParameter("title", issueTitle)
        .appendQueryParameter("body", urlBody)
        .build()
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
