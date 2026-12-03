package com.tobus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.tr
import com.tobus.ui.glass.DirectionColorBadge
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassCheckbox
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.AccentOrange
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassRowActiveFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle

/**
 * Distinct visual chapter container with an exterior eyebrow category header,
 * accent micro-badge, fading hairline rule, and an enclosed Liquid Glass band.
 */
@Composable
internal fun SettingsSection(
    title: String,
    icon: ImageVector,
    accent: Color,
    trailingBadge: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(accent.copy(alpha = 0.16f), CircleShape)
                    .border(1.dp, accent.copy(alpha = 0.34f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                ),
                color = if (accent == TextSubtitle) TextPrimary else accent,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            if (trailingBadge != null) {
                Box(
                    modifier = Modifier
                        .background(accent.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = trailingBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (accent == TextSubtitle) TextBody else accent,
                        maxLines = 1,
                    )
                }
            }
        }

        GlassBand(content = content)
    }
}

@Composable
internal fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 46.dp),
        color = GlassBandBorder,
    )
}

@Composable
internal fun GlassToggleRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconAccent: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val activeAccent = if (checked) iconAccent else TextSubtitle
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {}
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            )
            .padding(vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(
                    color = if (checked) iconAccent.copy(alpha = 0.15f) else Color(0x12FFFFFF),
                    shape = RoundedCornerShape(11.dp),
                )
                .border(
                    width = 1.dp,
                    color = if (checked) iconAccent.copy(alpha = 0.34f) else GlassRowBorder,
                    shape = RoundedCornerShape(11.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = activeAccent,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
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
        Spacer(modifier = Modifier.width(12.dp))
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
internal fun RoutePalettePickerRow(
    selected: RouteColorPalette,
    onSelect: (RouteColorPalette) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = tr("Colori interfaccia, linee e widget", "App, route & widget colors"),
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = tr("Tonalità di interfaccia, percorsi, fermate e widget.", "Color theme for interface, routes, stops and widgets."),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RouteColorPalette.entries.forEach { palette ->
                val isSelected = palette == selected
                val primaryColor = Color(palette.primaryArgb)
                val secondaryColor = Color(palette.secondaryArgb)
                val interaction = remember(palette.id) { MutableInteractionSource() }
                val shape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .glassInteractive(interaction, enableHoverScale = false) { onSelect(palette) }
                        .background(if (isSelected) GlassRowActiveFill else GlassRowFill, shape)
                        .border(
                            width = if (isSelected) 1.25.dp else 1.dp,
                            color = if (isSelected) primaryColor.copy(alpha = 0.75f) else GlassRowBorder,
                            shape = shape,
                        )
                        .padding(horizontal = 6.dp, vertical = 9.dp)
                        .testTag("route_palette_${palette.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .background(primaryColor, CircleShape)
                                .border(1.dp, Color.White.copy(alpha = if (isSelected) 0.72f else 0.30f), CircleShape),
                        )
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .background(secondaryColor, CircleShape)
                                .border(1.dp, Color.White.copy(alpha = if (isSelected) 0.72f else 0.30f), CircleShape),
                        )
                    }
                    Text(
                        text = palette.labelIt,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) TextPrimary else TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DirectionColorsToggleRow(
    dir0Name: String?,
    dir1Name: String?,
    palette: RouteColorPalette,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val view = LocalView.current
    val primaryColor = Color(palette.primaryArgb)
    val secondaryColor = Color(palette.secondaryArgb)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {}
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            )
            .padding(vertical = 11.dp)
            .testTag("toggle_color_direction"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(
                    color = if (checked) primaryColor.copy(alpha = 0.15f) else Color(0x12FFFFFF),
                    shape = RoundedCornerShape(11.dp),
                )
                .border(
                    width = 1.dp,
                    color = if (checked) primaryColor.copy(alpha = 0.34f) else GlassRowBorder,
                    shape = RoundedCornerShape(11.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = if (checked) primaryColor else TextSubtitle,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = tr("Colori per direzione", "Color by direction"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            if (dir0Name != null && dir1Name != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DirectionColorBadge(
                        label = dir0Name,
                        accent = primaryColor,
                    )
                    DirectionColorBadge(
                        label = dir1Name,
                        accent = secondaryColor,
                    )
                }
            } else {
                Text(
                    text = tr("Colori distinti per i due capolinea", "Distinct colors for the two directions"),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
internal fun NotifyAlertCategoriesChecklist(
    selectedCategories: Set<ServiceAlertCategory>,
    onToggleCategory: (ServiceAlertCategory) -> Unit,
    onToggleAll: (Boolean) -> Unit,
) {
    val allCategories = ServiceAlertCategory.entries
    val allSelected = selectedCategories.size == allCategories.size
    val partiallySelected = selectedCategories.isNotEmpty() && !allSelected
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 10.dp)
            .background(GlassRowFill, shape)
            .border(1.dp, GlassRowBorder, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        // Master "Tutte le categorie" glass checkbox row
        val allInt = remember { MutableInteractionSource() }
        val primaryAccent = ToBusThemeTokens.primaryAccent
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .glassInteractive(allInt, enableHoverScale = false) { onToggleAll(!allSelected) }
                .padding(horizontal = 2.dp)
                .testTag("notify_cat_all"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiquidGlassCheckbox(
                checked = allSelected,
                indeterminate = partiallySelected,
                onCheckedChange = null,
                accentColor = primaryAccent,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = tr("Tutte le categorie", "All categories"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .background(
                        color = if (selectedCategories.isEmpty()) {
                            AccentOrange.copy(alpha = 0.14f)
                        } else {
                            primaryAccent.copy(alpha = 0.14f)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .border(
                        width = 1.dp,
                        color = if (selectedCategories.isEmpty()) {
                            AccentOrange.copy(alpha = 0.35f)
                        } else {
                            primaryAccent.copy(alpha = 0.35f)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${selectedCategories.size}/${allCategories.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selectedCategories.isEmpty()) AccentOrange else primaryAccent,
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 2.dp),
            color = GlassBandBorder,
        )

        allCategories.forEach { category ->
            val isChecked = category in selectedCategories
            val style = category.visualStyle()
            val rowInt = remember(category.id) { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .glassInteractive(rowInt, enableHoverScale = false) { onToggleCategory(category) }
                    .padding(horizontal = 2.dp)
                    .testTag("notify_cat_${category.id}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiquidGlassCheckbox(
                    checked = isChecked,
                    onCheckedChange = null,
                    accentColor = style.accent,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(
                            color = if (isChecked) style.accent else style.accent.copy(alpha = 0.35f),
                            shape = CircleShape,
                        ),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = category.filterLabelIt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isChecked) TextPrimary else TextSubtitle,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (selectedCategories.isEmpty()) {
            Text(
                text = tr(
                    "Seleziona almeno un tipo di avviso per ricevere notifiche.",
                    "Select at least one alert type to receive notifications.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = AccentOrange,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}
