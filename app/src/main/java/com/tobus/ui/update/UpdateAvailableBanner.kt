// Floating non-blocking map banner announcing an available GitHub app update.
package com.tobus.ui.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.update.AppUpdateInfo
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Discrete, non-blocking floating banner shown from launch #2 onward when a new GitHub Release
 * is available. Tapping opens [UpdateAvailableDialog]; tapping the close button dismisses for
 * the current session without interrupting map pan/zoom gestures.
 */
@Composable
fun UpdateAvailableBanner(
    update: AppUpdateInfo,
    isLightBasemap: Boolean,
    onOpenDialog: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val accent = ToBusThemeTokens.secondaryAccent
    val openInteraction = remember { MutableInteractionSource() }
    val dismissInteraction = remember { MutableInteractionSource() }
    val bannerShape = RoundedCornerShape(999.dp)

    val expressiveChrome = if (isExpressive) {
        expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_TONAL,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 8.dp,
        )
    } else {
        null
    }
    val glassFill = if (isLightBasemap) OverlayPillLightMapFill else Color(0xEB111622)
    val glassRim = remember(accent, isLightBasemap) {
        if (isLightBasemap) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0x36000000),
                    accent.copy(alpha = 0.34f),
                    Color(0x42000000),
                ),
            )
        } else {
            liquidGlassTintedRimBrush(
                accent = accent,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.46f,
            )
        }
    }
    val titleColor = if (isExpressive) colorScheme.onPrimaryContainer else TextHero
    val subtitleColor = if (isExpressive) colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else TextBody
    val badgeBgColor = if (isExpressive) colorScheme.primary else accent.copy(alpha = 0.18f)
    val badgeIconTint = if (isExpressive) colorScheme.onPrimary else accent
    val closeIconTint = if (isExpressive) colorScheme.onPrimaryContainer else TextBody

    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { role = Role.Button }
            .glassInteractive(
                interactionSource = openInteraction,
                enableHoverScale = false,
                hapticKind = LightHapticKind.SHEET_OPEN,
                onClick = onOpenDialog,
            )
            .testTag("update_available_banner"),
        shape = bannerShape,
        color = expressiveChrome?.containerColor ?: glassFill,
        shadowElevation = expressiveChrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
        border = if (expressiveChrome != null) {
            BorderStroke(expressiveChrome.borderWidth, expressiveChrome.borderColor)
        } else {
            BorderStroke(1.dp, glassRim)
        },
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(openInteraction, tint = accent, pressAlpha = 0.16f)
                    },
                )
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(badgeBgColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.SystemUpdate,
                    contentDescription = null,
                    tint = badgeIconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = tr(
                        "Aggiornamento ${update.tagName} disponibile",
                        "Update ${update.tagName} available",
                    ),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tr("Tocca per dettagli e download", "Tap for details and download"),
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .glassInteractive(
                        interactionSource = dismissInteraction,
                        enableHoverScale = false,
                        hapticKind = LightHapticKind.SHEET_CLOSE,
                        onClick = onDismiss,
                    )
                    .testTag("update_banner_dismiss_button"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi avviso aggiornamento", "Dismiss update notice"),
                    tint = closeIconTint,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
