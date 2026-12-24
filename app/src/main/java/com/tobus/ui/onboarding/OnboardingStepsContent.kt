package com.tobus.ui.onboarding

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import com.tobus.data.model.lineNameContains
import kotlinx.coroutines.Job
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.LineSummary
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.tr
import com.tobus.ui.expressive.ExpressiveCookie9Shape
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.ExpressiveWavyProgressBar
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.GlassCardBorder
import com.tobus.ui.theme.GlassCardFill
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import androidx.compose.ui.graphics.lerp
import com.tobus.ui.theme.buildFallbackExpressiveScheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val CURATED_POPULAR_TURIN_LINES = listOf(
    "4", "METRO", "10", "13", "15", "16",
    "18", "3", "9", "11", "12", "33",
    "42", "55", "56", "68",
)

// ═══════════════════════════════════════════════════════════════════════════
// STEP 0: BENVENUTO A BORDO
// ═══════════════════════════════════════════════════════════════════════════

@Composable
internal fun OnboardingWelcomeStepContent(
    haptics: OnboardingHaptics,
    onFeatureCardPulse: (Color) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val isReducedMotion = LocalToBusReducedMotion.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = tr("Sali a bordo di ToBus", "Welcome aboard ToBus"),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.4).sp,
            ),
            color = TextHero,
        )
        Text(
            text = tr(
                "Tutto il trasporto pubblico di Torino in tempo reale. Personalizza il tuo pass o entra subito.",
                "All of Turin public transit in real time. Personalize your pass or jump right in.",
            ),
            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WelcomeFeatureHighlightRow(
                index = 0,
                icon = ToBusIcons.DirectionsBus,
                accent = primaryAccent,
                title = tr("Mezzi live su mappa", "Live vehicles on map"),
                subtitle = tr("Più fonti live, capolinea e capienza", "Multi-source live GPS & crowding"),
                isExpressive = isExpressive,
                isReducedMotion = isReducedMotion,
                containerColor = if (isExpressive) colorScheme.surfaceContainerLow else GlassCardFill,
                onClick = {
                    haptics.playFeatureCardPop(0)
                    onFeatureCardPulse(primaryAccent)
                },
            )
            WelcomeFeatureHighlightRow(
                index = 1,
                icon = ToBusIcons.Schedule,
                accent = secondaryAccent,
                title = tr("Fermate, tabelloni e alert", "Stops, timetables & alerts"),
                subtitle = tr("Passaggi in tempo reale e avvisi di arrivo", "Real-time arrivals and stop arrival alerts"),
                isExpressive = isExpressive,
                isReducedMotion = isReducedMotion,
                containerColor = if (isExpressive) colorScheme.surfaceContainerLow else GlassCardFill,
                onClick = {
                    haptics.playFeatureCardPop(1)
                    onFeatureCardPulse(secondaryAccent)
                },
            )
            WelcomeFeatureHighlightRow(
                index = 2,
                icon = ToBusIcons.Widgets,
                accent = liveEmerald,
                title = tr("Widget sempre aggiornati", "Always-live Home widgets"),
                subtitle = tr("Mappa, fermate preferite e deviazioni GTT", "Map, favorite stops & GTT diversions"),
                isExpressive = isExpressive,
                isReducedMotion = isReducedMotion,
                containerColor = if (isExpressive) colorScheme.surfaceContainerLow else GlassCardFill,
                onClick = {
                    haptics.playFeatureCardPop(2)
                    onFeatureCardPulse(liveEmerald)
                },
            )
        }
    }
}

