package com.tobus.ui.widgetconfig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle

/** Selected line summary row with "Change" button in [WidgetMapConfigStep]. */
@NonRestartableComposable
@Composable
internal fun WidgetMapConfigSelectedLineRow(
    cleanLine: String,
    badgeBg: Color,
    badgeFg: Color,
    dir0Name: String?,
    dir1Name: String?,
    isLoadingPatterns: Boolean,
    isExpressiveStep: Boolean,
    stepScheme: ColorScheme,
    onChangeLine: () -> Unit,
) {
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
}
