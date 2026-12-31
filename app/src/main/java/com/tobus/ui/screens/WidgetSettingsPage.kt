package com.tobus.ui.screens

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tobus.data.model.tr
import com.tobus.ui.expressive.ExpressiveActionCard
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

/** The row that opens [WidgetSettingsPage] on phones. Tablets keep the preview beside the settings, with nothing to open. */
@Composable
internal fun WidgetSettingsEntrySection(onOpen: () -> Unit) {
    val title = tr("Aggiungi o regola i widget", "Add or adjust the widgets")
    val subtitle = tr("Mappa, fermate e avvisi sulla schermata Home", "Map, stops and alerts on your Home screen")
    SettingsSection(title = tr("WIDGET HOME", "HOME WIDGETS"), icon = ToBusIcons.Widgets) {
        if (ToBusThemeTokens.isExpressive) {
            ExpressiveActionCard(
                title = title,
                subtitle = subtitle,
                icon = ToBusIcons.Widgets,
                restingShape = expressiveGroupedShape(0, 1, outerRadius = 24.dp, innerRadius = 6.dp),
                testTag = OPEN_WIDGET_SETTINGS_TAG,
                onClick = onOpen,
            )
        } else {
            val interaction = remember { MutableInteractionSource() }
            val accent = ToBusThemeTokens.secondaryAccent
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .glassInteractive(interaction, onClick = onOpen)
                    .liquidGlassSpecularPress(interaction, tint = accent, pressAlpha = 0.14f)
                    .padding(vertical = 8.dp)
                    .testTag(OPEN_WIDGET_SETTINGS_TAG),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsRowIcon(icon = ToBusIcons.Widgets, accent = accent)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextSubtitle)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextSubtitle,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Everything about the widgets, out of the list of settings: the preview with its button was the tallest part of a page that
 * most people open for something else.
 */
@Composable
internal fun WidgetSettingsPage(
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    preview: @Composable () -> Unit,
    options: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("widget_settings_page"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "widget_page_header") {
            Row(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassCircleIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = tr("Indietro", "Back"),
                    tint = TextPrimary,
                    iconSize = 18.dp,
                    onClick = onBack,
                    modifier = Modifier.testTag("widget_settings_back_button"),
                )
                Text(
                    text = tr("Widget Home", "Home widgets"),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
            }
        }
        item(key = "widget_page_preview") {
            Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) { preview() }
        }
        item(key = "widget_page_options") {
            Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) { options() }
        }
    }
}

internal const val OPEN_WIDGET_SETTINGS_TAG = "settings_open_widgets_row"