@Composable
private fun WelcomeFeatureHighlightRow(
    index: Int,
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    containerColor: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)
    val interaction = remember(index) { MutableInteractionSource() }
    val scope = rememberCoroutineScope()

    val enterProgress = remember(index) { Animatable(if (isReducedMotion) 1f else 0f) }
    val tapScale = remember(index) { Animatable(1f) }
    val iconWiggle = remember(index) { Animatable(0f) }

    LaunchedEffect(index, isReducedMotion) {
        if (isReducedMotion) {
            enterProgress.snapTo(1f)
        } else {
            delay(index * 70L)
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 360f),
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = enterProgress.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * 28f
                val s = (0.93f + 0.07f * p) * tapScale.value
                scaleX = s
                scaleY = s
            }
            .glassInteractive(
                interactionSource = interaction,
                enableHoverScale = false,
                hapticKind = null,
            ) {
                onClick()
                if (!isReducedMotion) {
                    scope.launch {
                        tapScale.snapTo(0.94f)
                        tapScale.animateTo(1.035f, spring(dampingRatio = 0.45f, stiffness = 620f))
                        tapScale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f))
                    }
                    scope.launch {
                        iconWiggle.snapTo(if (index % 2 == 0) -14f else 14f)
                        iconWiggle.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 460f))
                    }
                }
            }
            .background(containerColor, shape)
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.border(1.dp, GlassCardBorder, shape)
                },
            )
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .graphicsLayer {
                    rotationZ = iconWiggle.value
                }
                .background(accent.copy(alpha = 0.16f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(19.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// STEP 1: SCEGLI LO STILE (LIVE THEME MORPH)
// ═══════════════════════════════════════════════════════════════════════════

@Composable
internal fun OnboardingStyleStepContent(
    selectedStyle: AppVisualStyle,
    selectedPalette: RouteColorPalette,
    isDarkTheme: Boolean,
    haptics: OnboardingHaptics,
    onSelectStyle: (AppVisualStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current

    val previewMaterialYou = remember(context, configuration, isDarkTheme, selectedPalette) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            buildFallbackExpressiveScheme(selectedPalette, isDarkTheme)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = tr("Scegli il tuo stile", "Choose your style"),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.4).sp,
            ),
            color = TextHero,
        )
        Text(
            text = tr(
                "Tocca uno stile per trasformare l'interfaccia e il tuo pass. Potrai cambiarlo quando vuoi.",
                "Tap a style to transform the interface and your pass live. Change it anytime.",
            ),
            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
            color = TextSubtitle,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Card 1: Liquid Glass
            OnboardingStyleOptionCard(
                title = "Liquid Glass",
                subtitle = tr("Vetro scuro, riflessi e glow", "Dark glass, reflections & glow"),
                selected = selectedStyle == AppVisualStyle.LIQUID_GLASS,
                isExpressiveActive = isExpressive,
                isMaterialExpressiveOption = false,
                isDarkTheme = isDarkTheme,
                previewMaterialYou = previewMaterialYou,
                selectedPalette = selectedPalette,
                isReducedMotion = isReducedMotion,
                testTag = "onboarding_style_liquid_glass",
                onClick = {
                    haptics.playThemeMorph()
                    onSelectStyle(AppVisualStyle.LIQUID_GLASS)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )

            // Card 2: Material Expressive
            OnboardingStyleOptionCard(
                title = "Material Expressive",
                subtitle = tr("Colori Material You", "Material You colors"),
                selected = selectedStyle == AppVisualStyle.MATERIAL_EXPRESSIVE,
                isExpressiveActive = isExpressive,
                isMaterialExpressiveOption = true,
                isDarkTheme = isDarkTheme,
                previewMaterialYou = previewMaterialYou,
                selectedPalette = selectedPalette,
                isReducedMotion = isReducedMotion,
                testTag = "onboarding_style_material_expressive",
                onClick = {
                    haptics.playThemeMorph()
                    onSelectStyle(AppVisualStyle.MATERIAL_EXPRESSIVE)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }

        // Calm Style Highlights panel summarizing the chosen aesthetic (balances vertical rhythm)
        val highlightsShape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp)
        val highlightsBg = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerLow else GlassCardFill
        val highlightsAccent = if (isExpressive) MaterialTheme.colorScheme.primary else ToBusThemeTokens.primaryAccent
        AnimatedContent(
            targetState = selectedStyle,
            transitionSpec = {
                if (isReducedMotion) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                } else {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(120))
                }
            },
            label = "onboarding_style_highlights",
        ) { activeStyle ->
            val points = if (activeStyle == AppVisualStyle.LIQUID_GLASS) {
                listOf(
                    tr("Vetro scuro traslucido con riflessi speculari", "Dark translucent glass with specular sheen"),
                    tr("Glow reattivo ai colori delle linee GTT", "Ambient glow tuned to GTT line colors"),
                    tr("Alto contrasto pensato per schermi OLED", "High contrast tailored for OLED screens"),
                )
            } else {
                listOf(
                    tr("Colori dinamici Material You dal tuo sfondo", "Dynamic Material You colors from your wallpaper"),
                    tr("Si adatta al tema chiaro o scuro del telefono", "Adapts automatically to system light or dark theme"),
                    tr("Forme organiche e animazioni elastiche", "Organic shapes and springy motion"),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(highlightsBg, highlightsShape)
                    .border(
                        width = 1.dp,
                        color = if (isExpressive) {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f)
                        } else {
                            GlassCardBorder
                        },
                        shape = highlightsShape,
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                points.forEach { point ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(highlightsAccent, CircleShape),
                        )
                        Text(
                            text = point,
                            style = MaterialTheme.typography.bodySmall,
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
private fun OnboardingStyleOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    isExpressiveActive: Boolean,
    isMaterialExpressiveOption: Boolean,
    isDarkTheme: Boolean,
    previewMaterialYou: androidx.compose.material3.ColorScheme,
    selectedPalette: RouteColorPalette,
    isReducedMotion: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val interaction = remember { MutableInteractionSource() }
    val selectScale = remember { Animatable(1f) }
    var wasSelected by remember { mutableStateOf(selected) }
    LaunchedEffect(selected, isReducedMotion) {
        if (selected && !wasSelected && !isReducedMotion) {
            selectScale.snapTo(1.045f)
            selectScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.52f, stiffness = 460f),
            )
        }
        wasSelected = selected
    }
    val corner by animateDpAsState(
        targetValue = if (selected) 22.dp else 16.dp,
        animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
        label = "style_card_corner",
    )
    val shape = RoundedCornerShape(corner)
    val cardBg by animateColorAsState(
        targetValue = when {
            selected && isExpressiveActive -> colorScheme.primaryContainer.copy(alpha = 0.62f)
            isExpressiveActive -> colorScheme.surfaceContainerLow
            selected -> primaryAccent.copy(alpha = 0.16f)
            else -> GlassCardFill
        },
        animationSpec = if (isReducedMotion) snap() else tween(200),
        label = "style_card_bg",
    )
    val cardBorder by animateColorAsState(
        targetValue = when {
            selected && isExpressiveActive -> colorScheme.primary
            selected -> primaryAccent.copy(alpha = 0.84f)
            isExpressiveActive -> colorScheme.outlineVariant.copy(alpha = 0.50f)
            else -> GlassCardBorder
        },
        animationSpec = if (isReducedMotion) snap() else tween(200),
        label = "style_card_border",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = selectScale.value
                scaleY = selectScale.value
            }
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = selected
            }
            .glassInteractive(interaction, enableHoverScale = false, hapticKind = null, onClick = onClick)
            .background(cardBg, shape)
            .border(if (selected) 1.75.dp else 1.dp, cardBorder, shape)
            .padding(12.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Authentic miniature UI preview matching SettingsComponents
        val swatchShape = RoundedCornerShape(14.dp)
        val swatchBg = if (isMaterialExpressiveOption) {
            if (isDarkTheme) previewMaterialYou.surfaceContainerHigh else previewMaterialYou.surfaceContainerLowest
        } else {
            Color(0xFF0E1422)
        }
        val swatchBorder = if (isMaterialExpressiveOption) {
            previewMaterialYou.outlineVariant.copy(alpha = 0.45f)
        } else {
            Color.White.copy(alpha = 0.16f)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(swatchShape)
                .background(swatchBg)
                .border(1.dp, swatchBorder, swatchShape)
                .padding(9.dp),
        ) {
            if (isMaterialExpressiveOption) {
                val myPrimary = previewMaterialYou.primary
                val myOnPrimary = previewMaterialYou.onPrimary
                val myPrimaryContainer = previewMaterialYou.primaryContainer
                val mySecondaryContainer = previewMaterialYou.secondaryContainer
                val myTertiary = previewMaterialYou.tertiary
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
                                .size(28.dp)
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
                                .padding(end = if (selected) 22.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(9.dp)
                                        .background(myPrimaryContainer, RoundedCornerShape(999.dp)),
                                )
                                if (!selected) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .background(myTertiary, ExpressiveSquircleShape),
                                    )
                                }
                            }
                            ExpressiveWavyProgressBar(
                                progress = 0.72f,
                                activeColor = myPrimary,
                                trackColor = mySecondaryContainer,
                                animateWave = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                            )
                        }
                    }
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
                val previewAccent = Color(selectedPalette.primaryArgb)
                val previewRim = remember(previewAccent) {
                    liquidGlassTintedRimBrush(
                        accent = previewAccent,
                        topWhiteAlpha = 0.62f,
                        midAccentAlpha = 0.28f,
                        bottomAccentAlpha = 0.36f,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .align(Alignment.TopEnd)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(previewAccent.copy(alpha = 0.34f), Color.Transparent),
                            ),
                            CircleShape,
                        ),
                )
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (selected) 22.dp else 0.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xCC111726), RoundedCornerShape(999.dp))
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                            .border(0.75.dp, LiquidGlassBrushes.CardRimBrush, RoundedCornerShape(999.dp))
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(previewAccent, CircleShape)
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                                .border(0.6.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .background(Color(0x36FFFFFF), RoundedCornerShape(999.dp)),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xD6121726), RoundedCornerShape(999.dp))
                            .background(LiquidGlassBrushes.BandTopCatchlightBrush, RoundedCornerShape(999.dp))
                            .border(0.75.dp, LiquidGlassBrushes.BandRimBrush, RoundedCornerShape(999.dp))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(999.dp))
                                .background(previewAccent.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                .border(0.65.dp, previewRim, RoundedCornerShape(999.dp)),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize(),
                        )
                    }
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(20.dp)
                        .background(
                            color = if (isExpressiveActive) colorScheme.primary else primaryAccent,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = ToBusThemeTokens.onPrimaryAccent,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// STEP 2: LE TUE LINEE PREFERITE (OPZIONALE)
// ═══════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingLinesStepContent(
    allActiveLines: List<LineSummary>,
    favoriteLines: List<String>,
    haptics: OnboardingHaptics,
    onToggleFavoriteLine: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val isReducedMotion = LocalToBusReducedMotion.current
    val focusManager = LocalFocusManager.current

    var query by rememberSaveable { mutableStateOf("") }

    val activeCountByCode = remember(allActiveLines) {
        allActiveLines.associate {
            val upper = it.lineCode.trim().uppercase()
            (if (upper == "M1") "METRO" else upper) to it.activeVehicleCount
        }
    }

    val initialFavorites = remember {
        favoriteLines.map {
            val upper = it.trim().uppercase()
            if (upper == "M1") "METRO" else upper
        }
    }

    val displayedLines = remember(query, allActiveLines, initialFavorites) {
        val cleanQuery = query.trim().uppercase()
        val canonicalQuery = if (cleanQuery == "M1") "METRO" else cleanQuery
        val catalogCodes = allActiveLines.map {
            val upper = it.lineCode.trim().uppercase()
            if (upper == "M1") "METRO" else upper
        }
        val pool = LinkedHashSet<String>()
        initialFavorites.forEach { pool.add(it) }
        CURATED_POPULAR_TURIN_LINES.forEach { pool.add(it) }
        catalogCodes.forEach { pool.add(it) }

        val list = if (canonicalQuery.isEmpty()) {
            pool.take(15)
        } else {
            val matches = pool.filter { code ->
                lineNameContains(code, canonicalQuery)
            }.sortedWith(
                compareBy<String>(
                    { !it.equals(canonicalQuery, ignoreCase = true) },
                    { !it.startsWith(canonicalQuery, ignoreCase = true) },
                    { it.length },
                    { it },
                ),
            )
            matches.take(18)
        }
        list
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr("Le tue linee preferite", "Your favorite lines"),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.4).sp,
                ),
                color = TextHero,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .background(
                        color = if (isExpressive) colorScheme.secondaryContainer else GlassPillFill,
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = tr("Facoltativo", "Optional"),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isExpressive) colorScheme.onSecondaryContainer else TextSubtitle,
                )
            }
        }
        Text(
            text = tr(
                "Tocca le linee che prendi più spesso: le stampiamo sul pass e partiamo dalla tua preferita.",
                "Tap the lines you ride most: we'll print them on your pass and start from your favorite.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )

        // Compact search bar
        val searchShape = RoundedCornerShape(999.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(
                    color = if (isExpressive) colorScheme.surfaceContainerHigh else GlassPillFill,
                    shape = searchShape,
                )
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier.border(1.dp, GlassPillBorder, searchShape)
                    },
                )
                .padding(start = 14.dp, end = if (query.isNotEmpty()) 4.dp else 14.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = TextSubtitle,
                modifier = Modifier.size(18.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = tr("Cerca linea (es. 4, 13, 55, METRO…)", "Search line (e.g. 4, 13, 55, METRO…)"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSubtitle.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { if (it.length <= 10) query = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    cursorBrush = SolidColor(primaryAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_line_search_input"),
                )
            }
            if (query.isNotEmpty()) {
                val clearInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .glassInteractive(clearInt, enableHoverScale = false) { query = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = tr("Cancella ricerca", "Clear search"),
                        tint = TextSubtitle,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Tactile line picker FlowRow
        if (displayedLines.isEmpty()) {
            Text(
                text = tr(
                    "Nessuna linea trovata per \"$query\"",
                    "No line found for \"$query\"",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        } else {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            displayedLines.forEach { code ->
                val isFav = favoriteLines.any { it.equals(code, ignoreCase = true) }
                val activeBuses = activeCountByCode[code] ?: 0
                val interaction = remember(code) { MutableInteractionSource() }
                val chipScale = remember(code) { Animatable(1f) }
                var prevFav by remember(code) { mutableStateOf(isFav) }
                LaunchedEffect(isFav, isReducedMotion) {
                    if (isFav != prevFav && !isReducedMotion) {
                        chipScale.snapTo(if (isFav) 1.14f else 0.91f)
                        chipScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(dampingRatio = 0.48f, stiffness = 540f),
                        )
                    }
                    prevFav = isFav
                }
                val chipShape = RoundedCornerShape(14.dp)
                val bg by animateColorAsState(
                    targetValue = when {
                        isFav && isExpressive -> colorScheme.primaryContainer
                        isFav -> primaryAccent.copy(alpha = 0.22f)
                        isExpressive -> colorScheme.surfaceContainerLow
                        else -> GlassCardFill
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(160),
                    label = "onboarding_line_bg_$code",
                )
                val border by animateColorAsState(
                    targetValue = when {
                        isFav && isExpressive -> colorScheme.primary
                        isFav -> primaryAccent.copy(alpha = 0.82f)
                        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.45f)
                        else -> GlassCardBorder
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(160),
                    label = "onboarding_line_border_$code",
                )

                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 58.dp, minHeight = 48.dp)
                        .graphicsLayer {
                            scaleX = chipScale.value
                            scaleY = chipScale.value
                        }
                        .semantics(mergeDescendants = true) {
                            role = Role.Checkbox
                            selected = isFav
                        }
                        .glassInteractive(interaction, enableHoverScale = false, hapticKind = null) {
                            haptics.playLineStamp(added = !isFav)
                            onToggleFavoriteLine(code)
                        }
                        .background(bg, chipShape)
                        .border(if (isFav) 1.5.dp else 1.dp, border, chipShape)
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .testTag("onboarding_line_chip_$code"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Rounded.Star else ToBusIcons.vehicleForLine(code),
                        contentDescription = null,
                        tint = when {
                            isFav && isExpressive -> colorScheme.onPrimaryContainer
                            isFav -> primaryAccent
                            else -> TextSubtitle
                        },
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = code,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                        ),
                        color = if (isFav && isExpressive) colorScheme.onPrimaryContainer else TextPrimary,
                    )
                    if (activeBuses > 0 && !isFav) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(liveEmerald, CircleShape),
                        )
                    }
                }
            }
        }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// STEP 5: OBLITERATRICE — CONTROLLER + MODULAR VALIDATOR HOUSING & SPARKS
// ═══════════════════════════════════════════════════════════════════════════

@Stable
internal class OnboardingValidatorController(
    val isActive: Boolean,
    val isValidated: Boolean,
    val maxTravelPx: Float,
    val maxDownStretchPx: Float,
    val slideOffsetState: androidx.compose.runtime.MutableFloatState,
    val housingRecoilY: Animatable<Float, *>,
    val housingShakeX: Animatable<Float, *>,
    val housingTiltDeg: Animatable<Float, *>,
    val housingScale: Animatable<Float, *>,
    val burstProgress: Animatable<Float, *>,
    val smokeBurstProgress: Animatable<Float, *>,
    val showStampState: androidx.compose.runtime.State<Boolean>,
    val validationTriggeredState: androidx.compose.runtime.State<Boolean>,
    val abuseCountState: androidx.compose.runtime.State<Int>,
    val isBrokenState: androidx.compose.runtime.State<Boolean>,
    val slotAnchorInRootState: androidx.compose.runtime.MutableState<androidx.compose.ui.geometry.Rect?>,
    val onHousingPoke: () -> Unit,
    val dragModifier: Modifier,
) {
    val showStamp: Boolean get() = showStampState.value
    val validationTriggered: Boolean get() = validationTriggeredState.value
    val slideOffsetPx: Float get() = slideOffsetState.floatValue
    val progress: Float get() = ((-slideOffsetState.floatValue) / maxTravelPx).coerceIn(0f, 1f)
    val resistanceTension: Float get() = (slideOffsetState.floatValue / maxDownStretchPx).coerceIn(0f, 1f)
    val isArmed: Boolean get() = progress >= 0.55f && !validationTriggered && !isValidated
    val abuseCount: Int get() = abuseCountState.value
    val isBroken: Boolean get() = isBrokenState.value
    val isStressed: Boolean get() = !isBroken && abuseCount >= VALIDATOR_STRESS_WARN_THRESHOLD
    val slotAnchorInRoot: androidx.compose.ui.geometry.Rect? get() = slotAnchorInRootState.value
}

@Composable
internal fun rememberOnboardingValidatorController(
    isActive: Boolean,
    isValidated: Boolean,
    isReducedMotion: Boolean,
    haptics: OnboardingHaptics,
    onValidated: () -> Unit,
): OnboardingValidatorController {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val maxTravelPx = with(density) { 124.dp.toPx() }
    val maxDownStretchPx = with(density) { 38.dp.toPx() }
    val armThreshold = 0.55f
    // Direct draw-phase float state: zero coroutine allocations per touch event at 120Hz
    val slideOffsetState = remember { mutableFloatStateOf(0f) }
    val slideJobHolder = remember { object { var job: Job? = null } }
    val housingRecoilY = remember { Animatable(0f) }
    val housingShakeX = remember { Animatable(0f) }
    val housingTiltDeg = remember { Animatable(0f) }
    val housingScale = remember { Animatable(1f) }
    val burstProgress = remember { Animatable(0f) }
    val smokeBurstProgress = remember { Animatable(0f) }
    var lastDetentIndex by remember { mutableIntStateOf(-1) }
    var lastResistanceBucket by remember { mutableIntStateOf(0) }
    var rawDownPullPx by remember { mutableFloatStateOf(0f) }
    var dragPeakProgress by remember { mutableFloatStateOf(0f) }
    var thresholdLocked by remember { mutableStateOf(false) }
    val validationTriggered = remember { mutableStateOf(isValidated) }
    val showStamp = rememberSaveable { mutableStateOf(false) }
    val abuseCount = rememberSaveable { mutableIntStateOf(0) }
    val isBroken = rememberSaveable { mutableStateOf(false) }
    val slotAnchorInRoot = remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }

    LaunchedEffect(isActive, isValidated) {
        if (!isActive && !isValidated) {
            validationTriggered.value = false
        }
    }

    fun triggerScaredShudder(tension: Float) {
        if (isReducedMotion) return
        val strength = tension.coerceIn(0.2f, 1f)
        val restingTilt = if (isBroken.value) -3.8f else 0f
        scope.launch {
            val amp = 3.5f + strength * 6.5f
            val xSeq = floatArrayOf(amp, -amp * 0.85f, amp * 0.6f, -amp * 0.35f, 0f)
            xSeq.forEach { housingShakeX.animateTo(it, tween(34, easing = LinearEasing)) }
        }
        scope.launch {
            val tiltKick = (if (isBroken.value) -1f else 1f) * (1.2f + strength * 2.4f)
            housingTiltDeg.animateTo(restingTilt + tiltKick, tween(45, easing = FastOutSlowInEasing))
            housingTiltDeg.animateTo(
                targetValue = restingTilt,
                animationSpec = spring(dampingRatio = 0.42f, stiffness = 420f),
            )
        }
    }

    fun triggerSmokeBurst(durationMillis: Int = 1_250) {
        if (isReducedMotion) return
        scope.launch {
            smokeBurstProgress.snapTo(0.01f)
            smokeBurstProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing),
            )
            smokeBurstProgress.snapTo(0f)
        }
    }

    fun triggerBreakdownTheatrics() {
        haptics.playValidatorBreakdown()
        triggerSmokeBurst(durationMillis = 1_350)
        if (!isReducedMotion) {
            scope.launch {
                // Violent chaotic mechanical shake before settling crooked like a loose screw
                val xKeyframes = floatArrayOf(14f, -15f, 12f, -11f, 8f, -6f, 4f, -2f, 0f)
                xKeyframes.forEach { target ->
                    housingShakeX.animateTo(target, tween(durationMillis = 38, easing = LinearEasing))
                }
            }
            scope.launch {
                housingRecoilY.snapTo(18f)
                housingRecoilY.animateTo(-7f, tween(durationMillis = 65, easing = FastOutSlowInEasing))
                housingRecoilY.animateTo(11f, tween(durationMillis = 65, easing = FastOutSlowInEasing))
                housingRecoilY.animateTo(
                    targetValue = 4.5f,
                    animationSpec = spring(dampingRatio = 0.36f, stiffness = 340f),
                )
            }
            scope.launch {
                housingTiltDeg.snapTo(6.5f)
                housingTiltDeg.animateTo(-7.8f, tween(durationMillis = 70, easing = FastOutSlowInEasing))
                housingTiltDeg.animateTo(3.2f, tween(durationMillis = 70, easing = FastOutSlowInEasing))
                housingTiltDeg.animateTo(
                    targetValue = -3.8f,
                    animationSpec = spring(dampingRatio = 0.34f, stiffness = 260f),
                )
            }
            scope.launch {
                housingScale.snapTo(1.075f)
                housingScale.animateTo(0.95f, tween(durationMillis = 80, easing = FastOutSlowInEasing))
                housingScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.42f, stiffness = 380f),
                )
            }
        } else {
            scope.launch {
                housingTiltDeg.snapTo(-3.8f)
                housingRecoilY.snapTo(4.5f)
            }
        }
    }

    fun registerAbuse(delta: Int = 1, playPokeHaptic: Boolean = false) {
        if (validationTriggered.value || isValidated) return
        val (nextAbuse, justBroke) = computeValidatorStressStep(abuseCount.intValue, delta)
        abuseCount.intValue = nextAbuse
        if (justBroke) {
            isBroken.value = true
            triggerBreakdownTheatrics()
        } else if (isBroken.value) {
            // Extra poking after breakage still rattles it with a cheeky puff of smoke!
            haptics.playValidatorPoke(1f)
            triggerSmokeBurst(durationMillis = 820)
            if (!isReducedMotion) {
                scope.launch {
                    val xSeq = floatArrayOf(8f, -7f, 4f, 0f)
                    xSeq.forEach { housingShakeX.animateTo(it, tween(36, easing = LinearEasing)) }
                }
                scope.launch {
                    housingTiltDeg.snapTo(-6.2f)
                    housingTiltDeg.animateTo(-3.8f, spring(dampingRatio = 0.36f, stiffness = 320f))
                }
            }
        } else {
            val stressRatio = (nextAbuse.toFloat() / VALIDATOR_ABUSE_BREAK_THRESHOLD.toFloat()).coerceIn(0f, 1f)
            if (playPokeHaptic) {
                haptics.playValidatorPoke(stressRatio)
            }
            if (!isReducedMotion) {
                val kick = 3.5f + stressRatio * 6.5f
                scope.launch {
                    housingShakeX.snapTo(if (nextAbuse % 2 == 0) -kick else kick)
                    housingShakeX.animateTo(0f, spring(dampingRatio = 0.34f, stiffness = 560f))
                }
                scope.launch {
                    housingTiltDeg.snapTo(if (nextAbuse % 2 == 0) -1.4f - stressRatio * 2.1f else 1.4f + stressRatio * 2.1f)
                    housingTiltDeg.animateTo(0f, spring(dampingRatio = 0.38f, stiffness = 460f))
                }
                scope.launch {
                    housingRecoilY.snapTo(4f + stressRatio * 4f)
                    housingRecoilY.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 520f))
                }
            }
        }
    }

    fun animateSlideTo(target: Float, spec: androidx.compose.animation.core.AnimationSpec<Float>, onDone: (suspend () -> Unit)? = null) {
        slideJobHolder.job?.cancel()
        slideJobHolder.job = scope.launch {
            if (isReducedMotion) {
                slideOffsetState.floatValue = target
            } else {
                animate(
                    initialValue = slideOffsetState.floatValue,
                    targetValue = target,
                    animationSpec = spec,
                ) { value, _ ->
                    slideOffsetState.floatValue = value
                }
            }
            onDone?.invoke()
        }
    }

    val isArmed by remember(isActive, isValidated, maxTravelPx) {
        derivedStateOf {
            val p = ((-slideOffsetState.floatValue) / maxTravelPx).coerceIn(0f, 1f)
            isActive && p >= armThreshold && !validationTriggered.value && !isValidated
        }
    }

    // Reset offset cleanly when navigating away from validator before stamping
    LaunchedEffect(isActive, isValidated) {
        if (!isActive && !isValidated) {
            rawDownPullPx = 0f
            dragPeakProgress = 0f
            lastResistanceBucket = 0
            lastDetentIndex = -1
            thresholdLocked = false
            animateSlideTo(
                target = 0f,
                spec = if (isReducedMotion) snap() else spring(dampingRatio = 0.74f, stiffness = 320f),
            )
        }
    }

    // Subtle armed magnetic heartbeat while holding the ticket inside the armed stamp zone
    LaunchedEffect(isArmed, isReducedMotion) {
        if (isArmed && !isReducedMotion) {
            delay(240L)
            while (true) {
                haptics.playArmedHeartbeat()
                delay(270L)
            }
        }
    }

    fun fireStampImpactTheatrics() {
        val ruined = isBroken.value
        if (ruined) {
            haptics.playBrokenValidatorStamp()
            triggerSmokeBurst(durationMillis = 1_100)
        } else {
            haptics.playValidatorStamp()
        }
        showStamp.value = true
        if (!isReducedMotion) {
            val restingY = if (ruined) 4.5f else 0f
            val restingTilt = if (ruined) -3.8f else 0f
            scope.launch {
                housingRecoilY.snapTo(if (ruined) 19f else 13f)
                housingRecoilY.animateTo(
                    targetValue = restingY,
                    animationSpec = spring(dampingRatio = if (ruined) 0.34f else 0.42f, stiffness = 520f),
                )
            }
            if (ruined) {
                scope.launch {
                    val seq = floatArrayOf(10f, -9f, 5f, 0f)
                    seq.forEach { housingShakeX.animateTo(it, tween(34, easing = LinearEasing)) }
                }
                scope.launch {
                    housingTiltDeg.snapTo(-8.5f)
                    housingTiltDeg.animateTo(
                        targetValue = restingTilt,
                        animationSpec = spring(dampingRatio = 0.34f, stiffness = 360f),
                    )
                }
            }
            scope.launch {
                housingScale.snapTo(if (ruined) 1.06f else 1.045f)
                housingScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.46f, stiffness = 480f),
                )
            }
            if (!ruined) {
                scope.launch {
                    burstProgress.snapTo(0.01f)
                    burstProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 760, easing = FastOutSlowInEasing),
                    )
                }
            }
        }
    }

    // When triggered programmatically (e.g. via the 1-tap accessible button), animate the ticket sliding in & stamping!
    LaunchedEffect(isValidated) {
        if (isValidated && !validationTriggered.value) {
            validationTriggered.value = true
            slideJobHolder.job?.cancel()
            if (isReducedMotion) {
                if (isBroken.value) {
                    haptics.playBrokenValidatorStamp()
                } else {
                    haptics.playValidatorStamp()
                }
                showStamp.value = true
                slideOffsetState.floatValue = -maxTravelPx * 0.28f
            } else {
                animate(
                    initialValue = slideOffsetState.floatValue,
                    targetValue = -maxTravelPx * 0.96f,
                    animationSpec = tween(durationMillis = 230, easing = FastOutSlowInEasing),
                ) { v, _ -> slideOffsetState.floatValue = v }
                fireStampImpactTheatrics()
                delay(150L)
                animate(
                    initialValue = slideOffsetState.floatValue,
                    targetValue = -maxTravelPx * 0.20f,
                    animationSpec = spring(dampingRatio = 0.56f, stiffness = 340f),
                ) { v, _ -> slideOffsetState.floatValue = v }
            }
        }
    }

    val dragModifier = if (isActive && !isValidated && !validationTriggered.value) {
        Modifier.pointerInput(isActive, isValidated, validationTriggered.value) {
            val velocityTracker = VelocityTracker()
            detectVerticalDragGestures(
                onDragStart = {
                    slideJobHolder.job?.cancel()
                    velocityTracker.resetTracking()
                    lastDetentIndex = -1
                    lastResistanceBucket = 0
                    rawDownPullPx = 0f
                    dragPeakProgress = 0f
                    thresholdLocked = false
                    haptics.playTicketPickup()
                },
                onVerticalDrag = { change, dragAmount ->
                    if (validationTriggered.value) return@detectVerticalDragGestures
                    change.consume()
                    val currentVal = slideOffsetState.floatValue
                    val next: Float
                    if (rawDownPullPx > 0f || (currentVal >= 0f && dragAmount > 0f)) {
                        val updatedRaw = rawDownPullPx + dragAmount
                        if (updatedRaw <= 0f) {
                            rawDownPullPx = 0f
                            lastResistanceBucket = 0
                            next = updatedRaw.coerceIn(-maxTravelPx, 0f)
                        } else {
                            rawDownPullPx = updatedRaw.coerceAtMost(maxDownStretchPx * 4.5f)
                            next = maxDownStretchPx * (1f - exp(-rawDownPullPx / (maxDownStretchPx * 1.45f)))
                            val tension = (next / maxDownStretchPx).coerceIn(0f, 1f)
                            val resBucket = (tension * 6.5f).toInt()
                            if (resBucket > lastResistanceBucket && tension > 0.14f) {
                                lastResistanceBucket = resBucket
                                haptics.playResistanceCreak(tension)
                            } else if (resBucket < lastResistanceBucket) {
                                lastResistanceBucket = resBucket
                            }
                        }
                    } else {
                        next = (currentVal + dragAmount).coerceIn(-maxTravelPx, 0f)
                    }
                    slideOffsetState.floatValue = next
                    velocityTracker.addPosition(
                        change.uptimeMillis,
                        Offset(0f, next),
                    )

                    val nextProgress = ((-next) / maxTravelPx).coerceIn(0f, 1f)
                    if (nextProgress > dragPeakProgress) {
                        dragPeakProgress = nextProgress
                    } else if (dragPeakProgress >= 0.30f && nextProgress <= 0.10f) {
                        // Sawing the ticket aggressively in and out of the slot counts as abuse!
                        dragPeakProgress = 0f
                        registerAbuse(delta = 1, playPokeHaptic = true)
                    }
                    val detentBucket = (nextProgress * 12f).toInt()
                    if (detentBucket != lastDetentIndex && nextProgress > 0.06f) {
                        if (detentBucket > lastDetentIndex) {
                            haptics.playSlideDetent(nextProgress)
                        }
                        lastDetentIndex = detentBucket
                    }
                    if (nextProgress >= armThreshold && !thresholdLocked) {
                        thresholdLocked = true
                        haptics.playThresholdLock()
                    } else if (nextProgress < armThreshold - 0.10f && thresholdLocked) {
                        thresholdLocked = false
                    }
                },
                onDragEnd = {
                    if (validationTriggered.value) return@detectVerticalDragGestures
                    val currentOffset = slideOffsetState.floatValue
                    val currentProgress = ((-currentOffset) / maxTravelPx).coerceIn(0f, 1f)
                    val vy = velocityTracker.calculateVelocity().y
                    val isUpwardFlick = vy < -with(density) { 650.dp.toPx() } && currentProgress >= 0.28f
                    rawDownPullPx = 0f
                    lastResistanceBucket = 0
                    if (currentProgress >= armThreshold || isUpwardFlick) {
                        validationTriggered.value = true
                        slideJobHolder.job?.cancel()
                        slideJobHolder.job = scope.launch {
                            if (isReducedMotion) {
                                slideOffsetState.floatValue = -maxTravelPx * 0.96f
                            } else {
                                animate(
                                    initialValue = currentOffset,
                                    targetValue = -maxTravelPx * 0.96f,
                                    animationSpec = tween(95, easing = FastOutSlowInEasing),
                                ) { v, _ -> slideOffsetState.floatValue = v }
                            }
                            fireStampImpactTheatrics()
                            onValidated()
                            delay(150L)
                            if (isReducedMotion) {
                                slideOffsetState.floatValue = -maxTravelPx * 0.20f
                            } else {
                                animate(
                                    initialValue = slideOffsetState.floatValue,
                                    targetValue = -maxTravelPx * 0.20f,
                                    animationSpec = spring(dampingRatio = 0.56f, stiffness = 340f),
                                ) { v, _ -> slideOffsetState.floatValue = v }
                            }
                        }
                    } else if (currentOffset > 4f) {
                        // Pulling down away from the slot only scares the validator (shudders nervously) without breaking it
                        val tension = (currentOffset / maxDownStretchPx).coerceIn(0f, 1f)
                        thresholdLocked = false
                        dragPeakProgress = 0f
                        triggerScaredShudder(tension)
                        haptics.playRubberSnapBack(tension)
                        animateSlideTo(
                            target = 0f,
                            spec = if (isReducedMotion) snap() else spring(dampingRatio = 0.38f, stiffness = 420f),
                        )
                    } else {
                        thresholdLocked = false
                        dragPeakProgress = 0f
                        if (currentProgress > 0.12f) {
                            val prevBroken = isBroken.value
                            registerAbuse(delta = 1, playPokeHaptic = false)
                            if (prevBroken || !isBroken.value) {
                                haptics.playSnapBack()
                            }
                        } else if (currentProgress > 0.10f) {
                            haptics.playSnapBack()
                        }
                        animateSlideTo(
                            target = 0f,
                            spec = if (isReducedMotion) snap() else spring(dampingRatio = 0.54f, stiffness = 380f),
                        )
                    }
                },
                onDragCancel = {
                    if (validationTriggered.value) return@detectVerticalDragGestures
                    val wasDown = slideOffsetState.floatValue > 4f
                    rawDownPullPx = 0f
                    dragPeakProgress = 0f
                    lastResistanceBucket = 0
                    thresholdLocked = false
                    animateSlideTo(
                        target = 0f,
                        spec = if (isReducedMotion) {
                            snap()
                        } else {
                            spring(
                                dampingRatio = if (wasDown) 0.40f else 0.58f,
                                stiffness = 400f,
                            )
                        },
                    )
                },
            )
        }
    } else {
        Modifier
    }

    return remember(
        isActive,
        isValidated,
        isReducedMotion,
        haptics,
        maxTravelPx,
        maxDownStretchPx,
        dragModifier,
    ) {
        OnboardingValidatorController(
            isActive = isActive,
            isValidated = isValidated,
            maxTravelPx = maxTravelPx,
            maxDownStretchPx = maxDownStretchPx,
            slideOffsetState = slideOffsetState,
            housingRecoilY = housingRecoilY,
            housingShakeX = housingShakeX,
            housingTiltDeg = housingTiltDeg,
            housingScale = housingScale,
            burstProgress = burstProgress,
            smokeBurstProgress = smokeBurstProgress,
            showStampState = showStamp,
            validationTriggeredState = validationTriggered,
            abuseCountState = abuseCount,
            isBrokenState = isBroken,
            slotAnchorInRootState = slotAnchorInRoot,
            onHousingPoke = { registerAbuse(delta = 1, playPokeHaptic = true) },
            dragModifier = dragModifier,
        )
    }
}

