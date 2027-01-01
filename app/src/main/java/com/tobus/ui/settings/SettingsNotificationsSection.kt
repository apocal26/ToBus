// Notifications and GTT service alerts settings section, including arrival alerts entry and category checklist.
package com.tobus.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.ui.expressive.ExpressiveActionCard
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
internal fun NotificationsAlertsSettingsSection(
    uiState: ToBusUiState,
    onOpenArrivalAlerts: () -> Unit,
    onToggleShowServiceAlerts: (Boolean) -> Unit,
    onToggleNotifyFavoriteLineAlerts: (Boolean) -> Unit,
    onToggleNotifyAlertCategory: (ServiceAlertCategory) -> Unit,
    onToggleAllNotifyAlertCategories: (Boolean) -> Unit,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // 2. NOTIFICHE E AVVISI
    // ═══════════════════════════════════════════════════════════════════════
    val totalCategories = ServiceAlertCategory.entries.size
    val activeCategoriesCount = settings.notifyAlertCategories.size
    val enabledArrivalRules = uiState.stopArrivalAlertRules.count { it.enabled }
    val hasLiveTracking = uiState.activeLiveAlertRuleIds.isNotEmpty()
    val orangeInk = ToBusThemeTokens.orangeInk
    val liveEmerald = ToBusThemeTokens.liveEmerald
    SettingsSection(
        title = tr("NOTIFICHE E AVVISI", "NOTIFICATIONS & ALERTS"),
        icon = ToBusIcons.NotificationsActive,
        trailingBadge = when {
            enabledArrivalRules == 1 -> tr("1 attivo", "1 active")
            enabledArrivalRules > 1 -> tr("$enabledArrivalRules attivi", "$enabledArrivalRules active")
            !settings.notifyFavoriteLineAlerts -> null
            activeCategoriesCount == totalCategories -> tr("Tutte", "All")
            activeCategoriesCount == 0 -> tr("Nessuna", "None")
            else -> "$activeCategoriesCount/$totalCategories ${tr("tipi", "types")}"
        },
    ) {
            val nextArrivalLabel = remember(uiState.stopArrivalAlertRules) {
                ArrivalScheduleCalculator.formatNextTriggerLabel(
                    rules = uiState.stopArrivalAlertRules,
                    nowMillis = System.currentTimeMillis(),
                )
            }
            val arrivalAlertsSubtitle = when {
                hasLiveTracking -> if (enabledArrivalRules == 1) {
                    tr("1 attivo · notifica live in corso", "1 active · Live Update active")
                } else {
                    tr("$enabledArrivalRules attivi · notifica live in corso", "$enabledArrivalRules active · Live Update active")
                }
                enabledArrivalRules == 0 -> tr(
                    "Ti avvisa quando il mezzo sta arrivando",
                    "Tells you when your bus or tram is coming",
                )
                nextArrivalLabel != null -> if (enabledArrivalRules == 1) {
                    tr("1 attivo · prossimo $nextArrivalLabel", "1 active · next $nextArrivalLabel")
                } else {
                    tr("$enabledArrivalRules attivi · prossimo $nextArrivalLabel", "$enabledArrivalRules active · next $nextArrivalLabel")
                }
                enabledArrivalRules == 1 -> tr("1 regola attiva", "1 active rule")
                else -> tr(
                    "$enabledArrivalRules regole attive",
                    "$enabledArrivalRules active rules",
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 0.dp),
            ) {
                if (isExpressive) {
                    ExpressiveActionCard(
                        title = tr("Avvisi di arrivo alla fermata", "Stop arrival alerts"),
                        subtitle = arrivalAlertsSubtitle,
                        icon = ToBusIcons.NotificationsActive,
                        usePrimaryMedallion = hasLiveTracking,
                        subtitleColor = if (hasLiveTracking) liveEmerald else null,
                        trailingContentDescription = tr("Apri avvisi di arrivo alla fermata", "Open stop arrival alerts"),
                        restingShape = expressiveGroupedShape(0, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                        testTag = "settings_open_arrival_alerts_row",
                        onClick = onOpenArrivalAlerts,
                    )
                } else {
                    val arrivalAlertsInt = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .glassInteractive(arrivalAlertsInt, onClick = onOpenArrivalAlerts)
                            .liquidGlassSpecularPress(
                                arrivalAlertsInt,
                                tint = if (hasLiveTracking) liveEmerald else secondaryAccent,
                                pressAlpha = 0.14f,
                            )
                            .padding(vertical = 8.dp)
                            .testTag("settings_open_arrival_alerts_row"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsRowIcon(
                            icon = ToBusIcons.NotificationsActive,
                            accent = if (hasLiveTracking) liveEmerald else secondaryAccent,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Avvisi di arrivo alla fermata", "Stop arrival alerts"),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = arrivalAlertsSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasLiveTracking) liveEmerald else TextSubtitle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = tr("Apri avvisi di arrivo alla fermata", "Open stop arrival alerts"),
                            tint = TextSubtitle,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    SettingsRowDivider()
                }
                GlassToggleRow(
                    title = tr("Avvisi e deviazioni GTT", "GTT alerts & diversions"),
                    subtitle = tr("Li mostra sulla mappa e nelle fermate", "Shown on the map and at stops"),
                    icon = ToBusIcons.WarningAmber,
                    iconAccent = orangeInk,
                    checked = settings.showServiceAlerts,
                    onCheckedChange = onToggleShowServiceAlerts,
                    testTag = "toggle_service_alerts",
                    restingShape = expressiveGroupedShape(1, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                val favLinesPreview = if (uiState.favoriteLines.isEmpty()) {
                    tr(
                        "Aggiungi almeno una linea ai preferiti (★) per ricevere notifiche",
                        "Add at least one favorite line (★) to receive notifications",
                    )
                } else {
                    val head = uiState.favoriteLines.take(5).joinToString(", ") { lineDisplayName(it) }
                    val suffix = if (uiState.favoriteLines.size > 5) "…" else ""
                    tr(
                        "Solo nuovi avvisi per $head$suffix (senza ripetizioni)",
                        "Only new alerts for $head$suffix (no duplicates)",
                    )
                }
                GlassToggleRow(
                    title = tr("Notifiche linee preferite", "Favorite line notifications"),
                    subtitle = favLinesPreview,
                    icon = ToBusIcons.NotificationsActive,
                    iconAccent = primaryAccent,
                    checked = settings.notifyFavoriteLineAlerts,
                    onCheckedChange = onToggleNotifyFavoriteLineAlerts,
                    testTag = "toggle_notify_favorite_alerts",
                    restingShape = expressiveGroupedShape(2, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                )
            }
            AnimatedVisibility(visible = settings.notifyFavoriteLineAlerts) {
                NotifyAlertCategoriesChecklist(
                    selectedCategories = settings.notifyAlertCategories,
                    onToggleCategory = onToggleNotifyAlertCategory,
                    onToggleAll = onToggleAllNotifyAlertCategories,
                )
            }
        }
}
