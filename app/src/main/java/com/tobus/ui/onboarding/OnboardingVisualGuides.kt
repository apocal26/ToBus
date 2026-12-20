package com.tobus.ui.onboarding

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.data.model.GeoPoint
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.TransitStop
import com.tobus.data.model.tr
import com.tobus.map.TransitMapBitmapRenderer
import com.tobus.map.WebMercator
import com.tobus.notifications.StopArrivalAlertScheduler
import com.tobus.notifications.StopArrivalLiveNotifier
import com.tobus.notifications.StopArrivalLiveTrackingService
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.screens.SelectedStopArrivalsCard
import com.tobus.ui.theme.GlassCardBorder
import com.tobus.ui.theme.GlassCardFill
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.WeakHashMap
import kotlin.math.cos
import kotlin.math.sin

// ═══════════════════════════════════════════════════════════════════════════
// STEP 2: REAL TURIN MAP THEME & LIVE ROUTE PALETTE PREVIEW
// ═══════════════════════════════════════════════════════════════════════════

internal data class OnboardingMapPreviewKey(
    val style: MapStyle,
    val widthBucket: Int,
    val heightBucket: Int,
)

private const val MAX_PREVIEW_CACHE_ENTRIES = 6

private object OnboardingPreviewInFlightRegistry {
    private val lock = Any()
    private val lruOrderByCache = WeakHashMap<MutableMap<OnboardingMapPreviewKey, Bitmap>, MutableList<OnboardingMapPreviewKey>>()
    private val inFlight = HashMap<OnboardingMapPreviewKey, CompletableDeferred<Bitmap?>>()

    private fun orderForLocked(cache: MutableMap<OnboardingMapPreviewKey, Bitmap>): MutableList<OnboardingMapPreviewKey> =
        lruOrderByCache.getOrPut(cache) { mutableListOf() }

    fun touch(
        cache: MutableMap<OnboardingMapPreviewKey, Bitmap>,
        key: OnboardingMapPreviewKey,
    ) {
        synchronized(lock) {
            val lruOrder = orderForLocked(cache)
            lruOrder.remove(key)
            lruOrder.add(key)
        }
    }

    fun recordAndTrim(
        cache: MutableMap<OnboardingMapPreviewKey, Bitmap>,
        key: OnboardingMapPreviewKey,
        bitmap: Bitmap,
    ) {
        synchronized(lock) {
            cache[key] = bitmap
            val lruOrder = orderForLocked(cache)
            lruOrder.remove(key)
            lruOrder.add(key)
            while (lruOrder.size > MAX_PREVIEW_CACHE_ENTRIES) {
                val oldKey = lruOrder.removeAt(0)
                if (oldKey != key) {
                    cache.remove(oldKey)
                }
            }
        }
    }

    suspend fun getOrRender(
        key: OnboardingMapPreviewKey,
        cache: MutableMap<OnboardingMapPreviewKey, Bitmap>,
        render: suspend () -> Bitmap?,
    ): Bitmap? {
        val cached = synchronized(lock) {
            cache[key]?.takeIf { !it.isRecycled }?.also {
                val lruOrder = orderForLocked(cache)
                lruOrder.remove(key)
                lruOrder.add(key)
            }
        }
        if (cached != null) return cached

        val existing: CompletableDeferred<Bitmap?>?
        val created: CompletableDeferred<Bitmap?>?
        synchronized(lock) {
            val current = inFlight[key]
            if (current != null) {
                existing = current
                created = null
            } else {
                existing = null
                created = CompletableDeferred<Bitmap?>().also { inFlight[key] = it }
            }
        }
        if (existing != null) {
            return existing.await()
        }
        var result: Bitmap? = null
        try {
            result = render()
            if (result != null && !result.isRecycled) {
                recordAndTrim(cache, key, result)
            }
            return result
        } finally {
            synchronized(lock) {
                inFlight.remove(key)
            }
            created?.complete(result)
        }
    }
}

private fun bucketDimension(px: Int): Int = ((px + 31) / 32) * 32

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal suspend fun warmOnboardingMapPreviewCache(
    context: Context,
    widthPx: Int,
    heightPx: Int,
    density: Float,
    activeStyle: MapStyle,
    routePalette: RouteColorPalette,
    bitmapCache: MutableMap<OnboardingMapPreviewKey, Bitmap>,
) {
    val wBucket = bucketDimension(widthPx)
    val hBucket = bucketDimension(heightPx)
    val activeKey = OnboardingMapPreviewKey(
        style = activeStyle,
        widthBucket = wBucket,
        heightBucket = hBucket,
    )
    OnboardingPreviewInFlightRegistry.getOrRender(activeKey, bitmapCache) {
        withContext(Dispatchers.Default) {
            runCatching {
                TransitMapBitmapRenderer.renderOnboardingMapPreview(
                    context = context,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    density = density,
                    mapStyle = activeStyle,
                    routePalette = routePalette,
                    includeRouteOverlays = false,
                )
            }.getOrNull()
        }
    }
    for (otherStyle in MapStyle.entries) {
        if (otherStyle == activeStyle) continue
        val key = OnboardingMapPreviewKey(
            style = otherStyle,
            widthBucket = wBucket,
            heightBucket = hBucket,
        )
        OnboardingPreviewInFlightRegistry.getOrRender(key, bitmapCache) {
            withContext(Dispatchers.Default) {
                runCatching {
                    TransitMapBitmapRenderer.renderOnboardingMapPreview(
                        context = context,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        density = density,
                        mapStyle = otherStyle,
                        routePalette = routePalette,
                        includeRouteOverlays = false,
                    )
                }.getOrNull()
            }
        }
    }
}

