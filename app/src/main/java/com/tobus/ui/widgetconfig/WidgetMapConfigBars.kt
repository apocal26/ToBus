package com.tobus.ui.widgetconfig

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

/** Top header bar, title block, and primary confirm CTA of [WidgetMapConfigStep]. */
@NonRestartableComposable
@Composable
internal fun WidgetMapConfigHeader(
    widgetSizeBadge: String,
    isReconfiguring: Boolean,
    canGoBackToLinePicker: Boolean,
    onChangeLine: () -> Unit,
    onClose: () -> Unit,
) {
    // Header row: back/badge + close
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (canGoBackToLinePicker) {
                GlassCircleIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = tr("Torna alla scelta linea", "Back to line picker"),
                    tint = TextPrimary,
                    iconSize = 18.dp,
                    hapticKind = LightHapticKind.TAP_SOFT,
                    onClick = onChangeLine,
                    modifier = Modifier.testTag("widget_config_back_button"),
                )
            }
            WidgetConfiguratorBadge(
                icon = ToBusIcons.Widgets,
                label = widgetSizeBadge,
            )
        }
        GlassCircleIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_close),
            hapticKind = LightHapticKind.SHEET_CLOSE,
            onClick = onClose,
            modifier = Modifier.testTag("widget_config_close_button"),
        )
    }

    Spacer(modifier = Modifier.height(12.dp))

    Text(
        text = if (isReconfiguring) {
            tr("Personalizza questo widget", "Customize this widget")
        } else {
            tr("Configura la vista del widget", "Configure widget view")
        },
        style = MaterialTheme.typography.headlineSmall,
        color = TextHero,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = tr(
            "Queste scelte valgono solo per questo widget sulla Home.",
            "These settings apply only to this Home Screen widget.",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = TextSubtitle,
    )
}

@NonRestartableComposable
@Composable
internal fun WidgetMapConfigConfirmButton(
    cleanLine: String,
    isReconfiguring: Boolean,
    primaryAccent: Color,
    onPrimaryAccent: Color,
    onConfirmClick: () -> Unit,
) {
    // Primary confirm CTA
    val confirmInt = remember { MutableInteractionSource() }
    val isExpressiveCta = ToBusThemeTokens.isExpressive
    val ctaBg = if (isExpressiveCta) MaterialTheme.colorScheme.primary else primaryAccent
    val ctaFg = if (isExpressiveCta) MaterialTheme.colorScheme.onPrimary else onPrimaryAccent
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .glassInteractive(
                interactionSource = confirmInt,
                hapticKind = LightHapticKind.SUCCESS,
                onClick = onConfirmClick,
            )
            .testTag("widget_config_confirm_button"),
        shape = RoundedCornerShape(999.dp),
        color = ctaBg,
        border = if (isExpressiveCta) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.27f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = ctaFg,
                modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isReconfiguring) {
                    tr("Salva widget Linea ${lineDisplayName(cleanLine)}", "Save Line ${lineDisplayName(cleanLine)} widget")
                } else {
                    tr("Aggiungi widget Linea ${lineDisplayName(cleanLine)}", "Add Line ${lineDisplayName(cleanLine)} widget")
                },
                style = MaterialTheme.typography.titleSmall,
                color = ctaFg,
            )
        }
    }
}
