package com.tobus.ui.screens

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.tr
import com.tobus.ui.expressive.ExpressiveCookie9Shape
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSettingsSectionHeader
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.ExpressiveToggleCard
import com.tobus.ui.expressive.ExpressiveWavyProgressBar
import com.tobus.ui.expressive.rememberExpressivePressedShape
import com.tobus.ui.glass.DirectionColorBadge
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassCheckbox
import com.tobus.ui.glass.LiquidGlassSwitch
import com.tobus.ui.glass.LocalToBusReducedMotion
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
    val isExpressive = ToBusThemeTokens.isExpressive
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isExpressive) 12.dp else 10.dp),
    ) {
        if (isExpressive) {
            ExpressiveSettingsSectionHeader(
                title = title,
                icon = icon,
                trailingBadge = trailingBadge,
            )
        } else {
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
                            .padding(horizontal = 8.dp, vertical = 3.dp),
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
        }

        GlassBand(content = content)
    }
}

/**
 * Dual-mode Theme Showcase Picker allowing instant live switching between
 * translucent Liquid Glass and Google's Material 3 Expressive (with dynamic Material You colors).
 */
@Composable
internal fun AppVisualStylePickerSection(
    selected: AppVisualStyle,
    onSelect: (AppVisualStyle) -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val systemDark = isSystemInDarkTheme()
    val isExpressiveActive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val activePalette = ToBusThemeTokens.palette
    val previewMaterialYouScheme = remember(context, configuration, systemDark, activePalette) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            com.tobus.ui.theme.buildFallbackExpressiveScheme(activePalette, systemDark)
        }
    }
    val myBg = previewMaterialYouScheme.surfaceContainerLow
    val myPrimary = previewMaterialYouScheme.primary
    val myOnPrimary = previewMaterialYouScheme.onPrimary
    val myPrimaryContainer = previewMaterialYouScheme.primaryContainer
    val myTertiary = previewMaterialYouScheme.tertiary
    val mySecondaryContainer = previewMaterialYouScheme.secondaryContainer

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = tr("Stile grafico dell'app", "App visual style"),
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = tr(
                "Cambia l'intera interfaccia tra Liquid Glass e Material 3 Expressive con colori Material You.",
                "Switch the whole interface between Liquid Glass and Material 3 Expressive with Material You colors.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppVisualStyle.entries.forEach { styleOption ->
                val isSelected = styleOption == selected
                val isMatExp = styleOption == AppVisualStyle.MATERIAL_EXPRESSIVE
                val interaction = remember(styleOption.id) { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val cornerDp by animateDpAsState(
                    targetValue = when {
                        pressed -> 14.dp
                        isSelected && isExpressiveActive -> 26.dp
                        isSelected -> 22.dp
                        isExpressiveActive -> 22.dp
                        else -> 18.dp
                    },
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressiveActive -> ExpressiveMotion.fastSpatial()
                        else -> tween(200)
                    },
                    label = "visual_style_card_corner",
                )
                val borderColor by animateColorAsState(
                    targetValue = when {
                        isSelected && isExpressiveActive -> MaterialTheme.colorScheme.primary
                        isExpressiveActive -> Color.Transparent
                        isSelected -> ToBusThemeTokens.primaryAccent.copy(alpha = 0.85f)
                        else -> GlassRowBorder
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(200),
                    label = "visual_style_card_border",
                )
                val cardShape = RoundedCornerShape(cornerDp)
                val cardFill = when {
                    isSelected && isExpressiveActive -> MaterialTheme.colorScheme.primaryContainer
                    isExpressiveActive -> MaterialTheme.colorScheme.surfaceContainerLowest
                    isSelected -> GlassRowActiveFill
                    else -> GlassRowFill
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(cardShape)
                        .background(cardFill, cardShape)
                        .then(
                            if (isExpressiveActive && !isSelected) {
                                Modifier
                            } else {
                                Modifier.border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = borderColor,
                                    shape = cardShape,
                                )
                            },
                        )
                        .glassInteractive(
                            interactionSource = interaction,
                            enableHoverScale = false,
                            hapticKind = LightHapticKind.TOGGLE_ON,
                        ) { onSelect(styleOption) }
                        .padding(10.dp)
                        .testTag("app_visual_style_${styleOption.id}"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Miniature architectural preview canvas
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .then(
                                if (isMatExp) {
                                    Modifier.background(myBg)
                                } else {
                                    Modifier
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(Color(0xFF0A101E), Color(0xFF05070B), Color(0xFF101C32)),
                                            ),
                                        )
                                        .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(16.dp))
                                },
                            )
                            .padding(8.dp),
                    ) {
                        if (isMatExp) {
                            // Dynamic Material You expressive shapes + vibrant floating toolbar preview
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .background(myPrimary, ExpressiveCookie9Shape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "4",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                            color = myOnPrimary,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = if (isSelected) 22.dp else 0.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(10.dp)
                                                    .background(myPrimaryContainer, RoundedCornerShape(999.dp)),
                                            )
                                            if (!isSelected) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(10.dp)
                                                        .background(myTertiary, ExpressiveSquircleShape),
                                                )
                                            }
                                        }
                                        ExpressiveWavyProgressBar(
                                            progress = 0.72f,
                                            activeColor = myPrimary,
                                            trackColor = mySecondaryContainer,
                                            animateWave = false,
                                            modifier = Modifier.fillMaxWidth().height(7.dp),
                                        )
                                    }
                                }
                                // Miniature M3 Expressive Vibrant Floating Toolbar
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(16.dp)
                                        .background(myPrimaryContainer, RoundedCornerShape(999.dp))
                                        .padding(2.5.dp),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize()
                                            .background(myPrimary, RoundedCornerShape(999.dp)),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize(),
                                    )
                                }
                            }
                        } else {
                            // Translucent Liquid Glass preview
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .align(Alignment.TopEnd)
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(Color(0x664DA6FF), Color.Transparent),
                                        ),
                                        CircleShape,
                                    ),
                            )
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .background(Color(0x2AFFFFFF), CircleShape)
                                            .border(0.8.dp, Color(0x52FFFFFF), CircleShape),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(12.dp)
                                            .background(Color(0x20FFFFFF), RoundedCornerShape(999.dp))
                                            .border(0.8.dp, Color(0x38FFFFFF), RoundedCornerShape(999.dp)),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(18.dp)
                                        .background(Color(0x1EFFFFFF), RoundedCornerShape(999.dp))
                                        .border(0.8.dp, Color(0x40FFFFFF), RoundedCornerShape(999.dp)),
                                )
                            }
                        }

                        // Selected checkmark pill in top-right corner
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(20.dp)
                                    .background(
                                        color = if (isExpressiveActive) MaterialTheme.colorScheme.primary else ToBusThemeTokens.primaryAccent,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = if (isExpressiveActive) MaterialTheme.colorScheme.onPrimary else ToBusThemeTokens.onPrimaryAccent,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = styleOption.labelIt,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isMatExp) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    tr("Colori Material You", "Material You colors")
                                } else {
                                    tr("Stile tonale adattivo", "Adaptive tonal style")
                                }
                            } else {
                                tr("Vetro scuro traslucido", "Dark translucent glass")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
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

@Composable
internal fun GlassToggleRow(
    title: String,
    subtitle: String,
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDynamicExpressive = isExpressive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = when {
                isDynamicExpressive -> tr("Colori percorsi e bus", "Route & bus colors")
                isExpressive -> tr("Colori percorsi, fermate e widget", "Route, stop & widget colors")
                else -> tr("Colori interfaccia, linee e widget", "App, route & widget colors")
            },
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = when {
                isDynamicExpressive -> tr(
                    "Colora linee sulla mappa e widget · l'app segue i colori del telefono",
                    "Colors map routes & widgets · app UI follows your wallpaper",
                )
                isExpressive -> tr(
                    "Colora linee, fermate sulla mappa, widget Home e tonalità dell'app.",
                    "Colors map routes, stops, Home widgets and adaptive app tones.",
                )
                else -> tr(
                    "Tonalità di interfaccia, percorsi, fermate e widget.",
                    "Color theme for interface, routes, stops and widgets.",
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val colorScheme = MaterialTheme.colorScheme
            RouteColorPalette.entries.forEach { palette ->
                val isSelected = palette == selected
                val primaryColor = Color(palette.primaryArgb)
                val secondaryColor = Color(palette.secondaryArgb)
                val interaction = remember(palette.id) { MutableInteractionSource() }
                val shape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
                val bgColor = when {
                    isExpressive && isSelected -> colorScheme.primaryContainer
                    isExpressive -> colorScheme.surfaceContainerLowest
                    isSelected -> GlassRowActiveFill
                    else -> GlassRowFill
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (isExpressive) 56.dp else 52.dp)
                        .glassInteractive(interaction, enableHoverScale = false) { onSelect(palette) }
                        .background(bgColor, shape)
                        .then(
                            if (isExpressive && !isSelected) {
                                Modifier
                            } else {
                                Modifier.border(
                                    width = if (isExpressive) 2.dp else if (isSelected) 1.25.dp else 1.dp,
                                    color = if (isExpressive) colorScheme.primary else if (isSelected) primaryColor.copy(alpha = 0.75f) else GlassRowBorder,
                                    shape = shape,
                                )
                            },
                        )
                        .padding(horizontal = 6.dp, vertical = 9.dp)
                        .testTag("route_palette_${palette.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val isLightExpressive = isExpressive && !ToBusThemeTokens.isDarkSurface
                    val dotBorderWidth = if (isLightExpressive) 0.75.dp else 1.dp
                    val dotBorderColor = if (isLightExpressive) {
                        colorScheme.outline.copy(alpha = 0.55f)
                    } else {
                        Color.White.copy(alpha = if (isSelected) 0.72f else 0.30f)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (isExpressive) 12.dp else 11.dp)
                                .background(primaryColor, CircleShape)
                                .border(dotBorderWidth, dotBorderColor, CircleShape),
                        )
                        Box(
                            modifier = Modifier
                                .size(if (isExpressive) 12.dp else 11.dp)
                                .background(secondaryColor, CircleShape)
                                .border(dotBorderWidth, dotBorderColor, CircleShape),
                        )
                    }
                    Text(
                        text = palette.labelIt,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = when {
                            isExpressive && isSelected -> colorScheme.onPrimaryContainer
                            isSelected -> TextPrimary
                            else -> TextSubtitle
                        },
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
    restingShape: Shape = RoundedCornerShape(20.dp),
) {
    val view = LocalView.current
    val primaryColor = Color(palette.primaryArgb)
    val secondaryColor = Color(palette.secondaryArgb)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val rowShape = if (isExpressive) {
        rememberExpressivePressedShape(
            restingShape = restingShape,
            pressed = pressed,
            isReducedMotion = isReducedMotion,
        )
    } else {
        RoundedCornerShape(20.dp)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (isExpressive) 58.dp else 48.dp)
            .then(
                if (isExpressive) {
                    Modifier
                        .clip(rowShape)
                        .background(
                            if (pressed) colorScheme.secondaryContainer.copy(alpha = 0.72f) else colorScheme.surfaceContainerLowest,
                            rowShape,
                        )
                } else {
                    Modifier
                },
            )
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
            .padding(horizontal = if (isExpressive) 13.dp else 0.dp, vertical = 11.dp)
            .testTag("toggle_color_direction"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(if (isExpressive) 40.dp else 34.dp)
                .background(
                    color = when {
                        isExpressive && checked -> colorScheme.primary
                        isExpressive -> colorScheme.surfaceContainerHighest
                        checked -> primaryColor.copy(alpha = 0.15f)
                        else -> Color(0x12FFFFFF)
                    },
                    shape = if (isExpressive) ExpressiveSquircleShape else RoundedCornerShape(11.dp),
                )
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier.border(
                            width = 1.dp,
                            color = if (checked) primaryColor.copy(alpha = 0.34f) else GlassRowBorder,
                            shape = RoundedCornerShape(11.dp),
                        )
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = when {
                    isExpressive && checked -> colorScheme.onPrimary
                    isExpressive -> colorScheme.onSurfaceVariant
                    checked -> primaryColor
                    else -> TextSubtitle
                },
                modifier = Modifier.size(if (isExpressive) 20.dp else 17.dp),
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
            interactionSource = interaction,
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
    val colorScheme = MaterialTheme.colorScheme
    val allCategories = ServiceAlertCategory.entries
    val allSelected = selectedCategories.size == allCategories.size
    val partiallySelected = selectedCategories.isNotEmpty() && !allSelected
    val shape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 10.dp)
            .background(
                color = if (isExpressive) colorScheme.surfaceContainerLowest else GlassRowFill,
                shape = shape,
            )
            .then(
                if (isExpressive) Modifier else Modifier.border(1.dp, GlassRowBorder, shape),
            )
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
                        color = when {
                            isExpressive && selectedCategories.isEmpty() -> colorScheme.errorContainer
                            isExpressive -> colorScheme.primaryContainer
                            selectedCategories.isEmpty() -> AccentOrange.copy(alpha = 0.14f)
                            else -> primaryAccent.copy(alpha = 0.14f)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier.border(
                                width = 1.dp,
                                color = if (selectedCategories.isEmpty()) {
                                    AccentOrange.copy(alpha = 0.35f)
                                } else {
                                    primaryAccent.copy(alpha = 0.35f)
                                },
                                shape = RoundedCornerShape(999.dp),
                            )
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
                color = ToBusThemeTokens.orangeInk,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}
