package com.tobus.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.data.model.TransitStop
import com.tobus.data.model.ArrivalScheduleCalculator
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.LineSummary
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.stopNameLabel
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.notifications.StopArrivalAlertScheduler
import com.tobus.notifications.StopArrivalLiveNotifier
import com.tobus.notifications.StopArrivalLiveTrackingService
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.GlassCard
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.LocalGlassModalDismissThen
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.hiddenFromTalkBack
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentOrange
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Dedicated screen for managing scheduled Live Bus Arrival Alerts (accessed exclusively
 * from Settings -> Notifications & Alerts).
 */
@Composable
fun StopArrivalAlertsScreen(
    rules: List<StopArrivalAlertRule>,
    activeLiveRuleIds: Set<String>,
    allLines: List<LineSummary>,
    favoriteLines: List<String> = emptyList(),
    favoriteStops: List<FavoriteStop>,
    isLoadingLines: Boolean,
    onEnsureLinesLoaded: () -> Unit,
    onLoadRoutePatternsForLine: suspend (String) -> List<RoutePattern>,
    onLoadLineStopsByDirection: suspend (String) -> Map<Int, List<TransitStop>> = { emptyMap() },
    onCheckLineWithoutLivePositions: suspend (String) -> Boolean = { false },
    onSaveRule: (StopArrivalAlertRule) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onStopLiveTracking: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

    // Saved by id: with the phone turned the editor stays open on the same alert
    val ruleSaver = remember(rules) {
        Saver<StopArrivalAlertRule?, String>(
            save = { it?.id },
            restore = { id -> rules.firstOrNull { it.id == id } },
        )
    }
    var editingRule by rememberSaveable(stateSaver = ruleSaver) { mutableStateOf<StopArrivalAlertRule?>(null) }
    var lastEditedRule by rememberSaveable(stateSaver = ruleSaver) { mutableStateOf<StopArrivalAlertRule?>(null) }
    var isCreatingNew by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteRule by remember { mutableStateOf<StopArrivalAlertRule?>(null) }
    var canPostPromoted by remember {
        mutableStateOf(StopArrivalLiveNotifier.canPostPromotedLiveUpdates(context))
    }
    var canScheduleExactAlarms by remember {
        mutableStateOf(StopArrivalLiveNotifier.canScheduleExactAlarms(context))
    }

    // Re-check Android 16+ Live Updates & Exact Alarm toggles whenever user returns from System Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canPostPromoted = StopArrivalLiveNotifier.canPostPromotedLiveUpdates(context)
                val nowExact = StopArrivalLiveNotifier.canScheduleExactAlarms(context)
                if (nowExact != canScheduleExactAlarms) {
                    canScheduleExactAlarms = nowExact
                    if (nowExact) {
                        StopArrivalLiveTrackingService.resetBackgroundStartThrottle()
                        StopArrivalAlertScheduler.syncSchedule(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isEditorVisible = isCreatingNew || editingRule != null
    BackHandler {
        when {
            pendingDeleteRule != null -> pendingDeleteRule = null
            isEditorVisible -> {
                isCreatingNew = false
                editingRule = null
            }
            else -> onDismiss()
        }
    }

    val enabledCount = remember(rules) { rules.count { it.enabled } }
    val nextTriggerText = remember(rules) {
        ArrivalScheduleCalculator.formatNextTriggerLabel(rules, System.currentTimeMillis())
    }
    val sortedRules = remember(rules) { rules.sortedByDescending { it.isOneShot } }

    val liveEmerald = ToBusThemeTokens.liveEmerald
    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGlowBackground(accentColor = if (activeLiveRuleIds.isNotEmpty()) liveEmerald else primaryAccent)

        Column(
            modifier = Modifier
                .hiddenFromTalkBack(isEditorVisible)
                .statusBarsPadding()
                .navigationBarsPadding()
                // The limit must come before the fill, or it does nothing
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter),
        ) {
            // Header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassCircleIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = tr("Indietro", "Back"),
                    tint = TextPrimary,
                    iconSize = 18.dp,
                    onClick = onDismiss,
                    modifier = Modifier.testTag("arrival_alerts_back_button"),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Avvisi di arrivo", "Arrival alerts"),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            activeLiveRuleIds.isNotEmpty() -> tr("Live Update attiva ora", "Live Update active now")
                            enabledCount == 0 -> tr("Solo mezzi con GPS Live", "Live GPS vehicles only")
                            nextTriggerText != null -> if (enabledCount == 1) {
                                tr("1 attivo · prossimo $nextTriggerText", "1 active · next $nextTriggerText")
                            } else {
                                tr("$enabledCount attivi · prossimo $nextTriggerText", "$enabledCount active · next $nextTriggerText")
                            }
                            enabledCount == 1 -> tr("1 avviso attivo", "1 active alert")
                            else -> tr("$enabledCount avvisi attivi", "$enabledCount active alerts")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (activeLiveRuleIds.isNotEmpty()) liveEmerald else TextSubtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                val isExpressiveHeader = ToBusThemeTokens.isExpressive
                val addInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .glassInteractive(addInt) {
                            onEnsureLinesLoaded()
                            lastEditedRule = null
                            editingRule = null
                            isCreatingNew = true
                        }
                        .testTag("arrival_alerts_add_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = primaryAccent,
                    border = if (isExpressiveHeader) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
                ) {
                    Row(
                        modifier = Modifier
                            .then(
                                if (isExpressiveHeader) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                        .liquidGlassSpecularPress(addInt, tint = Color.White, pressAlpha = 0.24f)
                                },
                            )
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = onPrimaryAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tr("Nuovo", "New"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = onPrimaryAccent,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Conditional Android 16/17 Promoted Live Updates settings shortcut banner
                if (StopArrivalLiveNotifier.supportsNativeLiveUpdates() && !canPostPromoted) {
                    item(key = "live_update_promo_banner") {
                        LiveUpdatesPromotionBanner(
                            onOpenSystemSettings = {
                                runCatching {
                                    context.startActivity(
                                        StopArrivalLiveNotifier.buildManagePromotedNotificationsIntent(context),
                                    )
                                }
                            },
                        )
                    }
                }

                // Conditional Exact Alarms banner (unlocks punctual wakeups & 3-5s MQTT Live Updates in background)
                if (StopArrivalLiveNotifier.needsExactAlarmPermission() && !canScheduleExactAlarms) {
                    item(key = "exact_alarm_permission_banner") {
                        ExactAlarmPermissionBanner(
                            onOpenSystemSettings = {
                                runCatching {
                                    context.startActivity(
                                        StopArrivalLiveNotifier.buildExactAlarmSettingsIntent(context),
                                    )
                                }
                            },
                        )
                    }
                }

                if (rules.isEmpty()) {
                    item(key = "empty_state") {
                        ArrivalAlertsEmptyState(
                            onCreateFirst = {
                                onEnsureLinesLoaded()
                                lastEditedRule = null
                                editingRule = null
                                isCreatingNew = true
                            },
                        )
                    }
                } else {
                    items(sortedRules, key = { it.id }) { rule ->
                        val isLiveActive = rule.id in activeLiveRuleIds
                        StopArrivalRuleCard(
                            rule = rule,
                            isLiveActive = isLiveActive,
                            onToggle = { enabled -> onToggleRule(rule.id, enabled) },
                            onEdit = {
                                if (!rule.isOneShot) {
                                    onEnsureLinesLoaded()
                                    isCreatingNew = false
                                    lastEditedRule = rule
                                    editingRule = rule
                                }
                            },
                            onStopLive = { onStopLiveTracking(rule.id) },
                            onDelete = { pendingDeleteRule = rule },
                        )
                    }

                    item(key = "footer_hint") {
                        Text(
                            text = tr(
                                "Fuori dalle fasce impostate l'app non esegue alcun controllo. Quando un mezzo GPS entra nella soglia, la notifica Live mostra l'avanzamento reale fino alla fermata.",
                                "Outside configured windows, no checks run. When a live GPS vehicle enters your lead time, the Live Update tracks real distance until arrival.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        // Full-screen guided 3-block editor overlay
        val isExpressiveScreen = ToBusThemeTokens.isExpressive
        val isReducedMotionScreen = LocalToBusReducedMotion.current
        AnimatedVisibility(
            visible = isEditorVisible,
            enter = when {
                isReducedMotionScreen -> EnterTransition.None
                !isExpressiveScreen -> fadeIn(LiquidGlassMotion.silkyEffects(190)) +
                    slideInVertically(LiquidGlassMotion.silkySpatial()) { it / 5 }
                else -> fadeIn(tween(180)) + slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 5 }
            },
            exit = when {
                isReducedMotionScreen -> ExitTransition.None
                !isExpressiveScreen -> fadeOut(LiquidGlassMotion.silkyEffects(150)) +
                    slideOutVertically(LiquidGlassMotion.silkySpatial()) { it / 5 }
                else -> fadeOut(tween(140)) + slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 5 }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            StopArrivalAlertEditorSheet(
                initialRule = if (isCreatingNew) null else (editingRule ?: lastEditedRule),
                allLines = allLines,
                favoriteLines = favoriteLines,
                favoriteStops = favoriteStops,
                isLoadingLines = isLoadingLines,
                onLoadRoutePatternsForLine = onLoadRoutePatternsForLine,
                onLoadLineStopsByDirection = onLoadLineStopsByDirection,
                onCheckLineWithoutLivePositions = onCheckLineWithoutLivePositions,
                onSave = { savedRule ->
                    onSaveRule(savedRule)
                    isCreatingNew = false
                    editingRule = null
                },
                onDismiss = {
                    isCreatingNew = false
                    editingRule = null
                },
            )
        }

        // Confirmation dialog before deleting a scheduled arrival rule
        pendingDeleteRule?.let { ruleToDelete ->
            DeleteArrivalRuleConfirmDialog(
                rule = ruleToDelete,
                onConfirmDelete = {
                    val id = ruleToDelete.id
                    pendingDeleteRule = null
                    onDeleteRule(id)
                },
                onDismiss = { pendingDeleteRule = null },
            )
        }
    }
}

@Composable
private fun DeleteArrivalRuleConfirmDialog(
    rule: StopArrivalAlertRule,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val redInk = ToBusThemeTokens.redInk
    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = redInk,
        maxWidth = 380.dp,
        modifier = Modifier.testTag("confirm_delete_arrival_rule_dialog"),
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
        val dismissThen = LocalGlassModalDismissThen.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBadge(
                icon = Icons.Rounded.Delete,
                accent = redInk,
                size = 40.dp,
                iconSize = 20.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Eliminare questo avviso?", "Delete this alert?"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                )
                Text(
                    text = "L.${lineDisplayName(rule.lineCode)} · ${stopNameLabel(rule.stopName)} (#${rule.stopCode})",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = tr(
                "Sei sicuro di voler cancellare questa programmazione? L'avviso verrà rimosso definitivamente.",
                "Are you sure you want to delete this scheduled alert? It will be permanently removed.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )

        Spacer(modifier = Modifier.height(18.dp))

        val isExpressive = ToBusThemeTokens.isExpressive
        val colorScheme = MaterialTheme.colorScheme
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val cancelInt = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .glassInteractive(cancelInt, onClick = dismissModal)
                    .testTag("confirm_delete_rule_cancel"),
                shape = RoundedCornerShape(999.dp),
                color = if (isExpressive) colorScheme.surfaceContainerHighest else GlassPillFill,
                border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.TrackRimBrush),
            ) {
                Box(
                    modifier = if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(cancelInt)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Annulla", "Cancel"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isExpressive) colorScheme.onSurface else TextPrimary,
                    )
                }
            }

            val confirmInt = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .glassInteractive(confirmInt) {
                        if (dismissThen != null) {
                            dismissThen(onConfirmDelete)
                        } else {
                            onConfirmDelete()
                            dismissModal()
                        }
                    }
                    .testTag("confirm_delete_rule_confirm"),
                shape = RoundedCornerShape(999.dp),
                color = if (isExpressive) colorScheme.error else redInk,
                border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
            ) {
                Box(
                    modifier = if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(confirmInt, tint = Color.White, pressAlpha = 0.24f)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Elimina", "Delete"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (isExpressive) colorScheme.onError else Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveUpdatesPromotionBanner(
    onOpenSystemSettings: () -> Unit,
) {
    val orangeInk = ToBusThemeTokens.orangeInk
    GlassBand(contentPadding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBadge(
                icon = ToBusIcons.NotificationsActive,
                accent = orangeInk,
                size = 38.dp,
                iconSize = 20.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Attiva le Live Updates di Android", "Enable Android Live Updates"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tr(
                        "Consente la barra GPS animata in schermata di blocco e il chip live nella barra di stato.",
                        "Allows the animated GPS bar on the lock screen and live chip in the status bar.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        val isExpressive = ToBusThemeTokens.isExpressive
        val colorScheme = MaterialTheme.colorScheme
        val btnInt = remember { MutableInteractionSource() }
        val orangeRim = remember(orangeInk) { liquidGlassTintedRimBrush(orangeInk) }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .glassInteractive(btnInt, onClick = onOpenSystemSettings)
                .testTag("enable_promoted_live_updates_button"),
            shape = RoundedCornerShape(999.dp),
            color = if (isExpressive) colorScheme.primaryContainer else orangeInk.copy(alpha = 0.22f),
            border = if (isExpressive) null else BorderStroke(1.dp, orangeRim),
        ) {
            Box(
                modifier = if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                        .liquidGlassSpecularPress(btnInt, tint = orangeInk)
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tr("Apri impostazioni Live Updates", "Open Live Updates settings"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isExpressive) colorScheme.onPrimaryContainer else TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun ExactAlarmPermissionBanner(
    onOpenSystemSettings: () -> Unit,
) {
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    GlassBand(contentPadding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBadge(
                icon = ToBusIcons.Sensors,
                accent = secondaryAccent,
                size = 38.dp,
                iconSize = 20.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Consenti sveglie e promemoria esatti", "Allow exact alarms & reminders"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tr(
                        "Permette di avviare gli aggiornamenti GPS ogni 3-5 secondi anche a app chiusa o schermo bloccato.",
                        "Enables smooth 3-5s GPS Live Updates even when the app is closed or the screen is locked.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        val isExpressive = ToBusThemeTokens.isExpressive
        val colorScheme = MaterialTheme.colorScheme
        val btnInt = remember { MutableInteractionSource() }
        val secondaryRim = remember(secondaryAccent) { liquidGlassTintedRimBrush(secondaryAccent) }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .glassInteractive(btnInt, onClick = onOpenSystemSettings)
                .testTag("enable_exact_alarms_button"),
            shape = RoundedCornerShape(999.dp),
            color = if (isExpressive) colorScheme.secondaryContainer else secondaryAccent.copy(alpha = 0.20f),
            border = if (isExpressive) null else BorderStroke(1.dp, secondaryRim),
        ) {
            Box(
                modifier = if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                        .liquidGlassSpecularPress(btnInt, tint = secondaryAccent)
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tr("Attiva sveglie esatte", "Enable exact alarms"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun ArrivalAlertsEmptyState(
    onCreateFirst: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

    GlassBand(contentPadding = 20.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Mini visual preview of the Live Update bus -> stop progress bar
            val previewShape = RoundedCornerShape(if (isExpressive) 22.dp else 18.dp)
            val previewPillRim = remember(primaryAccent) { liquidGlassTintedRimBrush(primaryAccent) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(previewShape)
                    .then(
                        if (isExpressive) {
                            Modifier.background(colorScheme.surfaceContainerLowest, previewShape)
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, previewShape)
                                .background(LiquidGlassBrushes.CardTopSheenBrush, previewShape)
                                .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, previewShape)
                        },
                    )
                    .padding(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tr("Linea 12 · Live GPS", "Line 12 · Live GPS"),
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryAccent,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isExpressive) colorScheme.primaryContainer else primaryAccent.copy(alpha = 0.22f),
                            border = if (isExpressive) null else BorderStroke(1.dp, previewPillRim),
                        ) {
                            Box(
                                modifier = if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush),
                            ) {
                                Text(
                                    text = "7 min",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isExpressive) colorScheme.onPrimaryContainer else primaryAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(0.62f)
                                .height(6.dp)
                                .background(
                                    Brush.horizontalGradient(listOf(primaryAccent.copy(alpha = 0.5f), primaryAccent)),
                                    RoundedCornerShape(99.dp),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .background(primaryAccent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ToBusIcons.DirectionsBus,
                                contentDescription = null,
                                tint = onPrimaryAccent,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(0.38f)
                                .height(6.dp)
                                .background(GlassBandBorder, RoundedCornerShape(99.dp)),
                        )
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .background(secondaryAccent.copy(alpha = 0.25f), CircleShape)
                                .border(1.5.dp, secondaryAccent, CircleShape),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = tr("Nessun avviso configurato", "No arrival alerts yet"),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = tr(
                    "Scegli una fermata, i giorni e la fascia oraria: riceverai una Live Update con l'avanzamento GPS reale del mezzo solo quando ti serve.",
                    "Pick a stop, weekdays, and time window: get a Live Update showing real GPS progress only when you need it.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            val ctaInt = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .glassInteractive(ctaInt, onClick = onCreateFirst)
                    .testTag("create_first_arrival_alert_button"),
                shape = RoundedCornerShape(999.dp),
                color = primaryAccent,
                border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
            ) {
                Box(
                    modifier = if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(ctaInt, tint = Color.White, pressAlpha = 0.24f)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Crea primo avviso", "Create first alert"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = onPrimaryAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun StopArrivalRuleCard(
    rule: StopArrivalAlertRule,
    isLiveActive: Boolean,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onStopLive: () -> Unit,
    onDelete: () -> Unit,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val redInk = ToBusThemeTokens.redInk
    val cardInt = remember { MutableInteractionSource() }
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val borderColor = when {
        isExpressive -> Color.Transparent
        isLiveActive -> liveEmerald.copy(alpha = 0.65f)
        rule.enabled -> GlassBandBorder
        else -> GlassRowBorder
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .let { mod -> if (rule.isOneShot) mod else mod.glassInteractive(cardInt, onClick = onEdit) }
            .testTag("arrival_rule_card_${rule.id}"),
        cornerRadius = 20.dp,
        borderColor = borderColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val primaryRimBrush = remember(primaryAccent) { liquidGlassTintedRimBrush(primaryAccent) }
            val liveRimBrush = remember(liveEmerald) { liquidGlassTintedRimBrush(liveEmerald) }
            val secondaryRimBrush = remember(secondaryAccent) {
                liquidGlassTintedRimBrush(secondaryAccent, topWhiteAlpha = 0.46f, midAccentAlpha = 0.28f, bottomAccentAlpha = 0.38f)
            }
            val redRimBrush = remember(redInk) {
                liquidGlassTintedRimBrush(redInk, topWhiteAlpha = 0.50f, midAccentAlpha = 0.32f, bottomAccentAlpha = 0.44f)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Line badge
                val lineBadgeShape = RoundedCornerShape(14.dp)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(lineBadgeShape)
                        .then(
                            if (isExpressive) {
                                Modifier.background(
                                    if (rule.enabled) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                    lineBadgeShape,
                                )
                            } else if (rule.enabled) {
                                Modifier
                                    .background(primaryAccent.copy(alpha = 0.20f), lineBadgeShape)
                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, lineBadgeShape)
                                    .border(1.dp, primaryRimBrush, lineBadgeShape)
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, lineBadgeShape)
                                    .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, lineBadgeShape)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = lineDisplayName(rule.lineCode),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = when {
                            isExpressive && rule.enabled -> colorScheme.onPrimaryContainer
                            isExpressive -> colorScheme.onSurfaceVariant
                            rule.enabled -> primaryAccent
                            else -> TextSubtitle
                        },
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stopNameLabel(rule.stopName),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (rule.enabled) TextPrimary else TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isLiveActive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            val liveBadgeBg = when {
                                isExpressive && !isDarkSurface -> Color(0xFFD1FAE5)
                                isExpressive -> Color(0xFF0E3B2B)
                                else -> liveEmerald.copy(alpha = 0.22f)
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = liveBadgeBg,
                                border = if (isExpressive) null else BorderStroke(1.dp, liveRimBrush),
                            ) {
                                Box(
                                    modifier = if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush),
                                ) {
                                    Text(
                                        text = "LIVE",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = liveEmerald,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                    val subtitleText = rule.terminusName
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "→ ${shortTurinPlaceName(it)} · #${rule.stopCode}" }
                        ?: "#${rule.stopCode}"
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = ToBusIcons.vehicleForLine(rule.lineCode),
                            contentDescription = null,
                            tint = if (rule.enabled) primaryAccent.copy(alpha = 0.85f) else TextSubtitle,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                LiquidGlassSwitch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    accentColor = if (isLiveActive) liveEmerald else secondaryAccent,
                    modifier = Modifier.testTag("arrival_rule_switch_${rule.id}"),
                )
            }

            // Schedule & lead-time summary strip
            val summaryStripShape = RoundedCornerShape(if (isExpressive) 14.dp else 12.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isExpressive) {
                            Modifier.background(colorScheme.surfaceContainerLow, summaryStripShape)
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, summaryStripShape)
                                .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, summaryStripShape)
                        },
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = rule.scheduleSummary(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (rule.enabled) TextPrimary else TextTertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(6.dp))
                val isHighlightedModePill = rule.isOneShot || rule.notifyAllBusesInWindow
                val isTramRule = isTurinTramLine(rule.lineCode)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = when {
                        isExpressive && isHighlightedModePill -> colorScheme.primaryContainer
                        isExpressive -> colorScheme.surfaceContainerHighest
                        isHighlightedModePill -> primaryAccent.copy(alpha = 0.18f)
                        else -> GlassPillFill
                    },
                    border = if (isExpressive) {
                        null
                    } else {
                        BorderStroke(
                            0.95.dp,
                            if (isHighlightedModePill) primaryRimBrush else LiquidGlassBrushes.TrackRimBrush,
                        )
                    },
                ) {
                    Text(
                        text = when {
                            rule.isOneShot -> tr("Una volta", "One-shot")
                            rule.notifyAllBusesInWindow ->
                                if (isTramRule) tr("Tutti i tram", "All trams") else tr("Tutti i bus", "All buses")
                            else ->
                                if (isTramRule) tr("Solo 1° tram", "1st tram") else tr("Solo 1° bus", "1st bus")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = when {
                            isExpressive && isHighlightedModePill -> colorScheme.onPrimaryContainer
                            isExpressive -> colorScheme.onSurfaceVariant
                            isHighlightedModePill -> primaryAccent
                            else -> TextSubtitle
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isExpressive) colorScheme.secondaryContainer else secondaryAccent.copy(alpha = 0.16f),
                    border = if (isExpressive) null else BorderStroke(0.95.dp, secondaryRimBrush),
                ) {
                    Text(
                        text = "≤ ${rule.leadMinutes} min",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isExpressive) colorScheme.onSecondaryContainer else secondaryAccent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            // Compact action row: Ferma Live (only when active), Edit (recurring only), Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isLiveActive) {
                    val stopInt = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .glassInteractive(stopInt, onClick = onStopLive)
                            .testTag("arrival_rule_live_action_${rule.id}"),
                        shape = RoundedCornerShape(999.dp),
                        color = if (isExpressive) colorScheme.errorContainer else redInk.copy(alpha = 0.18f),
                        border = if (isExpressive) null else BorderStroke(1.dp, redRimBrush),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                            .liquidGlassSpecularPress(stopInt, tint = redInk)
                                    },
                                )
                                .padding(horizontal = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = if (isExpressive) colorScheme.onErrorContainer else ToBusThemeTokens.redTextInk,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = tr("Ferma Live", "Stop Live"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isExpressive) colorScheme.onErrorContainer else TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (!rule.isOneShot) {
                    val editInt = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .let { if (!isLiveActive) it.weight(1f) else it }
                            .height(48.dp)
                            .glassInteractive(editInt, onClick = onEdit)
                            .testTag("arrival_rule_edit_${rule.id}"),
                        shape = RoundedCornerShape(999.dp),
                        color = if (isExpressive) colorScheme.secondaryContainer else GlassPillFill,
                        border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.TrackRimBrush),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                            .liquidGlassSpecularPress(editInt)
                                    },
                                )
                                .padding(horizontal = 12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = if (isLiveActive) tr("Modifica", "Edit") else null,
                                tint = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            if (!isLiveActive) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("Modifica", "Edit"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                val showExpandedCancel = rule.isOneShot && !isLiveActive
                val delInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .let { if (showExpandedCancel) it.weight(1f) else it }
                        .height(48.dp)
                        .glassInteractive(delInt, onClick = onDelete)
                        .testTag("arrival_rule_delete_${rule.id}"),
                    shape = RoundedCornerShape(999.dp),
                    color = when {
                        isExpressive && showExpandedCancel -> colorScheme.errorContainer
                        isExpressive -> colorScheme.surfaceContainerHighest
                        else -> GlassPillFill
                    },
                    border = if (isExpressive) null else BorderStroke(1.dp, redRimBrush),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                        .liquidGlassSpecularPress(delInt, tint = redInk)
                                },
                            )
                            .padding(horizontal = 14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = if (showExpandedCancel) null else tr("Elimina", "Delete"),
                            tint = if (isExpressive && showExpandedCancel) colorScheme.onErrorContainer else ToBusThemeTokens.redTextInk,
                            modifier = Modifier.size(16.dp),
                        )
                        if (showExpandedCancel) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("Annulla avviso", "Cancel alert"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isExpressive) colorScheme.onErrorContainer else TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
