package com.tobus.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineNameContains
import com.tobus.core.tr
import com.tobus.data.model.transit.LineSummary
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.illustration.InteractiveStopSignBadge
import com.tobus.ui.illustration.InteractiveVehicleBadge
import com.tobus.ui.linepicker.LineTileGap
import com.tobus.ui.linepicker.LineTileSize
import com.tobus.ui.linepicker.LineTilesRow
import com.tobus.ui.linepicker.lineTileRows
import com.tobus.ui.linepicker.lineTileUi
import com.tobus.ui.linepicker.rememberLineTileStyle
import com.tobus.ui.linepicker.rememberLineTileWidth
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The 16 only exists as its two circular directions
private val CURATED_POPULAR_TURIN_LINES = listOf(
    "4", "3", "9", "10", "13",
    "15", "16CD", "16CS", "18", "2",
    "5", "55", "56", "68", "42",
)

// ═══════════════════════════════════════════════════════════════════════════
// STEP 1: BENVENUTO A BORDO
// ═══════════════════════════════════════════════════════════════════════════

@Composable
internal fun OnboardingWelcomeStepContent(
    haptics: OnboardingHaptics,
    onFeatureCardPulse: (Color) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val isReducedMotion = LocalToBusReducedMotion.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = tr("Ti diamo il benvenuto", "Welcome to ToBus"),
            style = MaterialTheme.typography.headlineMedium,
            color = TextHero,
        )
        Text(
            text = tr(
                "Bus, tram e metro di Torino in tempo reale. Sulla mappa bastano tre gesti.",
                "Turin buses, trams and metro in real time. Three gestures are all you need on the map.",
            ),
            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(2.dp))
        // No boxes around these rows: the pass is the only card of the step, three equal rectangles competed with it
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WelcomeFeatureHighlightRow(
                index = 0,
                badge = {
                    // The same miniatures as the cards that open on the map: what one is told to tap is what one will see
                    InteractiveVehicleBadge(
                        isTram = true,
                        badgeAccent = primaryAccent,
                        isMoving = true,
                        speedKmh = null,
                        isAtTerminus = false,
                        isInDepot = false,
                        hasWarning = false,
                        isCrowded = false,
                        vehicleKey = "onboarding",
                    )
                },
                title = tr("Tocca un bus o un tram", "Tap a bus or a tram"),
                subtitle = tr("Vedi dov'è adesso e dove sta andando", "See where it is now and where it is heading"),
                isReducedMotion = isReducedMotion,
                onClick = {
                    haptics.playFeatureCardPop(0)
                    onFeatureCardPulse(primaryAccent)
                },
            )
            WelcomeFeatureHighlightRow(
                index = 1,
                badge = {
                    InteractiveStopSignBadge(
                        badgeAccent = primaryAccent,
                        isFavorite = false,
                        isLoading = false,
                        hasImminentArrival = true,
                        stopKey = "onboarding",
                    )
                },
                title = tr("Tocca una fermata", "Tap a stop"),
                subtitle = tr("Leggi quanto manca e fatti avvisare", "Check the minutes left and get an alert"),
                isReducedMotion = isReducedMotion,
                onClick = {
                    haptics.playFeatureCardPop(1)
                    onFeatureCardPulse(secondaryAccent)
                },
            )
            val config = LocalConfiguration.current
            val isWideScreen = config.screenWidthDp >= 680 && config.screenHeightDp >= 480
            WelcomeFeatureHighlightRow(
                index = 2,
                badge = { AccentIconBadge(icon = Icons.Rounded.Search, accent = secondaryAccent, size = 42.dp, iconSize = 21.dp) },
                title = tr("Cerca una linea o una fermata", "Search a line or a stop"),
                subtitle = if (isWideScreen) {
                    tr("Per numero o per nome, in alto sulla mappa", "By number or name, at the top of the map")
                } else {
                    tr(
                        "Dal riquadro in basso; scorrilo per passare tra le preferite",
                        "From the panel at the bottom; swipe it to go through your favorites",
                    )
                },
                isReducedMotion = isReducedMotion,
                onClick = {
                    haptics.playFeatureCardPop(2)
                    onFeatureCardPulse(liveEmerald)
                },
            )
        }
    }
}