@Composable
internal fun OnboardingValidatorSlotBackplate(
    controller: OnboardingValidatorController,
    @Suppress("UNUSED_PARAMETER") isReducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald

    // Deep recessed cavity rendered behind the ticket (zIndex 0f) using drawBehind so dragging
    // updates the LED pocket glow smoothly at 60/120fps without triggering recomposition.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
            .drawBehind {
                val progress = controller.progress
                val done = controller.isValidated || controller.validationTriggered
                val ledColor = when {
                    controller.isBroken -> ValidatorBreakdownPalette.FaultCrimson
                    controller.isStressed && !done -> ValidatorBreakdownPalette.WarnAmber
                    done || progress >= 0.55f -> liveEmerald
                    progress > 0.08f -> lerp(primaryAccent, liveEmerald, ((progress - 0.08f) / 0.47f).coerceIn(0f, 1f))
                    else -> primaryAccent.copy(alpha = 0.78f)
                }
                drawRect(Color(0xFF04060B))
                val throatGlowH = 12.dp.toPx().coerceAtMost(size.height)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            ledColor.copy(alpha = (0.24f + progress * 0.34f).coerceIn(0.24f, 0.65f)),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = throatGlowH,
                    ),
                    size = androidx.compose.ui.geometry.Size(size.width, throatGlowH),
                )
                val borderW = 1.dp.toPx()
                val cornerR = 12.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            ledColor.copy(alpha = (0.28f + progress * 0.48f).coerceIn(0.28f, 0.85f)),
                        ),
                    ),
                    cornerRadius = CornerRadius(cornerR, cornerR),
                    style = Stroke(width = borderW),
                )
            },
    )
}

