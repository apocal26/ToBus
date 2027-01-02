// Status toast haptic/auto-dismiss effect, animated toast pill, and root/map SnackbarHost placements.
package com.tobus.app

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.MapOverlayGlassPill
import com.tobus.ui.map.AppDestination
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ToBusStatusToastEffect(
    statusToast: String?,
    readStatusToast: () -> String?,
    snackbarHostState: SnackbarHostState,
    rootView: View,
    onClearToast: () -> Unit,
) {
    LaunchedEffect(statusToast) {
        val message = readStatusToast() ?: return@LaunchedEffect
        val lower = message.lowercase()
        val isWarningToast = lower.contains("non disponibile") ||
            lower.contains("unavailable") ||
            lower.contains("non attivo") ||
            lower.contains("no live gps") ||
            lower.contains("disattivata") ||
            lower.contains("disabled") ||
            lower.contains("non concesso") ||
            lower.contains("denied")
        if (isWarningToast) {
            performLightHaptic(rootView, LightHapticKind.ALERT_NOTICE)
        }
        snackbarHostState.currentSnackbarData?.dismiss()
        val autoDismissJob = launch {
            delay(2_200L)
            snackbarHostState.currentSnackbarData?.dismiss()
        }
        try {
            snackbarHostState.showSnackbar(message)
        } finally {
            autoDismissJob.cancel()
        }
        onClearToast()
    }
}

@Composable
internal fun ToBusMapToastSlot(
    snackbarHostState: SnackbarHostState,
    isLightMapVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = modifier,
    ) { data ->
        ToBusToastPill(
            message = data.visuals.message,
            isLightMapVisible = isLightMapVisible,
        )
    }
}

@Composable
internal fun BoxScope.ToBusRootToastHost(
    snackbarHostState: SnackbarHostState,
    useNavigationRail: Boolean,
    currentTab: AppDestination,
    isLightMapVisible: Boolean,
    snackbarBottomPadding: () -> Dp,
    leftRailClearance: Dp,
) {
    // Compact Liquid Glass / Expressive Toast Pill:
    // - On wide 2-pane Settings, anchor cleanly at top-end beside the "Impostazioni" header so it never straddles the column split
    // - On compact non-Map screens (Settings), float cleanly under status bar so bottom cards stay unobstructed
    // - On wide map or bottom-clear contexts, anchor cleanly at bottom-center
    if (useNavigationRail && currentTab == AppDestination.WIDGET) {
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 18.dp, end = 24.dp, start = leftRailClearance + 24.dp),
        ) { data ->
            ToBusToastPill(
                message = data.visuals.message,
                isLightMapVisible = isLightMapVisible,
            )
        }
    } else if (!useNavigationRail && currentTab != AppDestination.MAP) {
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 20.dp, end = 20.dp),
        ) { data ->
            ToBusToastPill(
                message = data.visuals.message,
                isLightMapVisible = isLightMapVisible,
            )
        }
    } else if (useNavigationRail) {
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    bottom = snackbarBottomPadding(),
                    start = if (useNavigationRail) leftRailClearance else 20.dp,
                    end = 20.dp,
                ),
        ) { data ->
            ToBusToastPill(
                message = data.visuals.message,
                isLightMapVisible = isLightMapVisible,
            )
        }
    }
}

@Composable
private fun ToBusToastPill(
    message: String,
    isLightMapVisible: Boolean,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val popAnim = remember(message) { Animatable(if (isReducedMotion) 1f else 0f) }
    LaunchedEffect(message, isExpressive, isReducedMotion) {
        if (isReducedMotion) {
            popAnim.snapTo(1f)
        } else {
            popAnim.snapTo(0f)
            popAnim.animateTo(
                targetValue = 1f,
                animationSpec = if (isExpressive) {
                    ExpressiveMotion.fastSpatial()
                } else {
                    spring(dampingRatio = 0.66f, stiffness = 540f)
                },
            )
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.graphicsLayer {
            val p = popAnim.value
            alpha = p.coerceIn(0f, 1f)
            val s = 0.88f + 0.12f * p
            scaleX = s
            scaleY = s
            translationY = (1f - p) * -10f
        },
    ) {
        if (isExpressive) {
            val cs = MaterialTheme.colorScheme
            val toastChrome = expressiveMapControlChrome(
                tone = ExpressiveMapChromeTone.NEUTRAL,
                isLightBasemap = isLightMapVisible,
                shadowElevationOverride = 8.dp,
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = toastChrome.containerColor,
                border = BorderStroke(
                    width = toastChrome.borderWidth,
                    color = toastChrome.borderColor,
                ),
                shadowElevation = toastChrome.shadowElevation,
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(cs.primary, CircleShape),
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            MapOverlayGlassPill(
                isLightBasemap = isLightMapVisible,
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(ToBusThemeTokens.primaryAccent, CircleShape),
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
