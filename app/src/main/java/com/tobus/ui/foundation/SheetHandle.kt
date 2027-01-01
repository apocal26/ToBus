package com.tobus.ui.foundation

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.tobus.core.tr
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.performLightHaptic

/**
 * True inside a pop-up that shows a handle. There the X is not drawn: dragging, tapping outside, the back gesture and the
 * handle itself already close it. Full screens, and pop-ups where something is being edited, have no handle and keep the X.
 */
val LocalClosesFromHandle = staticCompositionLocalOf { false }

/**
 * [hapticKind] is null where [onClose] already vibrates.
 *
 * The handle can also be tapped, and a screen reader calls it "Chiudi": not everybody knows, or can make, the gesture.
 */
@Composable
internal fun Modifier.sheetHandleClose(hapticKind: LightHapticKind?, onClose: () -> Unit): Modifier {
    val view = LocalView.current
    val label = tr("Chiudi", "Close")
    return this
        .clickable(interactionSource = null, indication = null, role = Role.Button) {
            hapticKind?.let { performLightHaptic(view, it) }
            onClose()
        }
        .semantics { contentDescription = label }
        .testTag("sheet_handle_close")
}
