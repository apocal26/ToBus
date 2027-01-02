// Rising aura and liquid-charge pill shown while pulling past the bottom of SettingsScreen.
package com.tobus.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
@NonRestartableComposable
internal fun BoxScope.SettingsBottomEasterEggHint(
    progress: Float,
    leftRailClearance: Dp,
    bottomNavClearance: Dp,
    navBarBottom: Dp,
    isReducedMotion: Boolean,
    readTensionShakeX: () -> Float,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val warmGold = if (isExpressive && !isDarkSurface) Color(0xFFB4690E) else Color(0xFFF6C453)
    val isCharging = progress >= 0.56f
    val isNearExplosion = progress >= 0.82f
    val activeAccent = if (isNearExplosion) warmGold else primaryAccent
    val peekLabel = when {
        isNearExplosion -> tr("Quasi…", "Almost…")
        isCharging -> tr("Ancora un po'…", "A little more…")
        progress >= 0.28f -> tr("…o forse sì?", "…or maybe?")
        else -> tr("Qui non c'è altro…", "Nothing else here…")
    }

    // Soft rising energy aura along the bottom edge as charge intensifies
    if (progress > 0.16f) {
        val auraAlpha = (((progress - 0.16f) / 0.84f) * (if (isExpressive && !isDarkSurface) 0.24f else 0.34f))
            .coerceIn(0f, 0.36f)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            activeAccent.copy(alpha = auraAlpha * 0.42f),
                            activeAccent.copy(alpha = auraAlpha),
                        ),
                    ),
                ),
        )
    }

    val pillScale = 0.92f + 0.15f * progress + (if (isNearExplosion) 0.03f else 0f)
    val pillBg = if (isExpressive) {
        colorScheme.surfaceContainerHigh.copy(alpha = 0.97f)
    } else {
        Color(0xEE101726)
    }
    val pillTextColor = when {
        isNearExplosion -> activeAccent
        isExpressive -> colorScheme.onSurface
        else -> TextPrimary
    }
    val pillIconTint = when {
        progress >= 0.34f -> activeAccent
        isExpressive -> colorScheme.onSurfaceVariant
        else -> TextSubtitle
    }
    val pillShape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(start = leftRailClearance, bottom = bottomNavClearance + navBarBottom + 14.dp)
            .graphicsLayer {
                alpha = (progress * 3.2f).coerceIn(0f, 1f)
                translationX = readTensionShakeX()
                translationY = (1f - (progress * 2.2f).coerceIn(0f, 1f)) * 18f -
                    (if (isNearExplosion) 4f else 0f)
                scaleX = pillScale
                scaleY = pillScale
            }
            .clip(pillShape)
            .background(color = pillBg, shape = pillShape)
            .drawBehind {
                // Liquid charge gauge sweeping smoothly across the pill as tension climbs
                val fillWidth = (size.width * progress).coerceIn(0f, size.width)
                if (fillWidth > 1f) {
                    val fillAlpha = when {
                        isNearExplosion -> if (isExpressive && !isDarkSurface) 0.22f else 0.28f
                        isCharging -> if (isExpressive && !isDarkSurface) 0.16f else 0.22f
                        else -> if (isExpressive && !isDarkSurface) 0.10f else 0.14f
                    }
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                activeAccent.copy(alpha = fillAlpha * 0.55f),
                                activeAccent.copy(alpha = fillAlpha),
                            ),
                            startX = 0f,
                            endX = fillWidth,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(fillWidth, size.height),
                    )
                }
            }
            .border(
                width = when {
                    isNearExplosion -> 2.dp
                    isCharging -> 1.5.dp
                    else -> 1.dp
                },
                color = when {
                    isNearExplosion -> activeAccent
                    isCharging -> activeAccent.copy(alpha = 0.72f)
                    progress >= 0.34f -> primaryAccent.copy(alpha = 0.48f)
                    isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.55f)
                    else -> Color(0x33FFFFFF)
                },
                shape = pillShape,
            )
            .padding(horizontal = 16.dp, vertical = 9.dp)
            .testTag("settings_bottom_easter_egg_hint"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            imageVector = if (isNearExplosion) ToBusIcons.AutoAwesome else ToBusIcons.ConfirmationNumber,
            contentDescription = null,
            tint = pillIconTint,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    rotationZ = if (isReducedMotion) 0f else readTensionShakeX() * 2.2f
                },
        )
        Text(
            text = peekLabel,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isCharging) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = pillTextColor,
            maxLines = 1,
        )
    }
}
