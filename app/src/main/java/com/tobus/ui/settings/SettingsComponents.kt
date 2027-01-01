package com.tobus.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.ui.expressive.ExpressiveSettingsSectionHeader
import com.tobus.ui.expressive.ExpressiveToggleCard
import com.tobus.ui.expressive.formatExpressiveSectionTitle
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassCheckbox
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.theme.AccentOrange
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle

/** One look for every title, larger than the rows below: each had its own colour, a ringed icon and a line, in small capitals. */
@Composable
internal fun SettingsSectionHeader(title: String, icon: ImageVector, trailingBadge: String? = null) {
    if (ToBusThemeTokens.isExpressive) {
        ExpressiveSettingsSectionHeader(title = title, icon = icon, trailingBadge = trailingBadge)
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 4.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ToBusThemeTokens.primaryAccent,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = formatExpressiveSectionTitle(title),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (trailingBadge != null) {
            Text(
                text = trailingBadge,
                style = MaterialTheme.typography.labelMedium,
                color = TextSubtitle,
                maxLines = 1,
            )
        }
    }
}

/**
 * A chapter of the settings: its title, and a glass band with the rows.
 */
@Composable
internal fun SettingsSection(
    title: String,
    icon: ImageVector,
    trailingBadge: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isExpressive) 12.dp else 10.dp),
    ) {
        SettingsSectionHeader(title = title, icon = icon, trailingBadge = trailingBadge)
        GlassBand(content = content)
    }
}

@Composable
internal fun SettingsRowDivider() {
    if (ToBusThemeTokens.isExpressive) {
        Spacer(modifier = Modifier.height(6.dp))
    } else {
        HorizontalDivider(
            modifier = Modifier.padding(start = 46.dp),
            color = GlassBandBorder,
        )
    }
}

/** Glass tile with the icon of a settings row. One size for every row, or the texts beside them do not line up. Grey when [isOn] is false. */
@Composable
internal fun SettingsRowIcon(icon: ImageVector, accent: Color, isOn: Boolean = true) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val shape = RoundedCornerShape(11.dp)
    val tint by animateColorAsState(
        targetValue = if (isOn) accent else TextSubtitle,
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(190),
        label = "settings_row_icon_tint",
    )
    val fill by animateColorAsState(
        targetValue = if (isOn) accent.copy(alpha = 0.16f) else Color(0x13FFFFFF),
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(190),
        label = "settings_row_icon_fill",
    )
    val accentRim = remember(accent) {
        liquidGlassTintedRimBrush(accent = accent, topWhiteAlpha = 0.50f, midAccentAlpha = 0.30f, bottomAccentAlpha = 0.38f)
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(shape)
            .background(fill, shape)
            .background(LiquidGlassBrushes.PillSpecularSheenBrush, shape)
            .border(0.95.dp, if (isOn) accentRim else LiquidGlassBrushes.SubtleRowRimBrush, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun GlassToggleRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    iconAccent: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    restingShape: Shape = RoundedCornerShape(20.dp),
) {
    if (ToBusThemeTokens.isExpressive) {
        ExpressiveToggleCard(
            title = title,
            subtitle = subtitle,
            icon = icon,
            checked = checked,
            onCheckedChange = onCheckedChange,
            testTag = testTag,
            restingShape = restingShape,
        )
        return
    }
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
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
            .liquidGlassSpecularPress(interaction, tint = if (checked) iconAccent else Color.White, pressAlpha = 0.14f)
            .padding(vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsRowIcon(icon = icon, accent = iconAccent, isOn = checked)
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
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = null,
            interactionSource = interaction,
            onSwiped = onCheckedChange,
        )
    }
}

