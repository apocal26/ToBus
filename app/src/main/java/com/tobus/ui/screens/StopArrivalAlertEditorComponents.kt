package com.tobus.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tobus.data.model.TimeWindow
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.tr
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.selectedForAccessibility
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
import kotlinx.coroutines.delay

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
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    Column(modifier = Modifier.padding(top = 10.dp)) {
        GlassSearchField(
            value = lineSearchQuery,
            onValueChange = onLineSearchQueryChange,
            placeholder = tr("Cerca linea (es. 12, 55, 4…)", "Search line (e.g. 12, 55, 4…)"),
            cursorColor = if (isExpressive) cs.primary else secondaryAccent,
            testTag = "editor_line_search",
        )
        Spacer(modifier = Modifier.height(10.dp))

        when {
            isMetroQuery -> {
                // Explicit warning card when user searches for Metro / M1
                LineNotTrackedWarning(
                    title = tr("Linea Metro non supportata", "Metro line not supported"),
                    message = tr(
                        "La linea Metro non è tracciata in tempo reale da GTT con GPS, quindi questa funzione non può funzionare.",
                        "The Metro line is not tracked in real time via GPS by GTT, so this feature cannot work.",
                    ),
                    modifier = Modifier.testTag("editor_metro_not_tracked_warning"),
                )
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
                    if (isExpressive) {
                        ExpressiveMorphingLoader(
                            size = 28.dp,
                            containerColor = cs.primaryContainer,
                            indicatorColor = cs.primary,
                        )
                    } else {
                        CircularProgressIndicator(
                            color = primaryAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp),
                        )
                    }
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme
    val chipInt = remember(lineCode) { MutableInteractionSource() }
    val chipCorner by animateDpAsState(
        targetValue = if (isExpressive) (if (isChosen) 20.dp else 14.dp) else 12.dp,
        animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
        label = "line_chip_corner_$lineCode",
    )
    val chipBg by animateColorAsState(
        targetValue = if (isExpressive) {
            when {
                isChosen -> cs.primary
                isFavorite -> cs.primaryContainer
                else -> cs.surfaceContainerLowest
            }
        } else {
            when {
                isChosen -> primaryAccent
                isFavorite -> primaryAccent.copy(alpha = 0.14f)
                else -> GlassRowFill
            }
        },
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> expressiveDefaultEffects()
            else -> LiquidGlassMotion.silkyEffects(200)
        },
        label = "line_chip_bg_$lineCode",
    )
    val favRim = remember(primaryAccent) { liquidGlassTintedRimBrush(primaryAccent) }
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = if (isExpressive) 44.dp else 40.dp)
            .glassInteractive(chipInt, hapticKind = LightHapticKind.SWITCH_STOP, onClick = onClick)
            .selectedForAccessibility(isChosen, longList = true)
            .testTag("editor_line_chip_$lineCode"),
        shape = RoundedCornerShape(chipCorner),
        color = chipBg,
        border = if (isExpressive) {
            null
        } else {
            BorderStroke(
                1.dp,
                when {
                    isChosen -> LiquidGlassBrushes.HighContrastCircleRimBrush
                    isFavorite -> favRim
                    else -> LiquidGlassBrushes.SubtleRowRimBrush
                },
            )
        },
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .then(if (isChosen || isFavorite) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                            .liquidGlassSpecularPress(chipInt, tint = if (isChosen) Color.White else primaryAccent)
                    },
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (isExpressive) {
                        if (isChosen) cs.onPrimary else cs.onPrimaryContainer
                    } else {
                        if (isChosen) onPrimaryAccent else primaryAccent
                    },
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = lineDisplayName(lineCode),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                ),
                color = if (isExpressive) {
                    when {
                        isChosen -> cs.onPrimary
                        isFavorite -> cs.onPrimaryContainer
                        else -> cs.onSurface
                    }
                } else {
                    if (isChosen) onPrimaryAccent else TextPrimary
                },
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme
    val cardInt = remember(testTag) { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
    val cardBg by animateColorAsState(
        targetValue = if (isExpressive) {
            if (selected) cs.primaryContainer else cs.surfaceContainerLowest
        } else {
            if (selected) accentColor.copy(alpha = 0.14f) else GlassRowFill
        },
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> expressiveDefaultEffects()
            else -> LiquidGlassMotion.silkyEffects(200)
        },
        label = "notify_mode_bg_$testTag",
    )
    val selectedRim = remember(accentColor) { liquidGlassTintedRimBrush(accentColor) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardBg, cardShape)
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .then(if (selected) Modifier.background(LiquidGlassBrushes.CardTopSheenBrush, cardShape) else Modifier)
                        .border(
                            width = if (selected) 1.15.dp else 0.95.dp,
                            brush = if (selected) selectedRim else LiquidGlassBrushes.SubtleRowRimBrush,
                            shape = cardShape,
                        )
                        .liquidGlassSpecularPress(cardInt, tint = accentColor)
                },
            )
            .glassInteractive(cardInt, hapticKind = LightHapticKind.TOGGLE_ON, onClick = onClick)
            .padding(if (isExpressive) 14.dp else 12.dp)
            .selectedForAccessibility(selected)
            .testTag(testTag),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
                .background(
                    color = if (isExpressive) {
                        if (selected) cs.primary else cs.surfaceContainerHighest
                    } else {
                        if (selected) accentColor else GlassPillFill
                    },
                    shape = CircleShape,
                )
                .border(
                    width = 1.dp,
                    color = if (isExpressive) {
                        if (selected) cs.primary else cs.outlineVariant
                    } else {
                        if (selected) accentColor else GlassPillBorder
                    },
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = if (isExpressive) cs.onPrimary else onAccentColor,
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
                color = if (isExpressive) {
                    if (selected) cs.onPrimaryContainer else cs.onSurface
                } else {
                    if (selected) TextPrimary else TextSubtitle
                },
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = if (isExpressive && selected) {
                    cs.onPrimaryContainer.copy(alpha = 0.85f)
                } else {
                    TextSubtitle
                },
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (isExpressive) {
            val isPrimaryStep = stepNumber == "1" || stepNumber == "3"
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .background(
                        if (isPrimaryStep) cs.primaryContainer else cs.secondaryContainer,
                        ExpressiveSquircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stepNumber,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (isPrimaryStep) cs.onPrimaryContainer else cs.onSecondaryContainer,
                )
            }
        } else {
            val badgeRim = remember(accent) { liquidGlassTintedRimBrush(accent) }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.20f), CircleShape)
                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                    .border(1.dp, badgeRim, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stepNumber,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                )
            }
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
    isStacked: Boolean = false,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val startInt = remember(tagPrefix) { MutableInteractionSource() }
    val endInt = remember(tagPrefix) { MutableInteractionSource() }
    val isValid = window.isValid()
    val pillShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)

    val startField: @Composable (Modifier) -> Unit = { fieldModifier ->
        Surface(
            modifier = fieldModifier
                .heightIn(min = 54.dp)
                .glassInteractive(startInt, hapticKind = LightHapticKind.SHEET_OPEN, onClick = onPickStart)
                .testTag("${tagPrefix}_start"),
            shape = pillShape,
            color = if (isExpressive) cs.surfaceContainerLowest else GlassPillFill,
            border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.TrackRimBrush),
        ) {
            Column(
                modifier = Modifier
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                .liquidGlassSpecularPress(startInt, tint = accentColor)
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp),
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
                    color = if (isExpressive) cs.primary else accentColor,
                )
            }
        }
    }
    val endField: @Composable (Modifier) -> Unit = { fieldModifier ->
        val redInk = ToBusThemeTokens.redInk
        val invalidRim = remember(redInk) { liquidGlassTintedRimBrush(redInk) }
        Surface(
            modifier = fieldModifier
                .heightIn(min = 54.dp)
                .glassInteractive(endInt, hapticKind = LightHapticKind.SHEET_OPEN, onClick = onPickEnd)
                .testTag("${tagPrefix}_end"),
            shape = pillShape,
            color = if (isExpressive) {
                if (isValid) cs.surfaceContainerLowest else cs.errorContainer
            } else {
                GlassPillFill
            },
            border = if (isExpressive) {
                null
            } else {
                BorderStroke(1.dp, if (isValid) LiquidGlassBrushes.TrackRimBrush else invalidRim)
            },
        ) {
            Column(
                modifier = Modifier
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                .liquidGlassSpecularPress(endInt, tint = if (isValid) accentColor else redInk)
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = tr("Alle", "Until"),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isExpressive && !isValid) cs.onErrorContainer else TextSubtitle,
                )
                Text(
                    text = window.formatEnd(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isExpressive) {
                        if (isValid) cs.primary else cs.onErrorContainer
                    } else {
                        if (isValid) accentColor else ToBusThemeTokens.redTextInk
                    },
                )
            }
        }
    }
    if (isStacked) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            startField(Modifier.fillMaxWidth())
            endField(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            startField(Modifier.weight(1f))
            endField(Modifier.weight(1f))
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme
    val chipInt = remember(testTag) { MutableInteractionSource() }
    val chipBg by animateColorAsState(
        targetValue = if (isExpressive) {
            if (selected) cs.secondaryContainer else cs.surfaceContainerLowest
        } else {
            if (selected) accentColor.copy(alpha = 0.22f) else GlassRowFill
        },
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> expressiveDefaultEffects()
            else -> LiquidGlassMotion.silkyEffects(200)
        },
        label = "quick_pill_bg_$testTag",
    )
    val selectedRim = remember(accentColor) { liquidGlassTintedRimBrush(accentColor) }
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = if (isExpressive) 38.dp else 34.dp)
            .glassInteractive(chipInt, hapticKind = LightHapticKind.SWITCH_STOP, onClick = onClick)
            .selectedForAccessibility(selected)
            .testTag(testTag),
        shape = RoundedCornerShape(999.dp),
        color = chipBg,
        border = if (isExpressive) {
            null
        } else {
            BorderStroke(1.dp, if (selected) selectedRim else LiquidGlassBrushes.SubtleRowRimBrush)
        },
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .then(if (selected) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                            .liquidGlassSpecularPress(chipInt, tint = accentColor)
                    },
                )
                .padding(horizontal = 13.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isExpressive) {
                    if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant
                } else {
                    if (selected) TextPrimary else TextSubtitle
                },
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val fieldShape = RoundedCornerShape(if (isExpressive) 999.dp else 12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(fieldShape)
            .then(
                if (isExpressive) {
                    Modifier.background(cs.surfaceContainerLowest, fieldShape)
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, fieldShape)
                        .border(1.dp, LiquidGlassBrushes.TrackRimBrush, fieldShape)
                },
            )
            .padding(start = 14.dp, end = if (value.isNotEmpty()) 0.dp else 14.dp),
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

