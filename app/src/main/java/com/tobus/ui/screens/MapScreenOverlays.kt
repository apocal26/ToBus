package com.tobus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.GttDataOutageReport
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.GttOutageKind
import com.tobus.data.model.MapStyle
import com.tobus.data.model.ServiceAlertInfo
import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopLineDayTimetable
import com.tobus.data.model.StopLineTimetableRequest
import com.tobus.data.model.TransitStop
import com.tobus.data.model.isTurinMetroLine
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.tr
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LocalDynamicIslandHeaderDragModifier
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.MapOverlayGlassPill
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.runTapWithHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentOrange
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.data.model.VehicleHealthAssessment
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun MapOutageBanner(
    visibleOutage: GttDataOutageReport?,
    isWideScreen: Boolean,
    isLightBasemap: Boolean,
    onDismissGttOutage: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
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
    val redInk = ToBusThemeTokens.redInk
    val orangeInk = ToBusThemeTokens.orangeInk
    val amberInk = ToBusThemeTokens.amberInk
    val accent = when (report.kind) {
        GttOutageKind.SERVERS_UNREACHABLE -> redInk
        GttOutageKind.CITYWIDE_FROZEN_FLEET -> orangeInk
        GttOutageKind.CITYWIDE_STALE_FEED -> amberInk
        GttOutageKind.OFFICIAL_GPS_EMPTY_PARTIAL -> amberInk
    }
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
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(
                                color = onContainerColor.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(12.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ToBusIcons.WarningAmber,
                            contentDescription = tr("Avviso disservizio dati GTT", "GTT data outage warning"),
                            tint = onContainerColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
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

    val retryInteraction = remember { MutableInteractionSource() }
    LiquidGlassOverlaySurface(
        isLightBasemap = isLightBasemap,
        accentTint = accent,
        shape = RoundedCornerShape(22.dp),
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
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(
                            color = accent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        .border(
                            width = 1.dp,
                            color = accent.copy(alpha = 0.34f),
                            shape = RoundedCornerShape(12.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ToBusIcons.WarningAmber,
                        contentDescription = tr("Avviso disservizio dati GTT", "GTT data outage warning"),
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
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
                        color = accent.copy(alpha = 0.92f),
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
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .widthIn(min = 48.dp)
                        .semantics(mergeDescendants = true) { role = Role.Button }
                        .glassInteractive(
                            interactionSource = retryInteraction,
                            enableHoverScale = false,
                            hapticKind = LightHapticKind.TAP_SOFT,
                        ) {
                            safeRefresh()
                        }
                        .testTag("retry_gtt_outage_button"),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Row(
                        modifier = Modifier
                            .background(
                                color = accent.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(999.dp),
                            )
                            .border(
                                width = 1.dp,
                                color = accent.copy(alpha = 0.44f),
                                shape = RoundedCornerShape(999.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = tr("Riprova", "Retry"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = accent,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MapErrorBanner(
    errorMessage: String?,
    hasVisibleOutage: Boolean,
    isWideScreen: Boolean,
    isLightBasemap: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
AnimatedVisibility(
    visible = errorMessage != null && !hasVisibleOutage,
    enter = if (isWideScreen) {
        fadeIn() + slideInHorizontally(animationSpec = glassSpring()) { it / 2 }
    } else {
        fadeIn() + slideInVertically { it / 2 }
    },
    exit = if (isWideScreen) {
        fadeOut() + slideOutHorizontally { it / 2 }
    } else {
        fadeOut() + slideOutVertically { it / 2 }
    },
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    if (isExpressive) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(24.dp),
            color = cs.errorContainer,
            shadowElevation = 9.dp,
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = ToBusIcons.WarningAmber,
                    contentDescription = null,
                    tint = cs.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        onRefresh()
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.error,
                        contentColor = cs.onError,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = tr("Riprova", "Retry"),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        return@AnimatedVisibility
    }

    val redInk = ToBusThemeTokens.redInk
    LiquidGlassOverlaySurface(
        isLightBasemap = isLightBasemap,
        accentTint = redInk,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = ToBusIcons.WarningAmber,
                contentDescription = null,
                tint = redInk,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = errorMessage.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = TextBody,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onRefresh()
                },
            ) {
                Text(tr("Riprova", "Retry"), color = ToBusThemeTokens.secondaryAccent)
            }
        }
    }
}
}

@Composable
internal fun WideInspectorCardSlot(
    wideInspectorTarget: MapInspectorTarget,
    uiState: ToBusUiState,
    longRunningAlerts: List<ServiceAlertInfo> = emptyList(),
    isLightBasemap: Boolean,
    maxViewportHeight: Dp,
    isFollowingSelectedBus: Boolean,
    onSelectLine: (String) -> Unit,
    onSelectVehicle: (BusVehicle?) -> Unit,
    onSelectStop: (TransitStop?) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    onRefreshStopArrivals: () -> Unit,
    onFocusArrivalBus: (StopArrival, Int) -> Unit,
    onOpenQuickAlert: (QuickOneShotAlertRequest) -> Unit,
    onOpenLineTimetable: (StopLineTimetableRequest) -> Unit = {},
    onDismissTimetable: () -> Unit = {},
    getFastCachedTimetable: (StopLineTimetableRequest, Int) -> StopLineDayTimetable? = { _, _ -> null },
    loadDayTimetable: suspend (StopLineTimetableRequest, Int) -> StopLineDayTimetable = { req, dayOffset ->
        StopLineDayTimetable(
            stopId = req.stop.stopId,
            lineCode = req.lineCode,
            dayOffset = dayOffset,
            dateYyyymmdd = 0,
            dayOfWeekCalendar = 1,
            dayOfMonth = 1,
            monthZeroBased = 0,
            departures = emptyList(),
            primaryHeadsign = req.headsign,
            sourceAvailable = false,
            isCalendarExpired = false,
        )
    },
) {
    val view = LocalView.current
var wideRenderedTarget by remember { mutableStateOf<MapInspectorTarget>(MapInspectorTarget.None) }
if (wideInspectorTarget !is MapInspectorTarget.None) {
    wideRenderedTarget = wideInspectorTarget
}
val isWideExpanded = wideInspectorTarget !is MapInspectorTarget.None

if (wideRenderedTarget !is MapInspectorTarget.None) {
    val palette = uiState.settings.routeColorPalette
    val colorByDir = uiState.settings.colorByDirection
    val wideAccent: Color? = when (val t = wideRenderedTarget) {
        MapInspectorTarget.None -> null
        is MapInspectorTarget.Bus -> when {
            t.isExternal -> AccentEmerald
            colorByDir && t.resolvedDirectionId == 1 -> Color(palette.secondaryArgb)
            else -> Color(palette.primaryArgb)
        }
        is MapInspectorTarget.Stop -> {
            if (colorByDir && t.stop.directionId == 1) {
                Color(palette.secondaryArgb)
            } else {
                Color(palette.primaryArgb)
            }
        }
        is MapInspectorTarget.StopTimetable -> {
            if (colorByDir && t.stop.directionId == 1) {
                Color(palette.secondaryArgb)
            } else {
                Color(palette.primaryArgb)
            }
        }
    }
    val wideScrollMax = (maxViewportHeight - 238.dp).coerceIn(110.dp, 344.dp)
    val wideTimetableHeight = (maxViewportHeight - 208.dp).coerceIn(300.dp, 540.dp)
    val wideExpandedMaxWidth = if (wideRenderedTarget is MapInspectorTarget.StopTimetable) 440.dp else 408.dp

    val isWideHistoricBus = remember(wideRenderedTarget) {
        val busTarget = wideRenderedTarget as? MapInspectorTarget.Bus ?: return@remember false
        com.tobus.data.model.GttFleetAnalyzer.resolveHistoricTramInfo(
            busTarget.vehicle.lineCode,
            busTarget.vehicle.label,
        ) != null
    }
    val isWideLightHistoric = isWideHistoricBus &&
        ToBusThemeTokens.isExpressive &&
        !ToBusThemeTokens.isDarkSurface
    val effectiveWideAccent = if (isWideHistoricBus) {
        if (isWideLightHistoric) HistoricTramPalette.LightBorderGold else HistoricTramPalette.AntiqueGold
    } else {
        wideAccent
    }

    DynamicIslandMorphContainer(
        isExpanded = isWideExpanded,
        keepExpandedContentMounted = true,
        accentTint = effectiveWideAccent,
        isLightBasemap = isLightBasemap,
        maxAvailableHeight = maxViewportHeight,
        expandedSurfaceTopOverride = when {
            !isWideHistoricBus -> null
            isWideLightHistoric -> HistoricTramPalette.LightParchmentTop
            else -> HistoricTramPalette.BurgundyTop
        },
        expandedSurfaceBottomOverride = when {
            !isWideHistoricBus -> null
            isWideLightHistoric -> HistoricTramPalette.LightParchmentBottom
            else -> HistoricTramPalette.BurgundyBottom
        },
        expandedBorderOverride = when {
            !isWideHistoricBus -> null
            isWideLightHistoric -> HistoricTramPalette.LightBorderGold.copy(alpha = 0.42f)
            else -> HistoricTramPalette.AntiqueGold.copy(alpha = 0.46f)
        },
        onCollapseSettled = {
            if (wideInspectorTarget is MapInspectorTarget.None) {
                wideRenderedTarget = MapInspectorTarget.None
            }
        },
        dockWidth = 136.dp,
        dockHeight = 46.dp,
        dockCornerRadius = 26.dp,
        expandedCornerRadius = 24.dp,
        expandedHorizontalPadding = 0.dp,
        expandedMaxWidth = wideExpandedMaxWidth,
        horizontalAnchor = Alignment.End,
        hideShellWhenCollapsed = true,
        animateInitialExpand = true,
        allowEndEdgeDismiss = true,
        onSwipeDismiss = {
            when (wideRenderedTarget) {
                is MapInspectorTarget.Bus -> onSelectVehicle(null)
                is MapInspectorTarget.Stop -> onSelectStop(null)
                is MapInspectorTarget.StopTimetable -> {
                    onDismissTimetable()
                    onSelectStop(null)
                }
                MapInspectorTarget.None -> Unit
            }
        },
        dockContent = null,
        expandedContent = {
            val isReducedMotion = com.tobus.ui.glass.LocalToBusReducedMotion.current
            AnimatedContent(
                targetState = wideRenderedTarget,
                contentAlignment = Alignment.TopCenter,
                contentKey = { target ->
                    when (target) {
                        MapInspectorTarget.None -> "none"
                        is MapInspectorTarget.Bus -> "bus_${target.vehicle.vehicleId}"
                        is MapInspectorTarget.Stop -> "stop_${target.stop.stopId}"
                        is MapInspectorTarget.StopTimetable ->
                            "timetable_${target.request.stop.stopId}_${target.request.lineCode}"
                    }
                },
                transitionSpec = {
                    val isDrillForward = initialState is MapInspectorTarget.Stop &&
                        targetState is MapInspectorTarget.StopTimetable
                    val isDrillBack = initialState is MapInspectorTarget.StopTimetable &&
                        targetState is MapInspectorTarget.Stop
                    when {
                        isReducedMotion || initialState is MapInspectorTarget.None || targetState is MapInspectorTarget.None ->
                            EnterTransition.None togetherWith ExitTransition.None

                        isDrillForward -> {
                            val enterAnim = fadeIn(tween(200, delayMillis = 35, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(tween(235, easing = FastOutSlowInEasing)) { (it * 0.16f).roundToInt() }
                            val exitAnim = fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(tween(170, easing = FastOutSlowInEasing)) { -(it * 0.10f).roundToInt() }
                            enterAnim.togetherWith(exitAnim).using(
                                SizeTransform(clip = false) { _, _ -> snap() },
                            )
                        }

                        isDrillBack -> {
                            val enterAnim = fadeIn(tween(200, delayMillis = 35, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(tween(235, easing = FastOutSlowInEasing)) { -(it * 0.16f).roundToInt() }
                            val exitAnim = fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(tween(170, easing = FastOutSlowInEasing)) { (it * 0.10f).roundToInt() }
                            enterAnim.togetherWith(exitAnim).using(
                                SizeTransform(clip = false) { _, _ -> snap() },
                            )
                        }

                        else -> {
                            val enterAnim = fadeIn(tween(170, delayMillis = 25, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.965f, animationSpec = tween(190, easing = FastOutSlowInEasing))
                            val exitAnim = fadeOut(tween(95))
                            enterAnim.togetherWith(exitAnim).using(
                                SizeTransform(clip = false) { _, _ -> snap() },
                            )
                        }
                    }
                },
                label = "wide_inspector_card_transition",
            ) { target ->
                when (target) {
                    MapInspectorTarget.None -> Unit

                    is MapInspectorTarget.Bus -> {
                        val bus = target.vehicle
                        SelectedBusInspectorCard(
                            bus = bus,
                            isExternal = target.isExternal,
                            isLightBasemap = isLightBasemap,
                            resolvedDirectionId = target.resolvedDirectionId,
                            health = target.health,
                            terminusName = target.terminusName,
                            currentStopName = target.currentStopName,
                            terminusDeparture = target.terminusDeparture,
                            crowdingAlert = target.crowdingAlert,
                            isCrowded = target.isCrowded,
                            nowMillis = uiState.nowMillis,
                            colorByDirection = colorByDir,
                            routeColorPalette = palette,
                            onSwitchToLine = if (target.isExternal) {
                                { onSelectLine(bus.lineCode) }
                            } else {
                                null
                            },
                            isFollowingBus = isFollowingSelectedBus,
                            onRecenterBus = { onSelectVehicle(bus) },
                            onClose = { onSelectVehicle(null) },
                            drawContainerSurface = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    is MapInspectorTarget.Stop -> {
                        val stop = target.stop
                        val oneShotRules = remember(uiState.stopArrivalAlertRules) {
                            uiState.stopArrivalAlertRules.filter { it.isOneShot }
                        }
                        SelectedStopArrivalsCard(
                            stop = stop,
                            terminusName = target.terminusName,
                            selectedLine = uiState.settings.selectedLine,
                            arrivals = target.arrivals,
                            isLoading = target.isLoading,
                            isFavorite = target.isFavorite,
                            isStopOnTrackedLine = target.isOnTrackedLine,
                            stopLines = uiState.selectedStopLines,
                            areFeedsUnreachable = uiState.areStopArrivalsUnknown,
                            isLightBasemap = isLightBasemap,
                            nowMillis = uiState.nowMillis,
                            colorByDirection = colorByDir,
                            routeColorPalette = palette,
                            maxScrollHeight = wideScrollMax,
                            oneShotRules = oneShotRules,
                            serviceAlerts = uiState.allAlerts,
                            olderAlerts = longRunningAlerts,
                            activeLiveRuleIds = uiState.activeLiveAlertRuleIds,
                            onQuickAlertLineClick = { lineCode, headsign, lineArrivals ->
                                onOpenQuickAlert(
                                    QuickOneShotAlertRequest(
                                        stop = stop,
                                        lineCode = lineCode,
                                        headsign = headsign,
                                        lineArrivals = lineArrivals,
                                    ),
                                )
                            },
                            onOpenLineTimetableClick = { lineCode, headsign, lineArrivals ->
                                onOpenLineTimetable(
                                    StopLineTimetableRequest(
                                        stop = stop,
                                        lineCode = lineCode,
                                        headsign = headsign,
                                        lineArrivals = lineArrivals,
                                    ),
                                )
                            },
                            onToggleFavorite = { onToggleFavoriteStop(stop) },
                            onRefresh = onRefreshStopArrivals,
                            onArrivalTap = onFocusArrivalBus,
                            onClose = { onSelectStop(null) },
                            drawContainerSurface = false,
                            animateBodySize = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    is MapInspectorTarget.StopTimetable -> {
                        val req = target.request
                        val existingRule = remember(
                            uiState.stopArrivalAlertRules,
                            req.stop.stopId,
                            req.stop.displayCode,
                            req.lineCode,
                            uiState.nowMillis,
                        ) {
                            findActiveOneShotRuleForStopLine(
                                rules = uiState.stopArrivalAlertRules,
                                stopId = req.stop.stopId,
                                stopCode = req.stop.displayCode,
                                lineCode = req.lineCode,
                                nowMillis = uiState.nowMillis,
                            )
                        }
                        StopLineTimetableContent(
                            request = req,
                            serviceAlerts = uiState.allAlerts,
                            olderAlerts = longRunningAlerts,
                            nowMillis = uiState.nowMillis,
                            existingOneShotRule = existingRule,
                            isExistingOneShotLive = existingRule != null &&
                                existingRule.id in uiState.activeLiveAlertRuleIds,
                            getFastCachedTimetable = { dayOffset -> getFastCachedTimetable(req, dayOffset) },
                            loadDayTimetable = { dayOffset -> loadDayTimetable(req, dayOffset) },
                            onOpenQuickAlertForDeparture = { tappedDep ->
                                onOpenQuickAlert(
                                    buildQuickAlertRequestFromTimetable(
                                        request = req,
                                        stopArrivals = uiState.stopArrivals,
                                        tappedDeparture = tappedDep,
                                    ),
                                )
                            },
                            onBackToStop = onDismissTimetable,
                            onClosePanel = {
                                onDismissTimetable()
                                onSelectStop(null)
                            },
                            colorByDirection = colorByDir,
                            isInlineWidePanel = true,
                            dragDismissModifier = LocalDynamicIslandHeaderDragModifier.current,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(wideTimetableHeight),
                        )
                    }
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
}

@Composable
internal fun ActiveBusChipsBar(
    sortedVehicles: List<BusVehicle>,
    uiState: ToBusUiState,
    healthByVehicleId: Map<String, VehicleHealthAssessment>,
    resolvedDirectionById: Map<String, Int?>,
    distanceByVehicleId: Map<String, Int> = emptyMap(),
    directionTermini: Map<Int, String> = emptyMap(),
    focusedDirectionFilter: Int? = null,
    onClearDirectionFilter: () -> Unit = {},
    isWideScreen: Boolean,
    isLightBasemap: Boolean,
    onSelectVehicle: (BusVehicle) -> Unit,
    onSelectDataSourceMode: (DataSourceMode) -> Unit,
) {
    val view = LocalView.current
if (sortedVehicles.isNotEmpty()) {
    val palettePrimary = Color(uiState.settings.routeColorPalette.primaryArgb)
    val paletteSecondary = Color(uiState.settings.routeColorPalette.secondaryArgb)
    val chipsListState = remember(uiState.settings.selectedLine) { LazyListState() }
    var userHasScrolled by remember(uiState.settings.selectedLine) { mutableStateOf(false) }
    LaunchedEffect(chipsListState) {
        snapshotFlow { chipsListState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) userHasScrolled = true
        }
    }
    val firstVehicleKey = sortedVehicles.firstOrNull()?.let { "${it.vehicleId}_${it.lineCode}" }
    LaunchedEffect(firstVehicleKey, uiState.selectedVehicleId) {
        if (!userHasScrolled && uiState.selectedVehicleId == null && firstVehicleKey != null) {
            chipsListState.scrollToItem(0)
        }
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val canScrollBackwardState = remember(chipsListState) {
        derivedStateOf { chipsListState.canScrollBackward }
    }
    val canScrollForwardState = remember(chipsListState) {
        derivedStateOf { chipsListState.canScrollForward }
    }
    val hasEdgeFade by remember(canScrollBackwardState, canScrollForwardState) {
        derivedStateOf { canScrollBackwardState.value || canScrollForwardState.value }
    }
    LazyRow(
        state = chipsListState,
        modifier = Modifier
            .fillMaxWidth()
            .roomForShadow(ChipShadowTop, ChipShadowBottom)
            .then(
                if (hasEdgeFade) {
                    Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithCache {
                            val leftFadePx = 20.dp.toPx()
                            val rightFadePx = 28.dp.toPx()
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
                                val fadeLeft = if (isRtl) canScrollForwardState.value else canScrollBackwardState.value
                                val fadeRight = if (isRtl) canScrollBackwardState.value else canScrollForwardState.value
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = ChipShadowTop, bottom = ChipShadowBottom),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(sortedVehicles, key = { "${it.vehicleId}_${it.lineCode}" }) { bus ->
            val isSelected = bus.vehicleId == uiState.selectedVehicleId
            val health = healthByVehicleId[bus.vehicleId]
                ?: GttFleetAnalyzer.assess(bus, uiState.routePatterns, uiState.nowMillis)
            val resolvedDir = resolvedDirectionById[bus.vehicleId]
            val directionAccent = when {
                health.isInDepot || health.isOffRoute -> null
                uiState.settings.colorByDirection && resolvedDir == 1 -> paletteSecondary
                else -> palettePrimary
            }
            val directionLabel = resolvedDir?.let { directionTermini[it] }
            ActiveBusDirectionGlassPill(
                bus = bus,
                health = health,
                nowMillis = uiState.nowMillis,
                directionAccent = directionAccent,
                isSelected = isSelected,
                isLightBasemap = isLightBasemap,
                distanceMeters = distanceByVehicleId[bus.vehicleId],
                directionLabel = directionLabel,
                showFleetLabelWithDistance = uiState.settings.showVehicleLabels,
                onClick = { onSelectVehicle(bus) },
                modifier = Modifier.animateItem(),
            )
        }
    }
} else if (uiState.settings.hasSelectedLine && !uiState.isLoadingFeed && uiState.errorMessage == null) {
    val isFilteredDirectionEmpty = focusedDirectionFilter != null && uiState.lineVehicles.isNotEmpty()
    val isNonLiveLine = com.tobus.data.network.GtfsRtProtobufParser.isNonLiveTrackedLine(
        uiState.settings.selectedLine,
    )
    val isFixedMato = !isFilteredDirectionEmpty && !isNonLiveLine && uiState.settings.dataSourceMode == DataSourceMode.MATO_LIVE
    val matoStatusDetail = if (isFixedMato) {
        uiState.sourceStatuses.firstOrNull { it.id == "mato_live" }?.detail
    } else {
        null
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isWideScreen) Alignment.CenterStart else Alignment.Center,
    ) {
        MapOverlayGlassPill(
            isLightBasemap = isLightBasemap,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = if (isWideScreen) 420.dp else 360.dp),
        ) {
            val isSelectedTramLine = isTurinTramLine(uiState.settings.selectedLine)
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isTurinMetroLine(uiState.settings.selectedLine)) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(Color(0xFFE3261E), RoundedCornerShape(5.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "M",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                            ),
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                } else {
                    Icon(
                        imageVector = ToBusIcons.vehicleForLine(uiState.settings.selectedLine),
                        contentDescription = null,
                        tint = if (isNonLiveLine) ToBusThemeTokens.secondaryAccent else ToBusThemeTokens.primaryAccent,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = when {
                            isFilteredDirectionEmpty ->
                                tr("Nessun mezzo in questa direzione", "No vehicles in this direction")
                            isNonLiveLine ->
                                tr(
                                    "Linea ${lineDisplayName(uiState.settings.selectedLine)} non tracciata dal vivo",
                                    "Line ${lineDisplayName(uiState.settings.selectedLine)} has no live tracking",
                                )
                            uiState.settings.hideInactiveOnMap && uiState.lineVehicles.isNotEmpty() -> {
                                val hiddenCount = uiState.lineVehicles.size
                                if (isSelectedTramLine) {
                                    if (hiddenCount == 1) {
                                        tr(
                                            "1 tram in deposito o fermo nascosto",
                                            "1 depot or stalled tram hidden",
                                        )
                                    } else {
                                        tr(
                                            "$hiddenCount tram in deposito o fermi nascosti",
                                            "$hiddenCount depot or stalled trams hidden",
                                        )
                                    }
                                } else {
                                    if (hiddenCount == 1) {
                                        tr(
                                            "1 mezzo in deposito o fermo nascosto",
                                            "1 depot or stalled bus hidden",
                                        )
                                    } else {
                                        tr(
                                            "$hiddenCount mezzi in deposito o fermi nascosti",
                                            "$hiddenCount depot or stalled buses hidden",
                                        )
                                    }
                                }
                            }
                            uiState.isVehicleDataMissing ->
                                tr("Dati in tempo reale non raggiungibili", "Real-time data unreachable")
                            isFixedMato ->
                                if (isSelectedTramLine) {
                                    tr(
                                        "MaTO Live · 0 tram sulla linea ${lineDisplayName(uiState.settings.selectedLine)}",
                                        "MaTO Live · 0 trams on line ${lineDisplayName(uiState.settings.selectedLine)}",
                                    )
                                } else {
                                    tr(
                                        "MaTO Live · 0 mezzi sulla linea ${lineDisplayName(uiState.settings.selectedLine)}",
                                        "MaTO Live · 0 buses on line ${lineDisplayName(uiState.settings.selectedLine)}",
                                    )
                                }
                            else ->
                                if (isSelectedTramLine) {
                                    tr(
                                        "Nessun tram attivo ora sulla linea ${lineDisplayName(uiState.settings.selectedLine)}",
                                        "No active trams right now on line ${lineDisplayName(uiState.settings.selectedLine)}",
                                    )
                                } else {
                                    tr(
                                        "Nessun mezzo attivo ora sulla linea ${lineDisplayName(uiState.settings.selectedLine)}",
                                        "No active buses right now on line ${lineDisplayName(uiState.settings.selectedLine)}",
                                    )
                                }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextBody,
                    )
                    val secondaryLine = when {
                        isNonLiveLine -> tr(
                            "Fermate, arrivi stimati e avvisi GTT disponibili",
                            "Stops, scheduled arrivals & GTT alerts",
                        )
                        !matoStatusDetail.isNullOrBlank() -> matoStatusDetail
                        else -> null
                    }
                    if (secondaryLine != null) {
                        Text(
                            text = secondaryLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextBody.copy(alpha = 0.72f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (isFilteredDirectionEmpty) {
                    Spacer(modifier = Modifier.width(6.dp))
                    TextButton(
                        onClick = { runTapWithHaptic(view, onClearDirectionFilter) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("clear_direction_filter_button"),
                    ) {
                        Text(
                            text = tr("Mostra entrambe", "Show both"),
                            style = MaterialTheme.typography.labelMedium,
                            color = ToBusThemeTokens.primaryAccent,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                } else if (isFixedMato) {
                    Spacer(modifier = Modifier.width(6.dp))
                    TextButton(
                        onClick = { runTapWithHaptic(view) { onSelectDataSourceMode(DataSourceMode.AUTO) } },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("switch_to_auto_source_button"),
                    ) {
                        Text(
                            text = tr("Usa Auto", "Use Auto"),
                            style = MaterialTheme.typography.labelMedium,
                            color = ToBusThemeTokens.secondaryAccent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
}

@Composable
internal fun MapAttributionBadge(
    mapStyle: MapStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val isLightBasemap = !mapStyle.isDark
    val contentColor = when {
        mapStyle == MapStyle.SATELLITE -> Color.White.copy(alpha = 0.88f)
        isLightBasemap -> Color(0xFF0F172A).copy(alpha = 0.72f)
        else -> Color.White.copy(alpha = 0.52f)
    }
    val containerColor = when {
        mapStyle == MapStyle.SATELLITE -> Color.Black.copy(alpha = 0.56f)
        isLightBasemap -> Color.White.copy(alpha = 0.72f)
        else -> Color.Black.copy(alpha = 0.18f)
    }
    val label = if (mapStyle == MapStyle.SATELLITE) "© Esri · OSM" else "© OpenMapTiles · © OSM"
    val description = tr("Crediti mappa e fonti dati", "Map credits and data sources")
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .testTag("map_attribution_badge")
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = description,
            ) {
                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                onClick()
            }
            .padding(horizontal = 4.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(containerColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(10.dp),
            )
            Text(
                text = label,
                color = contentColor,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private val ChipShadowTop = 6.dp
private val ChipShadowBottom = 16.dp

/**
 * Takes [top] and [bottom] more than it tells its parent. The faded row is drawn in a layer as tall as itself, which cut the shadow
 * of the chips along a straight line, plain to see on the light map. With the same room as padding inside, nothing moves.
 */
private fun Modifier.roomForShadow(top: Dp, bottom: Dp): Modifier = layout { measurable, constraints ->
    val above = top.roundToPx()
    val extra = above + bottom.roundToPx()
    val placeable = measurable.measure(constraints.offset(vertical = extra))
    layout(placeable.width, (placeable.height - extra).coerceAtLeast(0)) { placeable.place(0, -above) }
}