@Composable
internal fun OnboardingValidatorHousingBlock(
    controller: OnboardingValidatorController,
    isReducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onUpperCasingHeightChanged: (Int) -> Unit = {},
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val density = LocalDensity.current

    val validationTriggered = controller.validationTriggered
    val isValidated = controller.isValidated
    val isBroken = controller.isBroken
    val isStressed = controller.isStressed

    val isTremorActive by remember(controller) {
        derivedStateOf {
            !controller.validationTriggered && !controller.isValidated &&
                (controller.progress > 0.20f || controller.isStressed || controller.resistanceTension > 0.14f)
        }
    }
    val tensionJitterState: State<Float> = if (!isReducedMotion && isTremorActive) {
        val infinite = rememberInfiniteTransition(label = "validator_housing")
        infinite.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 46, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "validator_tension_jitter",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    // Subtle sputtering flicker for broken/faulty LED and laser bar
    val faultFlickerState: State<Float> = if (!isReducedMotion && isBroken) {
        val infinite = rememberInfiniteTransition(label = "validator_fault_flicker")
        infinite.animateFloat(
            initialValue = 0.22f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 190, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "validator_flicker_alpha",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    val pillStage by remember(controller) {
        derivedStateOf {
            val p = controller.progress
            val t = controller.resistanceTension
            val done = controller.isValidated || controller.validationTriggered
            when {
                controller.isBroken && done -> 5
                controller.isBroken -> 4
                done -> 3
                p >= 0.55f -> 2
                p >= 0.10f -> 1
                t >= 0.22f -> -1
                controller.isStressed -> -2
                else -> 0
            }
        }
    }
    val chargeBucketPct by remember(controller) {
        derivedStateOf {
            val p = controller.progress
            (((p / 0.55f) * 20f).roundToInt() * 5).coerceIn(5, 95)
        }
    }

    val housingBg = when {
        !isExpressive -> Color(0xFF141B2B)
        isDarkSurface -> colorScheme.surfaceContainerHigh
        else -> colorScheme.surfaceContainerHighest
    }
    val baseExpressiveBorder = colorScheme.outlineVariant.copy(alpha = 0.70f)
    val baseGlassBorder = Color.White.copy(alpha = 0.18f)

    fun resolveLedColor(p: Float, done: Boolean): Color = when {
        controller.isBroken -> ValidatorBreakdownPalette.FaultCrimson
        controller.isStressed && !done -> ValidatorBreakdownPalette.WarnAmber
        done || p >= 0.55f -> liveEmerald
        p > 0.08f -> lerp(primaryAccent, liveEmerald, ((p - 0.08f) / 0.47f).coerceIn(0f, 1f))
        else -> primaryAccent.copy(alpha = 0.78f)
    }

    fun resolveHousingBorderColor(p: Float, done: Boolean, led: Color): Color = when {
        controller.isBroken -> ValidatorBreakdownPalette.FaultCrimson.copy(alpha = 0.88f)
        controller.isStressed && !done -> ValidatorBreakdownPalette.WarnAmber.copy(alpha = 0.82f)
        done -> liveEmerald.copy(alpha = 0.92f)
        p >= 0.55f -> liveEmerald.copy(alpha = 0.88f)
        p > 0.08f -> led.copy(alpha = 0.45f + p * 0.48f)
        isExpressive -> baseExpressiveBorder
        else -> baseGlassBorder
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = controller.progress
                val done = controller.validationTriggered || controller.isValidated
                val chargeTremorFactor = if (!done && !isReducedMotion) {
                    val base = ((p - 0.22f) / 0.36f).coerceIn(0f, 1f)
                    val scaredFactor = ((controller.resistanceTension - 0.14f) / 0.86f).coerceIn(0f, 1f) * 1.15f
                    maxOf(base, scaredFactor, if (controller.isStressed) 0.45f else 0f)
                } else {
                    0f
                }
                val jitterPx = (tensionJitterState.value * 2.6f * chargeTremorFactor).dp.toPx()
                val magneticSwell = if (!done && !isReducedMotion) {
                    1f + p * 0.022f
                } else {
                    1f
                }
                translationX = jitterPx + controller.housingShakeX.value.dp.toPx()
                translationY = controller.housingRecoilY.value.dp.toPx()
                rotationZ = controller.housingTiltDeg.value
                scaleX = controller.housingScale.value * magneticSwell
                scaleY = controller.housingScale.value * magneticSwell
            }
            .pointerInput(controller.isActive, controller.isValidated, controller.validationTriggered) {
                if (controller.isActive && !controller.isValidated && !controller.validationTriggered) {
                    detectTapGestures(onTap = { controller.onHousingPoke() })
                }
            },
    ) {
        val upperShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
        // Upper front validator casing (zIndex 3f) — dynamically measured so slot backplate & card clip line align at any fontScale
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onUpperCasingHeightChanged(it.height) }
                .onGloballyPositioned { coords ->
                    controller.slotAnchorInRootState.value = coords.boundsInRoot()
                }
                .clip(upperShape)
                .background(housingBg)
                .drawWithCache {
                    val topR = 24.dp.toPx()
                    val botR = 4.dp.toPx()
                    val baseStrokeW = 1.35.dp.toPx()
                    val half = baseStrokeW * 0.5f
                    val borderPath = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = half,
                                top = half,
                                right = size.width - half,
                                bottom = size.height - half,
                                topLeftCornerRadius = CornerRadius(topR, topR),
                                topRightCornerRadius = CornerRadius(topR, topR),
                                bottomRightCornerRadius = CornerRadius(botR, botR),
                                bottomLeftCornerRadius = CornerRadius(botR, botR),
                            ),
                        )
                    }
                    val activeStroke = Stroke(width = 1.6.dp.toPx())
                    val restingStroke = Stroke(width = baseStrokeW)
                    val borderBrush = Brush.verticalGradient(
                        colors = listOf(Color.White, Color.White.copy(alpha = 0.35f)),
                    )
                    val crackScorchCache = buildValidatorCrackScorchCache(
                        w = size.width,
                        h = size.height,
                        isDarkSurface = isDarkSurface,
                        isExpressive = isExpressive,
                        shadowStrokePx = 2.0.dp.toPx(),
                        fineStrokePx = 1.1.dp.toPx(),
                    )
                    onDrawWithContent {
                        drawContent()
                        if (controller.isBroken) {
                            drawValidatorCrackAndScorch(crackScorchCache)
                        }
                        val p = controller.progress
                        val done = controller.validationTriggered || controller.isValidated
                        val led = resolveLedColor(p, done)
                        val borderCol = resolveHousingBorderColor(p, done, led)
                        drawPath(
                            path = borderPath,
                            brush = borderBrush,
                            style = if (done || p >= 0.55f || controller.isBroken) activeStroke else restingStroke,
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                color = borderCol,
                                blendMode = androidx.compose.ui.graphics.BlendMode.Modulate,
                            ),
                        )
                    }
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 7.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(15.dp)
                                .drawBehind {
                                    val p = controller.progress
                                    val done = controller.validationTriggered || controller.isValidated
                                    val led = resolveLedColor(p, done)
                                    val flicker = if (controller.isBroken) faultFlickerState.value else 1f
                                    val haloRadius = (12f + p * 3f).dp.toPx() * 0.5f
                                    val innerRadius = (haloRadius - 2.dp.toPx()).coerceAtLeast(2.dp.toPx())
                                    drawCircle(
                                        color = led.copy(alpha = ((0.26f + p * 0.34f) * flicker).coerceIn(0f, 1f)),
                                        radius = haloRadius,
                                    )
                                    drawCircle(
                                        color = led.copy(alpha = flicker.coerceIn(0.25f, 1f)),
                                        radius = innerRadius,
                                    )
                                },
                        )
                        Text(
                            text = if (isBroken) {
                                tr("OBLIT3R@TRICE", "V@L1DAT0R")
                            } else {
                                tr("OBLITERATRICE", "VALIDATOR")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp,
                            ),
                            color = if (isBroken) {
                                if (isExpressive && !isDarkSurface) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
                            } else {
                                TextSubtitle
                            },
                        )
                    }

                    AnimatedContent(
                        targetState = pillStage,
                        transitionSpec = { fadeIn(tween(130)) togetherWith fadeOut(tween(90)) },
                        label = "validator_status_pill",
                    ) { stage ->
                        val activeColor = when (stage) {
                            5, 4 -> if (isExpressive && !isDarkSurface) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
                            3, 2 -> liveEmerald
                            1 -> lerp(primaryAccent, liveEmerald, (chargeBucketPct / 100f).coerceIn(0f, 1f))
                            -1, -2 -> if (isExpressive && !isDarkSurface) Color(0xFF9A5B00) else ValidatorBreakdownPalette.WarnAmber
                            else -> primaryAccent
                        }
                        Box(
                            modifier = Modifier
                                .background(
                                    color = activeColor.copy(alpha = if (stage >= 2) 0.24f else 0.16f),
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = when (stage) {
                                    5 -> tr("BUON VIAGGIO?", "GOOD RIDE?")
                                    4 -> tr("GUASTA! X_X", "BROKEN! X_X")
                                    3 -> tr("BUON VIAGGIO", "HAVE A GOOD RIDE")
                                    2 -> tr("RILASCIA ORA!", "RELEASE NOW!")
                                    1 -> tr("CARICA $chargeBucketPct%", "CHARGING $chargeBucketPct%")
                                    -2 -> tr("EHI! CALMA!", "EASY THERE!")
                                    -1 -> tr("VERSO L'ALTO ↑", "SLIDE UP ↑")
                                    else -> tr("IN ATTESA", "READY")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = activeColor,
                            )
                        }
                    }
                }

                // Glowing upper scanner laser beam drawn in Canvas/drawBehind so drag updates smoothly without recomposing
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .drawWithCache {
                            val beamBrush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.85f),
                                    Color.White,
                                    Color.White.copy(alpha = 0.85f),
                                    Color.Transparent,
                                ),
                                startX = 0f,
                                endX = size.width.coerceAtLeast(1f),
                            )
                            onDrawBehind {
                                val p = controller.progress
                                val done = controller.validationTriggered || controller.isValidated
                                val led = resolveLedColor(p, done)
                                val beamH = (2.5f + p * 2f).dp.toPx().coerceAtMost(size.height)
                                val top = (size.height - beamH) * 0.5f
                                val cornerR = beamH * 0.5f
                                if (controller.isBroken) {
                                    // Broken sputtering short-circuit segments instead of a smooth solid laser
                                    val flicker = faultFlickerState.value
                                    val segs = arrayOf(0.06f to 0.22f, 0.34f to 0.14f, 0.58f to 0.28f)
                                    segs.forEachIndexed { idx, (startF, lenF) ->
                                        val segAlpha = if (idx == 1) (1.2f - flicker).coerceIn(0.15f, 0.9f) else flicker
                                        drawRoundRect(
                                            color = led.copy(alpha = segAlpha * 0.85f),
                                            topLeft = Offset(size.width * startF, top),
                                            size = androidx.compose.ui.geometry.Size(size.width * lenF, beamH),
                                            cornerRadius = CornerRadius(cornerR, cornerR),
                                        )
                                    }
                                } else {
                                    val fraction = if (done) 1f else (0.22f + p * 0.78f).coerceIn(0.22f, 1f)
                                    val beamW = size.width * fraction
                                    val left = (size.width - beamW) * 0.5f
                                    withTransform({
                                        translate(left = left, top = top)
                                        scale(scaleX = fraction, scaleY = 1f, pivot = Offset.Zero)
                                    }) {
                                        drawRoundRect(
                                            brush = beamBrush,
                                            topLeft = Offset.Zero,
                                            size = androidx.compose.ui.geometry.Size(size.width, beamH),
                                            cornerRadius = CornerRadius(cornerR, cornerR),
                                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                                color = lerp(led, Color.White, p * 0.25f),
                                                blendMode = androidx.compose.ui.graphics.BlendMode.Modulate,
                                            ),
                                        )
                                    }
                                }
                            }
                        },
                )
            }
        }

        // Sleek chamfered slot lips (subtle architectural recess, zero hanging U-tabs)
        val slotLipFill = if (isExpressive) {
            colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
        } else {
            Color(0xCC0D1320)
        }
        val slotLipBrush = Brush.verticalGradient(
            colors = listOf(
                slotLipFill,
                slotLipFill.copy(alpha = 0f),
            ),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .fillMaxHeight()
                    .background(
                        brush = slotLipBrush,
                        shape = RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 3.dp),
                    ),
            )
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .fillMaxHeight()
                    .background(
                        brush = slotLipBrush,
                        shape = RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 6.dp),
                    ),
            )
        }
    }
}

