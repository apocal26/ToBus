package com.tobus.ui.widgetconfig

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.core.turinClockFormat
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.map.TransitMapBitmapRenderer
import com.tobus.map.WidgetMapCameraAndScale
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowActiveFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Maps each [WidgetCameraMode] to a distinct Material Symbol icon across Settings and per-widget config.
 */
internal fun widgetCameraModeIcon(mode: WidgetCameraMode): ImageVector = when (mode) {
    WidgetCameraMode.AUTO_FIT_BUSES -> ToBusIcons.AutoAwesome
    WidgetCameraMode.AROUND_FAVORITE_STOP -> Icons.Rounded.Place
    WidgetCameraMode.AROUND_ME -> ToBusIcons.MyLocation
    WidgetCameraMode.FIXED_AREA -> ToBusIcons.CropFree
}

/**
 * Reusable 3-preset radius control (`1,5 km · 2,5 km · 4 km`) with calibrated travel-time hint.
 */
@Composable
fun WidgetFramingRadiusSelector(
    selectedRadius: WidgetFramingRadius,
    onSelectRadius: (WidgetFramingRadius) -> Unit,
    tagPrefix: String = "widget_framing_radius",
    modifier: Modifier = Modifier,
) {
    val radii = WidgetFramingRadius.entries
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr("Raggio visibile", "Visible radius"),
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
            )
            Text(
                text = selectedRadius.hintIt,
                style = MaterialTheme.typography.labelSmall,
                color = ToBusThemeTokens.secondaryAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SlidingGlassSegmentedControl(
            items = radii,
            selectedIndex = radii.indexOf(selectedRadius).coerceAtLeast(0),
            labelProvider = { it.labelIt },
            onSelect = { _, item -> onSelectRadius(item) },
            tagPrefix = tagPrefix,
        )
    }
}

/**
 * Reusable favorite stop anchor selector for [WidgetCameraMode.AROUND_FAVORITE_STOP].
 * Prioritizes favorite stops belonging to [lineCode], falling back to a calm explanation if none exist yet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetAnchorStopSelector(
    lineCode: String,
    favoriteStops: List<FavoriteStop>,
    selectedStopId: String?,
    directionFilter: WidgetDirectionFilter,
    colorByDirection: Boolean,
    palette: RouteColorPalette,
    onSelectStopId: (String?) -> Unit,
    tagPrefix: String = "widget_anchor_stop",
    modifier: Modifier = Modifier,
) {
    val cleanLine = lineCode.trim()
    val lineFavs = remember(favoriteStops, cleanLine) {
        if (cleanLine.isEmpty()) favoriteStops
        else favoriteStops.filter { it.lineCode.equals(cleanLine, ignoreCase = true) }
    }
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = tr("Fermata di riferimento", "Anchor stop"),
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
        )
        if (lineFavs.isEmpty()) {
            val emptyShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isExpressive) colorScheme.surfaceContainerHigh else GlassRowFill,
                        emptyShape,
                    )
                    .then(
                        if (isExpressive) Modifier else Modifier.border(1.dp, GlassRowBorder, emptyShape),
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = if (cleanLine.isNotEmpty()) {
                        tr(
                            "Nessuna fermata preferita salvata per la Linea ${lineDisplayName(cleanLine)}. Salva una fermata con ★ dalla mappa per centrarla qui (altrimenti il widget inquadra tutta la linea).",
                            "No favorite stop saved for Line ${lineDisplayName(cleanLine)} yet. Tap ★ on a stop in the map to anchor it here (otherwise the widget frames the whole line).",
                        )
                    } else {
                        tr(
                            "Salva una fermata preferita con ★ dalla mappa per centrare il widget intorno ad essa.",
                            "Save a favorite stop with ★ from the map to frame the widget around it.",
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        } else {
            val resolvedEffectiveId = remember(selectedStopId, lineFavs, directionFilter) {
                val explicit = selectedStopId?.trim()?.takeIf { it.isNotEmpty() }
                if (explicit != null && lineFavs.any { it.stopId.equals(explicit, ignoreCase = true) }) {
                    explicit
                } else {
                    val targetDir = directionFilter.directionId
                    val dirMatch = targetDir?.let { d -> lineFavs.firstOrNull { it.directionId == d } }
                    (dirMatch ?: lineFavs.first()).stopId
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                lineFavs.forEach { fav ->
                    val isSelected = fav.stopId.equals(resolvedEffectiveId, ignoreCase = true)
                    val dotColor = if (colorByDirection && fav.directionId == 1) {
                        Color(palette.secondaryArgb)
                    } else {
                        Color(palette.primaryArgb)
                    }
                    val chipInt = remember(fav.stopId) { MutableInteractionSource() }
                    val chipShape = RoundedCornerShape(999.dp)
                    val isAnchorReducedMotion = LocalToBusReducedMotion.current
                    val chipFill by animateColorAsState(
                        targetValue = when {
                            isExpressive && isSelected -> colorScheme.secondaryContainer
                            isExpressive -> colorScheme.surfaceContainerHigh
                            isSelected -> GlassRowActiveFill
                            else -> GlassRowFill
                        },
                        animationSpec = if (isAnchorReducedMotion) snap() else tween(160),
                        label = "widget_anchor_bg_${fav.stopId}",
                    )
                    val chipTitleColor by animateColorAsState(
                        targetValue = when {
                            isExpressive && isSelected -> colorScheme.onSecondaryContainer
                            isSelected -> TextPrimary
                            else -> TextBody
                        },
                        animationSpec = if (isAnchorReducedMotion) snap() else tween(160),
                        label = "widget_anchor_title_${fav.stopId}",
                    )
                    val chipSubColor = if (isExpressive && isSelected) {
                        colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                    } else {
                        TextSubtitle
                    }
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .selectedForAccessibility(isSelected)
                            .glassInteractive(chipInt) { onSelectStopId(fav.stopId) }
                            .background(chipFill, chipShape)
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier.border(
                                        width = if (isSelected) 1.3.dp else 1.dp,
                                        color = if (isSelected) secondaryAccent.copy(alpha = 0.65f) else GlassRowBorder,
                                        shape = chipShape,
                                    )
                                },
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("${tagPrefix}_${fav.stopId}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(dotColor, CircleShape),
                        )
                        Column {
                            Text(
                                text = shortTurinPlaceName(fav.name),
                                style = MaterialTheme.typography.labelMedium,
                                color = chipTitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val terminus = fav.terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
                            if (terminus != null) {
                                Text(
                                    text = "→ $terminus",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = chipSubColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reusable single-direction filter selector (`Entrambe`, `→ Capolinea 1`, `→ Capolinea 2`)
 * with palette-matched color dots and crisp Liquid Glass selection state.
 */
