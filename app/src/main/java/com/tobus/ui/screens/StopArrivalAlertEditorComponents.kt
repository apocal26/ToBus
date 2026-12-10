package com.tobus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.TimeWindow
import com.tobus.data.model.tr
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertLineSearchSection(
    lineSearchQuery: String,
    onLineSearchQueryChange: (String) -> Unit,
    isMetroQuery: Boolean,
    trimmedLineQuery: String,
    nonMetroFavoriteLines: List<String>,
    searchedLines: List<String>,
    isLoadingLines: Boolean,
    selectedLine: String,
    primaryAccent: Color,
    secondaryAccent: Color,
    onPrimaryAccent: Color,
    onSelectLine: (String) -> Unit,
) {
    Column(modifier = Modifier.padding(top = 10.dp)) {
        GlassSearchField(
            value = lineSearchQuery,
            onValueChange = onLineSearchQueryChange,
            placeholder = tr("Cerca linea (es. 12, 55, 4…)", "Search line (e.g. 12, 55, 4…)"),
            cursorColor = secondaryAccent,
            testTag = "editor_line_search",
        )
        Spacer(modifier = Modifier.height(10.dp))

        when {
            isMetroQuery -> {
                // Explicit warning card when user searches for Metro / M1
                val orangeInk = ToBusThemeTokens.orangeInk
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(orangeInk.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .border(1.dp, orangeInk.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                        .testTag("editor_metro_not_tracked_warning"),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = ToBusIcons.WarningAmber,
                        contentDescription = null,
                        tint = orangeInk,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr(
                                "Linea Metro non supportata",
                                "Metro line not supported",
                            ),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = orangeInk,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tr(
                                "La linea Metro non è tracciata in tempo reale da GTT con GPS, quindi questa funzione non può funzionare.",
                                "The Metro line is not tracked in real time via GPS by GTT, so this feature cannot work.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                    }
                }
            }

            trimmedLineQuery.isEmpty() -> {
                // Show ONLY favorite lines underneath the search box (no full grid of all lines)
                if (nonMetroFavoriteLines.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = tr("Linee preferite", "Favorite lines"),
                            style = MaterialTheme.typography.labelMedium,
                            color = primaryAccent,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        nonMetroFavoriteLines.forEach { lineCode ->
                            LineSelectChip(
                                lineCode = lineCode,
                                isChosen = selectedLine.equals(lineCode, ignoreCase = true),
                                isFavorite = true,
                                primaryAccent = primaryAccent,
                                onPrimaryAccent = onPrimaryAccent,
                                onClick = { onSelectLine(lineCode) },
                            )
                        }
                    }
                } else {
                    Text(
                        text = tr(
                            "Digita il numero della linea nel campo di ricerca qui sopra (oppure aggiungi le tue linee abituali ai preferiti ★).",
                            "Type the line number in the search box above (or add your usual lines to favorites ★).",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }

            isLoadingLines && searchedLines.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = primaryAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            searchedLines.isEmpty() -> {
                Text(
                    text = tr(
                        "Nessuna linea trovata per \"$trimmedLineQuery\".",
                        "No line found for \"$trimmedLineQuery\".",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }

            else -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    searchedLines.forEach { lineCode ->
                        val isFav = nonMetroFavoriteLines.any { it.equals(lineCode, ignoreCase = true) }
                        LineSelectChip(
                            lineCode = lineCode,
                            isChosen = selectedLine.equals(lineCode, ignoreCase = true),
                            isFavorite = isFav,
                            primaryAccent = primaryAccent,
                            onPrimaryAccent = onPrimaryAccent,
                            onClick = { onSelectLine(lineCode) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LineSelectChip(
    lineCode: String,
    isChosen: Boolean,
    isFavorite: Boolean,
    primaryAccent: Color,
    onPrimaryAccent: Color,
    onClick: () -> Unit,
) {
    val chipInt = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .height(40.dp)
            .glassInteractive(chipInt, onClick = onClick)
            .testTag("editor_line_chip_$lineCode"),
        shape = RoundedCornerShape(12.dp),
        color = when {
            isChosen -> primaryAccent
            isFavorite -> primaryAccent.copy(alpha = 0.14f)
            else -> GlassRowFill
        },
        border = BorderStroke(
            1.dp,
            when {
                isChosen -> primaryAccent
                isFavorite -> primaryAccent.copy(alpha = 0.48f)
                else -> GlassRowBorder
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (isChosen) onPrimaryAccent else primaryAccent,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = lineCode,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                ),
                color = if (isChosen) onPrimaryAccent else TextPrimary,
            )
        }
    }
}

@Composable
internal fun WindowNotifyModeOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    accentColor: Color,
    onAccentColor: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val cardInt = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassInteractive(cardInt, onClick = onClick)
            .background(
                if (selected) accentColor.copy(alpha = 0.14f) else GlassRowFill,
                RoundedCornerShape(14.dp),
            )
            .border(
                1.2.dp,
                if (selected) accentColor.copy(alpha = 0.68f) else GlassRowBorder,
                RoundedCornerShape(14.dp),
            )
            .padding(12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
                .background(
                    if (selected) accentColor else GlassPillFill,
                    CircleShape,
                )
                .border(
                    1.dp,
                    if (selected) accentColor else GlassPillBorder,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = onAccentColor,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = if (selected) TextPrimary else TextSubtitle,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
        }
    }
}

@Composable
internal fun SectionStepHeader(
    stepNumber: String,
    title: String,
    accent: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(accent.copy(alpha = 0.20f), CircleShape)
                .border(1.dp, accent.copy(alpha = 0.60f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stepNumber,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
        )
    }
}

@Composable
internal fun TimeWindowRangeRow(
    window: TimeWindow,
    accentColor: Color,
    onPickStart: () -> Unit,
    onPickEnd: () -> Unit,
    tagPrefix: String,
) {
    val startInt = remember { MutableInteractionSource() }
    val endInt = remember { MutableInteractionSource() }
    val isValid = window.isValid()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .glassInteractive(startInt, onClick = onPickStart)
                .testTag("${tagPrefix}_start"),
            shape = RoundedCornerShape(14.dp),
            color = GlassPillFill,
            border = BorderStroke(1.dp, GlassPillBorder),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = tr("Dalle", "From"),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSubtitle,
                )
                Text(
                    text = window.formatStart(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor,
                )
            }
        }

        val redInk = ToBusThemeTokens.redInk
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .glassInteractive(endInt, onClick = onPickEnd)
                .testTag("${tagPrefix}_end"),
            shape = RoundedCornerShape(14.dp),
            color = GlassPillFill,
            border = BorderStroke(1.dp, if (isValid) GlassPillBorder else redInk.copy(alpha = 0.7f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = tr("Alle", "Until"),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSubtitle,
                )
                Text(
                    text = window.formatEnd(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isValid) accentColor else redInk,
                )
            }
        }
    }
}

@Composable
internal fun QuickPillChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val chipInt = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .height(34.dp)
            .glassInteractive(chipInt, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accentColor.copy(alpha = 0.22f) else GlassRowFill,
        border = BorderStroke(1.dp, if (selected) accentColor.copy(alpha = 0.60f) else GlassRowBorder),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) TextPrimary else TextSubtitle,
            )
        }
    }
}

@Composable
internal fun GlassSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    cursorColor: Color,
    testTag: String,
) {
    val focusManager = LocalFocusManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(GlassRowFill, RoundedCornerShape(12.dp))
            .border(1.dp, GlassBandBorder, RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = if (value.isNotEmpty()) 0.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = TextSubtitle,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                cursorBrush = SolidColor(cursorColor),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag),
            )
        }
        if (value.isNotEmpty()) {
            val clearInt = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .glassInteractive(clearInt, enableHoverScale = false) { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Pulisci", "Clear"),
                    tint = TextSubtitle,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
