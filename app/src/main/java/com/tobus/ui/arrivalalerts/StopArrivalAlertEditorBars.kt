package com.tobus.ui.arrivalalerts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.theme.TextPrimary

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
