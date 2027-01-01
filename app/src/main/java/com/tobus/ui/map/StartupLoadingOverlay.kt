// Cold-boot startup loading overlay, loading-screen gating helper, and progress step chips.
package com.tobus.ui.map

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.ui.expressive.ExpressiveCookie9Shape
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * The loading screen covers the map only when there is nothing under it: at the opening, until the first line is drawn, and
 * while the map itself is being built. On a change of line the map is there and stays in use: the screen went dark for 0.7 s
 * at every swipe between favourites (video of 31/12/2026). The line pill says what is still coming.
 */
internal fun needsLoadingScreen(
    isMapReady: Boolean,
    isRoutePending: Boolean,
    isFeedPending: Boolean,
    hasShownFirstLine: Boolean,
): Boolean = !isMapReady || (!hasShownFirstLine && (isRoutePending || isFeedPending))

@Composable
internal fun StartupGlassLoadingOverlay(
    selectedLine: String,
    isRouteReady: Boolean,
    isFeedReady: Boolean,
    isMapReady: Boolean = true,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val backdropBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xBC070A12),
                Color(0xD405070D),
            ),
        )
    }
    val readyStepsCount = (if (isRouteReady) 1 else 0) +
        (if (isFeedReady) 1 else 0) +
        (if (isMapReady) 1 else 0)
    val cardShape = remember(isExpressive) { RoundedCornerShape(if (isExpressive) 32.dp else 24.dp) }
    val statusText = when {
        !isRouteReady && !isFeedReady -> tr("Caricamento percorso e fonti live…", "Loading route & live feeds…")
        !isRouteReady -> tr("Caricamento percorso e fermate…", "Loading route & stops…")
        !isFeedReady -> tr("Sincronizzazione mezzi live…", "Syncing live vehicles…")
        !isMapReady -> tr("Inizializzazione mappa…", "Initializing map…")
        else -> tr("Mappa pronta", "Map ready")
    }

    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isExpressive) {
                    Modifier.background(colorScheme.background.copy(alpha = 0.86f))
                } else {
                    Modifier.background(backdropBrush)
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 24.dp)
            .testTag("startup_loading_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassOverlaySurface(
            isLightBasemap = false,
            accentTint = primaryAccent,
            shape = cardShape,
            modifier = Modifier
                .widthIn(max = 328.dp)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (selectedLine.isNotBlank()) {
                            Box(
                                modifier = if (isExpressive && selectedLine.length <= 2) {
                                    Modifier
                                        .size(34.dp)
                                        .background(primaryAccent, ExpressiveCookie9Shape)
                                } else {
                                    Modifier
                                        .background(primaryAccent, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = lineDisplayName(selectedLine),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = onPrimaryAccent,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Text(
                            text = tr("Preparazione mappa", "Preparing map"),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextHero,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    LoadingRoad(
                        ready = readyStepsCount,
                        total = 3,
                        lineCode = selectedLine,
                    )

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StartupStepChip(
                            label = tr("Percorso", "Route"),
                            done = isRouteReady,
                            modifier = Modifier.weight(1f),
                        )
                        StartupStepChip(
                            label = tr("Fonti", "Feeds"),
                            done = isFeedReady,
                            modifier = Modifier.weight(1f),
                        )
                        StartupStepChip(
                            label = tr("Mappa", "Map"),
                            done = isMapReady,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StartupStepChip(
    label: String,
    done: Boolean,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val accent = if (done) liveEmerald else ToBusThemeTokens.primaryAccent
    val glassStepBg by animateColorAsState(
        targetValue = if (done) AccentEmerald.copy(alpha = 0.16f) else Color(0x14FFFFFF),
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
        label = "startup_step_bg_$label",
    )
    val glassStepTextColor by animateColorAsState(
        targetValue = if (done) TextPrimary else TextSubtitle,
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
        label = "startup_step_text_$label",
    )
    val glassStepBorderBrush = remember(done) {
        if (done) {
            liquidGlassTintedRimBrush(
                accent = AccentEmerald,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.50f,
            )
        } else {
            LiquidGlassBrushes.SubtleRowRimBrush
        }
    }
    Row(
        modifier = modifier
            .background(
                color = when {
                    isExpressive && done -> colorScheme.primaryContainer
                    isExpressive -> colorScheme.surfaceContainerHighest
                    else -> glassStepBg
                },
                shape = RoundedCornerShape(999.dp),
            )
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                        .border(
                            width = 1.dp,
                            brush = glassStepBorderBrush,
                            shape = RoundedCornerShape(999.dp),
                        )
                },
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (done) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = if (isExpressive) colorScheme.onPrimaryContainer else liveEmerald,
                modifier = Modifier.size(14.dp),
            )
        } else if (isExpressive) {
            ExpressiveMorphingLoader(
                size = 14.dp,
                containerColor = Color.Transparent,
                indicatorColor = colorScheme.primary,
                showContainer = false,
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.8.dp,
                color = accent,
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = when {
                isExpressive && done -> colorScheme.onPrimaryContainer
                isExpressive -> TextSubtitle
                else -> glassStepTextColor
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