@Composable
private fun WelcomeFeatureHighlightRow(
    index: Int,
    badge: @Composable () -> Unit,
    title: String,
    subtitle: String,
    isReducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember(index) { MutableInteractionSource() }
    val scope = rememberCoroutineScope()

    val enterProgress = remember(index) { Animatable(if (isReducedMotion) 1f else 0f) }
    val tapScale = remember(index) { Animatable(1f) }
    val iconWiggle = remember(index) { Animatable(0f) }

    LaunchedEffect(index, isReducedMotion) {
        if (isReducedMotion) {
            enterProgress.snapTo(1f)
        } else {
            delay(index * 70L)
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 360f),
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = enterProgress.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * 28f
                val s = (0.93f + 0.07f * p) * tapScale.value
                scaleX = s
                scaleY = s
            }
            .glassInteractive(
                interactionSource = interaction,
                enableHoverScale = false,
                hapticKind = null,
            ) {
                onClick()
                if (!isReducedMotion) {
                    scope.launch {
                        tapScale.snapTo(0.94f)
                        tapScale.animateTo(1.035f, spring(dampingRatio = 0.45f, stiffness = 620f))
                        tapScale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f))
                    }
                    scope.launch {
                        iconWiggle.snapTo(if (index % 2 == 0) -14f else 14f)
                        iconWiggle.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 460f))
                    }
                }
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .graphicsLayer { rotationZ = iconWiggle.value },
            contentAlignment = Alignment.Center,
        ) {
            badge()
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// STEP 2: LE TUE LINEE PREFERITE (OPZIONALE)
// ═══════════════════════════════════════════════════════════════════════════

@Composable
internal fun OnboardingLinesStepContent(
    allActiveLines: List<LineSummary>,
    favoriteLines: List<String>,
    haptics: OnboardingHaptics,
    onToggleFavoriteLine: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val isReducedMotion = LocalToBusReducedMotion.current
    val focusManager = LocalFocusManager.current

    var query by rememberSaveable { mutableStateOf("") }

    val initialFavorites = remember {
        favoriteLines.map {
            val upper = it.trim().uppercase()
            if (upper == "M1") "METRO" else upper
        }
    }

    val displayedLines = remember(query, allActiveLines, initialFavorites) {
        val cleanQuery = query.trim().uppercase()
        val canonicalQuery = if (cleanQuery == "M1") "METRO" else cleanQuery
        val catalogCodes = allActiveLines.map {
            val upper = it.lineCode.trim().uppercase()
            if (upper == "M1") "METRO" else upper
        }
        val pool = LinkedHashSet<String>()
        initialFavorites.forEach { pool.add(it) }
        CURATED_POPULAR_TURIN_LINES.forEach { pool.add(it) }
        catalogCodes.forEach { pool.add(it) }

        val list = if (canonicalQuery.isEmpty()) {
            pool.take(15)
        } else {
            val matches = pool.filter { code ->
                lineNameContains(code, canonicalQuery)
            }.sortedWith(
                compareBy<String>(
                    { !it.equals(canonicalQuery, ignoreCase = true) },
                    { !it.startsWith(canonicalQuery, ignoreCase = true) },
                    { it.length },
                    { it },
                ),
            )
            matches.take(18)
        }
        list
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr("Le tue linee preferite", "Your favorite lines"),
                style = MaterialTheme.typography.headlineMedium,
                color = TextHero,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .background(
                        color = if (isExpressive) colorScheme.secondaryContainer else GlassPillFill,
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = tr("Facoltativo", "Optional"),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isExpressive) colorScheme.onSecondaryContainer else TextSubtitle,
                )
            }
        }
        Text(
            text = tr(
                "Tocca le linee che prendi più spesso: le trovi subito e la mappa parte dalla tua preferita.",
                "Tap the lines you ride most: they stay at hand and the map opens on your favorite.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )

        // Compact search bar
        val searchShape = RoundedCornerShape(999.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(
                    color = if (isExpressive) colorScheme.surfaceContainerHigh else GlassPillFill,
                    shape = searchShape,
                )
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier.border(1.dp, GlassPillBorder, searchShape)
                    },
                )
                .padding(start = 14.dp, end = if (query.isNotEmpty()) 4.dp else 14.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = TextSubtitle,
                modifier = Modifier.size(18.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = tr("Cerca linea (es. 4, 13, 55, 68)", "Search line (e.g. 4, 13, 55, 68)"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSubtitle.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { if (it.length <= 10) query = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    cursorBrush = SolidColor(primaryAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_line_search_input"),
                )
            }
            if (query.isNotEmpty()) {
                val clearInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .glassInteractive(clearInt, enableHoverScale = false) { query = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = tr("Cancella ricerca", "Clear search"),
                        tint = TextSubtitle,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Tactile line picker FlowRow
        if (displayedLines.isEmpty()) {
            Text(
                text = tr(
                    "Nessuna linea trovata per \"$query\"",
                    "No line found for \"$query\"",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        } else {
            // The buttons of the line list while "Modifica" is on: here one learns the gesture, there one finds it again
            val style = rememberLineTileStyle()
            val widthOf = rememberLineTileWidth(LineTileSize.MEDIUM, style)
            val gap = with(LocalDensity.current) { LineTileGap.roundToPx() }
            val favoriteCodes = remember(favoriteLines) { favoriteLines.mapTo(HashSet()) { it.trim().uppercase() } }
            val tiles = remember(displayedLines, allActiveLines) {
                val byCode = allActiveLines.associateBy { it.lineCode.trim().uppercase() }
                displayedLines.map { code ->
                    lineTileUi(byCode[code] ?: LineSummary(lineCode = code, rawRouteIds = emptySet(), activeVehicleCount = 0), areCountsUnavailable = true)
                }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val rows = remember(tiles, constraints.maxWidth, gap, widthOf) {
                    lineTileRows("onboarding", tiles, constraints.maxWidth, gap, widthOf)
                }
                Column(verticalArrangement = Arrangement.spacedBy(LineTileGap)) {
                    rows.forEach { row ->
                        LineTilesRow(
                            row = row,
                            size = LineTileSize.MEDIUM,
                            selectedLine = "",
                            favoriteCodes = favoriteCodes,
                            isEditing = true,
                            isResting = false,
                            style = style,
                            onSelectLine = {},
                            onToggleFavorite = { code ->
                                haptics.playLineStamp(added = code.uppercase() !in favoriteCodes)
                                onToggleFavoriteLine(code)
                            },
                        )
                    }
                }
            }
        }
    }
}
