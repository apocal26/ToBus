// Map overlay banners for GTT data outages, transient feed errors, and empty-map note gating.
package com.tobus.ui.map

import com.tobus.core.GttIdentifiers
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.tr
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.GttDataOutageReport
import com.tobus.data.model.settings.GttOutageKind
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.RetryPill
import com.tobus.ui.illustration.Signal
import com.tobus.ui.illustration.SignalLight
import com.tobus.ui.illustration.isDataBack
import com.tobus.ui.illustration.outageSignal
import com.tobus.ui.illustration.signalOf
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun MapOutageBanner(
    visibleOutage: GttDataOutageReport?,
    isWideScreen: Boolean,
    isLightBasemap: Boolean,
    onDismissGttOutage: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    isRetrying: Boolean = false,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val isTargetVisible = visibleOutage != null
    var renderedOutage by remember { mutableStateOf(visibleOutage) }
    if (visibleOutage != null) {
        renderedOutage = visibleOutage
    }

    val revealProgress = remember { Animatable(if (isReducedMotion && isTargetVisible) 1f else 0f) }
    val dragOffsetPx = remember { Animatable(0f) }
    val exitEase = remember { CubicBezierEasing(0.36f, 0.0f, 0.22f, 1f) }
    val dismissThresholdPx = remember(density) { with(density) { 52.dp.toPx() } }
    val rubberBandMaxPx = remember(density) { with(density) { 14.dp.toPx() } }
    val enterTravelPx = remember(density, isWideScreen) {
        with(density) { (if (isWideScreen) 54.dp else 48.dp).toPx() }
    }
    val exitTravelPx = remember(density, isWideScreen) {
        with(density) { (if (isWideScreen) 78.dp else 70.dp).toPx() }
    }

    LaunchedEffect(isTargetVisible, isReducedMotion) {
        if (isTargetVisible) {
            dragOffsetPx.snapTo(0f)
            if (isReducedMotion) {
                revealProgress.snapTo(1f)
            } else {
                revealProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
                )
            }
        } else if (renderedOutage != null) {
            if (isReducedMotion) {
                revealProgress.snapTo(0f)
                dragOffsetPx.snapTo(0f)
                renderedOutage = null
            } else {
                revealProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 310, easing = exitEase),
                )
                dragOffsetPx.snapTo(0f)
                renderedOutage = null
            }
        }
    }

    val report = renderedOutage ?: return
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val sourceEyebrow = buildString {
        append(tr("DATI GTT · NON È UN ERRORE DELL'APP", "GTT DATA · NOT AN APP ISSUE"))
        if (report.isSimulated) append(" · TEST")
    }
    val footerCaption = if (report.kind == GttOutageKind.OFFICIAL_GPS_EMPTY_PARTIAL) {
        tr(
            "Di solito si risolve in pochi minuti",
            "Usually recovers in a few minutes",
        )
    } else {
        tr(
            "Di solito rientra in pochi minuti · rete OK",
            "Usually recovers in a few minutes · network OK",
        )
    }

    val safeDismiss: () -> Unit = {
        if (isTargetVisible) {
            onDismissGttOutage()
        }
    }
    val safeRefresh: () -> Unit = {
        if (isTargetVisible) {
            onRefresh()
        }
    }

    val swipeDismissModifier = if (!isTargetVisible) {
        Modifier
    } else if (isWideScreen) {
        Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onHorizontalDrag = { _, dragAmount ->
                    val current = dragOffsetPx.value
                    val next = if (dragAmount < 0f && current <= 0f) {
                        (current + dragAmount * 0.22f).coerceAtLeast(-rubberBandMaxPx)
                    } else {
                        (current + dragAmount).coerceAtLeast(-rubberBandMaxPx)
                    }
                    scope.launch { dragOffsetPx.snapTo(next) }
                },
                onDragEnd = {
                    if (dragOffsetPx.value >= dismissThresholdPx) {
                        performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                        onDismissGttOutage()
                    } else {
                        scope.launch {
                            dragOffsetPx.animateTo(0f, spring(dampingRatio = 0.68f, stiffness = 420f))
                        }
                    }
                },
                onDragCancel = {
                    scope.launch {
                        dragOffsetPx.animateTo(0f, spring(dampingRatio = 0.68f, stiffness = 420f))
                    }
                },
            )
        }
    } else {
        Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onVerticalDrag = { _, dragAmount ->
                    val current = dragOffsetPx.value
                    val next = if (dragAmount < 0f && current <= 0f) {
                        (current + dragAmount * 0.22f).coerceAtLeast(-rubberBandMaxPx)
                    } else {
                        (current + dragAmount).coerceAtLeast(-rubberBandMaxPx)
                    }
                    scope.launch { dragOffsetPx.snapTo(next) }
                },
                onDragEnd = {
                    if (dragOffsetPx.value >= dismissThresholdPx) {
                        performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                        onDismissGttOutage()
                    } else {
                        scope.launch {
                            dragOffsetPx.animateTo(0f, spring(dampingRatio = 0.68f, stiffness = 420f))
                        }
                    }
                },
                onDragCancel = {
                    scope.launch {
                        dragOffsetPx.animateTo(0f, spring(dampingRatio = 0.68f, stiffness = 420f))
                    }
                },
            )
        }
    }

    val animatedContainerModifier = modifier
        .graphicsLayer {
            val p = revealProgress.value
            val pClamped = p.coerceIn(0f, 1f)
            val dragPx = dragOffsetPx.value
            val dragFraction = (dragPx / (dismissThresholdPx * 2.5f)).coerceIn(0f, 0.55f)
            val baseScale = 0.84f + 0.16f * p
            val s = (baseScale * (1f - dragFraction * 0.10f)).coerceAtLeast(0.76f)
            scaleX = s
            scaleY = s
            transformOrigin = if (isWideScreen) {
                TransformOrigin(1f, 0.5f)
            } else {
                TransformOrigin(0.5f, 1f)
            }
            val travel = if (isTargetVisible) enterTravelPx else exitTravelPx
            if (isWideScreen) {
                translationX = (1f - p) * travel + dragPx
            } else {
                translationY = (1f - p) * travel + dragPx
            }
            alpha = if (isTargetVisible) {
                (pClamped * 1.45f).coerceIn(0f, 1f) * (1f - dragFraction * 0.65f)
            } else {
                // Keep the banner solid through the first half of the glide so the tuck-away reads smoothly
                val t = (pClamped / 0.84f).coerceIn(0f, 1f)
                (t * t * (3f - 2f * t)) * (1f - dragFraction * 0.55f)
            }
        }
        .then(swipeDismissModifier)

    if (isExpressive) {
        val isCritical = report.kind == GttOutageKind.SERVERS_UNREACHABLE
        val containerColor = if (isCritical) cs.errorContainer else cs.tertiaryContainer
        val onContainerColor = if (isCritical) cs.onErrorContainer else cs.onTertiaryContainer
        val actionContainerColor = if (isCritical) cs.error else cs.tertiary
        val onActionColor = if (isCritical) cs.onError else cs.onTertiary
        Surface(
            modifier = animatedContainerModifier.testTag("gtt_outage_banner"),
            shape = RoundedCornerShape(24.dp),
            color = containerColor,
            shadowElevation = 10.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SignalLight(if (isRetrying) Signal.WAITING else outageSignal(report.kind))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = sourceEyebrow,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp,
                            ),
                            color = onContainerColor.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = report.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = onContainerColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlassCircleIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = tr("Nascondi avviso disservizio GTT", "Dismiss GTT outage alert"),
                        onClick = safeDismiss,
                        hapticKind = LightHapticKind.SHEET_CLOSE,
                        modifier = Modifier.testTag("dismiss_gtt_outage_button"),
                    )
                }
                Text(
                    text = report.detail,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = onContainerColor.copy(alpha = 0.90f),
                    modifier = Modifier.padding(end = 4.dp),
                )
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = onContainerColor.copy(alpha = 0.14f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = ToBusIcons.Schedule,
                            contentDescription = null,
                            tint = onContainerColor.copy(alpha = 0.70f),
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = footerCaption,
                            style = MaterialTheme.typography.labelSmall,
                            color = onContainerColor.copy(alpha = 0.76f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            safeRefresh()
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = actionContainerColor,
                            contentColor = onActionColor,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("retry_gtt_outage_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = tr("Riprova", "Retry"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
        return
    }

    LiquidGlassOverlaySurface(
        isLightBasemap = isLightBasemap,
        shape = RoundedCornerShape(24.dp),
        modifier = animatedContainerModifier.testTag("gtt_outage_banner"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 15.dp, end = 12.dp, top = 13.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SignalLight(if (isRetrying) Signal.WAITING else outageSignal(report.kind))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = sourceEyebrow,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                        ),
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = report.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextHero,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = tr("Nascondi avviso disservizio GTT", "Dismiss GTT outage alert"),
                    onClick = safeDismiss,
                    hapticKind = LightHapticKind.SHEET_CLOSE,
                    modifier = Modifier.testTag("dismiss_gtt_outage_button"),
                )
            }

            Text(
                text = report.detail,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = TextBody,
                modifier = Modifier.padding(end = 4.dp),
            )

            HorizontalDivider(
                thickness = 0.75.dp,
                color = Color.White.copy(alpha = 0.11f),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = ToBusIcons.Schedule,
                        contentDescription = null,
                        tint = TextSubtitle,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = footerCaption,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSubtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                RetryPill(onClick = safeRefresh, modifier = Modifier.testTag("retry_gtt_outage_button"))
            }
        }
    }
}

