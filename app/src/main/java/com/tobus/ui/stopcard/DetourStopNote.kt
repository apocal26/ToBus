package com.tobus.ui.stopcard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.detours.DetourAtStop
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle

/**
 * What to tell who waits at a stop touched by a drawn detour. Never more than is known: the road is worked out from the vehicles, and
 * that a bus stops at another line's stop only GTT can say.
 */
internal fun detourStopText(at: List<DetourAtStop>): String {
    fun lines(kind: DetourAtStop.Kind) = at.filter { it.kind == kind }.map { lineDisplayName(it.lineCode) }.distinct()
    fun named(lines: List<String>, one: String, more: String) = (if (lines.size == 1) one else more) + " " + lines.joinToString(", ")
    return buildList {
        lines(DetourAtStop.Kind.SKIPPED).takeIf { it.isNotEmpty() }?.let {
            val many = it.size > 1
            add(
                tr(
                    named(it, "Linea", "Linee") + if (many) " deviate: probabilmente non passano da qui." else " deviata: probabilmente non passa da qui.",
                    named(it, "Line", "Lines") + if (many) " are on a detour: they probably skip this stop." else " is on a detour: it probably skips this stop.",
                ),
            )
        }
        lines(DetourAtStop.Kind.SERVED_FOR_NOW).takeIf { it.isNotEmpty() }?.let {
            add(
                tr(
                    named(it, "Linea", "Linee") + if (it.size > 1) " deviate: per ora fermano anche qui, secondo GTT." else " deviata: per ora ferma anche qui, secondo GTT.",
                    named(it, "Line", "Lines") + if (it.size > 1) " are on a detour: for now they also stop here, GTT says." else " is on a detour: for now it also stops here, GTT says.",
                ),
            )
        }
        lines(DetourAtStop.Kind.MAYBE_SERVED).takeIf { it.isNotEmpty() }?.let {
            add(
                tr(
                    named(it, "Linea", "Linee") + if (it.size > 1) " deviate: passano da qui, fermata non confermata." else " deviata: passa da qui, fermata non confermata.",
                    named(it, "Line", "Lines") + if (it.size > 1) " are on a detour: they pass here, stop not confirmed." else " is on a detour: it passes here, stop not confirmed.",
                ),
            )
        }
    }.joinToString("\n")
}

@Composable
internal fun DetourStopNote(at: List<DetourAtStop>, modifier: Modifier = Modifier) {
    if (at.isEmpty()) return
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val isExpressive = ToBusThemeTokens.isExpressive
    val style = remember(isDarkSurface) { ServiceAlertCategory.DISRUPTION.visualStyle(isDarkSurface = isDarkSurface) }
    val shape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(style.accent.copy(alpha = if (isDarkSurface) 0.16f else 0.10f))
            .then(if (isExpressive) Modifier else Modifier.border(0.95.dp, liquidGlassTintedRimBrush(style.accent), shape))
            .padding(horizontal = 14.dp, vertical = 9.dp)
            .semantics(mergeDescendants = true) {}
            .testTag("detour_stop_note"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(style.icon, contentDescription = null, tint = style.softText, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = remember(at) { detourStopText(at) },
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = tr("Percorso stimato dai mezzi", "Route estimated from the vehicles"),
                style = MaterialTheme.typography.bodySmall,
                color = style.softText,
            )
        }
    }
}
