// Top status-bar and compact bottom-dock vertical fade scrims for SettingsScreen.
package com.tobus.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.theme.ToBusThemeTokens

@Immutable
internal data class SettingsEdgeScrimBrushes(
    val topBarScrimBrush: Brush,
    val bottomDockScrimBrush: Brush,
)

@Composable
internal fun rememberSettingsEdgeScrims(): SettingsEdgeScrimBrushes {
    val isExpressive = ToBusThemeTokens.isExpressive
    val scrimBaseColor = if (isExpressive) MaterialTheme.colorScheme.background else Color(0xFF07090F)
    val topBarScrimBrush = remember(scrimBaseColor) {
        Brush.verticalGradient(
            0.0f to scrimBaseColor.copy(alpha = 0.98f),
            0.65f to scrimBaseColor.copy(alpha = 0.88f),
            1.0f to Color.Transparent,
        )
    }
    val bottomDockScrimBrush = remember(scrimBaseColor) {
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.55f to scrimBaseColor.copy(alpha = 0.82f),
            1.0f to scrimBaseColor.copy(alpha = 0.98f),
        )
    }
    return SettingsEdgeScrimBrushes(
        topBarScrimBrush = topBarScrimBrush,
        bottomDockScrimBrush = bottomDockScrimBrush,
    )
}

@Composable
@NonRestartableComposable
internal fun BoxScope.SettingsBottomEdgeScrim(
    bottomNavClearance: Dp,
    navBarBottom: Dp,
    brush: Brush,
) {
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(bottomNavClearance + navBarBottom + 24.dp)
            .background(brush),
    )
}

@Composable
@NonRestartableComposable
internal fun BoxScope.SettingsTopEdgeScrim(
    statusBarTop: Dp,
    brush: Brush,
) {
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(statusBarTop + 18.dp)
            .background(brush),
    )
}