/** How long the green light of a [MapErrorBanner] stays before it leaves. */
private const val DATA_BACK_SHOWN_MS = 1_300L

/**
 * Says that the live data do not arrive. The traffic light flashes amber while the app asks again; when the data are back it
 * turns green for a moment before the banner leaves.
 */
@Composable
internal fun MapErrorBanner(
    errorMessage: String?,
    hasVisibleOutage: Boolean,
    isWideScreen: Boolean,
    isLightBasemap: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    isRetrying: Boolean = false,
    lastUpdatedMillis: Long? = null,
) {
    // The message is kept while the banner leaves: without it the banner emptied and shrank before going away
    var shownMessage by remember { mutableStateOf(errorMessage) }
    var updatedDuringError by remember { mutableStateOf(lastUpdatedMillis) }
    var isBack by remember { mutableStateOf(false) }
    LaunchedEffect(errorMessage, lastUpdatedMillis) {
        if (errorMessage != null) {
            shownMessage = errorMessage
            updatedDuringError = lastUpdatedMillis
        }
    }
    LaunchedEffect(errorMessage) {
        isBack = shownMessage != null && isDataBack(errorMessage, updatedDuringError, lastUpdatedMillis)
        if (isBack) {
            delay(DATA_BACK_SHOWN_MS)
            isBack = false
            shownMessage = null
        }
    }
    // Stays true through the exit, or the words would change back to the error while they fade
    var wasBack by remember { mutableStateOf(false) }
    LaunchedEffect(isBack, errorMessage) { if (isBack) wasBack = true else if (errorMessage != null) wasBack = false }
    var words by remember { mutableStateOf("") }
    val message = errorMessage ?: shownMessage
    if (message != null) words = message

    AnimatedVisibility(
        visible = (errorMessage != null || isBack) && !hasVisibleOutage,
        enter = if (isWideScreen) {
            fadeIn() + slideInHorizontally(animationSpec = glassSpring()) { it / 2 }
        } else {
            fadeIn() + slideInVertically(animationSpec = glassSpring()) { it / 2 }
        },
        exit = if (isWideScreen) {
            fadeOut() + slideOutHorizontally { it / 2 }
        } else {
            fadeOut() + slideOutVertically { it / 2 }
        },
    ) {
        val isGreen = isBack || (wasBack && errorMessage == null)
        LiquidGlassOverlaySurface(
            isLightBasemap = isLightBasemap,
            shape = RoundedCornerShape(24.dp),
            modifier = modifier.testTag("map_error_banner"),
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SignalLight(signalOf(isBack = isGreen, isRetrying = isRetrying))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // "What happened. What to do": the first sentence is the title
                    Text(
                        text = if (isGreen) tr("Dati di nuovo in arrivo", "Live data is back") else words.substringBefore(". ").removeSuffix("."),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TextHero,
                    )
                    val advice = words.substringAfter(". ", "")
                    if (!isGreen && advice.isNotEmpty()) {
                        Text(text = advice, style = MaterialTheme.typography.bodySmall, color = TextSubtitle)
                    }
                }
                if (!isGreen) {
                    Spacer(modifier = Modifier.width(8.dp))
                    RetryPill(onClick = onRefresh)
                }
            }
        }
    }
}

/**
 * With no vehicle to show, a note above the line pill only where it adds something: a filter to undo, a line never tracked, a source
 * chosen by hand. A plain "no active trams" said again what the pill already says, right above it (31/12).
 */
internal fun emptyMapNeedsNote(uiState: ToBusUiState, focusedDirectionFilter: Int?): Boolean {
    if (!uiState.settings.hasSelectedLine || uiState.isLoadingFeed || uiState.mapErrorMessage != null) return false
    return uiState.isVehicleDataMissing ||
        (uiState.lineVehicles.isNotEmpty() && (focusedDirectionFilter != null || uiState.settings.hideInactiveOnMap)) ||
        GttIdentifiers.isNonLiveTrackedLine(uiState.settings.selectedLine) ||
        uiState.settings.dataSourceMode == DataSourceMode.MATO_LIVE
}