@Composable
fun WidgetDirectionFilterSelector(
    selectedFilter: WidgetDirectionFilter,
    dir0Name: String?,
    dir1Name: String?,
    colorByDirection: Boolean,
    palette: RouteColorPalette,
    isLoadingTermini: Boolean = false,
    onSelectFilter: (WidgetDirectionFilter) -> Unit,
    tagPrefix: String = "widget_direction",
    modifier: Modifier = Modifier,
) {
    val primaryColor = Color(palette.primaryArgb)
    val secondaryColor = if (colorByDirection) Color(palette.secondaryArgb) else primaryColor
    val dir0Label = dir0Name?.takeIf { it.isNotBlank() }?.let { "→ ${shortTurinPlaceName(it)}" }
        ?: WidgetDirectionFilter.DIR_0.labelIt
    val dir1Label = dir1Name?.takeIf { it.isNotBlank() }?.let { "→ ${shortTurinPlaceName(it)}" }
        ?: WidgetDirectionFilter.DIR_1.labelIt

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr("Direzione nel widget", "Widget direction"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            if (isLoadingTermini) {
                WidgetConfiguratorLoader(
                    size = if (ToBusThemeTokens.isExpressive) 18.dp else 14.dp,
                    inline = true,
                )
            }
        }
        Text(
            text = tr(
                "Filtra una sola direzione per dimezzare i mezzi sovrapposti sulle linee più frequenti.",
                "Filter a single direction to halve overlapping vehicles on high-frequency lines.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )

        val options = listOf(
            Triple(
                WidgetDirectionFilter.BOTH,
                tr("Entrambe le direzioni", "Both directions"),
                tr("Andata e ritorno sulla stessa mappa", "Both directions on the same map"),
            ),
            Triple(
                WidgetDirectionFilter.DIR_0,
                dir0Label,
                tr("Mostra solo mezzi e tracciato di questa direzione", "Show only vehicles and route for this direction"),
            ),
            Triple(
                WidgetDirectionFilter.DIR_1,
                dir1Label,
                tr("Mostra solo mezzi e tracciato di questa direzione", "Show only vehicles and route for this direction"),
            ),
        )

        val isExpressive = ToBusThemeTokens.isExpressive
        val colorScheme = MaterialTheme.colorScheme
        val lightDotBorder = if (isExpressive && !ToBusThemeTokens.isDarkSurface) {
            Modifier.border(0.75.dp, colorScheme.outline.copy(alpha = 0.55f), CircleShape)
        } else {
            Modifier
        }

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            options.forEach { (filter, title, subtitle) ->
                val isSelected = selectedFilter == filter
                val activeAccent = when (filter) {
                    WidgetDirectionFilter.DIR_0 -> primaryColor
                    WidgetDirectionFilter.DIR_1 -> secondaryColor
                    WidgetDirectionFilter.BOTH -> ToBusThemeTokens.secondaryAccent
                }
                val shape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
                val rowInt = remember(filter) { MutableInteractionSource() }
                val isDirReducedMotion = LocalToBusReducedMotion.current
                val rowFill by animateColorAsState(
                    targetValue = when {
                        isExpressive && isSelected -> colorScheme.secondaryContainer
                        isExpressive -> colorScheme.surfaceContainerHigh
                        isSelected -> GlassRowActiveFill
                        else -> GlassRowFill
                    },
                    animationSpec = if (isDirReducedMotion) snap() else tween(170),
                    label = "widget_dir_bg_${filter.id}",
                )
                val rowTitleColor by animateColorAsState(
                    targetValue = if (isExpressive && isSelected) colorScheme.onSecondaryContainer else TextPrimary,
                    animationSpec = if (isDirReducedMotion) snap() else tween(170),
                    label = "widget_dir_title_${filter.id}",
                )
                val rowSubtitleColor by animateColorAsState(
                    targetValue = if (isExpressive && isSelected) {
                        colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                    } else {
                        TextSubtitle
                    },
                    animationSpec = if (isDirReducedMotion) snap() else tween(170),
                    label = "widget_dir_sub_${filter.id}",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .selectedForAccessibility(isSelected)
                        .glassInteractive(rowInt) { onSelectFilter(filter) }
                        .background(rowFill, shape)
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(
                                    width = if (isSelected) 1.3.dp else 1.dp,
                                    color = if (isSelected) activeAccent.copy(alpha = 0.58f) else GlassRowBorder,
                                    shape = shape,
                                )
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("${tagPrefix}_${filter.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    when (filter) {
                        WidgetDirectionFilter.BOTH -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.width(24.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .background(primaryColor, CircleShape)
                                        .then(lightDotBorder),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .background(secondaryColor, CircleShape)
                                        .then(lightDotBorder),
                                )
                            }
                        }
                        WidgetDirectionFilter.DIR_0 -> {
                            Box(
                                modifier = Modifier.width(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .background(primaryColor, CircleShape)
                                        .then(lightDotBorder),
                                )
                            }
                        }
                        WidgetDirectionFilter.DIR_1 -> {
                            Box(
                                modifier = Modifier.width(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .background(secondaryColor, CircleShape)
                                        .then(lightDotBorder),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = rowTitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = rowSubtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (isExpressive) colorScheme.onSecondaryContainer else activeAccent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Step 2 of per-widget configuration (used by [com.tobus.widget.BusMapWidgetConfigureActivity]
 * and [WidgetLinePickerSheet]): lets the user customize direction filter, map framing mode,
 * calibrated radius, and anchor favorite stop for this specific Home Screen widget instance.
 */
@Composable
fun WidgetMapConfigStep(
    widgetSizeBadge: String,
    initialConfig: WidgetMapConfig,
    favoriteStops: List<FavoriteStop>,
    colorByDirection: Boolean,
    palette: RouteColorPalette,
    isReconfiguring: Boolean,
    canGoBackToLinePicker: Boolean,
    onChangeLine: () -> Unit,
    onConfirm: (WidgetMapConfig) -> Unit,
    onClose: () -> Unit,
    settings: UserWidgetSettings = UserWidgetSettings(
        colorByDirection = colorByDirection,
        routeColorPalette = palette,
    ),
    isSquareWidget: Boolean = false,
    applyStatusBarPadding: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val cleanLine = initialConfig.lineCode.trim().uppercase()
    val systemDark = isSystemInDarkTheme()

    var directionFilter by rememberSaveable(cleanLine, initialConfig.directionFilter) {
        mutableStateOf(initialConfig.directionFilter)
    }
    var cameraMode by rememberSaveable(cleanLine, initialConfig.cameraMode) {
        mutableStateOf(initialConfig.cameraMode ?: WidgetCameraMode.AUTO_FIT_BUSES)
    }
    var framingRadius by rememberSaveable(cleanLine, initialConfig.framingRadius) {
        mutableStateOf(initialConfig.framingRadius ?: WidgetFramingRadius.BALANCED)
    }
    var anchorStopId by rememberSaveable(cleanLine, initialConfig.anchorStopId) {
        mutableStateOf(initialConfig.anchorStopId)
    }
    var themeMode by rememberSaveable(cleanLine, initialConfig.themeMode) {
        mutableStateOf(initialConfig.themeMode)
    }

    val repo = remember(appContext) { GttRealtimeRepository.getInstance(appContext) }
    val prefs = remember(appContext) { ToBusPreferences.getInstance(appContext) }
    var patterns by remember(cleanLine) { mutableStateOf<List<RoutePattern>>(emptyList()) }
    var isLoadingPatterns by remember(cleanLine) { mutableStateOf(cleanLine.isNotEmpty()) }
    var lineVehicles by remember(cleanLine) {
        val snap = repo.getLastCachedSnapshot()
        val initial = if (cleanLine.isEmpty()) {
            emptyList()
        } else {
            snap?.allVehicles?.filter {
                it.lineCode.equals(cleanLine, ignoreCase = true) ||
                    it.rawRouteId.equals(cleanLine, ignoreCase = true)
            }.orEmpty()
        }
        mutableStateOf<List<BusVehicle>>(initial)
    }
    var previewTimestampMillis by remember(cleanLine) {
        mutableStateOf(repo.getLastCachedSnapshot()?.fetchedAtMillis)
    }

    LaunchedEffect(cleanLine) {
        if (cleanLine.isEmpty()) {
            patterns = emptyList()
            lineVehicles = emptyList()
            isLoadingPatterns = false
            return@LaunchedEffect
        }
        isLoadingPatterns = true
        val loadedPatterns = withContext(Dispatchers.IO) {
            runSuspendCatching {
                repo.fetchRoutePatterns(lineCode = cleanLine)
            }.getOrDefault(emptyList())
        }
        patterns = loadedPatterns
        isLoadingPatterns = false

        if (lineVehicles.isEmpty()) {
            val diskCached = withContext(Dispatchers.IO) {
                runSuspendCatching {
                    repo.loadFreshWidgetLineVehicles(cleanLine, maxAgeMillis = 2L * 60L * 60_000L)
                }.getOrNull()
            }
            if (diskCached != null) {
                previewTimestampMillis = diskCached.first
                lineVehicles = diskCached.second
            }
        }
    }

    var previewBitmap by remember(cleanLine) { mutableStateOf<Bitmap?>(null) }
    var isRenderingPreview by remember(cleanLine) { mutableStateOf(false) }
    val density = LocalDensity.current.density.coerceIn(2.0f, 3.0f)
    val previewWdp = if (isSquareWidget) 170 else 320
    val previewHdp = if (isSquareWidget) 170 else 170

    LaunchedEffect(
        cleanLine,
        themeMode,
        directionFilter,
        cameraMode,
        framingRadius,
        anchorStopId,
        patterns,
        lineVehicles,
        systemDark,
        settings.appVisualStyle,
        palette,
        colorByDirection,
        isSquareWidget,
    ) {
        if (cleanLine.isEmpty()) {
            previewBitmap = null
            return@LaunchedEffect
        }
        isRenderingPreview = true
        val draftConfig = WidgetMapConfig(
            lineCode = cleanLine,
            directionFilter = directionFilter,
            cameraMode = cameraMode,
            framingRadius = if (cameraMode.supportsFramingRadius) framingRadius else null,
            anchorStopId = if (cameraMode == WidgetCameraMode.AROUND_FAVORITE_STOP) anchorStopId else null,
            themeMode = themeMode,
        )
        val rendered = withContext(Dispatchers.IO) {
            withTimeoutOrNull(3_500L) {
                runSuspendCatching {
                    val userLoc = if (cameraMode == WidgetCameraMode.AROUND_ME) {
                        WidgetMapCameraAndScale.resolveBestLastKnownTurinLocation(
                            context = appContext,
                            prefs = prefs,
                            nowMillis = System.currentTimeMillis(),
                        )
                    } else {
                        null
                    }
                    TransitMapBitmapRenderer.renderWidgetMap(
                        context = appContext,
                        widthPx = (previewWdp * density).toInt(),
                        heightPx = (previewHdp * density).toInt(),
                        density = density,
                        settings = settings.copy(
                            selectedLine = cleanLine,
                            colorByDirection = colorByDirection,
                            routeColorPalette = palette,
                        ),
                        vehicles = lineVehicles,
                        routePatterns = patterns,
                        favoriteStops = favoriteStops,
                        isCompactSquare = isSquareWidget,
                        cornerRadiusDp = 0f,
                        widgetConfig = draftConfig,
                        userLocation = userLoc,
                    )
                }.getOrNull()
            }
        }
        if (rendered != null) {
            previewBitmap = rendered
        }
        isRenderingPreview = false
    }

    val dir0Name = remember(patterns) {
        (patterns.firstOrNull { it.directionId == 0 } ?: patterns.getOrNull(0))?.terminusName()
    }
    val dir1Name = remember(patterns) {
        (patterns.firstOrNull { it.directionId == 1 } ?: patterns.getOrNull(1))?.terminusName()
    }

    BackHandler(enabled = canGoBackToLinePicker) {
        onChangeLine()
    }

    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val useSecondaryBadge = colorByDirection && directionFilter == WidgetDirectionFilter.DIR_1
    val badgeBg = if (ToBusThemeTokens.isExpressive) {
        if (useSecondaryBadge) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    } else {
        Color(if (useSecondaryBadge) palette.secondaryArgb else palette.primaryArgb)
    }
    val badgeFg = if (ToBusThemeTokens.isExpressive) {
        if (useSecondaryBadge) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary
    } else {
        Color(if (useSecondaryBadge) palette.onSecondaryArgb else palette.onPrimaryArgb)
    }

    val selectableModes = remember(initialConfig.cameraMode) {
        if (initialConfig.cameraMode == WidgetCameraMode.FIXED_AREA) {
            WidgetCameraMode.entries
        } else {
            listOf(
                WidgetCameraMode.AUTO_FIT_BUSES,
                WidgetCameraMode.AROUND_FAVORITE_STOP,
                WidgetCameraMode.AROUND_ME,
            )
        }
    }

    val isExpressiveRoot = ToBusThemeTokens.isExpressive
    Column(
        modifier = modifier
            .then(
                if (applyStatusBarPadding) {
                    Modifier
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .navigationBarsPadding()
                } else {
                    Modifier.navigationBarsPadding()
                },
            )
            .then(
                if (!isExpressiveRoot && applyStatusBarPadding) {
                    Modifier.background(
                        Brush.verticalGradient(
                            colors = listOf(secondaryAccent.copy(alpha = 0.08f), Color.Transparent),
                            startY = 0f,
                            endY = 260f,
                        ),
                    )
                } else {
                    Modifier
                },
            )
            .padding(
                start = 18.dp,
                end = 18.dp,
                top = if (applyStatusBarPadding) 14.dp else 6.dp,
                bottom = 14.dp,
            ),
    ) {
        // Header row: back/badge + close
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canGoBackToLinePicker) {
                    GlassCircleIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = tr("Torna alla scelta linea", "Back to line picker"),
                        tint = TextPrimary,
                        iconSize = 18.dp,
                        hapticKind = LightHapticKind.TAP_SOFT,
                        onClick = onChangeLine,
                        modifier = Modifier.testTag("widget_config_back_button"),
                    )
                }
                WidgetConfiguratorBadge(
                    icon = ToBusIcons.Widgets,
                    label = widgetSizeBadge,
                )
            }
            GlassCircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                hapticKind = LightHapticKind.SHEET_CLOSE,
                onClick = onClose,
                modifier = Modifier.testTag("widget_config_close_button"),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = if (isReconfiguring) {
                tr("Personalizza questo widget", "Customize this widget")
            } else {
                tr("Configura la vista del widget", "Configure widget view")
            },
            style = MaterialTheme.typography.headlineSmall,
            color = TextHero,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = tr(
                "Queste scelte valgono solo per questo widget sulla Home.",
                "These settings apply only to this Home Screen widget.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Scrollable controls
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Selected Line Hero Row
            val isExpressiveStep = ToBusThemeTokens.isExpressive
            val stepScheme = MaterialTheme.colorScheme
            val heroShape = RoundedCornerShape(if (isExpressiveStep) 22.dp else 16.dp)
            val changeLineInt = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isExpressiveStep) stepScheme.surfaceContainerHigh else GlassRowFill,
                        heroShape,
                    )
                    .then(
                        if (isExpressiveStep) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, badgeBg.copy(alpha = 0.40f), heroShape)
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .background(badgeBg, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cleanLine,
                        style = MaterialTheme.typography.titleMedium,
                        color = badgeFg,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Linea ${lineDisplayName(cleanLine)}", "Line ${lineDisplayName(cleanLine)}"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    val routeHint = when {
                        dir0Name != null && dir1Name != null ->
                            "${shortTurinPlaceName(dir0Name)} ↔ ${shortTurinPlaceName(dir1Name)}"
                        dir0Name != null -> "→ ${shortTurinPlaceName(dir0Name)}"
                        isLoadingPatterns -> tr("Carico capolinea…", "Loading termini…")
                        else -> tr("Linea fissa per questo widget", "Fixed line for this widget")
                    }
                    Text(
                        text = routeHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .glassInteractive(changeLineInt, onClick = onChangeLine)
                        .background(
                            if (isExpressiveStep) stepScheme.secondaryContainer else GlassPillFill,
                            RoundedCornerShape(999.dp),
                        )
                        .then(
                            if (isExpressiveStep) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("widget_config_change_line_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Cambia", "Change"),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isExpressiveStep) stepScheme.onSecondaryContainer else TextPrimary,
                    )
                }
            }

            // Live Widget Preview (starts coherent with device theme, updates live when theme/direction/framing changes)
            val nowMillis = remember { System.currentTimeMillis() }
            val previewDisplayedCount = remember(lineVehicles, patterns, settings.hideInactiveInWidget, directionFilter, nowMillis) {
                WidgetMapCameraAndScale.filterVehiclesForWidget(
                    vehicles = lineVehicles,
                    routePatterns = patterns,
                    hideInactive = settings.hideInactiveInWidget,
                    directionFilter = directionFilter,
                    nowMillis = nowMillis,
                ).let { WidgetMapCameraAndScale.countActiveVehicles(it, patterns, nowMillis) }
            }
            val timeFormatter = remember { turinClockFormat() }
            val previewTimeLabel = previewTimestampMillis?.let { timeFormatter.format(Date(it)) } ?: "--:--"
            val previewTerminusShort = when (directionFilter) {
                WidgetDirectionFilter.DIR_0 -> dir0Name?.let(::shortTurinPlaceName)
                WidgetDirectionFilter.DIR_1 -> dir1Name?.let(::shortTurinPlaceName)
                WidgetDirectionFilter.BOTH -> null
            }
            val effectivePreviewMapIsDark = themeMode.resolveIsDark(systemDark)
            val previewVisualStyle = settings.appVisualStyle
            val stageExpressive = ToBusThemeTokens.isExpressive
            val stageBrush = rememberWidgetPreviewWallpaperBrush()
            val stageShape = remember(stageExpressive) { RoundedCornerShape(if (stageExpressive) 20.dp else 18.dp) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(stageBrush, stageShape)
                    .then(
                        if (stageExpressive) Modifier else Modifier.border(1.dp, GlassBandBorder, stageShape),
                    )
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("widget_config_preview_stage"),
                contentAlignment = Alignment.Center,
            ) {
                ToBusTheme(
                    palette = palette,
                    visualStyle = previewVisualStyle,
                    darkThemeOverride = effectivePreviewMapIsDark,
                ) {
                    MapLiveWidgetPreviewCard(
                        lineCode = cleanLine,
                        isSquare = isSquareWidget,
                        aspectRatio = if (isSquareWidget) 1f else 1.88f,
                        bitmap = previewBitmap,
                        isRefreshing = isRenderingPreview,
                        displayedCount = previewDisplayedCount,
                        timeLabel = previewTimeLabel,
                        routeColorPalette = palette,
                        effectiveMapIsDark = effectivePreviewMapIsDark,
                        useSecondaryBadge = useSecondaryBadge,
                        terminusShort = previewTerminusShort,
                        onRefreshPreview = null,
                        modifier = Modifier
                            .then(
                                if (isSquareWidget) {
                                    Modifier.width(152.dp)
                                } else {
                                    Modifier
                                        .widthIn(max = 284.dp)
                                        .fillMaxWidth(0.94f)
                                },
                            )
                            .testTag("widget_config_preview_card"),
                    )
                }
            }

            // Per-widget theme selector (Auto follows device theme + Scuro / Chiaro / Classico / Satellite)
            WidgetThemeModeSelector(
                selectedTheme = themeMode,
                isSystemDark = systemDark,
                onSelectTheme = { themeMode = it },
            )

            HorizontalDivider(color = GlassBandBorder)

            // Direction filter section
            WidgetDirectionFilterSelector(
                selectedFilter = directionFilter,
                dir0Name = dir0Name,
                dir1Name = dir1Name,
                colorByDirection = colorByDirection,
                palette = palette,
                isLoadingTermini = isLoadingPatterns,
                onSelectFilter = { directionFilter = it },
                tagPrefix = "widget_config_direction",
            )

            HorizontalDivider(color = GlassBandBorder)

            // Framing mode section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr("Inquadratura mappa", "Map framing"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                selectableModes.forEach { mode ->
                    val isSelected = cameraMode == mode
                    val modeInt = remember(mode) { MutableInteractionSource() }
                    val shape = RoundedCornerShape(if (isExpressiveStep) 18.dp else 14.dp)
                    val isConfigRowReducedMotion = LocalToBusReducedMotion.current
                    val modeFill by animateColorAsState(
                        targetValue = when {
                            isExpressiveStep && isSelected -> stepScheme.secondaryContainer
                            isExpressiveStep -> stepScheme.surfaceContainerHigh
                            isSelected -> GlassRowActiveFill
                            else -> GlassRowFill
                        },
                        animationSpec = if (isConfigRowReducedMotion) snap() else tween(170),
                        label = "widget_cam_bg_${mode.id}",
                    )
                    val modeTitleColor by animateColorAsState(
                        targetValue = if (isExpressiveStep && isSelected) {
                            stepScheme.onSecondaryContainer
                        } else {
                            TextPrimary
                        },
                        animationSpec = if (isConfigRowReducedMotion) snap() else tween(170),
                        label = "widget_cam_title_${mode.id}",
                    )
                    val modeDescColor by animateColorAsState(
                        targetValue = if (isExpressiveStep && isSelected) {
                            stepScheme.onSecondaryContainer.copy(alpha = 0.78f)
                        } else {
                            TextSubtitle
                        },
                        animationSpec = if (isConfigRowReducedMotion) snap() else tween(170),
                        label = "widget_cam_desc_${mode.id}",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .glassInteractive(modeInt) { cameraMode = mode }
                            .background(modeFill, shape)
                            .then(
                                if (isExpressiveStep) {
                                    Modifier
                                } else {
                                    Modifier.border(
                                        width = if (isSelected) 1.3.dp else 1.dp,
                                        color = if (isSelected) secondaryAccent.copy(alpha = 0.55f) else GlassRowBorder,
                                        shape = shape,
                                    )
                                },
                            )
                            .padding(12.dp)
                            .selectedForAccessibility(isSelected)
                            .testTag("widget_config_camera_${mode.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccentIconBadge(
                            icon = widgetCameraModeIcon(mode),
                            accent = when {
                                isExpressiveStep && isSelected -> stepScheme.onSecondaryContainer
                                isSelected -> secondaryAccent
                                else -> TextSubtitle
                            },
                            size = 36.dp,
                            iconSize = 18.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.labelIt,
                                style = MaterialTheme.typography.titleSmall,
                                color = modeTitleColor,
                            )
                            Text(
                                text = mode.descriptionIt,
                                style = MaterialTheme.typography.bodySmall,
                                color = modeDescColor,
                            )
                        }
                    }
                }

                val isConfigReducedMotion = LocalToBusReducedMotion.current
                val expandSpring = if (isExpressiveRoot) {
                    ExpressiveMotion.defaultSpatial<IntSize>()
                } else {
                    LiquidGlassMotion.silkySpatial()
                }
                AnimatedVisibility(
                    visible = cameraMode == WidgetCameraMode.AROUND_FAVORITE_STOP,
                    enter = if (isConfigReducedMotion) EnterTransition.None else fadeIn(tween(170)) + expandVertically(animationSpec = expandSpring),
                    exit = if (isConfigReducedMotion) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(animationSpec = expandSpring),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        WidgetAnchorStopSelector(
                            lineCode = cleanLine,
                            favoriteStops = favoriteStops,
                            selectedStopId = anchorStopId,
                            directionFilter = directionFilter,
                            colorByDirection = colorByDirection,
                            palette = palette,
                            onSelectStopId = { anchorStopId = it },
                            tagPrefix = "widget_config_anchor_stop",
                        )
                        WidgetFramingRadiusSelector(
                            selectedRadius = framingRadius,
                            onSelectRadius = { framingRadius = it },
                            tagPrefix = "widget_config_radius",
                        )
                    }
                }

                AnimatedVisibility(
                    visible = cameraMode == WidgetCameraMode.AROUND_ME,
                    enter = if (isConfigReducedMotion) EnterTransition.None else fadeIn(tween(170)) + expandVertically(animationSpec = expandSpring),
                    exit = if (isConfigReducedMotion) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(animationSpec = expandSpring),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        WidgetFramingRadiusSelector(
                            selectedRadius = framingRadius,
                            onSelectRadius = { framingRadius = it },
                            tagPrefix = "widget_config_radius",
                        )
                        Text(
                            text = tr(
                                "Usa l'ultima posizione rilevata a Torino (senza GPS continuo in background). Se non disponibile mostra tutta la linea.",
                                "Uses your last known location in Turin (no continuous background GPS). Falls back to the whole line if unavailable.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSubtitle,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Primary confirm CTA
        val confirmInt = remember { MutableInteractionSource() }
        val isExpressiveCta = ToBusThemeTokens.isExpressive
        val ctaBg = if (isExpressiveCta) MaterialTheme.colorScheme.primary else primaryAccent
        val ctaFg = if (isExpressiveCta) MaterialTheme.colorScheme.onPrimary else onPrimaryAccent
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .glassInteractive(
                    interactionSource = confirmInt,
                    hapticKind = LightHapticKind.SUCCESS,
                ) {
                    onConfirm(
                        WidgetMapConfig(
                            lineCode = cleanLine,
                            directionFilter = directionFilter,
                            cameraMode = cameraMode,
                            framingRadius = if (cameraMode.supportsFramingRadius) framingRadius else null,
                            anchorStopId = if (cameraMode == WidgetCameraMode.AROUND_FAVORITE_STOP) anchorStopId else null,
                            themeMode = themeMode,
                        ),
                    )
                }
                .testTag("widget_config_confirm_button"),
            shape = RoundedCornerShape(999.dp),
            color = ctaBg,
            border = if (isExpressiveCta) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.27f)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = ctaFg,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isReconfiguring) {
                        tr("Salva widget Linea ${lineDisplayName(cleanLine)}", "Save Line ${lineDisplayName(cleanLine)} widget")
                    } else {
                        tr("Aggiungi widget Linea ${lineDisplayName(cleanLine)}", "Add Line ${lineDisplayName(cleanLine)} widget")
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = ctaFg,
                )
            }
        }
    }
}

