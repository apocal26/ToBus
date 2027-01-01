// Onboarding top navigation bar, primary bottom CTA button, and clip-above-top shape helper.
package com.tobus.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.tr
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
internal fun OnboardingTopBar(
    currentStep: Int,
    isValidated: Boolean,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    onBack: () -> Unit,
    onJumpToStep: (Int) -> Unit,
    onSkip: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        if (currentStep > 0 && !isValidated) {
            val backInteraction = remember { MutableInteractionSource() }
            val backDesc = tr("Torna al passo precedente", "Go to previous step")
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = backDesc
                    }
                    .glassInteractive(
                        interactionSource = backInteraction,
                        enableHoverScale = false,
                        hapticKind = null,
                        onClick = onBack,
                    )
                    .testTag("onboarding_back_button"),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(
                            color = if (isExpressive) colorScheme.surfaceContainerHigh else GlassPillFill,
                            shape = CircleShape,
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, GlassPillBorder, CircleShape)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.width(48.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (index in 0 until TOTAL_ONBOARDING_STEPS) {
                val isCurrent = index == currentStep
                val isCompleted = index < currentStep
                val width by animateDpAsState(
                    targetValue = if (isCurrent) 26.dp else 8.dp,
                    animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
                    label = "onboarding_dot_w_$index",
                )
                val dotColor by animateColorAsState(
                    targetValue = when {
                        isCurrent -> primaryAccent
                        isCompleted -> primaryAccent.copy(alpha = 0.48f)
                        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.65f)
                        else -> Color.White.copy(alpha = 0.22f)
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(200),
                    label = "onboarding_dot_c_$index",
                )
                val dotInt = remember(index) { MutableInteractionSource() }
                val stepDesc = tr("Torna al passo ${index + 1} di $TOTAL_ONBOARDING_STEPS", "Go to step ${index + 1} of $TOTAL_ONBOARDING_STEPS")
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = if (isCompleted && !isValidated) 24.dp else 12.dp, minHeight = 48.dp)
                        .then(
                            if (isCompleted && !isValidated) {
                                Modifier
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = stepDesc
                                    }
                                    .glassInteractive(dotInt, enableHoverScale = false, hapticKind = null) {
                                        onJumpToStep(index)
                                    }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(dotColor, CircleShape),
                    )
                }
            }
        }

        // On the last step "Apri la mappa" already does the same
        if (!isValidated && currentStep < TOTAL_ONBOARDING_STEPS - 1) {
            val skipInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .glassInteractive(
                        interactionSource = skipInteraction,
                        enableHoverScale = false,
                        hapticKind = LightHapticKind.TAP_SOFT,
                        onClick = onSkip,
                    )
                    .testTag("onboarding_skip_button"),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            color = if (isExpressive) colorScheme.surfaceContainerHigh else GlassPillFill,
                            shape = RoundedCornerShape(999.dp),
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = tr("Salta", "Skip"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = TextSubtitle,
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.align(Alignment.CenterEnd).width(48.dp))
        }
    }
}

@Composable
internal fun OnboardingPrimaryCtaBar(
    currentStep: Int,
    isValidated: Boolean,
    isValidatorBroken: Boolean = false,
    onPrimaryClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val label = when {
        isValidated && isValidatorBroken -> tr("Si parte!", "Let's go!")
        isValidated -> tr("Buon viaggio!", "Enjoy your ride!")
        currentStep == STEP_WELCOME -> tr("Inizia", "Get started")
        currentStep == STEP_LINES -> tr("Continua", "Continue")
        else -> tr("Apri la mappa", "Open the map")
    }

    val buttonTag = if (currentStep == TOTAL_ONBOARDING_STEPS - 1) {
        "onboarding_validate_button"
    } else {
        "onboarding_next_button"
    }

    val expressiveCorner by animateDpAsState(
        targetValue = if (pressed) 16.dp else 28.dp,
        animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
        label = "onboarding_cta_corner",
    )
    val shape = RoundedCornerShape(if (isExpressive) expressiveCorner else 999.dp)
    val validatedFill = if (isValidatorBroken) ValidatorBreakdownPalette.RuinedInkDark else liveEmerald
    val activeFill = if (isValidated) validatedFill else primaryAccent

    val surfaceModifier = if (isExpressive) {
        Modifier
            .clip(shape)
            .background(if (isValidated) validatedFill else colorScheme.primary, shape)
    } else {
        Modifier
            .clip(shape)
            .background(Color(0xE6111724), shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        activeFill.copy(alpha = if (pressed) 0.38f else 0.28f),
                        activeFill.copy(alpha = if (pressed) 0.20f else 0.14f),
                    ),
                ),
                shape,
            )
            .border(
                width = 1.25.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        activeFill.copy(alpha = 0.86f),
                        Color.White.copy(alpha = 0.26f),
                        activeFill.copy(alpha = 0.50f),
                    ),
                ),
                shape = shape,
            )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = null,
                onClick = onPrimaryClick,
            )
            .then(surfaceModifier)
            .testTag(buttonTag),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = Pair(label, isValidated),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(110)) },
            label = "onboarding_cta_label",
        ) { (text, done) ->
            val isDarkSurface = ToBusThemeTokens.isDarkSurface
            val expressiveTextColor = when {
                done && isValidatorBroken -> Color.White
                done && isDarkSurface -> Color(0xFF062016)
                done -> Color.White
                else -> colorScheme.onPrimary
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 20.dp),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    ),
                    color = if (isExpressive) expressiveTextColor else TextHero,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = if (done) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = if (isExpressive) expressiveTextColor else activeFill,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

internal fun buildClipAboveTopShape(horizontalPadPx: Float, bottomPadPx: Float): GenericShape =
    GenericShape { size, _ ->
        addRect(
            Rect(
                left = -horizontalPadPx,
                top = 0f,
                right = size.width + horizontalPadPx,
                bottom = size.height + bottomPadPx,
            ),
        )
    }
