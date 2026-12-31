// Favorite alerts widget preview card and Liquid Glass alert category tint mapping.
package com.tobus.ui.widgetconfig

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveBellColors
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.WidgetMiniatures

private fun glassAlertColors(category: ServiceAlertCategory, isDark: Boolean): Triple<Color, Color, Color> = when (category) {
    ServiceAlertCategory.CRITICAL -> if (isDark) {
        Triple(Color(0x2CEF4444), Color(0x66F87171), Color(0xFFFCA5A5))
    } else {
        Triple(Color(0x33EF4444), Color(0x80DC2626), Color(0xFF991B1B))
    }
    ServiceAlertCategory.DISRUPTION -> if (isDark) {
        Triple(Color(0x28F97316), Color(0x61FB923C), Color(0xFFFDBA74))
    } else {
        Triple(Color(0x33F97316), Color(0x80EA580C), Color(0xFF9A3412))
    }
    ServiceAlertCategory.NOTICE -> if (isDark) {
        Triple(Color(0x26F59E0B), Color(0x5CFBBF24), Color(0xFFFDE68A))
    } else {
        Triple(Color(0x33F59E0B), Color(0x80D97706), Color(0xFF78350F))
    }
    ServiceAlertCategory.POSITIVE -> if (isDark) {
        Triple(Color(0x2610B981), Color(0x5C34D399), Color(0xFF6EE7B7))
    } else {
        Triple(Color(0x2E10B981), Color(0x80059669), Color(0xFF065F46))
    }
    ServiceAlertCategory.INFO -> if (isDark) {
        Triple(Color(0x2638BDF8), Color(0x5C38BDF8), Color(0xFF7DD3FC))
    } else {
        Triple(Color(0x2E0EA5E9), Color(0x800284C7), Color(0xFF075985))
    }
}

