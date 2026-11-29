package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.ArrivalScheduleCalculator
import com.example.data.model.FavoriteStop
import com.example.data.model.LineSummary
import com.example.data.model.RoutePattern
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.formatTurinLabel
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.notifications.StopArrivalAlertScheduler
import com.example.notifications.StopArrivalLiveNotifier
import com.example.notifications.StopArrivalLiveTrackingService
import com.example.ui.glass.AccentIconBadge
import com.example.ui.glass.AmbientGlowBackground
import com.example.ui.glass.GlassBand
import com.example.ui.glass.GlassCard
import com.example.ui.glass.GlassCircleIconButton
import com.example.ui.glass.LiquidGlassSwitch
import com.example.ui.glass.glassInteractive
import com.example.ui.icons.ToBusIcons
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentGold
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.AccentRed
import com.example.ui.theme.DarkInkOnAccent
import com.example.ui.theme.GlassBandBorder
import com.example.ui.theme.GlassPillBorder
import com.example.ui.theme.GlassPillFill
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.TextTertiary

/**
 * Dedicated screen for managing scheduled Live Bus Arrival Alerts (accessed exclusively
 * from Settings -> Notifications & Alerts).
 */
@Composable
fun StopArrivalAlertsScreen(
    rules: List<StopArrivalAlertRule>,
    activeLiveRuleIds: Set<String>,
    allLines: List<LineSummary>,
    favoriteStops: List<FavoriteStop>,
    isLoadingLines: Boolean,
    onEnsureLinesLoaded: () -> Unit,
    onLoadRoutePatternsForLine: suspend (String) -> List<RoutePattern>,
    onSaveRule: (StopArrivalAlertRule) -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onStopLiveTracking: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var editingRule by remember { mutableStateOf<StopArrivalAlertRule?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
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
        if (isEditorVisible) {
            isCreatingNew = false
            editingRule = null
        } else {
            onDismiss()
        }
    }

    val enabledCount = remember(rules) { rules.count { it.enabled } }
    val nextTriggerText = remember(rules) {
        ArrivalScheduleCalculator.formatNextTriggerLabel(rules, System.currentTimeMillis())
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGlowBackground(accentColor = if (activeLiveRuleIds.isNotEmpty()) AccentEmerald else AccentGold)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 640.dp)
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
                    onClick = onDismiss,
                    modifier = Modifier.testTag("arrival_alerts_back_button"),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Avvisi di arrivo", "Arrival alerts"),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            activeLiveRuleIds.isNotEmpty() -> tr("Live Update attiva ora", "Live Update active now")
                            enabledCount == 0 -> tr("Solo autobus con GPS Live", "Live GPS buses only")
                            nextTriggerText != null -> tr(
                                "$enabledCount attivi · prossimo $nextTriggerText",
                                "$enabledCount active · next $nextTriggerText",
                            )
                            else -> tr("$enabledCount avvisi attivi", "$enabledCount active alerts")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (activeLiveRuleIds.isNotEmpty()) AccentEmerald else TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                val addInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .glassInteractive(addInt) {
                            onEnsureLinesLoaded()
                            editingRule = null
                            isCreatingNew = true
                        }
                        .testTag("arrival_alerts_add_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = AccentGold,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = DarkInkOnAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tr("Nuovo", "New"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = DarkInkOnAccent,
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
                                editingRule = null
                                isCreatingNew = true
                            },
                        )
                    }
                } else {
                    items(rules, key = { it.id }) { rule ->
                        val isLiveActive = rule.id in activeLiveRuleIds
                        StopArrivalRuleCard(
                            rule = rule,
                            isLiveActive = isLiveActive,
                            onToggle = { enabled -> onToggleRule(rule.id, enabled) },
                            onEdit = {
                                onEnsureLinesLoaded()
                                isCreatingNew = false
                                editingRule = rule
                            },
                            onStopLive = { onStopLiveTracking(rule.id) },
                            onDelete = { onDeleteRule(rule.id) },
                        )
                    }

                    item(key = "footer_hint") {
                        Text(
                            text = tr(
                                "Fuori dalle fasce impostate l'app non esegue alcun controllo. Quando un bus GPS entra nella soglia, la notifica Live mostra l'avanzamento reale fino alla fermata e si chiude all'arrivo.",
                                "Outside configured windows, no checks run. When a live GPS bus enters your lead time, the Live Update tracks real distance until arrival and closes the daily window.",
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
        AnimatedVisibility(
            visible = isEditorVisible,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 5 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 5 },
            modifier = Modifier.fillMaxSize(),
        ) {
            StopArrivalAlertEditorSheet(
                initialRule = editingRule,
                allLines = allLines,
                favoriteStops = favoriteStops,
                isLoadingLines = isLoadingLines,
                onLoadRoutePatternsForLine = onLoadRoutePatternsForLine,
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
    }
}

@Composable
private fun LiveUpdatesPromotionBanner(
    onOpenSystemSettings: () -> Unit,
) {
    GlassBand(contentPadding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBadge(
                icon = ToBusIcons.NotificationsActive,
                accent = AccentOrange,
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
        val btnInt = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .glassInteractive(btnInt, onClick = onOpenSystemSettings)
                .testTag("enable_promoted_live_updates_button"),
            shape = RoundedCornerShape(999.dp),
            color = AccentOrange.copy(alpha = 0.22f),
            border = BorderStroke(1.dp, AccentOrange.copy(alpha = 0.60f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = tr("Apri impostazioni Live Updates", "Open Live Updates settings"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun ExactAlarmPermissionBanner(
    onOpenSystemSettings: () -> Unit,
) {
    GlassBand(contentPadding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBadge(
                icon = ToBusIcons.Sensors,
                accent = AccentCyan,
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
        val btnInt = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .glassInteractive(btnInt, onClick = onOpenSystemSettings)
                .testTag("enable_exact_alarms_button"),
            shape = RoundedCornerShape(999.dp),
            color = AccentCyan.copy(alpha = 0.20f),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.58f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = tr("Attiva sveglie esatte", "Enable exact alarms"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun ArrivalAlertsEmptyState(
    onCreateFirst: () -> Unit,
) {
    GlassBand(contentPadding = 20.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Mini visual preview of the Live Update bus -> stop progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GlassRowFill, RoundedCornerShape(18.dp))
                    .border(1.dp, GlassRowBorder, RoundedCornerShape(18.dp))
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
                            color = AccentCyan,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = AccentGold.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, AccentGold.copy(alpha = 0.55f)),
                        ) {
                            Text(
                                text = "7 min",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = AccentGold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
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
                                    Brush.horizontalGradient(listOf(AccentGold.copy(alpha = 0.5f), AccentGold)),
                                    RoundedCornerShape(99.dp),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .background(AccentGold, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ToBusIcons.DirectionsBus,
                                contentDescription = null,
                                tint = DarkInkOnAccent,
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
                                .background(AccentCyan.copy(alpha = 0.25f), CircleShape)
                                .border(1.5.dp, AccentCyan, CircleShape),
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
                    "Scegli una fermata, i giorni e la fascia oraria: riceverai una Live Update con l'avanzamento GPS reale del bus solo quando ti serve.",
                    "Pick a stop, weekdays, and time window: get a Live Update showing real GPS progress only when you need it.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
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
                color = AccentGold,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = tr("Crea primo avviso", "Create first alert"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = DarkInkOnAccent,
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
    val cardInt = remember { MutableInteractionSource() }
    val borderColor = when {
        isLiveActive -> AccentEmerald.copy(alpha = 0.65f)
        rule.enabled -> GlassBandBorder
        else -> GlassRowBorder
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .glassInteractive(cardInt, onClick = onEdit)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Line badge
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            if (rule.enabled) AccentGold.copy(alpha = 0.20f) else GlassRowFill,
                            RoundedCornerShape(14.dp),
                        )
                        .border(
                            1.dp,
                            if (rule.enabled) AccentGold.copy(alpha = 0.55f) else GlassRowBorder,
                            RoundedCornerShape(14.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = rule.lineCode,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (rule.enabled) AccentGold else TextSubtitle,
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatTurinLabel(rule.stopName),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (rule.enabled) TextPrimary else TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isLiveActive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = AccentEmerald.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, AccentEmerald.copy(alpha = 0.7f)),
                            ) {
                                Text(
                                    text = "LIVE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AccentEmerald,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    val dirLabel = rule.terminusName
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "→ ${shortTurinPlaceName(it)}" }
                        ?: "#${rule.stopCode}"
                    Text(
                        text = "$dirLabel · #${rule.stopCode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                LiquidGlassSwitch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle,
                    accentColor = if (isLiveActive) AccentEmerald else AccentCyan,
                    modifier = Modifier.testTag("arrival_rule_switch_${rule.id}"),
                )
            }

            // Schedule & lead-time summary strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GlassRowFill, RoundedCornerShape(12.dp))
                    .border(1.dp, GlassRowBorder, RoundedCornerShape(12.dp))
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
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = AccentCyan.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.40f)),
                ) {
                    Text(
                        text = "≤ ${rule.leadMinutes} min",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AccentCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            // Compact action row: Ferma Live (only when active), Edit, Delete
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
                            .height(40.dp)
                            .glassInteractive(stopInt, onClick = onStopLive)
                            .testTag("arrival_rule_live_action_${rule.id}"),
                        shape = RoundedCornerShape(999.dp),
                        color = AccentRed.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.55f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = AccentRed,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = tr("Ferma Live", "Stop Live"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                val editInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .let { if (!isLiveActive) it.weight(1f) else it }
                        .height(40.dp)
                        .glassInteractive(editInt, onClick = onEdit)
                        .testTag("arrival_rule_edit_${rule.id}"),
                    shape = RoundedCornerShape(999.dp),
                    color = GlassPillFill,
                    border = BorderStroke(1.dp, GlassPillBorder),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = if (isLiveActive) tr("Modifica", "Edit") else null,
                            tint = TextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        if (!isLiveActive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("Modifica", "Edit"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }

                val delInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .height(40.dp)
                        .glassInteractive(delInt, onClick = onDelete)
                        .testTag("arrival_rule_delete_${rule.id}"),
                    shape = RoundedCornerShape(999.dp),
                    color = GlassPillFill,
                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.35f)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = tr("Elimina", "Delete"),
                            tint = AccentRed,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
