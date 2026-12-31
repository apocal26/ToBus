package com.tobus.ui.foundation

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.invisibleToUser

/**
 * For content that stays composed under a full screen one (so that coming back is instant).
 *
 * Sight and touch are already blocked by the screen above, screen readers are not: from the arrival alerts TalkBack
 * could still reach the settings underneath and, for example, remove a favorite stop (seen on 25/12).
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.hiddenFromTalkBack(hidden: Boolean): Modifier = if (hidden) {
    this
        .focusProperties { canFocus = false }
        .clearAndSetSemantics { invisibleToUser() }
} else {
    this
}
