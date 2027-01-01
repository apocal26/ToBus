// Shared UI primitives for the hidden debug menu: section cards, status rows, action pills/buttons, and locale override selector.
package com.tobus.ui.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.AppLocale
import com.tobus.core.DebugLocaleMode
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Locale

@Composable
internal fun DebugSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GlassRowFill, RoundedCornerShape(16.dp))
            .border(1.dp, GlassRowBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title.uppercase(Locale.ITALY),
            style = MaterialTheme.typography.labelSmall,
            color = ToBusThemeTokens.amberInk,
        )
        content()
    }
}

@Composable
internal fun DebugGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = TextSubtitle,
        modifier = Modifier.padding(top = 4.dp, start = 2.dp),
    )
}

@Composable
internal fun DebugDetailNote(
    text: String,
    color: Color = TextSubtitle,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
        ),
        color = color,
    )
}

@Composable
internal fun DebugStatusRow(
    label: String,
    value: String,
    accent: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TextSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun DebugSmallActionPill(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .glassInteractive(interaction, enableHoverScale = false, onClick = onClick)
            .background(GlassPillFill, RoundedCornerShape(14.dp))
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
internal fun DebugActionButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .glassInteractive(interaction, enableHoverScale = false) {
                if (enabled) onClick()
            }
            .background(GlassPillFill, RoundedCornerShape(16.dp))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = accent,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
        }
    }
}

@Composable
internal fun DebugLanguageOverrideSelector(
    selectedMode: DebugLocaleMode,
    onSelectMode: (DebugLocaleMode) -> Unit,
) {
    val activeLabel = if (AppLocale.isItalian()) "Italiano" else "English"
    val systemLabel = if (AppLocale.isSystemItalian()) "Italiano" else "English (${Locale.getDefault().language})"
    val amberInk = ToBusThemeTokens.amberInk
    val cyanInk = ToBusThemeTokens.cyanInk
    val okInk = ToBusThemeTokens.liveEmerald
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GlassPillFill, RoundedCornerShape(16.dp))
            .border(1.dp, amberInk.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("debug_language_override_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Forza lingua UI (Italiano / English)",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = "Attiva: $activeLabel",
                style = MaterialTheme.typography.labelSmall,
                color = amberInk,
            )
        }
        Text(
            text = "Sistema rilevato: $systemLabel · Cambia al volo senza riavviare",
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DebugLocaleMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                val interaction = remember(mode.id) { MutableInteractionSource() }
                val accent = when (mode) {
                    DebugLocaleMode.AUTO -> cyanInk
                    DebugLocaleMode.ITALIAN -> okInk
                    DebugLocaleMode.ENGLISH -> amberInk
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .glassInteractive(interaction, enableHoverScale = false) {
                            onSelectMode(mode)
                        }
                        .background(
                            if (isSelected) accent.copy(alpha = 0.24f) else GlassRowFill,
                            RoundedCornerShape(12.dp),
                        )
                        .border(
                            1.dp,
                            if (isSelected) accent.copy(alpha = 0.72f) else GlassRowBorder,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("debug_locale_${mode.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when (mode) {
                            DebugLocaleMode.AUTO -> "Auto"
                            DebugLocaleMode.ITALIAN -> "🇮🇹 Italiano"
                            DebugLocaleMode.ENGLISH -> "🇬🇧 English"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) accent else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
