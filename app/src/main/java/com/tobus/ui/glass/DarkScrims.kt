package com.tobus.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Dialogs currently covering the screen with a near-black scrim.
 *
 * A dialog also sets the colour of its own system bar icons, but Android ignores it for the status bar because the
 * dialog window does not reach the bottom of the screen: the activity underneath keeps deciding. Over a light map it
 * asked for dark icons, unreadable on the scrim (contrast 1.4:1, measured on 25/12). MainActivity reads [anyOpen]
 * to switch them to white.
 */
internal object DarkScrims {
    // A count, not a flag: a dialog can open another one (alert editor -> time picker)
    private var openCount by mutableIntStateOf(0)

    val anyOpen: Boolean get() = openCount > 0

    /** Call from the content of a dialog. The light Expressive scrim is not dark: there dark icons read better. */
    @Composable
    fun Track(isDark: Boolean) {
        DisposableEffect(isDark) {
            if (isDark) openCount++
            onDispose { if (isDark) openCount-- }
        }
    }
}
