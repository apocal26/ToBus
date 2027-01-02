// Lead minutes chip selector extracted from QuickOneShotAlertDialog.
package com.tobus.ui.arrivalalerts

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle

private val QUICK_ALERT_LEAD_OPTIONS = listOf(5, 8, 10, 15)

@OptIn(ExperimentalLayoutApi::class)
@NonRestartableComposable
@Composable
internal fun QuickOneShotLeadMinutesSection(
    isTramLine: Boolean,
    selectedLeadMinutes: Int,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    cs: ColorScheme,
    primaryAccent: Color,
    primaryRimBrush: Brush,
    onSelectLeadMinutes: (Int) -> Unit,
) {
    Text(
        text = if (isTramLine) {
            tr("Avvisami quando manca", "Alert me when tram is within")
        } else {
            tr("Avvisami quando manca", "Alert me when bus is within")
        },
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = TextSubtitle,
    )
    Spacer(modifier = Modifier.height(8.dp))

    // Four in a row do not fit with large text: "10 min" became "10 mi" (344 dp, text 1.6)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.4f) 2 else 4,
    ) {
        QUICK_ALERT_LEAD_OPTIONS.forEach { mins ->
            val isSelected = selectedLeadMinutes == mins
            val chipInt = remember(mins) { MutableInteractionSource() }
            val chipCorner by animateDpAsState(
                targetValue = if (isExpressive) (if (isSelected) 22.dp else 14.dp) else 14.dp,
                animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                label = "qa_lead_corner_$mins",
            )
            val chipBg by animateColorAsState(
                targetValue = if (isExpressive) {
                    if (isSelected) cs.primaryContainer else cs.surfaceContainerLow
                } else {
                    if (isSelected) primaryAccent.copy(alpha = 0.24f) else GlassRowFill
                },
                animationSpec = when {
                    isReducedMotion -> snap()
                    isExpressive -> expressiveDefaultEffects()
                    else -> LiquidGlassMotion.silkyEffects(200)
                },
                label = "qa_lead_bg_$mins",
            )
            val chipTextColor by animateColorAsState(
                targetValue = if (isExpressive) {
                    if (isSelected) cs.onPrimaryContainer else cs.onSurfaceVariant
                } else {
                    if (isSelected) TextPrimary else TextSubtitle
                },
                animationSpec = when {
                    isReducedMotion -> snap()
                    isExpressive -> expressiveDefaultEffects()
                    else -> liquidGlassEffectsSpec(190)
                },
                label = "qa_lead_text_$mins",
            )
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .glassInteractive(chipInt, hapticKind = LightHapticKind.SWITCH_STOP) {
                        onSelectLeadMinutes(mins)
                    }
                    .selectedForAccessibility(isSelected)
                    .testTag("quick_alert_lead_$mins"),
                shape = RoundedCornerShape(chipCorner),
                color = chipBg,
                border = if (isExpressive) {
                    null
                } else {
                    BorderStroke(
                        width = if (isSelected) 1.2.dp else 0.95.dp,
                        brush = if (isSelected) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                    )
                },
            ) {
                Box(
                    modifier = Modifier.then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .then(if (isSelected) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                .liquidGlassSpecularPress(chipInt, tint = primaryAccent)
                        },
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$mins min",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = chipTextColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