/** Shown for lines without live positions (metro, 40, 70...), where an alert would silently never start. */
@Composable
internal fun LineNotTrackedWarning(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val orangeInk = ToBusThemeTokens.orangeInk
    val warnShape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
    val orangeRim = remember(orangeInk) { liquidGlassTintedRimBrush(orangeInk) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(warnShape)
            .background(
                if (isExpressive) cs.tertiaryContainer else orangeInk.copy(alpha = 0.14f),
                warnShape,
            )
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.CardTopSheenBrush, warnShape)
                        .border(1.dp, orangeRim, warnShape)
                },
            )
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = ToBusIcons.WarningAmber,
            contentDescription = null,
            tint = if (isExpressive) cs.onTertiaryContainer else orangeInk,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (isExpressive) cs.onTertiaryContainer else orangeInk,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (isExpressive) cs.onTertiaryContainer.copy(alpha = 0.88f) else TextPrimary,
            )
        }
    }
}

/**
 * While something inside is being typed in, scrolls [scroll] so that all of it stays in sight: the system only keeps the
 * text field visible, and the stops found under it were hidden by the keyboard and the save button.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.keepAboveKeyboard(scroll: ScrollState): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var typing by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val keyboardOpen = WindowInsets.isImeVisible
    // The visible height changes at every frame while the keyboard slides in: each change restarts the wait
    LaunchedEffect(typing, keyboardOpen, size, scroll.viewportSize) {
        if (!typing || !keyboardOpen || scroll.viewportSize == 0) return@LaunchedEffect
        delay(60)
        // In landscape not everything fits: the field, at the top, comes first
        val height = minOf(size.height, scroll.viewportSize)
        requester.bringIntoView(Rect(0f, 0f, size.width.toFloat(), height.toFloat()))
    }
    return this
        .bringIntoViewRequester(requester)
        .onSizeChanged { size = it }
        .onFocusChanged { typing = it.hasFocus }
}
