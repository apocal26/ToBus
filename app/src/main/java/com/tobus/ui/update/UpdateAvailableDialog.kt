package com.tobus.ui.update

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.BuildConfig
import com.tobus.core.tr
import com.tobus.data.update.AppUpdateChecker
import com.tobus.data.update.AppUpdateDownloader
import com.tobus.data.update.AppUpdateInfo
import com.tobus.data.update.UpdateInstallState
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.foundation.MarkdownChangelogContent
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.DarkInkOnAccent
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
fun UpdateAvailableDialog(
    update: AppUpdateInfo,
    installState: UpdateInstallState,
    onDownloadClick: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onInstallNow: () -> Unit,
    onOpenBrowserFallback: () -> Unit,
    onDismissLater: () -> Unit,
    onIgnoreVersion: () -> Unit,
) {
    val view = LocalView.current
    val isDownloading = installState is UpdateInstallState.Downloading
    val isExpressive = ToBusThemeTokens.isExpressive
    val scrollbarTrackColor = if (isExpressive) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    } else {
        Color.White.copy(alpha = 0.09f)
    }
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    val badgeAccent = when (installState) {
        is UpdateInstallState.ReadyToInstall -> ToBusThemeTokens.liveEmerald
        is UpdateInstallState.NeedsInstallPermission -> ToBusThemeTokens.amberInk
        is UpdateInstallState.Error -> ToBusThemeTokens.redInk
        else -> secondaryAccent
    }
    GlassModalDialog(
        onDismissRequest = {
            if (!isDownloading) onDismissLater()
        },
        accentTint = badgeAccent,
        maxWidth = 460.dp,
        dismissOnBackPress = !isDownloading,
        dismissOnClickOutside = !isDownloading,
        modifier = Modifier.testTag("update_available_dialog"),
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismissLater
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconBadge(
                        icon = ToBusIcons.SystemUpdate,
                        accent = badgeAccent,
                        size = 42.dp,
                        iconSize = 21.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (installState) {
                                is UpdateInstallState.Downloading -> tr("Download aggiornamento…", "Downloading update…")
                                is UpdateInstallState.ReadyToInstall -> tr("Pronto per l'installazione", "Ready to install")
                                is UpdateInstallState.NeedsInstallPermission -> tr("Consenti installazione", "Allow installation")
                                is UpdateInstallState.Error -> tr("Errore aggiornamento", "Update error")
                                UpdateInstallState.Idle -> tr("Aggiornamento disponibile", "Update available")
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextHero,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val abiSuffix = update.selectedApkAbi?.let { " · $it" }.orEmpty()
                        Text(
                            text = "${update.tagName} · ${tr("installata", "installed")} v${BuildConfig.VERSION_NAME}$abiSuffix",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (installState is UpdateInstallState.Idle) TextBody else badgeAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (update.releaseNotes.isNotBlank() && installState is UpdateInstallState.Idle) {
                    val notesScrollState = rememberScrollState()
                    val isScrollable by remember(notesScrollState) {
                        derivedStateOf { notesScrollState.maxValue > 0 }
                    }
                    val canScrollUp by remember(notesScrollState) {
                        derivedStateOf { notesScrollState.canScrollBackward }
                    }
                    val canScrollDown by remember(notesScrollState) {
                        derivedStateOf { notesScrollState.canScrollForward }
                    }

                    val notesShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .clip(notesShape)
                            .then(
                                if (isExpressive) {
                                    Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, notesShape)
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, notesShape)
                                        .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, notesShape)
                                },
                            )
                            .drawWithContent {
                                drawContent()
                                val maxScroll = notesScrollState.maxValue
                                if (maxScroll > 0 && size.height > 28f) {
                                    val barWidth = 2.5.dp.toPx()
                                    val vPad = 10.dp.toPx()
                                    val trackHeight = (size.height - vPad * 2f).coerceAtLeast(16f)
                                    val totalHeight = size.height + maxScroll.toFloat()
                                    val thumbFraction = (size.height / totalHeight).coerceIn(0.18f, 0.82f)
                                    val thumbHeight = (trackHeight * thumbFraction)
                                        .coerceAtLeast(22.dp.toPx())
                                        .coerceAtMost(trackHeight)
                                    val progress = (notesScrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
                                    val thumbY = vPad + (trackHeight - thumbHeight) * progress
                                    val barX = size.width - barWidth - 4.dp.toPx()
                                    val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                                    drawRoundRect(
                                        color = scrollbarTrackColor,
                                        topLeft = Offset(barX, vPad),
                                        size = Size(barWidth, trackHeight),
                                        cornerRadius = radius,
                                    )
                                    drawRoundRect(
                                        color = secondaryAccent.copy(alpha = 0.68f),
                                        topLeft = Offset(barX, thumbY),
                                        size = Size(barWidth, thumbHeight),
                                        cornerRadius = radius,
                                    )
                                }
                            },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    val topFadePx = 14.dp.toPx().coerceAtMost(size.height * 0.2f)
                                    val bottomFadePx = 28.dp.toPx().coerceAtMost(size.height * 0.3f)
                                    if (canScrollUp && topFadePx > 0f) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startY = 0f,
                                                endY = topFadePx,
                                            ),
                                            topLeft = Offset.Zero,
                                            size = Size(size.width, topFadePx),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                    if (canScrollDown && bottomFadePx > 0f) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Black, Color.Transparent),
                                                startY = size.height - bottomFadePx,
                                                endY = size.height,
                                            ),
                                            topLeft = Offset(0f, size.height - bottomFadePx),
                                            size = Size(size.width, bottomFadePx),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                }
                                .verticalScroll(notesScrollState)
                                .padding(
                                    start = 12.dp,
                                    top = 12.dp,
                                    end = if (isScrollable) 16.dp else 12.dp,
                                    bottom = if (isScrollable) 18.dp else 12.dp,
                                ),
                        ) {
                            MarkdownChangelogContent(
                                markdown = update.releaseNotes,
                                accentColor = secondaryAccent,
                                modifier = Modifier.testTag("update_release_notes_markdown"),
                            )
                        }
                    }
                } else if (installState is UpdateInstallState.Idle) {
                    Text(
                        text = tr(
                            "Nuova versione pronta da scaricare direttamente nell'app. Al termine verrà chiesta la conferma di Android e l'APK verrà eliminato automaticamente.",
                            "New version ready to download directly in the app. When finished, Android will ask for confirmation and the APK will be deleted automatically.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }

                when (installState) {
                    UpdateInstallState.Idle -> {
                        Spacer(modifier = Modifier.height(2.dp))
                        val sizeSuffix = update.selectedApkSizeBytes
                            ?.takeIf { it > 0L }
                            ?.let { " (${AppUpdateDownloader.formatByteSize(it)})" }
                            .orEmpty()
                        val downloadInt = remember { MutableInteractionSource() }
                        val colorScheme = MaterialTheme.colorScheme
                        val downloadBg = if (isExpressive) colorScheme.primary else secondaryAccent
                        val downloadInk = if (isExpressive) colorScheme.onPrimary else onSecondaryAccent
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = downloadInt,
                                    indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                ) {
                                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                    onDownloadClick()
                                }
                                .testTag("update_download_button"),
                            shape = RoundedCornerShape(999.dp),
                            color = downloadBg,
                            border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
                        ) {
                            Box(
                                modifier = if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                        .liquidGlassSpecularPress(downloadInt, tint = Color.White, pressAlpha = 0.24f)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (update.apkDownloadUrl != null) {
                                        "${tr("Scarica e installa", "Download & install")}$sizeSuffix"
                                    } else {
                                        tr("Apri release su GitHub", "Open release on GitHub")
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = downloadInk,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val laterInt = remember { MutableInteractionSource() }
                            val ignoreInt = remember { MutableInteractionSource() }
                            val pillShape = RoundedCornerShape(999.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(pillShape)
                                    .background(if (isExpressive) colorScheme.secondaryContainer else GlassPillFill, pillShape)
                                    .then(
                                        if (isExpressive) {
                                            Modifier
                                        } else {
                                            Modifier
                                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                                                .border(1.dp, LiquidGlassBrushes.TrackRimBrush, pillShape)
                                                .liquidGlassSpecularPress(laterInt)
                                        },
                                    )
                                    .clickable(
                                        interactionSource = laterInt,
                                        indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                        onClick = dismissModal,
                                    )
                                    .testTag("update_later_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tr("Più tardi", "Later"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(pillShape)
                                    .background(
                                        if (isExpressive) colorScheme.surfaceContainerHighest else Color.Transparent,
                                        pillShape,
                                    )
                                    .then(
                                        if (isExpressive) {
                                            Modifier
                                        } else {
                                            Modifier
                                                .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, pillShape)
                                                .liquidGlassSpecularPress(ignoreInt)
                                        },
                                    )
                                    .clickable(
                                        interactionSource = ignoreInt,
                                        indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                    ) {
                                        performLightHaptic(view, LightHapticKind.TOGGLE_OFF)
                                        onIgnoreVersion()
                                    }
                                    .testTag("update_ignore_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tr("Ignora versione", "Skip version"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isExpressive) colorScheme.onSurfaceVariant else TextSubtitle,
                                )
                            }
                        }
                    }

                    is UpdateInstallState.Downloading -> {
                        val fraction = installState.progressFraction
                        val downloadedLabel = AppUpdateDownloader.formatByteSize(installState.bytesDownloaded)
                        val progressCaption = if (fraction != null) {
                            val pct = (fraction * 100f).toInt().coerceIn(0, 100)
                            val totalLabel = AppUpdateDownloader.formatByteSize(installState.totalBytes)
                            "$downloadedLabel / $totalLabel · $pct%"
                        } else if (installState.bytesDownloaded > 0L) {
                            tr("Scaricati $downloadedLabel…", "Downloaded $downloadedLabel…")
                        } else {
                            tr("Connessione a GitHub…", "Connecting to GitHub…")
                        }

                        val colorScheme = MaterialTheme.colorScheme
                        val progressBoxShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
                        val indicatorColor = if (isExpressive) colorScheme.primary else secondaryAccent
                        val indicatorTrack = if (isExpressive) colorScheme.surfaceContainerHighest else GlassPillFill
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isExpressive) {
                                        Modifier.background(colorScheme.surfaceContainerLow, progressBoxShape)
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, progressBoxShape)
                                            .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, progressBoxShape)
                                    },
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (fraction != null) {
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp)),
                                    color = indicatorColor,
                                    trackColor = indicatorTrack,
                                    strokeCap = StrokeCap.Round,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp)),
                                    color = indicatorColor,
                                    trackColor = indicatorTrack,
                                    strokeCap = StrokeCap.Round,
                                )
                            }
                            Text(
                                text = progressCaption,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextBody,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        val cancelDlInt = remember { MutableInteractionSource() }
                        val cancelShape = RoundedCornerShape(999.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(cancelShape)
                                .background(if (isExpressive) colorScheme.secondaryContainer else GlassPillFill, cancelShape)
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, cancelShape)
                                            .border(1.dp, LiquidGlassBrushes.TrackRimBrush, cancelShape)
                                            .liquidGlassSpecularPress(cancelDlInt)
                                    },
                                )
                                .clickable(
                                    interactionSource = cancelDlInt,
                                    indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                ) {
                                    performLightHaptic(view, LightHapticKind.TOGGLE_OFF)
                                    onCancelDownload()
                                }
                                .testTag("update_cancel_download_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr("Annulla download", "Cancel download"),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                            )
                        }
                    }

                    is UpdateInstallState.NeedsInstallPermission -> {
                        Text(
                            text = tr(
                                "Download completato. Attiva «Consenti da questa origine» per ToBus nelle impostazioni Android: appena torni indietro partirà subito il prompt di installazione.",
                                "Download complete. Enable \"Allow from this source\" for ToBus in Android Settings: as soon as you come back, the installation prompt will start.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )
                        val colorScheme = MaterialTheme.colorScheme
                        val permInt = remember { MutableInteractionSource() }
                        val permCancelInt = remember { MutableInteractionSource() }
                        val pillShape = RoundedCornerShape(999.dp)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(pillShape)
                                .clickable(
                                    interactionSource = permInt,
                                    indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                ) {
                                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                    onOpenInstallPermission()
                                }
                                .testTag("update_grant_install_permission_button"),
                            shape = pillShape,
                            color = if (isExpressive) colorScheme.tertiary else AccentGold,
                            border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
                        ) {
                            Box(
                                modifier = if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                        .liquidGlassSpecularPress(permInt, tint = Color.White, pressAlpha = 0.24f)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tr("Consenti installazione", "Allow installation"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isExpressive) colorScheme.onTertiary else DarkInkOnAccent,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(pillShape)
                                .background(if (isExpressive) colorScheme.secondaryContainer else GlassPillFill, pillShape)
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                                            .border(1.dp, LiquidGlassBrushes.TrackRimBrush, pillShape)
                                            .liquidGlassSpecularPress(permCancelInt)
                                    },
                                )
                                .clickable(
                                    interactionSource = permCancelInt,
                                    indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                    onClick = dismissModal,
                                )
                                .testTag("update_later_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr("Annulla", "Cancel"),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                            )
                        }
                    }

                    is UpdateInstallState.ReadyToInstall -> {
                        Text(
                            text = tr(
                                "Pacchetto verificato e pronto. Conferma l'aggiornamento nella finestra di Android; il file APK verrà eliminato automaticamente dopo l'installazione.",
                                "Package verified and ready. Confirm the update in the Android dialog; the APK file will be deleted automatically after installation.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )
                        val colorScheme = MaterialTheme.colorScheme
                        val installInt = remember { MutableInteractionSource() }
                        val closeReadyInt = remember { MutableInteractionSource() }
                        val pillShape = RoundedCornerShape(999.dp)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(pillShape)
                                .clickable(
                                    interactionSource = installInt,
                                    indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                ) {
                                    performLightHaptic(view, LightHapticKind.SUCCESS)
                                    onInstallNow()
                                }
                                .testTag("update_install_now_button"),
                            shape = pillShape,
                            color = if (isExpressive) colorScheme.primary else AccentEmerald,
                            border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
                        ) {
                            Box(
                                modifier = if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                        .liquidGlassSpecularPress(installInt, tint = Color.White, pressAlpha = 0.24f)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tr("Installa ora", "Install now"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isExpressive) colorScheme.onPrimary else DarkInkOnAccent,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(pillShape)
                                .background(if (isExpressive) colorScheme.secondaryContainer else GlassPillFill, pillShape)
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                                            .border(1.dp, LiquidGlassBrushes.TrackRimBrush, pillShape)
                                            .liquidGlassSpecularPress(closeReadyInt)
                                    },
                                )
                                .clickable(
                                    interactionSource = closeReadyInt,
                                    indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                    onClick = dismissModal,
                                )
                                .testTag("update_later_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr("Chiudi", "Close"),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                            )
                        }
                    }

                    is UpdateInstallState.Error -> {
                        val colorScheme = MaterialTheme.colorScheme
                        val errBoxShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
                        val redInk = ToBusThemeTokens.redInk
                        val errRim = remember(redInk) { liquidGlassTintedRimBrush(redInk) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isExpressive) {
                                        Modifier.background(colorScheme.errorContainer, errBoxShape)
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, errBoxShape)
                                            .border(1.dp, errRim, errBoxShape)
                                    },
                                )
                                .padding(12.dp),
                        ) {
                            Text(
                                text = installState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isExpressive) colorScheme.onErrorContainer else TextBody,
                            )
                        }
                        val retryDlInt = remember { MutableInteractionSource() }
                        val pillShape = RoundedCornerShape(999.dp)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(pillShape)
                                .clickable(
                                    interactionSource = retryDlInt,
                                    indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                ) {
                                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                    onDownloadClick()
                                }
                                .testTag("update_retry_download_button"),
                            shape = pillShape,
                            color = if (isExpressive) colorScheme.primary else secondaryAccent,
                            border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
                        ) {
                            Box(
                                modifier = if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                        .liquidGlassSpecularPress(retryDlInt, tint = Color.White, pressAlpha = 0.24f)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tr("Riprova download", "Retry download"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isExpressive) colorScheme.onPrimary else onSecondaryAccent,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val browserInt = remember { MutableInteractionSource() }
                            val closeErrInt = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(pillShape)
                                    .background(if (isExpressive) colorScheme.secondaryContainer else GlassPillFill, pillShape)
                                    .then(
                                        if (isExpressive) {
                                            Modifier
                                        } else {
                                            Modifier
                                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                                                .border(1.dp, LiquidGlassBrushes.TrackRimBrush, pillShape)
                                                .liquidGlassSpecularPress(browserInt)
                                        },
                                    )
                                    .clickable(
                                        interactionSource = browserInt,
                                        indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                    ) {
                                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                        onOpenBrowserFallback()
                                    }
                                    .testTag("update_browser_fallback_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tr("Apri su GitHub", "Open on GitHub"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(pillShape)
                                    .background(
                                        if (isExpressive) colorScheme.surfaceContainerHighest else Color.Transparent,
                                        pillShape,
                                    )
                                    .then(
                                        if (isExpressive) {
                                            Modifier
                                        } else {
                                            Modifier
                                                .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, pillShape)
                                                .liquidGlassSpecularPress(closeErrInt)
                                        },
                                    )
                                    .clickable(
                                        interactionSource = closeErrInt,
                                        indication = if (isExpressive) androidx.compose.foundation.LocalIndication.current else null,
                                        onClick = dismissModal,
                                    )
                                    .testTag("update_later_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tr("Chiudi", "Close"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isExpressive) colorScheme.onSurfaceVariant else TextSubtitle,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

@Composable
fun ConfigureGithubRepoDialog(
    initialRepo: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    var repoText by rememberSaveable(initialRepo) { mutableStateOf(initialRepo) }
    val normalized = remember(repoText) { AppUpdateChecker.normalizeRepoSlug(repoText) }
    val hasInvalidInput = repoText.isNotBlank() && normalized == null
    val canSave = repoText.isBlank() || normalized != null

    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = primaryAccent,
        maxWidth = 460.dp,
        modifier = Modifier.testTag("github_repo_dialog"),
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
        val dismissThen = com.tobus.ui.glass.LocalGlassModalDismissThen.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = tr("Repository GitHub", "GitHub Repository"),
                style = MaterialTheme.typography.titleMedium,
                color = TextHero,
            )
            Text(
                text = tr(
                    "Inserisci utente/nome-repo (es. ${BuildConfig.GITHUB_REPO}) o l'URL GitHub. Lascia vuoto per ripristinare il repository predefinito.",
                    "Enter user/repo-name (e.g. ${BuildConfig.GITHUB_REPO}) or GitHub URL. Leave empty to restore the default repository.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
            OutlinedTextField(
                value = repoText,
                onValueChange = { repoText = it },
                singleLine = true,
                placeholder = { Text(tr("utente/repository", "user/repository"), color = TextSubtitle) },
                isError = hasInvalidInput,
                supportingText = if (hasInvalidInput) {
                    {
                        Text(
                            text = tr("Formato richiesto: utente/repository", "Expected format: owner/repo"),
                            style = MaterialTheme.typography.bodySmall,
                            color = ToBusThemeTokens.redTextInk,
                        )
                    }
                } else {
                    null
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = primaryAccent,
                    unfocusedBorderColor = GlassPillBorder,
                    cursorColor = primaryAccent,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_repo_input"),
            )
            val isExpressiveRepo = ToBusThemeTokens.isExpressive
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                val repoCancelInt = remember { MutableInteractionSource() }
                val repoSaveInt = remember { MutableInteractionSource() }
                val repoPillShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(repoPillShape)
                        .then(
                            if (isExpressiveRepo) Modifier else Modifier.liquidGlassSpecularPress(repoCancelInt),
                        )
                        .clickable(
                            interactionSource = repoCancelInt,
                            indication = if (isExpressiveRepo) androidx.compose.foundation.LocalIndication.current else null,
                            onClick = dismissModal,
                        )
                        .padding(horizontal = 16.dp)
                        .testTag("github_repo_cancel_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Annulla", "Cancel"),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSubtitle,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(repoPillShape)
                        .background(if (canSave) primaryAccent else GlassPillFill, repoPillShape)
                        .then(
                            if (isExpressiveRepo) {
                                Modifier
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, repoPillShape)
                                    .border(
                                        1.dp,
                                        if (canSave) LiquidGlassBrushes.HighContrastCircleRimBrush else LiquidGlassBrushes.TrackRimBrush,
                                        repoPillShape,
                                    )
                                    .liquidGlassSpecularPress(repoSaveInt, tint = Color.White, pressAlpha = 0.24f)
                            },
                        )
                        .clickable(
                            enabled = canSave,
                            interactionSource = repoSaveInt,
                            indication = if (isExpressiveRepo) androidx.compose.foundation.LocalIndication.current else null,
                        ) {
                            performLightHaptic(view, LightHapticKind.SUCCESS)
                            val slug = normalized.orEmpty()
                            if (dismissThen != null) {
                                dismissThen { onSave(slug) }
                            } else {
                                onSave(slug)
                                dismissModal()
                            }
                        }
                        .padding(horizontal = 18.dp)
                        .testTag("github_repo_save_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Salva", "Save"),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canSave) onPrimaryAccent else TextSubtitle,
                    )
                }
            }
        }
    }
}

