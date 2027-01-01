package com.tobus.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.rememberExpressivePressedShape
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.LiquidGlassSwitch

/**
 * Android 16 Material 3 Expressive nested tonal toggle card:
 * Borderless surface-container pill with elastic press corner morph (`restingShape -> 12dp`),
 * vibrant organic icon medallion, and expressive check/close switch.
 */
@Composable
fun ExpressiveToggleCard(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    restingShape: Shape = RoundedCornerShape(20.dp),
) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val shape = rememberExpressivePressedShape(
        restingShape = restingShape,
        pressed = pressed,
        isReducedMotion = isReducedMotion,
    )
    val cardFill by animateColorAsState(
        targetValue = when {
            pressed -> cs.secondaryContainer.copy(alpha = 0.72f)
            else -> cs.surfaceContainerLowest
        },
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "exp_toggle_card_fill",
    )
    val iconContainer by animateColorAsState(
        targetValue = if (checked) cs.primary else cs.surfaceContainerHighest,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "exp_toggle_icon_bg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (checked) cs.onPrimary else cs.onSurfaceVariant,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "exp_toggle_icon_tint",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(cardFill, shape)
            .semantics(mergeDescendants = true) {}
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = ripple(bounded = true, color = cs.primary),
                role = Role.Switch,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            )
            .padding(horizontal = 13.dp, vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(iconContainer, ExpressiveSquircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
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
                color = cs.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = null,
            interactionSource = interaction,
            onSwiped = onCheckedChange,
        )
    }
}