@Composable
internal fun FavoriteAlertsWidgetPreviewCard(
    uiState: ToBusUiState,
    timeLabel: String,
    onRefreshPreview: () -> Unit,
) {
    val context = LocalContext.current
    val favorites = uiState.favoriteLines
    val refreshInt = remember { MutableInteractionSource() }
    val isItalian = com.tobus.core.AppLocale.isItalian()
    val rows = remember(uiState.allAlerts, favorites, uiState.nowMillis / 60_000L, isItalian) {
        FavoriteAlertsWidgetProvider.buildAlertRows(
            alerts = uiState.allAlerts,
            favoriteLines = favorites,
            nowEpochSeconds = uiState.nowMillis / 1000L,
        )
    }
    val favPreview = remember(favorites) {
        favorites.take(4).joinToString(", ") { lineDisplayName(it) } + if (favorites.size > 4) "…" else ""
    }
    val subtitleLines = remember(favorites, timeLabel) {
        FavoriteAlertsWidgetProvider.formatMonitoredLinesSubtitle(
            favorites = favorites,
            timeStr = timeLabel,
            isNarrow = false,
        )
    }
    val hasAlerts = rows.isNotEmpty()
    val allClear = favorites.isNotEmpty() && !hasAlerts && uiState.alertsKnown
    val topCategory = rows.maxByOrNull { it.category.priority }?.category
    val hasCritical = rows.any { it.category == ServiceAlertCategory.CRITICAL }
    val hasBarrier = topCategory == ServiceAlertCategory.DISRUPTION &&
        rows.any { it.category == topCategory && it.isActiveNow }

    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val systemDark = isSystemInDarkTheme()
    val isWidgetDark = if (isExpressive) isDarkSurface else systemDark
    val colorScheme = MaterialTheme.colorScheme
    val cardRadius = if (isExpressive) 28.dp else 26.dp
    val rowRadius = if (isExpressive) 18.dp else 14.dp

    val rootBg = when {
        isExpressive -> colorScheme.surfaceContainerLow
        isWidgetDark -> WidgetGlassDarkSurface
        else -> WidgetGlassLightSurface
    }
    val rootBorder = when {
        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.35f)
        isWidgetDark -> WidgetGlassDarkBorder
        else -> WidgetGlassLightBorder
    }
    val titleColor = when {
        isExpressive -> colorScheme.onSurface
        isWidgetDark -> WidgetGlassDarkOnSurface
        else -> WidgetGlassLightOnSurface
    }
    val bodyColor = when {
        isExpressive -> colorScheme.onSurfaceVariant
        isWidgetDark -> WidgetGlassDarkOnSurfaceSecondary
        else -> WidgetGlassLightOnSurfaceSecondary
    }
    val subtitleColor = when {
        isExpressive -> colorScheme.onSurfaceVariant
        isWidgetDark -> WidgetGlassDarkOnSurfaceVariant
        else -> WidgetGlassLightOnSurfaceVariant
    }
    val neutralRowBg = when {
        isExpressive && !isDarkSurface -> colorScheme.surfaceContainerLowest
        isExpressive -> colorScheme.surfaceContainerHigh
        isWidgetDark -> WidgetGlassDarkCard
        else -> WidgetGlassLightCard
    }
    val rowBorder = if (isWidgetDark) WidgetGlassDarkCardStroke else WidgetGlassLightCardStroke
    val primaryAccent = if (isExpressive) colorScheme.primary else Color(uiState.settings.routeColorPalette.primaryArgb)
    val okBg = when {
        isExpressive && !isDarkSurface -> Color(0xFFD1FAE5)
        isExpressive -> Color(0xFF0E3B2B)
        isWidgetDark -> WidgetGlassDarkOkBg
        else -> WidgetGlassLightOkBg
    }
    val okStroke = if (isWidgetDark) WidgetGlassDarkOkStroke else WidgetGlassLightOkStroke
    val okInk = when {
        isExpressive && !isDarkSurface -> Color(0xFF065F46)
        isExpressive -> Color(0xFF6EE7B7)
        isWidgetDark -> WidgetGlassDarkLiveInk
        else -> WidgetGlassLightLiveInk
    }
    val countPillBg = when {
        isExpressive && hasCritical -> colorScheme.errorContainer
        isExpressive -> colorScheme.secondaryContainer
        isWidgetDark -> WidgetGlassDarkPill
        else -> WidgetGlassLightPill
    }
    val countPillInk = when {
        isExpressive && hasCritical -> colorScheme.onErrorContainer
        isExpressive -> colorScheme.onSecondaryContainer
        isWidgetDark -> WidgetGlassDarkOnSurface
        else -> WidgetGlassLightOnSurface
    }
    val alertIconBg = when {
        isExpressive && hasCritical -> colorScheme.errorContainer
        isExpressive -> colorScheme.primaryContainer
        else -> glassHighlightBg(uiState.settings.routeColorPalette, isWidgetDark)
    }
    val alertIconInk = when {
        isExpressive && hasCritical -> colorScheme.onErrorContainer
        isExpressive -> colorScheme.onPrimaryContainer
        else -> glassAccentInk(uiState.settings.routeColorPalette, isWidgetDark)
    }
    val alertIconBorder = glassHighlightStroke(uiState.settings.routeColorPalette, isWidgetDark)
    val refreshBg = when {
        isExpressive -> colorScheme.primaryContainer
        isWidgetDark -> WidgetGlassDarkPill
        else -> WidgetGlassLightRefreshBg
    }
    val refreshInk = when {
        isExpressive -> colorScheme.onPrimaryContainer
        isWidgetDark -> WidgetGlassDarkOnSurface
        else -> WidgetGlassLightRefreshTint
    }
    val barrierBitmap = remember(context, uiState.settings, isWidgetDark, hasBarrier) {
        if (!hasBarrier) null
        else runCatching { WidgetMiniatures.detourBarrier(context, uiState.settings, isWidgetDark).asImageBitmap() }.getOrNull()
    }
    val shelterBitmap = remember(context, uiState.settings, isWidgetDark, allClear) {
        if (!allClear) null
        else runCatching { WidgetMiniatures.shelter(context, uiState.settings, isWidgetDark).asImageBitmap() }.getOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth(0.98f)
            .shadow(elevation = if (isExpressive) 6.dp else 16.dp, shape = RoundedCornerShape(cardRadius))
            .background(rootBg, RoundedCornerShape(cardRadius))
            .border(1.dp, rootBorder, RoundedCornerShape(cardRadius))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        // Header mirroring widget_favorite_alerts.xml
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasBarrier && barrierBitmap != null) {
                Image(
                    bitmap = barrierBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 35.dp, height = 30.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(
                            if (allClear) okBg else alertIconBg,
                            CircleShape,
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(
                                    1.dp,
                                    if (allClear) okStroke else alertIconBorder,
                                    CircleShape,
                                )
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when {
                            favorites.isEmpty() -> "★"
                            allClear -> "✓"
                            topCategory == ServiceAlertCategory.POSITIVE -> "✓"
                            topCategory == ServiceAlertCategory.INFO -> "i"
                            else -> "!"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (allClear) okInk else alertIconInk,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Avvisi Preferite", "Favorite Alerts"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (favorites.isEmpty()) {
                        tr("Nessuna linea preferita", "No favorite lines")
                    } else {
                        subtitleLines
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasAlerts) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .background(countPillBg, RoundedCornerShape(999.dp))
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, rowBorder, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (rows.size == 1) tr("1 avviso", "1 alert") else "${rows.size} ${tr("avvisi", "alerts")}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = countPillInk,
                    )
                }
            }
            Spacer(modifier = Modifier.width(3.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .glassInteractive(refreshInt, onClick = onRefreshPreview)
                    .background(refreshBg, CircleShape)
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, rowBorder, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.widget_tap_to_refresh),
                    tint = refreshInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        when {
            favorites.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(neutralRowBg, RoundedCornerShape(rowRadius))
                        .then(
                            if (isExpressive) Modifier else Modifier.border(1.dp, rowBorder, RoundedCornerShape(rowRadius)),
                        )
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = tr("★ Aggiungi le tue linee", "★ Add your lines"),
                        style = MaterialTheme.typography.labelLarge,
                        color = primaryAccent,
                    )
                    Text(
                        text = tr(
                            "Tocca ★ sulle linee che usi per vedere qui deviazioni e avvisi GTT.",
                            "Tap ★ on the lines you use to see GTT diversions and alerts here.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = bodyColor,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            hasAlerts -> {
                val hasMoreAlerts = rows.size > 2
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (hasMoreAlerts) {
                                Modifier
                                    .heightIn(max = 216.dp)
                                    .clip(RoundedCornerShape(rowRadius))
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (hasMoreAlerts) 7.dp else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rows.take(3).forEach { row ->
                            val (glassBg, glassStroke, glassInk) = glassAlertColors(row.category, isWidgetDark)
                            val expColors = if (isExpressive) {
                                row.category.expressiveBellColors(
                                    isDarkSurface = isDarkSurface,
                                    errorContainer = colorScheme.errorContainer,
                                    onErrorContainer = colorScheme.onErrorContainer,
                                    error = colorScheme.error,
                                    onError = colorScheme.onError,
                                )
                            } else {
                                null
                            }
                            val cardBg = when {
                                expColors != null && row.isActiveNow -> expColors.container
                                isExpressive -> neutralRowBg
                                row.isActiveNow -> glassBg
                                else -> neutralRowBg
                            }
                            val cardStroke = if (row.isActiveNow) glassStroke else rowBorder
                            val linePillBg = when {
                                isExpressive -> colorScheme.primary
                                else -> Color(uiState.settings.routeColorPalette.primaryArgb)
                            }
                            val linePillInk = when {
                                isExpressive -> colorScheme.onPrimary
                                else -> Color(uiState.settings.routeColorPalette.onPrimaryArgb)
                            }
                            val morePillBg = when {
                                isExpressive -> colorScheme.secondaryContainer
                                isWidgetDark -> WidgetGlassDarkPill
                                else -> WidgetGlassLightPill
                            }
                            val morePillInk = when {
                                isExpressive -> colorScheme.onSecondaryContainer
                                isWidgetDark -> WidgetGlassDarkOnSurface
                                else -> WidgetGlassLightOnSurface
                            }
                            val statusInk = expColors?.onContainer ?: glassInk
                            val rowTitleColor = if (isExpressive && expColors != null && row.isActiveNow) {
                                expColors.onContainer
                            } else {
                                titleColor
                            }
                            val rowBodyColor = if (isExpressive && expColors != null && row.isActiveNow) {
                                expColors.onContainer.copy(alpha = 0.85f)
                            } else {
                                bodyColor
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(cardBg, RoundedCornerShape(rowRadius))
                                    .then(
                                        if (isExpressive) {
                                            Modifier
                                        } else {
                                            Modifier.border(1.dp, cardStroke, RoundedCornerShape(rowRadius))
                                        },
                                    )
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    row.matchedLines.take(3).forEach { code ->
                                        Box(
                                            modifier = Modifier
                                                .background(linePillBg, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 9.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = lineDisplayName(code),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = linePillInk,
                                            )
                                        }
                                    }
                                    if (row.matchedLines.size > 3) {
                                        Box(
                                            modifier = Modifier
                                                .background(morePillBg, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "+${row.matchedLines.size - 3}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = morePillInk,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(
                                        text = row.statusLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = statusInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = rowTitleColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (row.body.isNotBlank()) {
                                    Text(
                                        text = row.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = rowBodyColor,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    if (hasMoreAlerts) {
                        WidgetPreviewScrollCue(
                            modifier = Modifier.matchParentSize(),
                            isExpressive = isExpressive,
                            isDarkSurface = isWidgetDark,
                        )
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (allClear) okBg else neutralRowBg,
                            RoundedCornerShape(rowRadius),
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(
                                    1.dp,
                                    if (allClear) okStroke else rowBorder,
                                    RoundedCornerShape(rowRadius),
                                )
                            },
                        )
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (allClear && shelterBitmap != null) {
                        Image(
                            bitmap = shelterBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(width = 96.dp, height = 66.dp),
                        )
                    }
                    Text(
                        text = if (allClear) {
                            tr("Servizio regolare", "Regular service")
                        } else {
                            tr("Feed GTT non raggiungibile", "GTT feed unreachable")
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (allClear) okInk else alertIconInk,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = if (allClear) {
                            if (favorites.size == 1) {
                                tr(
                                    "Nessun avviso o deviazione attiva sulla linea $favPreview.",
                                    "No active alerts or detours on line $favPreview.",
                                )
                            } else {
                                tr(
                                    "Nessun avviso o deviazione attiva sulle linee $favPreview.",
                                    "No active alerts or detours on lines $favPreview.",
                                )
                            }
                        } else {
                            tr(
                                "Tocca aggiorna appena torna la connessione.",
                                "Tap refresh as soon as your connection is back.",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (allClear) bodyColor else subtitleColor,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