@Composable
private fun WidgetThemeModeSelector(
    selectedTheme: WidgetThemeMode,
    isSystemDark: Boolean,
    onSelectTheme: (WidgetThemeMode) -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val autoActive = selectedTheme == WidgetThemeMode.AUTO
    val autoReducedMotion = LocalToBusReducedMotion.current
    val autoInteraction = remember { MutableInteractionSource() }

    val autoBg by animateColorAsState(
        targetValue = when {
            isExpressive && autoActive -> colorScheme.primaryContainer
            isExpressive -> colorScheme.surfaceContainerHigh
            autoActive -> primaryAccent.copy(alpha = 0.20f)
            else -> GlassPillFill
        },
        animationSpec = if (autoReducedMotion) snap() else tween(180),
        label = "widget_theme_auto_bg",
    )
    val autoBorder by animateColorAsState(
        targetValue = when {
            isExpressive && autoActive -> colorScheme.primary.copy(alpha = 0.65f)
            isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.55f)
            autoActive -> primaryAccent.copy(alpha = 0.72f)
            else -> GlassPillBorder
        },
        animationSpec = if (autoReducedMotion) snap() else tween(180),
        label = "widget_theme_auto_border",
    )
    val autoTextColor by animateColorAsState(
        targetValue = when {
            isExpressive && autoActive -> colorScheme.onPrimaryContainer
            isExpressive -> colorScheme.onSurfaceVariant
            autoActive -> primaryAccent
            else -> TextSubtitle
        },
        animationSpec = if (autoReducedMotion) snap() else tween(180),
        label = "widget_theme_auto_text",
    )
    val autoDotColor by animateColorAsState(
        targetValue = when {
            isExpressive && autoActive -> colorScheme.primary
            isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
            autoActive -> primaryAccent
            else -> TextSubtitle.copy(alpha = 0.45f)
        },
        animationSpec = if (autoReducedMotion) snap() else tween(180),
        label = "widget_theme_auto_dot",
    )

    val manualOptions = remember {
        listOf(
            WidgetThemeMode.DARK,
            WidgetThemeMode.LIGHT,
            WidgetThemeMode.CLASSIC,
            WidgetThemeMode.SATELLITE,
        )
    }
    val effectiveSegmentTheme = if (selectedTheme == WidgetThemeMode.AUTO) {
        if (isSystemDark) WidgetThemeMode.DARK else WidgetThemeMode.CLASSIC
    } else {
        selectedTheme
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr("Tema del widget", "Widget theme"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics(mergeDescendants = true) {
                        role = Role.Switch
                        toggleableState = if (autoActive) ToggleableState.On else ToggleableState.Off
                    }
                    .glassInteractive(
                        interactionSource = autoInteraction,
                        enableHoverScale = false,
                        hapticKind = if (!autoActive) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                        onClick = {
                            if (autoActive) {
                                onSelectTheme(if (isSystemDark) WidgetThemeMode.DARK else WidgetThemeMode.CLASSIC)
                            } else {
                                onSelectTheme(WidgetThemeMode.AUTO)
                            }
                        },
                    )
                    .testTag("widget_config_theme_auto_chip"),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(autoBg, CircleShape)
                        .then(
                            if (isExpressive && autoActive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, autoBorder, CircleShape)
                            },
                        )
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(autoDotColor, CircleShape),
                    )
                    Text(
                        text = tr("Tema di sistema", "System theme"),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (autoActive) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = autoTextColor,
                        maxLines = 1,
                    )
                }
            }
        }

        SlidingGlassSegmentedControl(
            items = manualOptions,
            selectedIndex = manualOptions.indexOf(effectiveSegmentTheme).coerceAtLeast(0),
            labelProvider = { it.labelIt },
            onSelect = { _, item -> onSelectTheme(item) },
            tagPrefix = "widget_config_theme",
        )
    }
}