@Composable
internal fun OnboardingValidatorDragHint(
    controller: OnboardingValidatorController,
    isReducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val showHint by remember(controller) {
        derivedStateOf {
            !controller.isValidated && !controller.validationTriggered && controller.progress < 0.38f
        }
    }
    val chevronBobState: State<Float> = if (!isReducedMotion && showHint) {
        val infinite = rememberInfiniteTransition(label = "validator_chevrons")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = -6f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 780, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "validator_chevron_bob",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    if (showHint) {
        Row(
            modifier = modifier.graphicsLayer {
                alpha = (1f - controller.progress * 2.6f).coerceIn(0f, 1f)
                val tension = controller.resistanceTension
                translationY = if (isReducedMotion) {
                    0f
                } else {
                    chevronBobState.value + tension * 5f
                }
                val hintScale = 1f + tension * 0.05f
                scaleX = hintScale
                scaleY = hintScale
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val isLightExpressiveHint = ToBusThemeTokens.isExpressive && !ToBusThemeTokens.isDarkSurface
            val hintColor = when {
                controller.isBroken -> if (isLightExpressiveHint) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
                controller.isStressed -> if (isLightExpressiveHint) Color(0xFF9A5B00) else ValidatorBreakdownPalette.WarnAmber
                else -> primaryAccent
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = null,
                tint = hintColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = when {
                    controller.isBroken -> tr(
                        "Ops, l'hai rotta! Trascina piano, timbra lo stesso",
                        "Oops, you broke it! Slide gently, it still stamps",
                    )
                    controller.isStressed -> tr(
                        "Attento, così la rompi… trascinalo su!",
                        "Careful, you'll break it… slide it up!",
                    )
                    else -> tr("Trascina il biglietto nella fessura", "Slide ticket up into the slot")
                },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = hintColor,
                textAlign = TextAlign.Center,
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = null,
                tint = hintColor,
                modifier = Modifier.size(18.dp),
            )
        }
    } else {
        Spacer(modifier = Modifier.height(18.dp))
    }
}

@Composable
internal fun OnboardingValidatorSparksOverlay(
    controller: OnboardingValidatorController,
    isReducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val neutralSpark = if (ToBusThemeTokens.isExpressive && !ToBusThemeTokens.isDarkSurface) {
        primaryAccent.copy(alpha = 0.85f)
    } else {
        Color.White
    }

    val showSparks by remember(controller, isReducedMotion) {
        derivedStateOf {
            !isReducedMotion && controller.burstProgress.value in 0.005f..0.995f
        }
    }
    if (showSparks) {
        Canvas(
            modifier = modifier
                .fillMaxWidth()
                .height(220.dp),
        ) {
            val p = controller.burstProgress.value
            val alpha = (1f - p).coerceIn(0f, 1f)
            val origin = Offset(size.width * 0.5f, 48.dp.toPx())
            val sparkCount = 18
            for (i in 0 until sparkCount) {
                val frac = i.toFloat() / (sparkCount - 1).toFloat()
                val angleDeg = -30f + frac * 240f
                val rad = (angleDeg * PI / 180.0).toFloat()
                val speed = if (i % 3 == 0) 1.18f else if (i % 2 == 0) 0.92f else 0.72f
                val dist = (18.dp.toPx() + size.width * 0.44f * p * speed)
                val gravityY = p * p * 34.dp.toPx()
                val tip = Offset(
                    x = origin.x + cos(rad) * dist,
                    y = origin.y + sin(rad) * dist + gravityY,
                )
                val tailDist = (dist - (18.dp.toPx() * (1f - p * 0.6f))).coerceAtLeast(0f)
                val tail = Offset(
                    x = origin.x + cos(rad) * tailDist,
                    y = origin.y + sin(rad) * tailDist + gravityY * 0.85f,
                )
                val sparkColor = when (i % 4) {
                    0 -> liveEmerald
                    1 -> primaryAccent
                    2 -> neutralSpark
                    else -> secondaryAccent
                }
                drawLine(
                    color = sparkColor.copy(alpha = alpha * 0.92f),
                    start = tail,
                    end = tip,
                    strokeWidth = (3.2.dp.toPx() * (1f - p * 0.45f)).coerceAtLeast(1.2f),
                    cap = StrokeCap.Round,
                )
                if (i % 2 == 0) {
                    drawCircle(
                        color = sparkColor.copy(alpha = alpha * 0.95f),
                        radius = (2.8.dp.toPx() * (1f - p * 0.35f)).coerceAtLeast(1f),
                        center = tip,
                    )
                }
            }
        }
    }
}

@Composable
internal fun OnboardingValidatorStage(
    visualStyle: AppVisualStyle,
    routePalette: RouteColorPalette,
    favoriteLines: List<String>,
    nowMillis: Long,
    isValidated: Boolean,
    haptics: OnboardingHaptics,
    onValidated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val density = LocalDensity.current
    val controller = rememberOnboardingValidatorController(
        isActive = true,
        isValidated = isValidated,
        isReducedMotion = isReducedMotion,
        haptics = haptics,
        onValidated = onValidated,
    )
    val defaultUpperPx = with(density) { 54.dp.roundToPx() }
    var upperCasingHeightPx by remember { mutableIntStateOf(defaultUpperPx) }
    val upperHeightDp = with(density) { upperCasingHeightPx.toDp() }
    val backplateTopOffsetPx = (upperCasingHeightPx - with(density) { 6.dp.roundToPx() }).coerceAtLeast(0)
    val clipTopDp = (upperHeightDp - 4.dp).coerceAtLeast(0.dp)

    Box(modifier = modifier.fillMaxWidth()) {
        OnboardingValidatorSlotBackplate(
            controller = controller,
            isReducedMotion = isReducedMotion,
            modifier = Modifier
                .offset { IntOffset(0, backplateTopOffsetPx) }
                .zIndex(0f),
        )

        OnboardingValidatorHousingBlock(
            controller = controller,
            isReducedMotion = isReducedMotion,
            onUpperCasingHeightChanged = { upperCasingHeightPx = it },
            modifier = Modifier.zIndex(3f),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = clipTopDp)
                .zIndex(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds()
                    .padding(top = 28.dp, bottom = 10.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                TurinBoardingPassCard(
                    visualStyle = visualStyle,
                    routePalette = routePalette,
                    favoriteLines = favoriteLines,
                    nowMillis = nowMillis,
                    stepIndex = 5,
                    isCompact = false,
                    showInsertCue = true,
                    isValidated = controller.showStamp,
                    isStampRuined = controller.isBroken,
                    enableTouchTilt = false,
                    insertProgressProvider = { controller.progress },
                    haptics = haptics,
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .then(controller.dragModifier)
                        .graphicsLayer {
                            translationY = controller.slideOffsetPx
                            val tension = controller.resistanceTension
                            if (!isReducedMotion && tension > 0.005f) {
                                rotationX = -tension * 10.5f
                                scaleX = 1f - tension * 0.028f
                                scaleY = 1f + tension * 0.032f
                                cameraDistance = 15f * density.density
                            }
                        }
                        .testTag("onboarding_draggable_ticket"),
                )
            }

            OnboardingValidatorDragHint(
                controller = controller,
                isReducedMotion = isReducedMotion,
            )
        }

        OnboardingValidatorSparksOverlay(
            controller = controller,
            isReducedMotion = isReducedMotion,
            modifier = Modifier.zIndex(4f),
        )
        OnboardingValidatorSmokeOverlay(
            controller = controller,
            isReducedMotion = isReducedMotion,
            modifier = Modifier.zIndex(5f),
        )
    }
}
