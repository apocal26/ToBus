package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.example.R
import com.example.data.model.ServiceAlertCategory
import com.example.data.model.ServiceAlertInfo
import com.example.data.model.ServiceAlertOrganizer
import com.example.data.model.highestAlertCategory
import com.example.data.model.tr
import com.example.ui.glass.AccentIconBadge
import com.example.ui.glass.GlassModalDialog
import com.example.ui.glass.GlassShimmerBox
import com.example.ui.glass.LightHapticKind
import com.example.ui.glass.LocalGlassModalDismiss
import com.example.ui.glass.glassInteractive
import com.example.ui.glass.glassSpring
import com.example.ui.glass.glassTactileSpring
import com.example.ui.glass.performLightHaptic
import com.example.ui.glass.rememberGlassShimmerBrush
import com.example.ui.icons.ToBusIcons
import com.example.ui.theme.GlassPillBorder
import com.example.ui.theme.GlassPillFill
import com.example.ui.theme.GlassRowActiveBorder
import com.example.ui.theme.GlassRowActiveFill
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.GlassSliderBottom
import com.example.ui.theme.GlassSliderMid
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.ToBusThemeTokens
import com.example.ui.theme.visualStyle
import java.util.Locale

private enum class AlertsScopeFilter {
    ALL,
    ACTIVE_LINE,
    FAVORITES,
    NETWORK_WIDE,
}

private data class AlertsScopeOption(
    val scope: AlertsScopeFilter,
    val fullLabel: String,
    val compactLabel: String,
    val count: Int,
    val accent: Color,
    val testTag: String,
)

private data class AlertsViewportKey(
    val scope: AlertsScopeFilter,
    val category: ServiceAlertCategory?,
    val hasVisible: Boolean,
)

/**
 * Optically centered Liquid Glass modal displaying deduplicated GTT service alerts.
 * Matches the app's design language across inspector cards, sheets, and segmented controls:
 * - Signature [AccentIconBadge] + ghost action buttons + hairline divider.
 * - Single elastic sliding Liquid Glass scope control ([AlertsSlidingScopeBar]) using [glassSpring].
 * - Slim recessed search pill + quiet borderless dot category filters.
 * - Locked modal geometry across scope/filter switches, clean crossfade transitions, subtle edge fade,
 *   and accent scrollbar thumb.
 */