private fun DrawScope.drawOnboardingPreviewRoutePath(
    points: List<GeoPoint>,
    lineColor: Color,
    isMapDark: Boolean,
) {
    if (points.size < 2) return
    val camera = TransitMapBitmapRenderer.ONBOARDING_PREVIEW_CAMERA
    val path = Path()
    points.forEachIndexed { idx, gp ->
        val (sx, sy) = WebMercator.latLonToScreenOffset(gp.lat, gp.lon, camera, size.width, size.height)
        if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
    }
    val glowStroke = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val casingStroke = Stroke(width = 6.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val mainStroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(path, color = lineColor.copy(alpha = if (isMapDark) 0.24f else 0.14f), style = glowStroke)
    drawPath(path, color = if (isMapDark) Color(0xD914161F) else Color(0xE6FFFFFF), style = casingStroke)
    drawPath(path, color = lineColor, style = mainStroke)
}

private fun DrawScope.drawOnboardingPreviewMarker(
    lat: Double,
    lon: Double,
    bearingDeg: Float,
    fillColor: Color,
    isMapDark: Boolean,
) {
    val camera = TransitMapBitmapRenderer.ONBOARDING_PREVIEW_CAMERA
    val (sx, sy) = WebMercator.latLonToScreenOffset(lat, lon, camera, size.width, size.height)
    val center = Offset(sx, sy)
    val radius = 7.4.dp.toPx()
    val ringRadius = radius + 2.0.dp.toPx()
    val haloRadius = radius * 1.95f

    drawCircle(
        color = fillColor.copy(alpha = if (isMapDark) 0.26f else 0.19f),
        radius = haloRadius,
        center = center,
    )
    drawCircle(
        color = if (isMapDark) Color(0xFF14161F) else Color.White,
        radius = ringRadius,
        center = center,
    )
    drawCircle(
        color = fillColor,
        radius = radius,
        center = center,
    )

    val rad = Math.toRadians((bearingDeg - 90f).toDouble())
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()
    val arrowLen = radius * 0.62f
    fun rot(lx: Float, ly: Float): Offset = Offset(
        x = sx + lx * cosA - ly * sinA,
        y = sy + lx * sinA + ly * cosA,
    )
    val chevron = Path().apply {
        val tip = rot(arrowLen, 0f)
        val left = rot(-arrowLen * 0.72f, -arrowLen * 0.68f)
        val notch = rot(-arrowLen * 0.28f, 0f)
        val right = rot(-arrowLen * 0.72f, arrowLen * 0.68f)
        moveTo(tip.x, tip.y)
        lineTo(left.x, left.y)
        lineTo(notch.x, notch.y)
        lineTo(right.x, right.y)
        close()
    }
    // Always use dark ink arrow on map markers to match MapLibreSprites.kt
    drawPath(path = chevron, color = Color(0xFF0B0F17))
}

@Composable
internal fun OnboardingRealMapPreviewCard(
    mapStyle: MapStyle,
    autoMapStyle: Boolean,
    routePalette: RouteColorPalette,
    sharedBitmapCache: MutableMap<OnboardingMapPreviewKey, Bitmap>? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val cardShape = RoundedCornerShape(if (isExpressive) 26.dp else 22.dp)

    val bitmapCache = sharedBitmapCache ?: remember { mutableStateMapOf<OnboardingMapPreviewKey, Bitmap>() }
    var lastReadyBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val primaryRouteColor by animateColorAsState(
        targetValue = Color(routePalette.primaryArgb),
        animationSpec = if (isReducedMotion) snap() else tween(180),
        label = "onboarding_preview_primary_route",
    )
    val secondaryRouteColor by animateColorAsState(
        targetValue = Color(routePalette.secondaryArgb),
        animationSpec = if (isReducedMotion) snap() else tween(180),
        label = "onboarding_preview_secondary_route",
    )

    val cardPop = remember { Animatable(1f) }
    var prevCombo by remember { mutableStateOf(mapStyle to routePalette) }
    LaunchedEffect(mapStyle, routePalette, isReducedMotion) {
        val nextCombo = mapStyle to routePalette
        if (nextCombo != prevCombo) {
            prevCombo = nextCombo
            if (!isReducedMotion) {
                cardPop.snapTo(0.98f)
                cardPop.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 420f))
            }
        }
    }

    val borderCol = if (isExpressive) {
        colorScheme.outlineVariant.copy(alpha = 0.72f)
    } else {
        GlassCardBorder
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(178.dp)
            .graphicsLayer {
                scaleX = cardPop.value
                scaleY = cardPop.value
            }
            .clip(cardShape)
            .border(1.dp, borderCol, cardShape)
            .testTag("onboarding_map_preview_card"),
    ) {
        val widthPx = with(density) { maxWidth.toPx().toInt() }.coerceIn(360, 960)
        val heightPx = with(density) { maxHeight.toPx().toInt() }.coerceIn(220, 640)
        val widthBucket = bucketDimension(widthPx)
        val heightBucket = bucketDimension(heightPx)
        val activeKey = OnboardingMapPreviewKey(
            style = mapStyle,
            widthBucket = widthBucket,
            heightBucket = heightBucket,
        )
        val activeBitmap = bitmapCache[activeKey]?.takeIf { !it.isRecycled }
        LaunchedEffect(activeBitmap) {
            if (activeBitmap != null) {
                lastReadyBitmap = activeBitmap
            }
        }

        // Only depends on mapStyle & dimensions — changing routePalette is instant with zero re-render!
        LaunchedEffect(mapStyle, widthPx, heightPx) {
            warmOnboardingMapPreviewCache(
                context = context,
                widthPx = widthPx,
                heightPx = heightPx,
                density = density.density,
                activeStyle = mapStyle,
                routePalette = routePalette,
                bitmapCache = bitmapCache,
            )
        }

        AnimatedContent(
            targetState = mapStyle,
            transitionSpec = {
                if (isReducedMotion) {
                    fadeIn(tween(100)) togetherWith fadeOut(tween(80))
                } else {
                    fadeIn(tween(220)) togetherWith fadeOut(tween(140))
                }
            },
            label = "onboarding_real_map_preview",
            modifier = Modifier.fillMaxSize(),
        ) { targetStyle ->
            val previewKey = OnboardingMapPreviewKey(
                style = targetStyle,
                widthBucket = widthBucket,
                heightBucket = heightBucket,
            )
            val bmp = bitmapCache[previewKey]?.takeIf { !it.isRecycled }
            val fallbackBmp = lastReadyBitmap?.takeIf { !it.isRecycled }
            val targetBaseColor = when (targetStyle) {
                MapStyle.DARK -> Color(0xFF22252A)
                MapStyle.POSITRON -> Color(0xFFECEFF3)
                MapStyle.VOYAGER -> Color(0xFFF2EFE9)
                MapStyle.SATELLITE -> Color(0xFF0B1218)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(targetBaseColor),
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = tr(
                            "Anteprima mappa di Torino in tema ${targetStyle.labelIt}",
                            "Turin map preview in ${targetStyle.labelIt} theme",
                        ),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (fallbackBmp != null) {
                    Image(
                        bitmap = fallbackBmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(targetBaseColor.copy(alpha = 0.28f)),
                    )
                } else {
                    val shimmerBrush = rememberGlassShimmerBrush()
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(targetBaseColor),
                    ) {
                        GlassShimmerBox(
                            modifier = Modifier.fillMaxSize(),
                            brush = shimmerBrush,
                            shape = cardShape,
                        )
                    }
                }
            }
        }

        // Instant live route & bus marker overlay (zero bitmap re-render, zero flicker on palette change)
        val isMapDark = mapStyle.isDark
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawOnboardingPreviewRoutePath(
                points = TransitMapBitmapRenderer.ONBOARDING_PREVIEW_SECONDARY_AXIS,
                lineColor = secondaryRouteColor,
                isMapDark = isMapDark,
            )
            drawOnboardingPreviewRoutePath(
                points = TransitMapBitmapRenderer.ONBOARDING_PREVIEW_PRIMARY_AXIS,
                lineColor = primaryRouteColor,
                isMapDark = isMapDark,
            )
            drawOnboardingPreviewMarker(
                lat = 45.0689,
                lon = 7.6891,
                bearingDeg = 128f,
                fillColor = primaryRouteColor,
                isMapDark = isMapDark,
            )
            drawOnboardingPreviewMarker(
                lat = 45.0644,
                lon = 7.6747,
                bearingDeg = 122f,
                fillColor = secondaryRouteColor,
                isMapDark = isMapDark,
            )
        }

        // Active map style pill pinned above live overlay
        val badgeBg = if (mapStyle.isDark) Color(0xCC0D1320) else Color(0xE0FFFFFF)
        val badgeFg = if (mapStyle.isDark) Color(0xFFF3F6FC) else Color(0xFF141B29)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .background(badgeBg, RoundedCornerShape(999.dp))
                .border(0.75.dp, badgeFg.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(primaryRouteColor, CircleShape),
            )
            Text(
                text = buildString {
                    append(mapStyle.labelIt)
                    if (autoMapStyle) append(" · ").append(tr("Sistema", "System"))
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                ),
                color = badgeFg,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun OnboardingMapThemeStepContent(
    effectiveMapStyle: MapStyle,
    autoMapStyle: Boolean,
    selectedPalette: RouteColorPalette,
    haptics: OnboardingHaptics,
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit,
    onSelectPalette: (RouteColorPalette) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val isReducedMotion = LocalToBusReducedMotion.current
    val systemThemeInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = tr("Mappa e colori", "Map & route colors"),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.4).sp,
            ),
            color = TextHero,
        )
        Text(
            text = tr(
                "Scegli il tema della mappa e i colori di linee e mezzi dal vivo.",
                "Pick a map style and route colors to see the difference live.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )

        // 2x2 grid of tactile MapStyle choices
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val rows = remember { MapStyle.entries.chunked(2) }
            rows.forEach { rowStyles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowStyles.forEach { style ->
                        val isSelected = !autoMapStyle && style == effectiveMapStyle
                        val isResolvedActive = style == effectiveMapStyle
                        OnboardingMapStyleChoiceButton(
                            style = style,
                            isSelected = isSelected,
                            isResolvedActive = isResolvedActive,
                            isExpressive = isExpressive,
                            isReducedMotion = isReducedMotion,
                            onClick = {
                                haptics.playPaletteSpark()
                                onSelectMapStyle(style)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // System Theme toggle card (non-truncated 2-line safe copy)
        val sysShape = RoundedCornerShape(if (isExpressive) 18.dp else 15.dp)
        val sysBg by animateColorAsState(
            targetValue = when {
                autoMapStyle && isExpressive -> colorScheme.primaryContainer.copy(alpha = 0.65f)
                autoMapStyle -> primaryAccent.copy(alpha = 0.16f)
                isExpressive -> colorScheme.surfaceContainerLow
                else -> GlassCardFill
            },
            animationSpec = if (isReducedMotion) snap() else tween(180),
            label = "onboarding_sys_theme_bg",
        )
        val sysBorder by animateColorAsState(
            targetValue = when {
                autoMapStyle && isExpressive -> colorScheme.primary
                autoMapStyle -> primaryAccent.copy(alpha = 0.78f)
                isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.50f)
                else -> GlassCardBorder
            },
            animationSpec = if (isReducedMotion) snap() else tween(180),
            label = "onboarding_sys_theme_border",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Switch
                    selected = autoMapStyle
                }
                .glassInteractive(systemThemeInteraction, enableHoverScale = false, hapticKind = null) {
                    haptics.playPaletteSpark()
                    onToggleAutoMapStyle(!autoMapStyle)
                }
                .background(sysBg, sysShape)
                .border(if (autoMapStyle) 1.5.dp else 1.dp, sysBorder, sysShape)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("onboarding_map_style_auto"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(
                        color = if (autoMapStyle) {
                            (if (isExpressive) colorScheme.primary else primaryAccent).copy(alpha = 0.20f)
                        } else {
                            TextSubtitle.copy(alpha = 0.12f)
                        },
                        shape = RoundedCornerShape(9.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.AutoAwesome,
                    contentDescription = null,
                    tint = if (autoMapStyle) {
                        if (isExpressive) colorScheme.primary else primaryAccent
                    } else {
                        TextSubtitle
                    },
                    modifier = Modifier.size(17.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Tema di sistema", "System theme"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (autoMapStyle && isExpressive) colorScheme.onPrimaryContainer else TextPrimary,
                    maxLines = 1,
                )
                Text(
                    text = tr(
                        "Segue chiaro o scuro del telefono",
                        "Follows your phone light/dark mode",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (autoMapStyle && isExpressive) {
                        colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
                    } else {
                        TextSubtitle
                    },
                    maxLines = 2,
                )
            }
            Box(
                modifier = Modifier
                    .background(
                        color = if (autoMapStyle) {
                            if (isExpressive) colorScheme.primary else primaryAccent
                        } else {
                            TextSubtitle.copy(alpha = 0.18f)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (autoMapStyle) tr("Attivo", "On") else tr("Spento", "Off"),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (autoMapStyle) ToBusThemeTokens.onPrimaryAccent else TextSubtitle,
                )
            }
        }

        // Route & Accent Palette swatches right inside the Map section so route lines update live!
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = tr("Colori linee e percorsi", "Route & accent palette"),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = TextSubtitle,
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val useTwoByTwoGrid = maxWidth < 340.dp || LocalDensity.current.fontScale > 1.15f
                if (useTwoByTwoGrid) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RouteColorPalette.entries.chunked(2).forEach { rowPalettes ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowPalettes.forEach { palette ->
                                    OnboardingRoutePaletteChip(
                                        palette = palette,
                                        isSelected = palette == selectedPalette,
                                        isExpressive = isExpressive,
                                        isReducedMotion = isReducedMotion,
                                        onClick = {
                                            haptics.playPaletteSpark()
                                            onSelectPalette(palette)
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RouteColorPalette.entries.forEach { palette ->
                            OnboardingRoutePaletteChip(
                                palette = palette,
                                isSelected = palette == selectedPalette,
                                isExpressive = isExpressive,
                                isReducedMotion = isReducedMotion,
                                onClick = {
                                    haptics.playPaletteSpark()
                                    onSelectPalette(palette)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingRoutePaletteChip(
    palette: RouteColorPalette,
    isSelected: Boolean,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interaction = remember(palette) { MutableInteractionSource() }
    val swatchScale = remember(palette) { Animatable(1f) }
    LaunchedEffect(isSelected, isReducedMotion) {
        if (isSelected && !isReducedMotion) {
            swatchScale.snapTo(1.11f)
            swatchScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.50f, stiffness = 500f),
            )
        }
    }
    val shape = RoundedCornerShape(14.dp)
    val bg by animateColorAsState(
        targetValue = when {
            isSelected && isExpressive -> colorScheme.primaryContainer
            isExpressive -> colorScheme.surfaceContainerLow
            isSelected -> Color(palette.primaryArgb).copy(alpha = 0.20f)
            else -> GlassPillFill
        },
        animationSpec = if (isReducedMotion) snap() else tween(180),
        label = "onboarding_palette_bg_${palette.id}",
    )
    val border by animateColorAsState(
        targetValue = when {
            isSelected && isExpressive -> colorScheme.primary
            isSelected -> Color(palette.primaryArgb).copy(alpha = 0.78f)
            isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.45f)
            else -> GlassPillBorder
        },
        animationSpec = if (isReducedMotion) snap() else tween(180),
        label = "onboarding_palette_border_${palette.id}",
    )
    Box(
        modifier = modifier
            .heightIn(min = 56.dp)
            .graphicsLayer {
                scaleX = swatchScale.value
                scaleY = swatchScale.value
            }
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .glassInteractive(interaction, enableHoverScale = false, hapticKind = null, onClick = onClick)
            .background(bg, shape)
            .border(if (isSelected) 1.5.dp else 1.dp, border, shape)
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .testTag("onboarding_palette_${palette.id}"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .background(Color(palette.primaryArgb), CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .background(Color(palette.secondaryArgb), CircleShape),
                )
            }
            Text(
                text = palette.labelIt,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = when {
                    isSelected && isExpressive -> colorScheme.onPrimaryContainer
                    isSelected -> TextPrimary
                    else -> TextSubtitle
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OnboardingMapStyleChoiceButton(
    style: MapStyle,
    isSelected: Boolean,
    isResolvedActive: Boolean,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val interaction = remember(style) { MutableInteractionSource() }
    val scaleAnim = remember(style) { Animatable(1f) }
    var prevActive by remember(style) { mutableStateOf(isResolvedActive) }

    LaunchedEffect(isResolvedActive, isReducedMotion) {
        if (isResolvedActive && !prevActive && !isReducedMotion) {
            scaleAnim.snapTo(1.05f)
            scaleAnim.animateTo(1f, spring(dampingRatio = 0.50f, stiffness = 500f))
        }
        prevActive = isResolvedActive
    }

    val corner by animateDpAsState(
        targetValue = if (isSelected) 18.dp else 14.dp,
        animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
        label = "map_choice_corner_${style.id}",
    )
    val shape = RoundedCornerShape(corner)
    val bg by animateColorAsState(
        targetValue = when {
            isSelected && isExpressive -> colorScheme.primaryContainer
            isSelected -> primaryAccent.copy(alpha = 0.20f)
            isResolvedActive && isExpressive -> colorScheme.surfaceContainer
            isResolvedActive -> Color(0x1EFFFFFF)
            isExpressive -> colorScheme.surfaceContainerLow
            else -> GlassCardFill
        },
        animationSpec = if (isReducedMotion) snap() else tween(170),
        label = "map_choice_bg_${style.id}",
    )
    val border by animateColorAsState(
        targetValue = when {
            isSelected && isExpressive -> colorScheme.primary
            isSelected -> primaryAccent.copy(alpha = 0.84f)
            isResolvedActive && isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.72f)
            isResolvedActive -> Color(0x38FFFFFF)
            isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.45f)
            else -> GlassCardBorder
        },
        animationSpec = if (isReducedMotion) snap() else tween(170),
        label = "map_choice_border_${style.id}",
    )

    val (swatchOuter, swatchInner) = when (style) {
        MapStyle.DARK -> Color(0xFF1A2130) to Color(0xFF3E4B63)
        MapStyle.POSITRON -> Color(0xFFECEFF4) to Color(0xFFBAC6D8)
        MapStyle.VOYAGER -> Color(0xFFF3ECDD) to Color(0xFFAAD6A2)
        MapStyle.SATELLITE -> Color(0xFF1F3828) to Color(0xFF56735B)
    }

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scaleAnim.value
                scaleY = scaleAnim.value
            }
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                selected = isSelected
            }
            .glassInteractive(interaction, enableHoverScale = false, hapticKind = null, onClick = onClick)
            .background(bg, shape)
            .border(if (isSelected) 1.5.dp else 1.dp, border, shape)
            .padding(horizontal = 11.dp, vertical = 8.dp)
            .testTag("onboarding_map_style_${style.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(swatchOuter)
                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
            contentAlignment = Alignment.BottomEnd,
        ) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .background(swatchInner, CircleShape),
            )
        }
        Text(
            text = style.labelIt,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (isResolvedActive) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = if (isSelected && isExpressive) colorScheme.onPrimaryContainer else TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .background(
                        color = if (isExpressive) colorScheme.primary else primaryAccent,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = ToBusThemeTokens.onPrimaryAccent,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// STEP 3: AVVISI IN FERMATA — REAL STOP POPUP (BELL HIGHLIGHTED) + SEPARATED ROUTINES + CLEAR PERMISSION EXPLANATION
// ═══════════════════════════════════════════════════════════════════════════

@Composable
internal fun OnboardingStopPopupDemoCard(
    routePalette: RouteColorPalette,
    nowMillis: Long,
    isLightBasemap: Boolean,
    haptics: OnboardingHaptics,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current

    var demoAlertActive by remember { mutableStateOf(false) }
    var demoFavorite by remember { mutableStateOf(false) }
    val hintPop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    val demoStop = remember {
        TransitStop(
            stopId = "40",
            stopCode = "40",
            name = "PORTA NUOVA",
            lat = 0.0,
            lon = 0.0,
            directionId = 0,
        )
    }
    val nowMinuteBucket = nowMillis / 60_000L
    val demoArrivals = remember(nowMinuteBucket) {
        val bucketMillis = nowMinuteBucket * 60_000L
        val nowSec = bucketMillis / 1000L
        listOf(
            StopArrival(
                lineCode = "4",
                headsign = "Falchera",
                arrivalEpochSeconds = nowSec + 4L * 60L,
                isRealtime = true,
            ),
            StopArrival(
                lineCode = "4",
                headsign = "Falchera",
                arrivalEpochSeconds = nowSec + 11L * 60L,
                isRealtime = true,
            ),
        )
    }
    val demoRule = remember(nowMinuteBucket) {
        val bucketMillis = nowMinuteBucket * 60_000L
        StopArrivalAlertRule(
            id = "onboarding_demo_alert",
            enabled = true,
            lineCode = "4",
            stopId = "40",
            stopCode = "40",
            stopName = "PORTA NUOVA",
            directionId = 0,
            terminusName = "Falchera",
            lat = 45.0623,
            lon = 7.6788,
            isOneShot = true,
            oneShotStartEpochMillis = bucketMillis,
            oneShotEndEpochMillis = bucketMillis + 45L * 60_000L,
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("onboarding_guide_single_alert"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Real Stop Arrivals Popup with a pulsing spotlight halo right on the bell icon!
        SelectedStopArrivalsCard(
            stop = demoStop,
            terminusName = "Falchera",
            selectedLine = "4",
            arrivals = demoArrivals,
            isLoading = false,
            isFavorite = demoFavorite,
            isLightBasemap = isLightBasemap,
            nowMillis = nowMillis,
            colorByDirection = true,
            routeColorPalette = routePalette,
            maxScrollHeight = 160.dp,
            oneShotRules = if (demoAlertActive) listOf(demoRule) else emptyList(),
            activeLiveRuleIds = if (demoAlertActive) setOf(demoRule.id) else emptySet(),
            onQuickAlertLineClick = { _, _, _ ->
                demoAlertActive = !demoAlertActive
                haptics.playLineStamp(added = demoAlertActive)
                if (!isReducedMotion) {
                    scope.launch {
                        hintPop.snapTo(1.04f)
                        hintPop.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 460f))
                    }
                }
            },
            onOpenLineTimetableClick = { _, _, _ ->
                haptics.playFeatureCardPop(0)
            },
            onToggleFavorite = {
                demoFavorite = !demoFavorite
                haptics.playLineStamp(added = demoFavorite)
            },
            onRefresh = {
                haptics.playPaletteSpark()
            },
            onArrivalTap = { _, _ ->
                haptics.playFeatureCardPop(0)
            },
            onClose = {
                haptics.playFeatureCardPop(0)
            },
            drawContainerSurface = true,
            animateBodySize = false,
            highlightQuickAlertBell = true,
            playHeaderButtonHaptics = false,
        )

        // Direct interactive callout beneath the popup pointing to the highlighted bell
        val hintBg by animateColorAsState(
            targetValue = when {
                demoAlertActive -> liveEmerald.copy(alpha = if (isExpressive) 0.16f else 0.14f)
                isExpressive -> colorScheme.primaryContainer.copy(alpha = 0.55f)
                else -> primaryAccent.copy(alpha = 0.14f)
            },
            animationSpec = if (isReducedMotion) snap() else tween(200),
            label = "onboarding_bell_hint_bg",
        )
        val hintBorder by animateColorAsState(
            targetValue = when {
                demoAlertActive -> liveEmerald.copy(alpha = 0.65f)
                isExpressive -> colorScheme.primary.copy(alpha = 0.45f)
                else -> primaryAccent.copy(alpha = 0.52f)
            },
            animationSpec = if (isReducedMotion) snap() else tween(200),
            label = "onboarding_bell_hint_border",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = hintPop.value
                    scaleY = hintPop.value
                }
                .background(hintBg, RoundedCornerShape(12.dp))
                .border(1.dp, hintBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = if (demoAlertActive) Icons.Rounded.Check else ToBusIcons.NotificationsActive,
                contentDescription = null,
                tint = if (demoAlertActive) liveEmerald else if (isExpressive) colorScheme.primary else primaryAccent,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = if (demoAlertActive) {
                    tr(
                        "Perfetto! Così attivi un avviso al volo.",
                        "Nice! That's how quick alerts work.",
                    )
                } else {
                    tr(
                        "Tocca la campanella qui sopra per provarlo",
                        "Tap the bell above to try it",
                    )
                },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (demoAlertActive) {
                    TextPrimary
                } else if (isExpressive) {
                    colorScheme.onPrimaryContainer
                } else {
                    TextPrimary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun OnboardingLiveAlertsStepContent(
    routePalette: RouteColorPalette,
    nowMillis: Long,
    isLightBasemap: Boolean,
    showInlineStopDemo: Boolean,
    haptics: OnboardingHaptics,
    onLocationPermissionResult: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val isReducedMotion = LocalToBusReducedMotion.current

    val needsNotifRuntime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val needsExactAlarm = StopArrivalLiveNotifier.needsExactAlarmPermission()

    fun checkNotificationsReady(): Boolean {
        val runtimeGranted = !needsNotifRuntime ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return runtimeGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun checkLocationReady(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    var requestedNotifOnce by rememberSaveable { mutableStateOf(false) }
    var notificationsGranted by remember { mutableStateOf(checkNotificationsReady()) }
    var requestedLocationOnce by rememberSaveable { mutableStateOf(false) }
    var locationGranted by remember { mutableStateOf(checkLocationReady()) }
    var exactAlarmsGranted by remember {
        mutableStateOf(StopArrivalLiveNotifier.canScheduleExactAlarms(context))
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val readyNow = granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (readyNow && !notificationsGranted) {
            haptics.playStepTransition(forward = true)
        }
        notificationsGranted = readyNow
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val grantedNow = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            checkLocationReady()
        if (grantedNow && !locationGranted) {
            haptics.playStepTransition(forward = true)
        }
        locationGranted = grantedNow
        onLocationPermissionResult(grantedNow)
    }

    // Auto-refresh permissions immediately when returning from Android Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowNotif = checkNotificationsReady()
                if (nowNotif && !notificationsGranted) {
                    haptics.playStepTransition(forward = true)
                }
                notificationsGranted = nowNotif

                val nowLoc = checkLocationReady()
                if (nowLoc != locationGranted) {
                    locationGranted = nowLoc
                    if (nowLoc) haptics.playStepTransition(forward = true)
                    onLocationPermissionResult(nowLoc)
                }

                val nowExact = StopArrivalLiveNotifier.canScheduleExactAlarms(context)
                if (nowExact != exactAlarmsGranted) {
                    exactAlarmsGranted = nowExact
                    if (nowExact) {
                        haptics.playStepTransition(forward = true)
                        StopArrivalLiveTrackingService.resetBackgroundStartThrottle()
                        StopArrivalAlertScheduler.syncSchedule(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cardBg = if (isExpressive) colorScheme.surfaceContainerLow else GlassCardFill
    val cardShape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)
    val dividerColor = if (isExpressive) {
        colorScheme.outlineVariant.copy(alpha = 0.45f)
    } else {
        Color.White.copy(alpha = 0.12f)
    }

    val permEnter = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    val tipEnter = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    LaunchedEffect(isReducedMotion) {
        if (isReducedMotion) {
            permEnter.snapTo(1f)
            tipEnter.snapTo(1f)
        } else {
            permEnter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 360f))
        }
    }
    LaunchedEffect(isReducedMotion) {
        if (!isReducedMotion) {
            kotlinx.coroutines.delay(75L)
            tipEnter.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 360f))
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = tr("Avvisi in fermata", "Stop arrival alerts"),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.4).sp,
                ),
                color = TextHero,
            )
            Text(
                text = tr(
                    "Tocca la campanella su una fermata per un avviso al volo, o attiva i permessi facoltativi qui sotto.",
                    "Tap the bell on any stop for a quick alert, or enable optional permissions below.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
        }

        // Inline interactive stop popup demo on portrait phone (tablet places it in left hero pane)
        if (showInlineStopDemo) {
            OnboardingStopPopupDemoCard(
                routePalette = routePalette,
                nowMillis = nowMillis,
                isLightBasemap = isLightBasemap,
                haptics = haptics,
            )
        }

        // ── UNIFIED OPTIONAL PERMISSIONS CARD (NOTIFICATIONS + LOCATION) ──
        val allNotifReady = notificationsGranted && (!needsExactAlarm || exactAlarmsGranted)
        val groupBorder = when {
            allNotifReady && locationGranted -> liveEmerald.copy(alpha = 0.65f)
            isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.55f)
            else -> GlassCardBorder
        }
        val groupBg = if (allNotifReady && locationGranted) {
            liveEmerald.copy(alpha = if (isExpressive) 0.14f else 0.12f)
        } else {
            cardBg
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = permEnter.value
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 20f
                    val s = 0.95f + 0.05f * p
                    scaleX = s
                    scaleY = s
                }
                .background(groupBg, cardShape)
                .border(1.dp, groupBorder, cardShape)
                .testTag("onboarding_alert_permission_card"),
        ) {
            // Row 1: Notifications / Exact Alarms
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            color = (if (allNotifReady) liveEmerald else secondaryAccent).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            allNotifReady -> Icons.Rounded.Check
                            !notificationsGranted -> ToBusIcons.NotificationsActive
                            else -> ToBusIcons.Schedule
                        },
                        contentDescription = null,
                        tint = if (allNotifReady) liveEmerald else secondaryAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = when {
                            allNotifReady -> tr("Notifiche attive", "Notifications ready")
                            !notificationsGranted -> tr("Notifiche sul telefono", "Phone notifications")
                            else -> tr("Permesso orari esatti", "Exact timing permission")
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            allNotifReady -> tr("Avvisi live e orari esatti pronti", "Live & exact-minute alerts ready")
                            !notificationsGranted -> tr("Ti avvisa quando il bus sta arrivando", "Notifies you as your bus approaches")
                            else -> tr("Avvia le routine al minuto esatto", "Triggers routines on the exact minute")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (allNotifReady) {
                    Row(
                        modifier = Modifier
                            .background(liveEmerald.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = liveEmerald,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = tr("Attivo", "Ready"),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = liveEmerald,
                        )
                    }
                } else {
                    val actionInteraction = remember { MutableInteractionSource() }
                    val actionTag = if (!notificationsGranted) {
                        "onboarding_request_notif_button"
                    } else {
                        "onboarding_request_exact_alarm_button"
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics(mergeDescendants = true) { role = Role.Button }
                            .glassInteractive(actionInteraction, enableHoverScale = false, hapticKind = null) {
                                haptics.playPaletteSpark()
                                if (!notificationsGranted) {
                                    val hasRuntimePerm = !needsNotifRuntime ||
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                                        PackageManager.PERMISSION_GRANTED
                                    val activity = context.findActivity()
                                    val permanentlyDenied = needsNotifRuntime &&
                                        requestedNotifOnce &&
                                        activity != null &&
                                        !ActivityCompat.shouldShowRequestPermissionRationale(
                                            activity,
                                            Manifest.permission.POST_NOTIFICATIONS,
                                        )
                                    if (hasRuntimePerm || permanentlyDenied) {
                                        val openedNotifSettings = runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                },
                                            )
                                        }.isSuccess
                                        if (!openedNotifSettings) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                        data = Uri.fromParts("package", context.packageName, null)
                                                    },
                                                )
                                            }
                                        }
                                    } else {
                                        requestedNotifOnce = true
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                } else {
                                    runCatching {
                                        context.startActivity(
                                            StopArrivalLiveNotifier.buildExactAlarmSettingsIntent(context),
                                        )
                                    }
                                }
                            }
                            .testTag(actionTag),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    color = if (isExpressive) colorScheme.primary else primaryAccent,
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = tr("Consenti", "Allow"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = ToBusThemeTokens.onPrimaryAccent,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 13.dp),
                thickness = 0.8.dp,
                color = dividerColor,
            )

            // Row 2: Location GPS
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 12.dp)
                    .testTag("onboarding_location_permission_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            color = (if (locationGranted) liveEmerald else primaryAccent).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (locationGranted) Icons.Rounded.Check else ToBusIcons.MyLocation,
                        contentDescription = null,
                        tint = if (locationGranted) liveEmerald else primaryAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (locationGranted) {
                            tr("Posizione attiva", "Location ready")
                        } else {
                            tr("Posizione GPS", "GPS location")
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = tr(
                            "Fermate vicine e distanza reale dei mezzi",
                            "Nearby stops and live bus distances",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (locationGranted) {
                    Row(
                        modifier = Modifier
                            .background(liveEmerald.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = liveEmerald,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = tr("Attiva", "Ready"),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = liveEmerald,
                        )
                    }
                } else {
                    val locInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics(mergeDescendants = true) { role = Role.Button }
                            .glassInteractive(locInteraction, enableHoverScale = false, hapticKind = null) {
                                haptics.playPaletteSpark()
                                val activity = context.findActivity()
                                val permanentlyDenied = requestedLocationOnce &&
                                    activity != null &&
                                    !ActivityCompat.shouldShowRequestPermissionRationale(
                                        activity,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                    ) &&
                                    !ActivityCompat.shouldShowRequestPermissionRationale(
                                        activity,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    )
                                if (permanentlyDenied) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            },
                                        )
                                    }
                                } else {
                                    requestedLocationOnce = true
                                    locationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        ),
                                    )
                                }
                            }
                            .testTag("onboarding_request_location_button"),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    color = if (isExpressive) colorScheme.primary else primaryAccent,
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = tr("Consenti", "Allow"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = ToBusThemeTokens.onPrimaryAccent,
                            )
                        }
                    }
                }
            }
        }

        // Quiet informational tip row (replaces divider + bulky fake-button breadcrumb card)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = tipEnter.value
                    alpha = p.coerceIn(0f, 1f)
                    translationY = (1f - p) * 14f
                }
                .background(
                    color = if (isExpressive) colorScheme.surfaceContainerLow.copy(alpha = 0.72f) else GlassPillFill,
                    shape = RoundedCornerShape(14.dp),
                )
                .border(
                    width = 1.dp,
                    color = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.35f) else GlassPillBorder,
                    shape = RoundedCornerShape(14.dp),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("onboarding_guide_routine_alert"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = TextSubtitle,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = tr(
                    "Routine scuola o lavoro? Impostale in Impostazioni → Avvisi di arrivo.",
                    "Daily school or work routines? Set them up in Settings → Arrival alerts.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
        }
    }
}
