// Selectable favorite stop option row and empty-favorites quick-search card for the stop widget configurator.
package com.tobus.ui.widgetconfig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowActiveFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
internal fun StopOptionRow(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    accent: Color,
    isCycleAll: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val rowBg by animateColorAsState(
        targetValue = when {
            isExpressive && isSelected -> cs.secondaryContainer
            isExpressive -> cs.surfaceContainerHigh
            isSelected -> GlassRowActiveFill
            else -> GlassRowFill
        },
        animationSpec = if (isReducedMotion) snap() else tween(170),
        label = "stop_option_bg",
    )
    val titleColor by animateColorAsState(
        targetValue = if (isExpressive && isSelected) cs.onSecondaryContainer else TextPrimary,
        animationSpec = if (isReducedMotion) snap() else tween(170),
        label = "stop_option_title",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (isExpressive && isSelected) cs.onSecondaryContainer.copy(alpha = 0.78f) else TextSubtitle,
        animationSpec = if (isReducedMotion) snap() else tween(170),
        label = "stop_option_subtitle",
    )
    val badgeBg = when {
        isExpressive && isSelected -> cs.onSecondaryContainer.copy(alpha = 0.14f)
        isExpressive -> cs.surfaceContainerHighest
        isSelected -> accent.copy(alpha = 0.22f)
        else -> GlassPillFill
    }
    val badgeFg = when {
        isExpressive && isSelected -> cs.onSecondaryContainer
        isSelected -> accent
        else -> TextSubtitle
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .selectedForAccessibility(isSelected, longList = true)
            .glassInteractive(interaction, onClick = onClick),
        shape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp),
        color = rowBg,
        border = if (isExpressive) {
            null
        } else {
            BorderStroke(
                width = if (isSelected) 1.2.dp else 0.75.dp,
                color = if (isSelected) accent.copy(alpha = 0.75f) else GlassRowBorder,
            )
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(badgeBg, CircleShape)
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier.border(
                                width = 0.75.dp,
                                color = if (isSelected) accent.copy(alpha = 0.55f) else GlassPillBorder,
                                shape = CircleShape,
                            )
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isCycleAll) ToBusIcons.AutoAwesome else Icons.Rounded.Star,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(17.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
internal fun EmptyFavoritesStopPickerCard(
    query: String,
    onQueryChange: (String) -> Unit,
    candidates: List<StopSearchEntry>,
    canQuickAdd: Boolean,
    onQuickAddStop: (StopSearchEntry) -> Unit,
) {
    val accent = ToBusThemeTokens.secondaryAccent
    val filtered = remember(query, candidates) {
        val q = query.trim().lowercase()
        if (q.length < 2) {
            emptyList()
        } else {
            candidates.filter { entry ->
                entry.stopCode.lowercase().contains(q) ||
                    entry.name.lowercase().contains(q)
            }.take(5)
        }
    }

    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (isExpressive) 22.dp else 18.dp),
        color = if (isExpressive) cs.surfaceContainerHigh else GlassRowFill,
        border = if (isExpressive) null else BorderStroke(0.75.dp, GlassRowBorder),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = tr(
                    "Non hai ancora fermate preferite salvate.",
                    "You don't have any favorite stops saved yet.",
                ),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = if (canQuickAdd && candidates.isNotEmpty()) {
                    tr(
                        "Cerca una fermata qui sotto per aggiungerla subito, oppure posiziona il widget e aggiungi una fermata con ★ dalla Mappa.",
                        "Search a stop below to add it right away, or place the widget and star (★) a stop from the Map later.",
                    )
                } else {
                    tr(
                        "Puoi comunque posizionare il widget ora: appena aggiungi una fermata con ★ dalla Mappa si aggiornerà automaticamente.",
                        "You can still place the widget now: it will update automatically once you star (★) a stop from the Map.",
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )

            if (canQuickAdd && candidates.isNotEmpty()) {
                val focusManager = LocalFocusManager.current
                val isReducedMotion = LocalToBusReducedMotion.current
                val primaryAccent = ToBusThemeTokens.primaryAccent
                val resultsSpring = if (isExpressive) {
                    ExpressiveMotion.defaultSpatial<IntSize>()
                } else {
                    LiquidGlassMotion.silkySpatial()
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("widget_stop_quick_search_input"),
                    placeholder = {
                        Text(
                            text = tr("Cerca fermata o codice palina…", "Search stop name or code…"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = TextSubtitle,
                            modifier = Modifier.size(19.dp),
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            val clearInt = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .glassInteractive(
                                        interactionSource = clearInt,
                                        hapticKind = LightHapticKind.TAP_SOFT,
                                        onClick = { onQueryChange("") },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = tr("Cancella ricerca", "Clear search"),
                                    tint = TextSubtitle,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = if (isExpressive) cs.surfaceContainerLowest else Color(0xFF1D2434),
                        unfocusedContainerColor = if (isExpressive) cs.surfaceContainerLowest else GlassPillFill,
                        focusedBorderColor = primaryAccent.copy(alpha = if (isExpressive) 0.72f else 0.86f),
                        unfocusedBorderColor = if (isExpressive) GlassPillBorder else Color(0x2EFFFFFF),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextBody,
                        cursorColor = primaryAccent,
                    ),
                )

                AnimatedVisibility(
                    visible = filtered.isNotEmpty(),
                    enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(160)) + expandVertically(animationSpec = resultsSpring),
                    exit = if (isReducedMotion) ExitTransition.None else fadeOut(tween(110)) + shrinkVertically(animationSpec = resultsSpring),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        filtered.forEach { entry ->
                            val addInt = remember(entry.stopId) { MutableInteractionSource() }
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .glassInteractive(
                                        interactionSource = addInt,
                                        hapticKind = LightHapticKind.FAVORITE_ADD,
                                    ) { onQuickAddStop(entry) }
                                    .testTag("widget_stop_quick_add_${entry.stopId}"),
                                shape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp),
                                color = if (isExpressive) cs.secondaryContainer else GlassPillFill,
                                border = if (isExpressive) null else BorderStroke(0.75.dp, accent.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = shortTurinPlaceName(entry.name),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (isExpressive) cs.onSecondaryContainer else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val lineHint = entry.lines.take(5).joinToString(", ") { lineDisplayName(it) }
                                        Text(
                                            text = "#${entry.stopCode.ifBlank { entry.stopId }}" +
                                                if (lineHint.isNotBlank()) " · $lineHint" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isExpressive) cs.onSecondaryContainer.copy(alpha = 0.78f) else TextSubtitle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = tr("Aggiungi fermata", "Add stop"),
                                        tint = if (isExpressive) cs.onSecondaryContainer else accent,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