@Composable
internal fun NotifyAlertCategoriesChecklist(
    selectedCategories: Set<ServiceAlertCategory>,
    onToggleCategory: (ServiceAlertCategory) -> Unit,
    onToggleAll: (Boolean) -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val view = LocalView.current
    val colorScheme = MaterialTheme.colorScheme
    val allCategories = ServiceAlertCategory.entries
    val allSelected = selectedCategories.size == allCategories.size
    val partiallySelected = selectedCategories.isNotEmpty() && !allSelected
    val shape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
    // liquidGlassSpecularPress draws nothing in Material Expressive: without this its rows stay still under the finger
    val rowPress = if (isExpressive) pressSquish(PressScale.ROW) else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 10.dp)
            .clip(shape)
            .then(
                if (isExpressive) {
                    Modifier.background(colorScheme.surfaceContainerLowest, shape)
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, shape)
                        .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, shape)
                },
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        // Master "Tutte le categorie" glass checkbox row
        val allInt = remember { MutableInteractionSource() }
        val primaryAccent = ToBusThemeTokens.primaryAccent
        val badgeAccent = if (selectedCategories.isEmpty()) AccentOrange else primaryAccent
        val countBadgeRim = remember(badgeAccent) {
            liquidGlassTintedRimBrush(
                accent = badgeAccent,
                topWhiteAlpha = 0.50f,
                midAccentAlpha = 0.32f,
                bottomAccentAlpha = 0.40f,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .semantics(mergeDescendants = true) {}
                .triStateToggleable(
                    state = when {
                        allSelected -> ToggleableState.On
                        partiallySelected -> ToggleableState.Indeterminate
                        else -> ToggleableState.Off
                    },
                    interactionSource = allInt,
                    indication = rowPress,
                    role = Role.Checkbox,
                    onClick = {
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        onToggleAll(!allSelected)
                    },
                )
                .liquidGlassSpecularPress(allInt, tint = primaryAccent, pressAlpha = 0.14f)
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
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        color = when {
                            isExpressive && selectedCategories.isEmpty() -> colorScheme.errorContainer
                            isExpressive -> colorScheme.primaryContainer
                            selectedCategories.isEmpty() -> AccentOrange.copy(alpha = 0.15f)
                            else -> primaryAccent.copy(alpha = 0.15f)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                .border(0.9.dp, countBadgeRim, RoundedCornerShape(999.dp))
                        },
                    )
                    .padding(horizontal = 9.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${selectedCategories.size}/${allCategories.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        isExpressive && selectedCategories.isEmpty() -> colorScheme.onErrorContainer
                        isExpressive -> colorScheme.onPrimaryContainer
                        selectedCategories.isEmpty() -> AccentOrange
                        else -> primaryAccent
                    },
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 2.dp),
            color = GlassBandBorder,
        )

        val isDarkSurface = ToBusThemeTokens.isDarkSurface
        allCategories.forEach { category ->
            val isChecked = category in selectedCategories
            val style = category.visualStyle(isDarkSurface = isDarkSurface)
            val rowInt = remember(category.id) { MutableInteractionSource() }
            val dotColor by animateColorAsState(
                targetValue = if (isChecked) style.accent else style.accent.copy(alpha = 0.35f),
                animationSpec = if (isExpressive || isReducedMotion) snap() else liquidGlassEffectsSpec(180),
                label = "notify_cat_dot_${category.id}",
            )
            val labelColor by animateColorAsState(
                targetValue = if (isChecked) TextPrimary else TextSubtitle,
                animationSpec = if (isExpressive || isReducedMotion) snap() else liquidGlassEffectsSpec(180),
                label = "notify_cat_label_${category.id}",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .semantics(mergeDescendants = true) {}
                    .toggleable(
                        value = isChecked,
                        interactionSource = rowInt,
                        indication = rowPress,
                        role = Role.Checkbox,
                        onValueChange = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            onToggleCategory(category)
                        },
                    )
                    .liquidGlassSpecularPress(rowInt, tint = style.accent, pressAlpha = 0.14f)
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
                            color = dotColor,
                            shape = CircleShape,
                        ),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = category.filterLabelIt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = labelColor,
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
                color = ToBusThemeTokens.orangeInk,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}
