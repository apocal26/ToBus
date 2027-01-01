package com.tobus.ui.servicealerts

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.lineNameContains
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.OrganizedServiceAlerts
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.model.servicealerts.highestAlertCategory
import com.tobus.data.remote.AppNotice
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.RetryPill
import com.tobus.ui.illustration.SignalLight
import com.tobus.ui.illustration.signalOf
import com.tobus.ui.stopsearch.FilterGlassChip
import com.tobus.ui.theme.GlassRowActiveBorder
import com.tobus.ui.theme.GlassRowActiveFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle
import com.tobus.ui.update.AppNoticeCard
import java.util.Locale

/** [MINE] is what the bell counts: the line on screen, the favourites, the whole network. */
internal enum class AlertsScopeFilter {
    MINE,
    ALL,
}

internal data class AlertsScopeOption(
    val scope: AlertsScopeFilter,
    val label: String,
    val count: Int,
    val accent: Color,
    val testTag: String,
)

internal data class AlertsViewportKey(
    val scope: AlertsScopeFilter,
    val category: ServiceAlertCategory?,
    val hasVisible: Boolean,
)

/**
 * GTT's public notices, made of the same pieces as the lines and stops picker: two tabs, chips, group headings, rows.
 *
 * It had four tabs, a search field and a row of categories, each with its numbers, above everybody's thirty notices
 * (31/12/2026): what matters to who opens it was below the controls. Now it opens on "Your lines", without controls; search
 * and categories are in "All", where there is something to look for.
 */
