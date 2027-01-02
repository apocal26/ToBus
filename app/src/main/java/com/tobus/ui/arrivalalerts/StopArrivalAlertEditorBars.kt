package com.tobus.ui.arrivalalerts

import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens

/** Top and bottom bars of [StopArrivalAlertEditorSheet]. */
@NonRestartableComposable
@Composable
internal fun AlertEditorTopBar(
    isNewRule: Boolean,
    isExpressive: Boolean,
    cs: ColorScheme,
    secondaryAccent: Color,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassCircleIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = tr("Chiudi", "Close"),
            onClick = onDismiss,
            modifier = Modifier.testTag("arrival_editor_close"),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isNewRule) {
                    tr("Nuovo avviso di arrivo", "New arrival alert")
                } else {
                    tr("Modifica avviso", "Edit arrival alert")
                },
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
            )
            Text(
                text = tr("Solo mezzi tracciati Live GPS", "Live GPS vehicles only"),
                style = MaterialTheme.typography.bodySmall,
                color = if (isExpressive) cs.primary else secondaryAccent,
            )
        }
    }
}

@NonRestartableComposable
@Composable
internal fun AlertEditorSaveBar(
    initialRule: StopArrivalAlertRule?,
    selectedLine: String,
    readSelectedStop: () -> TransitStop?,
    readSelectedTerminus: () -> String?,
    selectedDays: Set<Int>,
    defaultWindow: TimeWindow,
    usePerDayWindows: Boolean,
    perDayWindows: Map<Int, TimeWindow>,
    leadMinutes: Int,
    notifyAllBusesInWindow: Boolean,
    validationError: String?,
    isExpressive: Boolean,
    primaryAccent: Color,
    onPrimaryAccent: Color,
    view: View,
    onValidationError: (message: String, inFirstStep: Boolean) -> Unit,
    onSave: (StopArrivalAlertRule) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        validationError?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = ToBusThemeTokens.redTextInk,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = 4.dp)
                    .testTag("editor_validation_error"),
            )
        }
        val saveInt = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .glassInteractive(saveInt, hapticKind = null) {
                    when (
                        val outcome = validateAndBuildAlertRule(
                            initialRule = initialRule,
                            selectedLine = selectedLine,
                            selectedStop = readSelectedStop(),
                            selectedTerminus = readSelectedTerminus(),
                            selectedDays = selectedDays,
                            defaultWindow = defaultWindow,
                            usePerDayWindows = usePerDayWindows,
                            perDayWindows = perDayWindows,
                            leadMinutes = leadMinutes,
                            notifyAllBusesInWindow = notifyAllBusesInWindow,
                        )
                    ) {
                        is AlertRuleSaveOutcome.Invalid -> onValidationError(outcome.message, outcome.inFirstStep)
                        is AlertRuleSaveOutcome.Valid -> {
                            performLightHaptic(view, LightHapticKind.SUCCESS)
                            onSave(outcome.rule)
                        }
                    }
                }
                .testTag("editor_save_rule_button"),
            shape = RoundedCornerShape(999.dp),
            color = primaryAccent,
            border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
        ) {
            Box(
                modifier = if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                        .liquidGlassSpecularPress(saveInt, tint = Color.White, pressAlpha = 0.24f)
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tr("Salva avviso", "Save alert"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = onPrimaryAccent,
                )
            }
        }
    }
}
