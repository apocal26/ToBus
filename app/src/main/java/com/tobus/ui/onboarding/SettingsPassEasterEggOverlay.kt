package com.tobus.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.tobus.data.model.tr
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.GlassCardBorder
import com.tobus.ui.theme.GlassCardFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Hidden commuter pass easter egg revealed by straining past the bottom of Settings.
 * Displays lightweight local usage stats above the full interactive 3D [TurinBoardingPassCard].
 */
@Composable
fun SettingsPassEasterEggOverlay(
    uiState: ToBusUiState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val isReducedMotion = LocalToBusReducedMotion.current
    val haptics = rememberOnboardingHaptics()

    val stats = remember {
        ToBusPreferences.getInstance(context).readCommuterStats()
    }
    val memberSinceLabel = remember(stats.firstSeenMillis) {
        if (stats.firstSeenMillis <= 0L) {
            tr("oggi", "today")
        } else {
            val locale = if (tr("it", "en") == "it") Locale.ITALY else Locale.ENGLISH
            SimpleDateFormat("MMM yyyy", locale).format(Date(stats.firstSeenMillis))
        }
    }

    val enterAlpha = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    val enterScale = remember { Animatable(if (isReducedMotion) 1f else 0.78f) }
    val enterShiftY = remember { Animatable(if (isReducedMotion) 0f else 56f) }
    LaunchedEffect(isReducedMotion) {
        if (isReducedMotion) {
            enterAlpha.snapTo(1f)
            enterScale.snapTo(1f)
            enterShiftY.snapTo(0f)
        } else {
            enterAlpha.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(isReducedMotion) {
        if (!isReducedMotion) {
            enterScale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 310f))
        }
    }
    LaunchedEffect(isReducedMotion) {
        if (!isReducedMotion) {
            enterShiftY.animateTo(0f, spring(dampingRatio = 0.68f, stiffness = 320f))
        }
    }
    LaunchedEffect(isReducedMotion) {
        if (!isReducedMotion) {
            delay(110L)
            haptics.playTicketDispense()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val backdropInteraction = remember { MutableInteractionSource() }
        val cardInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = enterAlpha.value }
                .background(Color(0xD9060912))
                .clickable(interactionSource = backdropInteraction, indication = null, onClick = onDismiss)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .testTag("settings_pass_easter_egg_overlay"),
            contentAlignment = Alignment.Center,
        ) {
            // Subtle close button in top-right corner
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(44.dp)
                    .background(
                        color = if (isExpressive) colorScheme.surfaceContainerHigh.copy(alpha = 0.92f) else GlassCardFill,
                        shape = CircleShape,
                    )
                    .border(
                        width = 1.dp,
                        color = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.55f) else GlassCardBorder,
                        shape = CircleShape,
                    )
                    .clickable(onClick = onDismiss)
                    .testTag("settings_pass_easter_egg_close"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi", "Close"),
                    tint = if (isExpressive) colorScheme.onSurface else Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = enterScale.value
                        scaleY = enterScale.value
                        translationY = enterShiftY.value
                    }
                    .clickable(interactionSource = cardInteraction, indication = null, onClick = {}),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Minimal header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = ToBusIcons.ConfirmationNumber,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = tr("TESSERA DEL PENDOLARE", "COMMUTER PASS"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.2.sp,
                        ),
                        color = primaryAccent,
                    )
                }

                // Compact local commuter stats card
                val statsShape = RoundedCornerShape(if (isExpressive) 22.dp else 18.dp)
                val statsBg = if (isExpressive) {
                    colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
                } else {
                    Color(0xE6101726)
                }
                val statsBorder = if (isExpressive) {
                    colorScheme.outlineVariant.copy(alpha = 0.55f)
                } else {
                    GlassCardBorder
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(statsBg, statsShape)
                        .border(1.dp, statsBorder, statsShape)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CommuterStatTile(
                            label = tr("Linea più seguita", "Top line"),
                            value = stats.topLine?.let { line ->
                                if (stats.topLineCount > 1) "$line · ${stats.topLineCount}×" else line
                            } ?: uiState.settings.selectedLine.ifBlank { "—" },
                            modifier = Modifier.weight(1f),
                        )
                        CommuterStatTile(
                            label = tr("A bordo dal", "Aboard since"),
                            value = memberSinceLabel,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CommuterStatTile(
                            label = tr("Fermata top", "Top stop"),
                            value = stats.topStopName ?: tr(
                                "${uiState.favoriteStops.size} salvate",
                                "${uiState.favoriteStops.size} saved",
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        CommuterStatTile(
                            label = tr("Mezzi ora", "Live now"),
                            value = if (uiState.totalCityVehicles > 0) {
                                "${uiState.totalCityVehicles}"
                            } else {
                                "—"
                            },
                            modifier = Modifier.weight(0.55f),
                        )
                        CommuterStatTile(
                            label = tr("Aperture", "Opens"),
                            value = "${stats.appOpenCount.coerceAtLeast(1)}",
                            modifier = Modifier.weight(0.55f),
                        )
                    }
                }

                // Generous vertical clearance prevents the 3D tilted pass & shadow from touching stats or hint
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp, bottom = 34.dp)
                        .zIndex(2f),
                    contentAlignment = Alignment.Center,
                ) {
                    TurinBoardingPassCard(
                        visualStyle = uiState.settings.appVisualStyle,
                        routePalette = uiState.settings.routeColorPalette,
                        favoriteLines = uiState.favoriteLines,
                        nowMillis = uiState.nowMillis,
                        stepIndex = 4,
                        isValidated = true,
                        enableTouchTilt = true,
                        freeFlipAndSpin = true,
                        haptics = haptics,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text(
                    text = tr(
                        "Inclina, tocca o gira il pass",
                        "Tilt, tap or flip the pass",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSubtitle.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun CommuterStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .background(
                color = if (isExpressive) {
                    colorScheme.surfaceContainerLowest.copy(alpha = 0.80f)
                } else {
                    Color(0x33FFFFFF)
                },
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (isExpressive) colorScheme.onSurfaceVariant else TextSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = if (isExpressive) colorScheme.onSurface else TextHero,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