@Composable
internal fun GttAlertsDialog(
    selectedLine: String,
    favoriteLines: List<String>,
    lineAlerts: List<ServiceAlertInfo>,
    allAlerts: List<ServiceAlertInfo>,
    longRunningAlerts: List<ServiceAlertInfo> = emptyList(),
    alertsKnown: Boolean = true,
    appNotice: AppNotice? = null,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        focusManager.clearFocus(force = true)
        if (allAlerts.isEmpty() && !isRefreshing) {
            onRefresh()
        }
    }

    val nowSec = remember(allAlerts) { System.currentTimeMillis() / 1000L }
    val normalizedSelected = remember(selectedLine) { selectedLine.trim().uppercase(Locale.ROOT) }
    val favoriteSet = remember(favoriteLines) {
        favoriteLines.map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
    }

    val deduplicatedAll = remember(allAlerts, lineAlerts, nowSec) {
        val mergedSource = ServiceAlertOrganizer.filterOutVehicleCapacityAlerts(
            if (allAlerts.isNotEmpty()) allAlerts else lineAlerts,
        )
        ServiceAlertOrganizer.cleanAndDeduplicate(mergedSource, nowEpochSeconds = nowSec)
    }

    val organized = remember(deduplicatedAll, normalizedSelected, favoriteLines, nowSec) {
        ServiceAlertOrganizer.organize(
            alerts = deduplicatedAll,
            selectedLine = normalizedSelected,
            favoriteLines = favoriteLines,
            nowEpochSeconds = nowSec,
        )
    }

    // Old notices only for the line on screen, and never counted in tabs or header.
    val lineLongRunning = remember(longRunningAlerts, normalizedSelected) {
        longRunningAlerts.filter { ServiceAlertOrganizer.matchesLine(it, normalizedSelected) }
    }

    val mineCount = organized.selectedLineAlerts.size + organized.favoriteLineAlerts.size + organized.networkWideAlerts.size
    // Without a line of one's own, or when no notice is about other lines, the two tabs would be the same list
    val hasTabs = (normalizedSelected.isNotEmpty() || favoriteSet.isNotEmpty()) && organized.otherLineAlerts.isNotEmpty()

    var scopeFilter by rememberSaveable { mutableStateOf(AlertsScopeFilter.MINE) }
    var selectedCategory by rememberSaveable { mutableStateOf<ServiceAlertCategory?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val openAlerts = rememberOpenAlerts()

    val effectiveScope = if (hasTabs) scopeFilter else AlertsScopeFilter.ALL

    val categoryByAlert = remember(deduplicatedAll) {
        HashMap<ServiceAlertInfo, ServiceAlertCategory>(deduplicatedAll.size * 2).apply {
            for (alert in deduplicatedAll) {
                put(alert, alert.classifyCategory())
            }
        }
    }

    val categoryCounts = remember(deduplicatedAll, categoryByAlert) {
        val rawCounts = HashMap<ServiceAlertCategory, Int>(ServiceAlertCategory.entries.size * 2)
        for (alert in deduplicatedAll) {
            val cat = categoryByAlert[alert] ?: alert.classifyCategory()
            rawCounts[cat] = (rawCounts[cat] ?: 0) + 1
        }
        val ordered = LinkedHashMap<ServiceAlertCategory, Int>()
        for (cat in ServiceAlertCategory.entries) {
            val c = rawCounts[cat] ?: 0
            if (c > 0) ordered[cat] = c
        }
        ordered
    }
    // Chosen in "All", where they can be seen: they never hide a notice of the other tab
    val effectiveCategory = selectedCategory?.takeIf { effectiveScope == AlertsScopeFilter.ALL && (categoryCounts[it] ?: 0) > 0 }
    val effectiveQuery = if (effectiveScope == AlertsScopeFilter.ALL) searchQuery else ""

    val normalizedQuery = remember(effectiveQuery) { ServiceAlertOrganizer.normalizeForMatch(effectiveQuery) }
    val rawQueryUpper = remember(effectiveQuery) { effectiveQuery.trim().uppercase(Locale.ROOT) }

    fun matchesAlert(
        alert: ServiceAlertInfo,
        category: ServiceAlertCategory?,
    ): Boolean {
        if (category != null && (categoryByAlert[alert] ?: alert.classifyCategory()) != category) return false
        if (normalizedQuery.isEmpty()) return true
        if (alert.affectedLines.any { lineNameContains(it, rawQueryUpper) }) {
            return true
        }
        if (alert.affectedLines.isEmpty() && (
                "rete".contains(normalizedQuery) ||
                    "tutte".contains(normalizedQuery) ||
                    "network".contains(normalizedQuery) ||
                    "all".contains(normalizedQuery)
                )
        ) {
            return true
        }
        return ServiceAlertOrganizer.normalizeForMatch(alert.headerText).contains(normalizedQuery) ||
            ServiceAlertOrganizer.normalizeForMatch(alert.descriptionText).contains(normalizedQuery)
    }

    val hasAnyVisible = remember(effectiveScope, effectiveCategory, organized, lineLongRunning, normalizedQuery, rawQueryUpper) {
        fun List<ServiceAlertInfo>.hasMatch() = any { matchesAlert(it, effectiveCategory) }
        lineLongRunning.hasMatch() ||
            organized.selectedLineAlerts.hasMatch() ||
            organized.favoriteLineAlerts.hasMatch() ||
            organized.networkWideAlerts.hasMatch() ||
            (effectiveScope == AlertsScopeFilter.ALL && organized.otherLineAlerts.hasMatch())
    }

    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val highestHeaderStyle = remember(organized.selectedLineAlerts, organized.networkWideAlerts, isDarkSurface) {
        (organized.selectedLineAlerts.highestAlertCategory()
            ?: organized.networkWideAlerts.highestAlertCategory()?.takeIf { it == ServiceAlertCategory.CRITICAL })
            ?.visualStyle(isDarkSurface = isDarkSurface)
    }
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val headerAccent = highestHeaderStyle?.accent ?: secondaryAccent

    val scopeOptions = listOf(
        AlertsScopeOption(
            scope = AlertsScopeFilter.MINE,
            label = tr("Le tue linee", "Your lines"),
            count = mineCount,
            accent = primaryAccent,
            testTag = "alerts_scope_mine",
        ),
        AlertsScopeOption(
            scope = AlertsScopeFilter.ALL,
            label = tr("Tutti", "All"),
            count = deduplicatedAll.size,
            accent = secondaryAccent,
            testTag = "alerts_scope_all",
        ),
    )

    // After a failed reading, "Riprova" keeps the message with its light on amber: the window used to jump to full height and back
    var wasRefreshing by remember { mutableStateOf(false) }
    var hasFailed by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing, alertsKnown) {
        if (alertsKnown) hasFailed = false else if (wasRefreshing && !isRefreshing) hasFailed = true
        wasRefreshing = isRefreshing
    }
    val isFirstReading = isRefreshing && !hasFailed

    val shouldFillModalHeight = deduplicatedAll.isNotEmpty() || isFirstReading

    GlassModalDialog(
        onDismissRequest = onDismiss,
        maxWidth = 540.dp,
        maxHeightFraction = 0.84f,
        fillMaxHeight = shouldFillModalHeight,
        contentPadding = PaddingValues(0.dp),
    ) {
        val animatedDismiss = LocalGlassModalDismiss.current ?: onDismiss

        // 1. Cohesive Header matching SelectedBusInspectorCard / SelectedStopArrivalsCard / QuickOneShotAlertDialog
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBadge(
                icon = ToBusIcons.NotificationsActive,
                accent = headerAccent,
                size = 38.dp,
                iconSize = 19.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = tr("Avvisi GTT", "GTT Alerts"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitleText = when {
                    isRefreshing && deduplicatedAll.isEmpty() ->
                        tr("Aggiornamento avvisi…", "Updating alerts…")
                    deduplicatedAll.isEmpty() && !alertsKnown ->
                        tr("Avvisi non disponibili", "Alerts unavailable")
                    deduplicatedAll.isEmpty() ->
                        tr("Nessun avviso attivo o nei prossimi 7 gg", "No active or 7-day alerts")
                    else -> tr("In corso e dei prossimi 7 giorni", "Now and in the next 7 days")
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSubtitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            AlertsHeaderGhostButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = tr("Aggiorna avvisi GTT", "Refresh GTT alerts"),
                tint = if (isRefreshing) headerAccent else TextSubtitle.copy(alpha = 0.82f),
                iconSize = 18.dp,
                spinning = isRefreshing,
                onClick = {
                    if (!isRefreshing) {
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        onRefresh()
                    }
                },
                modifier = Modifier.testTag("refresh_alerts_dialog_button"),
            )
            AlertsHeaderGhostButton(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                tint = TextSubtitle.copy(alpha = 0.88f),
                iconSize = 16.dp,
                showSubtleBackdrop = true,
                onClick = { animatedDismiss() },
                modifier = Modifier.testTag("close_alerts_dialog_button"),
            )
        }

        // Hairline divider separating header identity from controls & content (matches bus inspector)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .height(0.5.dp)
                .background(
                    if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.55f) else Color(0x1AFFFFFF),
                ),
        )

        val bodyState = when {
            isFirstReading && deduplicatedAll.isEmpty() -> "loading"
            deduplicatedAll.isEmpty() -> "empty_all"
            else -> "ready"
        }

        AnimatedContent(
            targetState = bodyState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = shouldFillModalHeight),
            transitionSpec = {
                if (isReducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.985f, animationSpec = tween(200, easing = FastOutSlowInEasing)))
                        .togetherWith(fadeOut(tween(120, easing = FastOutSlowInEasing)))
                        .using(SizeTransform(clip = false))
                }
            },
            label = "gtt_alerts_root_state",
        ) { state ->
            when (state) {
                "loading" -> {
                    val shimmer = rememberGlassShimmerBrush()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (appNotice != null) AppNoticeCard(appNotice)
                        repeat(3) {
                            GlassShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(84.dp),
                                shape = RoundedCornerShape(16.dp),
                                brush = shimmer,
                            )
                        }
                    }
                }

                "empty_all" -> Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (appNotice != null) AppNoticeCard(appNotice, Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp))
                    val emptyShape = RoundedCornerShape(16.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                            .then(
                                if (isExpressive) {
                                    Modifier
                                        .background(GlassRowFill, emptyShape)
                                        .border(0.85.dp, GlassRowBorder, emptyShape)
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, emptyShape)
                                        .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, emptyShape)
                                },
                            )
                            // The area of "Riprova" that answers the finger is taller than its pill: it already leaves room below
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (alertsKnown) 16.dp else 6.dp),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                if (!alertsKnown) SignalLight(signalOf(isBack = false, isRetrying = isRefreshing), height = 58.dp)
                                Text(
                                    // Never claim "no detours" when the alerts could not be read.
                                    text = if (alertsKnown) {
                                        tr(
                                            "Nessuna deviazione o avviso GTT attivo oggi o previsto nella prossima settimana.",
                                            "No GTT diversions or service alerts active today or scheduled for the next week.",
                                        )
                                    } else {
                                        tr(
                                            "Non riesco a leggere gli avvisi GTT: potrebbero esserci deviazioni in corso.",
                                            "Unable to read GTT alerts: there may be diversions in progress.",
                                        )
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextBody,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (!alertsKnown) RetryPill(onClick = onRefresh, modifier = Modifier.testTag("retry_alerts_button"))
                        }
                    }
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 6.dp),
                        ) {
                            if (hasTabs) {
                                AlertsSlidingScopeBar(
                                    options = scopeOptions,
                                    selectedScope = effectiveScope,
                                    onSelect = { next ->
                                        if (scopeFilter != next) {
                                            focusManager.clearFocus()
                                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                            scopeFilter = next
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                )
                            }

                            AnimatedVisibility(
                                visible = effectiveScope == AlertsScopeFilter.ALL && deduplicatedAll.size >= 6,
                                enter = if (isReducedMotion) {
                                    EnterTransition.None
                                } else {
                                    fadeIn(
                                        if (!isExpressive) LiquidGlassMotion.silkyEffects(180)
                                        else tween(170, easing = FastOutSlowInEasing),
                                    ) +
                                        expandVertically(
                                            animationSpec = if (!isExpressive) {
                                                LiquidGlassMotion.silkySpatial()
                                            } else {
                                                spring(dampingRatio = 0.88f, stiffness = 460f)
                                            },
                                            expandFrom = Alignment.Top,
                                        )
                                },
                                exit = if (isReducedMotion) {
                                    ExitTransition.None
                                } else {
                                    fadeOut(
                                        if (!isExpressive) LiquidGlassMotion.silkyEffects(130)
                                        else tween(115, easing = FastOutSlowInEasing),
                                    ) +
                                        shrinkVertically(
                                            animationSpec = if (!isExpressive) {
                                                LiquidGlassMotion.silkySpatial()
                                            } else {
                                                spring(dampingRatio = 0.90f, stiffness = 480f)
                                            },
                                            shrinkTowards = Alignment.Top,
                                        )
                                },
                                label = "alerts_tools_visibility",
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (hasTabs) Spacer(modifier = Modifier.height(10.dp))
                                    AlertsSearchBar(
                                        query = searchQuery,
                                        onQueryChange = { searchQuery = it },
                                        modifier = Modifier.padding(horizontal = 18.dp),
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val categoryListState = rememberLazyListState()
                                    val isCategoriesRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                                    val canCatScrollBackState = remember(categoryListState) {
                                        derivedStateOf { categoryListState.canScrollBackward }
                                    }
                                    val canCatScrollFwdState = remember(categoryListState) {
                                        derivedStateOf { categoryListState.canScrollForward }
                                    }
                                    val hasCatEdgeFade by remember(canCatScrollBackState, canCatScrollFwdState) {
                                        derivedStateOf { canCatScrollBackState.value || canCatScrollFwdState.value }
                                    }
                                    LazyRow(
                                        state = categoryListState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (hasCatEdgeFade) {
                                                    Modifier
                                                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                                        .drawWithCache {
                                                            val leftFadePx = 20.dp.toPx()
                                                            val rightFadePx = 24.dp.toPx()
                                                            val leftBrush = Brush.horizontalGradient(
                                                                colors = listOf(Color.Transparent, Color.Black),
                                                                startX = 0f,
                                                                endX = leftFadePx,
                                                            )
                                                            val rightBrush = Brush.horizontalGradient(
                                                                colors = listOf(Color.Black, Color.Transparent),
                                                                startX = (size.width - rightFadePx).coerceAtLeast(0f),
                                                                endX = size.width,
                                                            )
                                                            onDrawWithContent {
                                                                drawContent()
                                                                val fadeLeft = if (isCategoriesRtl) canCatScrollFwdState.value else canCatScrollBackState.value
                                                                val fadeRight = if (isCategoriesRtl) canCatScrollBackState.value else canCatScrollFwdState.value
                                                                if (fadeLeft && size.width > leftFadePx) {
                                                                    drawRect(
                                                                        brush = leftBrush,
                                                                        topLeft = Offset.Zero,
                                                                        size = Size(leftFadePx, size.height),
                                                                        blendMode = BlendMode.DstIn,
                                                                    )
                                                                }
                                                                if (fadeRight && size.width > rightFadePx) {
                                                                    drawRect(
                                                                        brush = rightBrush,
                                                                        topLeft = Offset(size.width - rightFadePx, 0f),
                                                                        size = Size(rightFadePx, size.height),
                                                                        blendMode = BlendMode.DstIn,
                                                                    )
                                                                }
                                                            }
                                                        }
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                        contentPadding = PaddingValues(start = 18.dp, end = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        item(key = "cat_all") {
                                            FilterGlassChip(
                                                label = tr("Tutti", "All"),
                                                icon = null,
                                                selected = effectiveCategory == null,
                                                accentColor = secondaryAccent,
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    selectedCategory = null
                                                },
                                                modifier = Modifier.testTag("alerts_cat_all"),
                                            )
                                        }
                                        items(categoryCounts.keys.toList(), key = { it.id }) { category ->
                                            val style = category.visualStyle(isDarkSurface = isDarkSurface)
                                            FilterGlassChip(
                                                label = category.label,
                                                icon = style.icon,
                                                selected = effectiveCategory == category,
                                                accentColor = style.softText,
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    selectedCategory = if (effectiveCategory == category) null else category
                                                },
                                                modifier = Modifier.testTag("alerts_cat_${category.id}"),
                                                iconTint = style.softText,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Steady-Height GPU-Composited Viewport (keyed by scope + category + visibility;
                        //    NOT keyed by searchQuery so live typing updates in place without crossfading).
                        val viewportKey = AlertsViewportKey(
                            scope = effectiveScope,
                            category = effectiveCategory,
                            hasVisible = hasAnyVisible,
                        )
                        AnimatedContent(
                            targetState = viewportKey,
                            transitionSpec = {
                                if (isReducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (fadeIn(
                                        if (!isExpressive) LiquidGlassMotion.silkyEffects(185)
                                        else tween(175, easing = FastOutSlowInEasing),
                                    ) +
                                        slideInVertically(
                                            animationSpec = if (!isExpressive) {
                                                LiquidGlassMotion.silkySpatial()
                                            } else {
                                                spring(dampingRatio = 0.86f, stiffness = 460f)
                                            },
                                            initialOffsetY = { 16 },
                                        ))
                                        .togetherWith(
                                            fadeOut(
                                                if (!isExpressive) LiquidGlassMotion.silkyEffects(120)
                                                else tween(110, easing = FastOutSlowInEasing),
                                            ),
                                        )
                                        .using(SizeTransform(clip = false))
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            label = "gtt_alerts_viewport",
                        ) { target ->
                            if (!target.hasVisible) {
                                val emptyFilteredShape = RoundedCornerShape(16.dp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (isExpressive) {
                                                    Modifier
                                                        .background(GlassRowFill, emptyFilteredShape)
                                                        .border(0.85.dp, GlassRowBorder, emptyFilteredShape)
                                                } else {
                                                    Modifier
                                                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, emptyFilteredShape)
                                                        .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, emptyFilteredShape)
                                                },
                                            )
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = if (normalizedQuery.isNotEmpty()) {
                                                tr("Nessun avviso trovato per \"$searchQuery\".", "No alerts found for \"$searchQuery\".")
                                            } else if (target.scope == AlertsScopeFilter.MINE) {
                                                tr("Nessun avviso sulle tue linee.", "No alerts on your lines.")
                                            } else {
                                                tr("Nessun avviso corrisponde ai filtri selezionati.", "No alerts match the selected filters.")
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextBody,
                                        )
                                        run {
                                            val resetInt = remember { MutableInteractionSource() }
                                            val resetShape = RoundedCornerShape(999.dp)
                                            Box(
                                                modifier = Modifier
                                                    .heightIn(min = 40.dp)
                                                    .glassInteractive(
                                                        interactionSource = resetInt,
                                                        enableHoverScale = false,
                                                        hapticKind = LightHapticKind.TAP_SOFT,
                                                    ) {
                                                        focusManager.clearFocus()
                                                        scopeFilter = AlertsScopeFilter.ALL
                                                        selectedCategory = null
                                                        searchQuery = ""
                                                    }
                                                    .clip(resetShape)
                                                    .background(GlassRowActiveFill, resetShape)
                                                    .then(
                                                        if (isExpressive) {
                                                            Modifier.border(0.9.dp, GlassRowActiveBorder, resetShape)
                                                        } else {
                                                            Modifier
                                                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, resetShape)
                                                                .border(0.95.dp, LiquidGlassBrushes.TrackRimBrush, resetShape)
                                                                .liquidGlassSpecularPress(resetInt)
                                                        },
                                                    )
                                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                                                    .testTag("alerts_reset_filters_button"),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = tr("Mostra tutti gli avvisi", "Show all alerts"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = TextPrimary,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                fun shown(alerts: List<ServiceAlertInfo>) = alerts.filter { matchesAlert(it, target.category) }
                                val lists = remember(target, organized, lineLongRunning, normalizedQuery, rawQueryUpper) {
                                    OrganizedServiceAlerts(
                                        selectedLineAlerts = shown(organized.selectedLineAlerts),
                                        favoriteLineAlerts = shown(organized.favoriteLineAlerts),
                                        networkWideAlerts = shown(organized.networkWideAlerts),
                                        otherLineAlerts = if (target.scope == AlertsScopeFilter.ALL) shown(organized.otherLineAlerts) else emptyList(),
                                    )
                                }
                                val targetLongRunning = remember(target, lineLongRunning, normalizedQuery, rawQueryUpper) { shown(lineLongRunning) }
                                var longRunningExpanded by rememberSaveable(normalizedSelected) { mutableStateOf(false) }

                                // Fresh LazyListState per scope/category guarantees every switch opens cleanly at index 0
                                val listState = rememberLazyListState()
                                val canScrollUp by remember(listState) {
                                    derivedStateOf { listState.canScrollBackward }
                                }
                                val canScrollDown by remember(listState) {
                                    derivedStateOf { listState.canScrollForward }
                                }

                                val modalSurface = colorScheme.surfaceContainerHigh
                                val scrollbarTrackColor = if (isExpressive) {
                                    colorScheme.outlineVariant.copy(alpha = 0.35f)
                                } else {
                                    Color.White.copy(alpha = 0.08f)
                                }
                                val topFadeBrush = remember(isExpressive, modalSurface) {
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            if (isExpressive) modalSurface else Color(0xF311141E),
                                            Color.Transparent,
                                        ),
                                    )
                                }
                                val bottomFadeBrush = remember(isExpressive, modalSurface) {
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            if (isExpressive) modalSurface else Color(0xF50C0F17),
                                        ),
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            drawContent()
                                            val layoutInfo = listState.layoutInfo
                                            val totalItems = layoutInfo.totalItemsCount
                                            val visibleCount = layoutInfo.visibleItemsInfo.size
                                            if (totalItems > visibleCount && visibleCount > 0 && size.height > 40f) {
                                                val barWidth = 2.5.dp.toPx()
                                                val vPad = 14.dp.toPx()
                                                val trackHeight = (size.height - vPad * 2f).coerceAtLeast(24f)
                                                val thumbFraction = (visibleCount.toFloat() / totalItems.toFloat()).coerceIn(0.16f, 0.78f)
                                                val thumbHeight = (trackHeight * thumbFraction)
                                                    .coerceAtLeast(24.dp.toPx())
                                                    .coerceAtMost(trackHeight)
                                                val maxFirstIndex = (totalItems - visibleCount).coerceAtLeast(1)
                                                val progress = (listState.firstVisibleItemIndex.toFloat() / maxFirstIndex.toFloat())
                                                    .coerceIn(0f, 1f)
                                                val thumbY = vPad + (trackHeight - thumbHeight) * progress
                                                val barX = size.width - barWidth - 6.dp.toPx()
                                                val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                                                drawRoundRect(
                                                    color = scrollbarTrackColor,
                                                    topLeft = Offset(barX, vPad),
                                                    size = Size(barWidth, trackHeight),
                                                    cornerRadius = radius,
                                                )
                                                drawRoundRect(
                                                    color = secondaryAccent.copy(alpha = 0.62f),
                                                    topLeft = Offset(barX, thumbY),
                                                    size = Size(barWidth, thumbHeight),
                                                    cornerRadius = radius,
                                                )
                                            }
                                        },
                                ) {
                                    CompositionLocalProvider(LocalOpenAlerts provides openAlerts) {
                                        LazyColumn(
                                            state = listState,
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 10.dp),
                                            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 18.dp),
                                        ) {
                                            if (appNotice != null) {
                                                item(key = "app_notice") { AppNoticeCard(appNotice, Modifier.padding(bottom = 6.dp)) }
                                            }
                                            alertSectionBlock(
                                                sectionKey = "sec_active",
                                                title = "${tr("Linea", "Line")} ${lineDisplayName(normalizedSelected)}",
                                                icon = ToBusIcons.DirectionsBus,
                                                alerts = lists.selectedLineAlerts,
                                                selectedLine = normalizedSelected,
                                                favoriteSet = favoriteSet,
                                                nowSec = nowSec,
                                                highlightForLine = true,
                                                isFavorites = false,
                                                categoryByAlert = categoryByAlert,
                                            )
                                            longRunningAlertsBlock(
                                                alerts = targetLongRunning,
                                                expanded = longRunningExpanded,
                                                onToggle = { longRunningExpanded = !longRunningExpanded },
                                                selectedLine = normalizedSelected,
                                                favoriteSet = favoriteSet,
                                                nowSec = nowSec,
                                            )
                                            alertSectionBlock(
                                                sectionKey = "sec_favorites",
                                                title = tr("Linee preferite", "Favorite lines"),
                                                icon = Icons.Rounded.Star,
                                                alerts = lists.favoriteLineAlerts,
                                                selectedLine = normalizedSelected,
                                                favoriteSet = favoriteSet,
                                                nowSec = nowSec,
                                                highlightForLine = false,
                                                isFavorites = true,
                                                categoryByAlert = categoryByAlert,
                                            )
                                            alertSectionBlock(
                                                sectionKey = "sec_network",
                                                title = tr("Tutta la rete GTT", "Entire GTT network"),
                                                icon = ToBusIcons.MapRounded,
                                                alerts = lists.networkWideAlerts,
                                                selectedLine = normalizedSelected,
                                                favoriteSet = favoriteSet,
                                                nowSec = nowSec,
                                                highlightForLine = false,
                                                isFavorites = false,
                                                categoryByAlert = categoryByAlert,
                                            )
                                            alertSectionBlock(
                                                sectionKey = "sec_other",
                                                title = tr("Altre linee", "Other lines"),
                                                icon = ToBusIcons.DirectionsBus,
                                                alerts = lists.otherLineAlerts,
                                                selectedLine = normalizedSelected,
                                                favoriteSet = favoriteSet,
                                                nowSec = nowSec,
                                                highlightForLine = false,
                                                isFavorites = false,
                                                categoryByAlert = categoryByAlert,
                                            )
                                        }
                                    }

                                    if (canScrollUp) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .fillMaxWidth()
                                                .height(18.dp)
                                                .background(topFadeBrush),
                                        )
                                    }
                                    if (canScrollDown) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(28.dp)
                                                .background(bottomFadeBrush),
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
}