@Composable
internal fun GttAlertsDialog(
    selectedLine: String,
    favoriteLines: List<String>,
    lineAlerts: List<ServiceAlertInfo>,
    allAlerts: List<ServiceAlertInfo>,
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
        val mergedSource = if (allAlerts.isNotEmpty()) allAlerts else lineAlerts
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

    val allFavoritesCount = remember(deduplicatedAll, favoriteSet) {
        if (favoriteSet.isEmpty()) 0
        else deduplicatedAll.count { alert ->
            favoriteSet.any { fav -> ServiceAlertOrganizer.matchesLine(alert, fav) }
        }
    }

    var scopeFilter by rememberSaveable { mutableStateOf(AlertsScopeFilter.ALL) }
    var selectedCategory by rememberSaveable { mutableStateOf<ServiceAlertCategory?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val effectiveScope = when {
        scopeFilter == AlertsScopeFilter.ACTIVE_LINE && normalizedSelected.isEmpty() -> AlertsScopeFilter.ALL
        scopeFilter == AlertsScopeFilter.FAVORITES && favoriteSet.isEmpty() -> AlertsScopeFilter.ALL
        scopeFilter == AlertsScopeFilter.NETWORK_WIDE && organized.networkWideAlerts.isEmpty() -> AlertsScopeFilter.ALL
        else -> scopeFilter
    }

    val scopeAlerts = remember(effectiveScope, organized, deduplicatedAll, favoriteSet) {
        when (effectiveScope) {
            AlertsScopeFilter.ALL -> organized.allOrdered
            AlertsScopeFilter.ACTIVE_LINE -> organized.selectedLineAlerts
            AlertsScopeFilter.FAVORITES -> deduplicatedAll.filter { alert ->
                favoriteSet.any { fav -> ServiceAlertOrganizer.matchesLine(alert, fav) }
            }
            AlertsScopeFilter.NETWORK_WIDE -> organized.networkWideAlerts
        }
    }

    val categoryCounts = remember(scopeAlerts) {
        val counts = LinkedHashMap<ServiceAlertCategory, Int>()
        for (cat in ServiceAlertCategory.entries) {
            val c = scopeAlerts.count { it.classifyCategory() == cat }
            if (c > 0) counts[cat] = c
        }
        counts
    }
    val effectiveCategory = selectedCategory?.takeIf { (categoryCounts[it] ?: 0) > 0 }

    val normalizedQuery = remember(searchQuery) { ServiceAlertOrganizer.normalizeForMatch(searchQuery) }
    val rawQueryUpper = remember(searchQuery) { searchQuery.trim().uppercase(Locale.ROOT) }

    fun matchesAlert(
        alert: ServiceAlertInfo,
        category: ServiceAlertCategory?,
    ): Boolean {
        if (category != null && alert.classifyCategory() != category) return false
        if (normalizedQuery.isEmpty()) return true
        if (alert.affectedLines.any { it.equals(rawQueryUpper, ignoreCase = true) || it.contains(rawQueryUpper, ignoreCase = true) }) {
            return true
        }
        if (alert.affectedLines.isEmpty() && ("rete".contains(normalizedQuery) || "tutte".contains(normalizedQuery))) {
            return true
        }
        return ServiceAlertOrganizer.normalizeForMatch(alert.headerText).contains(normalizedQuery) ||
            ServiceAlertOrganizer.normalizeForMatch(alert.descriptionText).contains(normalizedQuery)
    }

    val hasAnyVisible = remember(
        effectiveScope,
        effectiveCategory,
        organized,
        scopeAlerts,
        normalizedQuery,
        rawQueryUpper,
    ) {
        if (effectiveScope == AlertsScopeFilter.ALL) {
            organized.selectedLineAlerts.any { matchesAlert(it, effectiveCategory) } ||
                organized.favoriteLineAlerts.any { matchesAlert(it, effectiveCategory) } ||
                organized.networkWideAlerts.any { matchesAlert(it, effectiveCategory) } ||
                organized.otherLineAlerts.any { matchesAlert(it, effectiveCategory) }
        } else {
            scopeAlerts.any { matchesAlert(it, effectiveCategory) }
        }
    }

    val highestHeaderStyle = remember(organized.selectedLineAlerts, organized.networkWideAlerts) {
        (organized.selectedLineAlerts.highestAlertCategory()
            ?: organized.networkWideAlerts.highestAlertCategory()?.takeIf { it == ServiceAlertCategory.CRITICAL })
            ?.visualStyle()
    }
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val headerAccent = highestHeaderStyle?.accent ?: secondaryAccent
    val headerSubtitleColor = highestHeaderStyle?.softText ?: TextSubtitle

    val scopeOptions = remember(
        deduplicatedAll.size,
        normalizedSelected,
        organized.selectedLineAlerts.size,
        favoriteSet.size,
        allFavoritesCount,
        organized.networkWideAlerts.size,
        primaryAccent,
        secondaryAccent,
        highestHeaderStyle,
    ) {
        buildList {
            add(
                AlertsScopeOption(
                    scope = AlertsScopeFilter.ALL,
                    fullLabel = tr("Tutti", "All"),
                    compactLabel = tr("Tutti", "All"),
                    count = deduplicatedAll.size,
                    accent = secondaryAccent,
                    testTag = "alerts_scope_all",
                ),
            )
            if (normalizedSelected.isNotEmpty()) {
                add(
                    AlertsScopeOption(
                        scope = AlertsScopeFilter.ACTIVE_LINE,
                        fullLabel = "${tr("Linea", "Line")} $normalizedSelected",
                        compactLabel = "L. $normalizedSelected",
                        count = organized.selectedLineAlerts.size,
                        accent = highestHeaderStyle?.accent ?: primaryAccent,
                        testTag = "alerts_scope_active_line",
                    ),
                )
            }
            if (favoriteSet.isNotEmpty()) {
                add(
                    AlertsScopeOption(
                        scope = AlertsScopeFilter.FAVORITES,
                        fullLabel = tr("Preferite", "Favorites"),
                        compactLabel = tr("Pref.", "Favs"),
                        count = allFavoritesCount,
                        accent = primaryAccent,
                        testTag = "alerts_scope_favorites",
                    ),
                )
            }
            if (organized.networkWideAlerts.isNotEmpty()) {
                add(
                    AlertsScopeOption(
                        scope = AlertsScopeFilter.NETWORK_WIDE,
                        fullLabel = tr("Rete", "Network"),
                        compactLabel = tr("Rete", "Net"),
                        count = organized.networkWideAlerts.size,
                        accent = secondaryAccent,
                        testTag = "alerts_scope_network",
                    ),
                )
            }
        }
    }

    val shouldFillModalHeight = deduplicatedAll.isNotEmpty() || isRefreshing

    GlassModalDialog(
        onDismissRequest = {
            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
            onDismiss()
        },
        accentTint = headerAccent,
        maxWidth = 540.dp,
        maxHeightFraction = 0.84f,
        fillMaxHeight = shouldFillModalHeight,
        contentPadding = PaddingValues(0.dp),
    ) {
        val animatedDismiss = LocalGlassModalDismiss.current ?: {
            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
            onDismiss()
        }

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
                    deduplicatedAll.isEmpty() ->
                        tr("Nessun avviso attivo o nei prossimi 7 gg", "No active or 7-day alerts")
                    else -> buildList {
                        if (organized.selectedLineAlerts.isNotEmpty()) {
                            add("${organized.selectedLineAlerts.size} ${tr("su Linea", "on Line")} $normalizedSelected")
                        }
                        if (organized.networkWideAlerts.isNotEmpty()) {
                            add("${organized.networkWideAlerts.size} ${tr("rete", "network")}")
                        }
                        add("${deduplicatedAll.size} ${tr("attivi", "active")}")
                    }.joinToString(" · ")
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelMedium,
                    color = headerSubtitleColor.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            AlertsHeaderGhostButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = tr("Aggiorna avvisi GTT", "Refresh GTT alerts"),
                tint = if (isRefreshing) headerAccent else TextSubtitle.copy(alpha = 0.82f),
                iconSize = 19.dp,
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
                tint = TextSubtitle.copy(alpha = 0.90f),
                iconSize = 17.dp,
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
                .background(Color(0x1AFFFFFF)),
        )

        val bodyState = when {
            isRefreshing && deduplicatedAll.isEmpty() -> "loading"
            deduplicatedAll.isEmpty() -> "empty_all"
            else -> "ready"
        }

        AnimatedContent(
            targetState = bodyState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = shouldFillModalHeight),
            transitionSpec = {
                (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.985f, animationSpec = tween(200, easing = FastOutSlowInEasing)))
                    .togetherWith(fadeOut(tween(120, easing = FastOutSlowInEasing)))
                    .using(SizeTransform(clip = false))
            },
            label = "gtt_alerts_root_state",
        ) { state ->
            when (state) {
                "loading" -> {
                    val shimmer = rememberGlassShimmerBrush()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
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

                "empty_all" -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                            .background(GlassRowFill, RoundedCornerShape(16.dp))
                            .border(0.85.dp, GlassRowBorder, RoundedCornerShape(16.dp))
                            .padding(16.dp),
                    ) {
                        Text(
                            text = tr(
                                "Nessuna deviazione o avviso GTT attivo oggi o previsto nella prossima settimana.",
                                "No GTT diversions or service alerts active today or scheduled for the next week.",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextBody,
                        )
                    }
                }

                else -> {
                    // Snapshot last multi-category map so collapsing AnimatedVisibility never snaps empty mid-exit
                    var lastMultiCategoryCounts by remember { mutableStateOf(categoryCounts) }
                    if (categoryCounts.size >= 2) {
                        lastMultiCategoryCounts = categoryCounts
                    }
                    val displayedCategoryCounts = if (categoryCounts.size >= 2) {
                        categoryCounts
                    } else {
                        lastMultiCategoryCounts
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // 2. Controls Cluster: Single Elastic Sliding Glass Scope Bar + Slim Search + Quiet Dot Filters
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 6.dp),
                        ) {
                            if (scopeOptions.size >= 2) {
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

                            if (deduplicatedAll.size >= 6) {
                                if (scopeOptions.size >= 2) {
                                    Spacer(modifier = Modifier.height(9.dp))
                                }
                                AlertsSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                )
                            }

                            // Spacer lives inside AnimatedVisibility so vertical collapse glides smoothly down to 0px
                            AnimatedVisibility(
                                visible = categoryCounts.size >= 2,
                                enter = fadeIn(tween(170, easing = FastOutSlowInEasing)) +
                                    expandVertically(
                                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
                                        expandFrom = Alignment.Top,
                                    ),
                                exit = fadeOut(tween(115, easing = FastOutSlowInEasing)) +
                                    shrinkVertically(
                                        animationSpec = spring(dampingRatio = 0.90f, stiffness = 480f),
                                        shrinkTowards = Alignment.Top,
                                    ),
                                label = "alerts_category_strip_visibility",
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (scopeOptions.size >= 2 || deduplicatedAll.size >= 6) {
                                        Spacer(modifier = Modifier.height(9.dp))
                                    }
                                    LazyRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = 18.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        item(key = "cat_all") {
                                            AlertCategoryDotFilter(
                                                label = tr("Tutte", "All"),
                                                count = null,
                                                dotColor = null,
                                                selected = effectiveCategory == null,
                                                accent = secondaryAccent,
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    if (selectedCategory != null) {
                                                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                                        selectedCategory = null
                                                    }
                                                },
                                                testTag = "alerts_cat_all",
                                            )
                                        }
                                        items(displayedCategoryCounts.entries.toList(), key = { it.key.id }) { (category, count) ->
                                            val style = category.visualStyle()
                                            AlertCategoryDotFilter(
                                                label = category.label,
                                                count = count,
                                                dotColor = style.accent,
                                                selected = effectiveCategory == category,
                                                accent = style.accent,
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                                    selectedCategory = if (effectiveCategory == category) null else category
                                                },
                                                testTag = "alerts_cat_${category.id}",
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
                                (fadeIn(tween(175, easing = FastOutSlowInEasing)) +
                                    slideInVertically(
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
                                        initialOffsetY = { 16 },
                                    ))
                                    .togetherWith(fadeOut(tween(110, easing = FastOutSlowInEasing)))
                                    .using(SizeTransform(clip = false))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            label = "gtt_alerts_viewport",
                        ) { target ->
                            if (!target.hasVisible) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GlassRowFill, RoundedCornerShape(16.dp))
                                            .border(0.85.dp, GlassRowBorder, RoundedCornerShape(16.dp))
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = if (normalizedQuery.isNotEmpty()) {
                                                tr("Nessun avviso trovato per \"$searchQuery\".", "No alerts found for \"$searchQuery\".")
                                            } else if (target.scope == AlertsScopeFilter.ACTIVE_LINE) {
                                                tr("Nessun avviso specifico attivo per la Linea $normalizedSelected.", "No specific active alerts for Line $normalizedSelected.")
                                            } else {
                                                tr("Nessun avviso corrisponde ai filtri selezionati.", "No alerts match the selected filters.")
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextBody,
                                        )
                                        if (target.scope != AlertsScopeFilter.ALL || target.category != null || searchQuery.isNotEmpty()) {
                                            val resetInt = remember { MutableInteractionSource() }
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
                                                    .background(GlassRowActiveFill, RoundedCornerShape(999.dp))
                                                    .border(0.9.dp, GlassRowActiveBorder, RoundedCornerShape(999.dp))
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
                                // Compute lists scoped to `target` so the outgoing pane stays frozen during fade-out
                                val targetSelected = remember(target.category, organized.selectedLineAlerts, normalizedQuery, rawQueryUpper) {
                                    organized.selectedLineAlerts.filter { matchesAlert(it, target.category) }
                                }
                                val targetFavorites = remember(target.category, organized.favoriteLineAlerts, normalizedQuery, rawQueryUpper) {
                                    organized.favoriteLineAlerts.filter { matchesAlert(it, target.category) }
                                }
                                val targetNetwork = remember(target.category, organized.networkWideAlerts, normalizedQuery, rawQueryUpper) {
                                    organized.networkWideAlerts.filter { matchesAlert(it, target.category) }
                                }
                                val targetOther = remember(target.category, organized.otherLineAlerts, normalizedQuery, rawQueryUpper) {
                                    organized.otherLineAlerts.filter { matchesAlert(it, target.category) }
                                }
                                val targetScopedFlat = remember(
                                    target.scope,
                                    target.category,
                                    organized,
                                    deduplicatedAll,
                                    favoriteSet,
                                    normalizedQuery,
                                    rawQueryUpper,
                                ) {
                                    val base = when (target.scope) {
                                        AlertsScopeFilter.ALL -> organized.allOrdered
                                        AlertsScopeFilter.ACTIVE_LINE -> organized.selectedLineAlerts
                                        AlertsScopeFilter.FAVORITES -> deduplicatedAll.filter { alert ->
                                            favoriteSet.any { fav -> ServiceAlertOrganizer.matchesLine(alert, fav) }
                                        }
                                        AlertsScopeFilter.NETWORK_WIDE -> organized.networkWideAlerts
                                    }
                                    base.filter { matchesAlert(it, target.category) }
                                }

                                // Fresh LazyListState per scope/category guarantees every switch opens cleanly at index 0
                                val listState = rememberLazyListState()
                                val canScrollUp by remember(listState) {
                                    derivedStateOf { listState.canScrollBackward }
                                }
                                val canScrollDown by remember(listState) {
                                    derivedStateOf { listState.canScrollForward }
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
                                                val vPad = 10.dp.toPx()
                                                val trackHeight = (size.height - vPad * 2f).coerceAtLeast(24f)
                                                val thumbFraction = (visibleCount.toFloat() / totalItems.toFloat()).coerceIn(0.16f, 0.78f)
                                                val thumbHeight = (trackHeight * thumbFraction)
                                                    .coerceAtLeast(24.dp.toPx())
                                                    .coerceAtMost(trackHeight)
                                                val maxFirstIndex = (totalItems - visibleCount).coerceAtLeast(1)
                                                val progress = (listState.firstVisibleItemIndex.toFloat() / maxFirstIndex.toFloat())
                                                    .coerceIn(0f, 1f)
                                                val thumbY = vPad + (trackHeight - thumbHeight) * progress
                                                val barX = size.width - barWidth - 5.dp.toPx()
                                                val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                                                drawRoundRect(
                                                    color = Color.White.copy(alpha = 0.08f),
                                                    topLeft = Offset(barX, vPad),
                                                    size = Size(barWidth, trackHeight),
                                                    cornerRadius = radius,
                                                )
                                                drawRoundRect(
                                                    color = headerAccent.copy(alpha = 0.62f),
                                                    topLeft = Offset(barX, thumbY),
                                                    size = Size(barWidth, thumbHeight),
                                                    cornerRadius = radius,
                                                )
                                            }
                                        },
                                ) {
                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                            .drawWithContent {
                                                drawContent()
                                                val topFadePx = 16.dp.toPx().coerceAtMost(size.height * 0.2f)
                                                val bottomFadePx = 28.dp.toPx().coerceAtMost(size.height * 0.25f)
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
                                            },
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 18.dp),
                                    ) {
                                        if (target.scope == AlertsScopeFilter.ALL) {
                                            var isFirstSection = true
                                            if (targetSelected.isNotEmpty()) {
                                                alertSectionBlock(
                                                    sectionKey = "sec_active",
                                                    title = "${tr("Linea", "Line")} $normalizedSelected",
                                                    countLabel = tr("Linea attiva", "Active line"),
                                                    accent = highestHeaderStyle?.accent ?: secondaryAccent,
                                                    alerts = targetSelected,
                                                    selectedLine = normalizedSelected,
                                                    favoriteSet = favoriteSet,
                                                    nowSec = nowSec,
                                                    highlightForLine = true,
                                                    showNetworkBadgeOnCards = false,
                                                    isFirstSection = isFirstSection,
                                                )
                                                isFirstSection = false
                                            }
                                            if (targetFavorites.isNotEmpty()) {
                                                alertSectionBlock(
                                                    sectionKey = "sec_favorites",
                                                    title = tr("Linee preferite", "Favorite lines"),
                                                    countLabel = "${targetFavorites.size}",
                                                    accent = primaryAccent,
                                                    alerts = targetFavorites,
                                                    selectedLine = normalizedSelected,
                                                    favoriteSet = favoriteSet,
                                                    nowSec = nowSec,
                                                    highlightForLine = false,
                                                    showNetworkBadgeOnCards = false,
                                                    isFirstSection = isFirstSection,
                                                )
                                                isFirstSection = false
                                            }
                                            if (targetNetwork.isNotEmpty()) {
                                                alertSectionBlock(
                                                    sectionKey = "sec_network",
                                                    title = tr("Tutta la rete GTT", "Entire GTT network"),
                                                    countLabel = "${targetNetwork.size}",
                                                    accent = secondaryAccent,
                                                    alerts = targetNetwork,
                                                    selectedLine = normalizedSelected,
                                                    favoriteSet = favoriteSet,
                                                    nowSec = nowSec,
                                                    highlightForLine = false,
                                                    showNetworkBadgeOnCards = false,
                                                    isFirstSection = isFirstSection,
                                                )
                                                isFirstSection = false
                                            }
                                            if (targetOther.isNotEmpty()) {
                                                alertSectionBlock(
                                                    sectionKey = "sec_other",
                                                    title = tr("Altre linee", "Other lines"),
                                                    countLabel = "${targetOther.size}",
                                                    accent = TextSubtitle,
                                                    alerts = targetOther,
                                                    selectedLine = normalizedSelected,
                                                    favoriteSet = favoriteSet,
                                                    nowSec = nowSec,
                                                    highlightForLine = false,
                                                    showNetworkBadgeOnCards = false,
                                                    isFirstSection = isFirstSection,
                                                )
                                            }
                                        } else {
                                            items(
                                                items = targetScopedFlat,
                                                key = { "flat_${it.id}_${it.headerText.hashCode()}" },
                                            ) { alert ->
                                                AlertItemCard(
                                                    alert = alert,
                                                    selectedLine = normalizedSelected,
                                                    favoriteSet = favoriteSet,
                                                    nowSec = nowSec,
                                                    highlightForLine = target.scope == AlertsScopeFilter.ACTIVE_LINE,
                                                    showNetworkBadge = target.scope != AlertsScopeFilter.NETWORK_WIDE,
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
    }
}

private fun LazyListScope.alertSectionBlock(
    sectionKey: String,
    title: String,
    countLabel: String,
    accent: Color,
    alerts: List<ServiceAlertInfo>,
    selectedLine: String,
    favoriteSet: Set<String>,
    nowSec: Long,
    highlightForLine: Boolean,
    showNetworkBadgeOnCards: Boolean,
    isFirstSection: Boolean,
) {
    item(key = "${sectionKey}_header") {
        AlertSectionHeader(
            title = title,
            countLabel = countLabel,
            accent = accent,
            topSpacing = if (isFirstSection) 2.dp else 10.dp,
        )
    }
    items(
        items = alerts,
        key = { "${sectionKey}_${it.id}_${it.headerText.hashCode()}" },
    ) { alert ->
        AlertItemCard(
            alert = alert,
            selectedLine = selectedLine,
            favoriteSet = favoriteSet,
            nowSec = nowSec,
            highlightForLine = highlightForLine,
            showNetworkBadge = showNetworkBadgeOnCards,
        )
    }
}

@Composable
private fun AlertSectionHeader(
    title: String,
    countLabel: String,
    accent: Color,
    topSpacing: Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topSpacing, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(accent, CircleShape),
        )
        Text(
            text = title.uppercase(Locale.ITALIAN),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
            ),
            color = if (accent == TextSubtitle) TextSubtitle else accent,
        )
        Text(
            text = "· $countLabel",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
    }
}

/**
 * Elastic Sliding Liquid Glass Scope Selector matching [com.example.ui.glass.SlidingGlassSegmentedControl]
 * and [com.example.ui.components.LinePickerSheet]'s segmented switcher (zero stacked rounded boxes).
 */
@Composable
private fun AlertsSlidingScopeBar(
    options: List<AlertsScopeOption>,
    selectedScope: AlertsScopeFilter,
    onSelect: (AlertsScopeFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val selectedIndex = options.indexOfFirst { it.scope == selectedScope }.coerceAtLeast(0)
    val selectedAccent by animateColorAsState(
        targetValue = options[selectedIndex].accent,
        animationSpec = tween(durationMillis = 220),
        label = "alerts_scope_accent",
    )
    val pillShape = RoundedCornerShape(999.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(pillShape)
            .background(GlassPillFill, pillShape)
            .border(1.dp, GlassPillBorder, pillShape)
            .padding(3.5.dp),
    ) {
        val density = LocalDensity.current
        val slotWidth = maxWidth / options.size
        val slotWidthPx = with(density) { slotWidth.toPx() }
        val useCompactLabels = slotWidth < 86.dp
        val indicatorOffsetPx by animateFloatAsState(
            targetValue = slotWidthPx * selectedIndex,
            animationSpec = glassSpring(),
            label = "alerts_scope_indicator_x",
        )

        // Elastic sliding translucent glass capsule driven purely on GPU translationX
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = indicatorOffsetPx }
                .width(slotWidth)
                .fillMaxHeight()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            selectedAccent.copy(alpha = 0.24f),
                            GlassSliderMid,
                            GlassSliderBottom,
                        ),
                    ),
                    shape = pillShape,
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            selectedAccent.copy(alpha = 0.64f),
                            Color.White.copy(alpha = 0.18f),
                            selectedAccent.copy(alpha = 0.34f),
                        ),
                    ),
                    shape = pillShape,
                ),
        )

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, option ->
                val isSelected = idx == selectedIndex
                val interaction = remember(option.testTag) { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val labelScale by animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.94f
                        isSelected -> 1.02f
                        else -> 1f
                    },
                    animationSpec = glassTactileSpring(),
                    label = "alerts_scope_label_scale",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) TextPrimary else TextSubtitle.copy(alpha = 0.85f),
                    animationSpec = tween(durationMillis = 160),
                    label = "alerts_scope_label_color",
                )
                val countColor by animateColorAsState(
                    targetValue = if (isSelected) option.accent else TextTertiary,
                    animationSpec = tween(durationMillis = 160),
                    label = "alerts_scope_count_color",
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag(option.testTag)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelect(option.scope) },
                        )
                        .padding(horizontal = 4.dp)
                        .graphicsLayer {
                            scaleX = labelScale
                            scaleY = labelScale
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                ) {
                    Text(
                        text = if (useCompactLabels) option.compactLabel else option.fullLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = if (useCompactLabels) 11.5.sp else 12.sp,
                        ),
                        color = labelColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (option.count > 0) {
                        Text(
                            text = option.count.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.5.sp,
                            ),
                            color = countColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertCategoryDotFilter(
    label: String,
    count: Int?,
    dotColor: Color?,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val interaction = remember(testTag) { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "cat_filter_bg",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) TextPrimary else TextSubtitle.copy(alpha = 0.85f),
        animationSpec = tween(durationMillis = 180),
        label = "cat_filter_text",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1.25f else 1f,
        animationSpec = glassTactileSpring(),
        label = "cat_filter_dot_scale",
    )
    Row(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .glassInteractive(interaction, enableHoverScale = false, onClick = onClick)
            .background(bgColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                    }
                    .background(dotColor, CircleShape),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = labelColor,
            maxLines = 1,
        )
        if (count != null) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) labelColor.copy(alpha = 0.78f) else TextTertiary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AlertsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    val focusInteraction = remember { MutableInteractionSource() }
    val rowInteraction = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    // Prevent Android Dialog's initial window focus traversal from auto-focusing the search field on open
    var focusArmed by remember { mutableStateOf(false) }
    var pendingFocusRequest by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(220L)
        focusArmed = true
    }
    LaunchedEffect(focusArmed, pendingFocusRequest) {
        if (focusArmed && pendingFocusRequest) {
            pendingFocusRequest = false
            focusRequester.requestFocus()
        }
    }
    val isFocused by focusInteraction.collectIsFocusedAsState()
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) secondaryAccent.copy(alpha = 0.62f) else Color(0x1EFFFFFF),
        animationSpec = tween(durationMillis = 180),
        label = "alerts_search_border",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isFocused) secondaryAccent else TextSubtitle.copy(alpha = 0.75f),
        animationSpec = tween(durationMillis = 180),
        label = "alerts_search_icon",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(Color(0x12FFFFFF), shape)
            .border(0.9.dp, borderColor, shape)
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
            ) {
                focusArmed = true
                pendingFocusRequest = true
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = tr("Cerca linea, via o evento…", "Search line, street or event…"),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle.copy(alpha = 0.72f),
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                interactionSource = focusInteraction,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
                cursorBrush = SolidColor(secondaryAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .focusProperties { canFocus = focusArmed }
                    .testTag("alerts_search_input"),
            )
        }
        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.78f, animationSpec = glassTactileSpring()),
            exit = fadeOut(tween(110)) + scaleOut(targetScale = 0.78f, animationSpec = tween(110)),
        ) {
            val clearInt = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .glassInteractive(clearInt, enableHoverScale = false, hapticKind = LightHapticKind.TAP_SOFT) {
                        onQueryChange("")
                    }
                    .testTag("alerts_search_clear"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Cancella ricerca", "Clear search"),
                    tint = TextSubtitle,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertItemCard(
    alert: ServiceAlertInfo,
    selectedLine: String,
    favoriteSet: Set<String>,
    nowSec: Long,
    highlightForLine: Boolean,
    showNetworkBadge: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val category = remember(alert) { alert.classifyCategory() }
    val style = remember(category) { category.visualStyle() }
    val cardShape = remember { RoundedCornerShape(16.dp) }
    val bgColor = if (highlightForLine) style.accent.copy(alpha = 0.13f) else Color(0x0EFFFFFF)
    val borderColor = if (highlightForLine) style.accent.copy(alpha = 0.44f) else Color(0x18FFFFFF)
    val isItalian = com.example.data.model.AppLocale.isItalian()
    val validity = remember(alert, nowSec, isItalian) { alert.validityLabel(nowSec) }
    val activeNow = remember(alert, nowSec) { alert.isActiveNow(nowSec) }
    val isLongDesc = alert.descriptionText.length > 170
    var isExpanded by remember(alert.id, alert.headerText) { mutableStateOf(false) }

    val sortedLines = remember(alert.affectedLines, selectedLine, favoriteSet) {
        alert.affectedLines.sortedWith(
            compareByDescending<String> { it.equals(selectedLine, ignoreCase = true) }
                .thenByDescending { it.uppercase(Locale.ROOT) in favoriteSet }
                .then(ServiceAlertOrganizer.naturalLineComparator),
        )
    }
    val visibleLines = remember(sortedLines) { sortedLines.take(8) }
    val extraLinesCount = (sortedLines.size - visibleLines.size).coerceAtLeast(0)
    val isNetworkWide = remember(alert) { ServiceAlertOrganizer.isNetworkWide(alert) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(bgColor, cardShape)
            .drawBehind {
                val barWidth = (if (highlightForLine) 3.5.dp else 2.5.dp).toPx()
                val vInset = 12.dp.toPx().coerceAtMost(size.height * 0.22f)
                val barHeight = (size.height - vInset * 2f).coerceAtLeast(16.dp.toPx())
                drawRoundRect(
                    color = style.accent.copy(alpha = if (highlightForLine) 0.92f else 0.72f),
                    topLeft = Offset(0f, vInset),
                    size = Size(width = barWidth, height = barHeight),
                    cornerRadius = CornerRadius(barWidth, barWidth),
                )
            }
            .border(0.85.dp, borderColor, cardShape)
            .then(
                if (isLongDesc) {
                    Modifier.clickable {
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        isExpanded = !isExpanded
                    }
                } else {
                    Modifier
                },
            )
            .animateContentSize(animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f))
            .padding(start = 15.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 1. Quiet typographic metadata line (category + validity — zero competing pill boxes)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = style.icon,
                contentDescription = null,
                tint = style.softText,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = category.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = style.softText,
                maxLines = 1,
            )
            if (validity != null) {
                Text(
                    text = "·",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
                Text(
                    text = validity,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (activeNow) TextBody.copy(alpha = 0.86f) else TextSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }

        // 2. Hero Title — immediate visual focus
        if (alert.headerText.isNotBlank()) {
            Text(
                text = alert.headerText,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
            )
        }

        // 3. Clean body copy
        if (alert.descriptionText.isNotBlank() && alert.descriptionText != alert.headerText) {
            Text(
                text = alert.descriptionText,
                style = MaterialTheme.typography.bodySmall,
                color = TextBody.copy(alpha = 0.86f),
                maxLines = if (isExpanded || !isLongDesc) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (isLongDesc) {
                Text(
                    text = if (isExpanded) tr("Riduci", "Less") else tr("Leggi tutto", "Read more"),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = style.softText,
                )
            }
        }

        // 4. Compact borderless line tags at bottom (only when specific lines apply, or network-wide in flat views)
        val primaryAccent = ToBusThemeTokens.primaryAccent
        val secondaryAccent = ToBusThemeTokens.secondaryAccent
        if (visibleLines.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                visibleLines.forEach { line ->
                    val isSelectedLineChip = highlightForLine && line.equals(selectedLine, ignoreCase = true)
                    val isFavLine = line.uppercase(Locale.ROOT) in favoriteSet
                    Box(
                        modifier = Modifier
                            .background(
                                color = when {
                                    isSelectedLineChip -> style.accent
                                    isFavLine -> primaryAccent.copy(alpha = 0.16f)
                                    else -> Color(0x16FFFFFF)
                                },
                                shape = RoundedCornerShape(7.dp),
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (isFavLine && !isSelectedLineChip) "★ $line" else line,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelectedLineChip || isFavLine) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = when {
                                isSelectedLineChip -> style.onAccentInk
                                isFavLine -> primaryAccent
                                else -> TextBody.copy(alpha = 0.88f)
                            },
                        )
                    }
                }
                if (extraLinesCount > 0) {
                    Box(
                        modifier = Modifier
                            .background(Color(0x12FFFFFF), RoundedCornerShape(7.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "+$extraLinesCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSubtitle,
                        )
                    }
                }
            }
        } else if (isNetworkWide && showNetworkBadge) {
            Text(
                text = tr("Tutta la rete GTT", "Entire GTT network"),
                style = MaterialTheme.typography.labelSmall,
                color = secondaryAccent.copy(alpha = 0.86f),
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

/**
 * Calm, low-profile ghost action button matching [StopHeaderGhostActionButton]
 * (full 48dp touch target, borderless unless pressed or subtle close disc).
 */
@Composable
private fun AlertsHeaderGhostButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSubtleBackdrop: Boolean = false,
    spinning: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val rotation = if (spinning) {
        val transition = rememberInfiniteTransition(label = "alerts_header_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "alerts_header_spin_angle",
        )
        angle
    } else {
        0f
    }

    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "alerts_header_tint",
    )
    val backdropFill = when {
        pressed -> Color(0x26FFFFFF)
        showSubtleBackdrop -> Color(0x14FFFFFF)
        else -> Color.Transparent
    }
    val backdropBorder = when {
        pressed -> Color(0x36FFFFFF)
        showSubtleBackdrop -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(backdropFill, CircleShape)
                .border(0.75.dp, backdropBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { rotationZ = rotation },
            )
        }
    }
}
