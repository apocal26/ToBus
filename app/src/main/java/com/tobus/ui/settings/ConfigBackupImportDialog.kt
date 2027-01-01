package com.tobus.ui.settings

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.tr
import com.tobus.data.preferences.ToBusBackupSummary
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.LocalGlassModalDismissThen
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.linepicker.icon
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

internal val ConfigBackupIcon: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ConfigBackup",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Material Rounded ImportExport (bidirectional transfer arrows)
        path(fill = SolidColor(Color.Black)) {
            moveTo(9f, 3f)
            lineTo(5f, 6.99f)
            horizontalLineToRelative(3f)
            verticalLineTo(14f)
            horizontalLineToRelative(2f)
            verticalLineTo(6.99f)
            horizontalLineToRelative(3f)
            lineTo(9f, 3f)
            close()
            moveTo(16f, 17.01f)
            verticalLineTo(10f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(7.01f)
            horizontalLineToRelative(-3f)
            lineTo(15f, 21f)
            lineToRelative(4f, -3.99f)
            horizontalLineToRelative(-3f)
            close()
        }
    }.build()
}

@Composable
fun ConfigBackupImportDialog(
    summary: ToBusBackupSummary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

    val formattedDate = remember(summary.exportedAtMillis) {
        if (summary.exportedAtMillis > 0L) {
            SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale.getDefault())
                .format(Date(summary.exportedAtMillis))
        } else {
            tr("Non indicata", "Not specified")
        }
    }

    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = primaryAccent,
        maxWidth = 440.dp,
        modifier = Modifier.testTag("config_backup_import_dialog"),
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
        val dismissThen = LocalGlassModalDismissThen.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconBadge(
                    icon = ConfigBackupIcon,
                    accent = primaryAccent,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Ripristina configurazione", "Restore configuration"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextHero,
                    )
                    Text(
                        text = tr(
                            "Verifica il riepilogo prima di applicare il backup",
                            "Review the summary before applying this backup",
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

            val summaryShape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)
            val dividerColor = if (isExpressive) cs.outlineVariant.copy(alpha = 0.45f) else GlassBandBorder
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isExpressive) {
                            Modifier.background(cs.surfaceContainerLow, summaryShape)
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, summaryShape)
                                .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, summaryShape)
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BackupSummaryRow(
                    label = tr("Data backup", "Backup date"),
                    value = formattedDate,
                )
                HorizontalDivider(color = dividerColor)
                BackupSummaryRow(
                    label = tr("Linea attiva", "Active line"),
                    value = summary.selectedLine.ifBlank { tr("Nessuna", "None") },
                )
                BackupSummaryRow(
                    label = tr("Fermate preferite", "Favorite stops"),
                    value = summary.favoriteStopsCount.toString(),
                )
                BackupSummaryRow(
                    label = tr("Linee preferite", "Favorite lines"),
                    value = summary.favoriteLinesCount.toString(),
                )
                BackupSummaryRow(
                    label = tr("Avvisi di arrivo", "Arrival alerts"),
                    value = summary.alertRulesCount.toString(),
                )
                HorizontalDivider(color = dividerColor)
                BackupSummaryRow(
                    label = tr("Impostazioni", "Settings"),
                    value = tr("Mappa, tema, widget e fonti", "Map, theme, widgets & sources"),
                )
            }

            Text(
                text = tr(
                    "Le impostazioni, i preferiti e gli avvisi salvati su questo dispositivo verranno sostituiti con quelli del backup.",
                    "Settings, favorites, and arrival alerts on this device will be replaced with those from the backup.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val cancelInt = remember { MutableInteractionSource() }
                val pillShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(pillShape)
                        .glassInteractive(cancelInt, hapticKind = null, enableHoverScale = false, onClick = dismissModal)
                        .background(if (isExpressive) cs.secondaryContainer else GlassPillFill, pillShape)
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                                    .border(1.dp, LiquidGlassBrushes.TrackRimBrush, pillShape)
                                    .liquidGlassSpecularPress(cancelInt)
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("backup_import_cancel_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Annulla", "Cancel"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isExpressive) cs.onSecondaryContainer else TextBody,
                    )
                }

                val confirmInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1.1f)
                        .heightIn(min = 48.dp)
                        .clip(pillShape)
                        .glassInteractive(
                            interactionSource = confirmInt,
                            hapticKind = LightHapticKind.SUCCESS,
                            enableHoverScale = false,
                            onClick = {
                                if (dismissThen != null) {
                                    dismissThen(onConfirm)
                                } else {
                                    onConfirm()
                                    dismissModal()
                                }
                            },
                        )
                        .background(primaryAccent, pillShape)
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                                    .border(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush, pillShape)
                                    .liquidGlassSpecularPress(confirmInt, tint = Color.White, pressAlpha = 0.24f)
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("backup_import_confirm_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Ripristina", "Restore"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = onPrimaryAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupSummaryRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
