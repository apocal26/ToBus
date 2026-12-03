package com.tobus.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.glass.LocalToBusReducedMotion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class DynamicIslandMorphTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun closingExpandedPopup_collapsesBackToDockSizeAndUnmountsContent() {
        var isExpanded by mutableStateOf(false)
        var keepMounted by mutableStateOf(false)
        var expandedBodyHeight by mutableStateOf(240.dp)
        var lastSize = IntSize.Zero

        composeRule.setContent {
            DynamicIslandMorphContainer(
                isExpanded = isExpanded,
                keepExpandedContentMounted = keepMounted,
                accentTint = null,
                isLightBasemap = false,
                maxAvailableHeight = 800.dp,
                onCollapseSettled = {
                    if (!isExpanded) {
                        keepMounted = false
                    }
                },
                dockContent = {
                    Box(Modifier.fillMaxWidth().height(60.dp))
                },
                expandedContent = {
                    Box(Modifier.fillMaxWidth().height(expandedBodyHeight))
                },
                modifier = Modifier.onSizeChanged { lastSize = it },
            )
        }

        composeRule.waitForIdle()
        val initialHeight = lastSize.height
        assertTrue("Initial dock height should be positive", initialHeight > 0)

        // 1. Open popup (e.g., loading state)
        composeRule.runOnIdle {
            keepMounted = true
            isExpanded = true
        }
        composeRule.waitForIdle()
        val loadingExpandedHeight = lastSize.height
        assertTrue(
            "Expected expanded height ($loadingExpandedHeight) > initial ($initialHeight)",
            loadingExpandedHeight > initialHeight * 2,
        )

        // 2. Dynamic height resize while expanded (e.g., stop arrivals loaded)
        composeRule.runOnIdle {
            expandedBodyHeight = 420.dp
        }
        composeRule.waitForIdle()
        val loadedExpandedHeight = lastSize.height
        assertTrue(
            "Expected resized expanded height ($loadedExpandedHeight) > loading height ($loadingExpandedHeight)",
            loadedExpandedHeight > loadingExpandedHeight + 100,
        )

        // 3. Close popup -> must collapse all the way back to dock height and call onCollapseSettled
        composeRule.runOnIdle {
            isExpanded = false
        }
        composeRule.waitForIdle()
        val collapsedHeight = lastSize.height
        assertTrue(
            "Expected collapsed height ($collapsedHeight) near initial ($initialHeight), not stuck at ($loadedExpandedHeight)",
            collapsedHeight <= initialHeight + 5,
        )
        assertFalse("Expected expanded content unmounted after collapse settled", keepMounted)

        // 4. Re-open and close rapidly (interruption safety)
        composeRule.runOnIdle {
            keepMounted = true
            isExpanded = true
        }
        composeRule.mainClock.advanceTimeBy(48L)
        composeRule.runOnIdle {
            isExpanded = false
        }
        composeRule.waitForIdle()
        val secondCollapsedHeight = lastSize.height
        assertTrue(
            "Expected second collapsed height ($secondCollapsedHeight) near initial ($initialHeight)",
            secondCollapsedHeight <= initialHeight + 5,
        )
        assertFalse("Expected expanded content unmounted after second collapse", keepMounted)
    }

    @Test
    fun reducedMotion_expandsAndCollapsesImmediatelyAndSettles() {
        var isExpanded by mutableStateOf(false)
        var keepMounted by mutableStateOf(false)
        var lastSize = IntSize.Zero

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                DynamicIslandMorphContainer(
                    isExpanded = isExpanded,
                    keepExpandedContentMounted = keepMounted,
                    accentTint = null,
                    isLightBasemap = false,
                    maxAvailableHeight = 800.dp,
                    onCollapseSettled = {
                        if (!isExpanded) {
                            keepMounted = false
                        }
                    },
                    dockContent = {
                        Box(Modifier.fillMaxWidth().height(60.dp))
                    },
                    expandedContent = {
                        Box(Modifier.fillMaxWidth().height(360.dp))
                    },
                    modifier = Modifier.onSizeChanged { lastSize = it },
                )
            }
        }

        composeRule.waitForIdle()
        val initialHeight = lastSize.height

        composeRule.runOnIdle {
            keepMounted = true
            isExpanded = true
        }
        composeRule.waitForIdle()
        assertTrue("Reduced motion should snap to expanded height", lastSize.height > initialHeight * 3)

        composeRule.runOnIdle {
            isExpanded = false
        }
        composeRule.waitForIdle()
        assertTrue("Reduced motion should snap back to dock height", lastSize.height <= initialHeight + 5)
        assertFalse("Reduced motion should still invoke onCollapseSettled", keepMounted)
    }

    @Test
    fun wideInspectorMode_animatesInitialExpandAndCollapsesCleanly() {
        var isExpanded by mutableStateOf(true)
        var settled = false
        var lastSize = IntSize.Zero

        composeRule.setContent {
            DynamicIslandMorphContainer(
                isExpanded = isExpanded,
                keepExpandedContentMounted = true,
                accentTint = null,
                isLightBasemap = false,
                maxAvailableHeight = 800.dp,
                onCollapseSettled = {
                    if (!isExpanded) settled = true
                },
                dockWidth = 136.dp,
                dockHeight = 46.dp,
                hideShellWhenCollapsed = true,
                animateInitialExpand = true,
                dockContent = null,
                expandedContent = {
                    Box(Modifier.fillMaxWidth().height(320.dp))
                },
                modifier = Modifier.onSizeChanged { lastSize = it },
            )
        }

        composeRule.waitForIdle()
        val expandedHeight = lastSize.height
        assertTrue("Wide inspector should expand initially ($expandedHeight)", expandedHeight > 500)
        assertFalse("Should not settle while expanded", settled)

        composeRule.runOnIdle {
            isExpanded = false
        }
        composeRule.waitForIdle()
        assertTrue("Wide inspector should collapse to dock height (${lastSize.height})", lastSize.height < 200)
        assertTrue("Wide inspector should settle after closing", settled)
    }
}