/**
 * Discrete, non-blocking floating banner shown from launch #2 onward when a new GitHub Release
 * is available. Tapping opens [UpdateAvailableDialog]; tapping the close button dismisses for
 * the current session without interrupting map pan/zoom gestures.
 */
@Composable
fun UpdateAvailableBanner(
    update: AppUpdateInfo,
    isLightBasemap: Boolean,
    onOpenDialog: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val accent = ToBusThemeTokens.secondaryAccent
    val openInteraction = remember { MutableInteractionSource() }
    val dismissInteraction = remember { MutableInteractionSource() }
    val bannerShape = RoundedCornerShape(999.dp)

    val expressiveChrome = if (isExpressive) {
        expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_TONAL,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 8.dp,
        )
    } else {
        null
    }
    val glassFill = if (isLightBasemap) OverlayPillLightMapFill else Color(0xEB111622)
    val glassRim = remember(accent, isLightBasemap) {
        if (isLightBasemap) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0x36000000),
                    accent.copy(alpha = 0.34f),
                    Color(0x42000000),
                ),
            )
        } else {
            liquidGlassTintedRimBrush(
                accent = accent,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.46f,
            )
        }
    }
    val titleColor = if (isExpressive) colorScheme.onPrimaryContainer else TextHero
    val subtitleColor = if (isExpressive) colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else TextBody
    val badgeBgColor = if (isExpressive) colorScheme.primary else accent.copy(alpha = 0.18f)
    val badgeIconTint = if (isExpressive) colorScheme.onPrimary else accent
    val closeIconTint = if (isExpressive) colorScheme.onPrimaryContainer else TextBody

    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { role = Role.Button }
            .glassInteractive(
                interactionSource = openInteraction,
                enableHoverScale = false,
                hapticKind = LightHapticKind.SHEET_OPEN,
                onClick = onOpenDialog,
            )
            .testTag("update_available_banner"),
        shape = bannerShape,
        color = expressiveChrome?.containerColor ?: glassFill,
        shadowElevation = expressiveChrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
        border = if (expressiveChrome != null) {
            BorderStroke(expressiveChrome.borderWidth, expressiveChrome.borderColor)
        } else {
            BorderStroke(1.dp, glassRim)
        },
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(openInteraction, tint = accent, pressAlpha = 0.16f)
                    },
                )
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(badgeBgColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.SystemUpdate,
                    contentDescription = null,
                    tint = badgeIconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = tr(
                        "Aggiornamento ${update.tagName} disponibile",
                        "Update ${update.tagName} available",
                    ),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tr("Tocca per dettagli e download", "Tap for details and download"),
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .glassInteractive(
                        interactionSource = dismissInteraction,
                        enableHoverScale = false,
                        hapticKind = LightHapticKind.SHEET_CLOSE,
                        onClick = onDismiss,
                    )
                    .testTag("update_banner_dismiss_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi avviso aggiornamento", "Dismiss update notice"),
                    tint = closeIconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

