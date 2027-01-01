package com.tobus.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.foundation.LocalToBusReducedMotion
import org.junit.Assert.assertEquals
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

    @Test
    fun handleDrag_afterDynamicResize_reboundsUpAndSideAndDismissesDiagonallyDown() {
        var isExpanded by mutableStateOf(true)
        var keepMounted by mutableStateOf(true)
        var expandedBodyHeight by mutableStateOf(220.dp)
        var dismissCount = 0
        var lastSize = IntSize.Zero

        composeRule.setContent {
            DynamicIslandMorphContainer(
                isExpanded = isExpanded,
                keepExpandedContentMounted = keepMounted,
                accentTint = null,
                isLightBasemap = false,
                maxAvailableHeight = 800.dp,
                onCollapseSettled = {
                    if (!isExpanded) keepMounted = false
                },
                onSwipeDismiss = {
                    dismissCount++
                    isExpanded = false
                },
                dockContent = {
                    Box(Modifier.fillMaxWidth().height(60.dp))
                },
                expandedContent = {
                    Box(Modifier.fillMaxWidth().height(expandedBodyHeight))
                },
                modifier = Modifier
                    .testTag("morph_shell")
                    .onSizeChanged { lastSize = it },
            )
        }

        composeRule.waitForIdle()
        val initialExpandedHeight = lastSize.height

        // Simulate popup expanding when async loading finishes
        composeRule.runOnIdle {
            expandedBodyHeight = 420.dp
        }
        composeRule.waitForIdle()
        assertTrue(
            "Expected resized height (${lastSize.height}) > initial ($initialExpandedHeight)",
            lastSize.height > initialExpandedHeight + 100,
        )

        // 1. Upward pull on top handle must resist and NOT dismiss
        composeRule.onNodeWithTag("morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, 18f),
                end = Offset(width * 0.5f, -140f),
                durationMillis = 220L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Upward pull must not dismiss", 0, dismissCount)
        assertTrue("Popup must stay expanded after upward pull", isExpanded)

        // 2. Sideways pull on top handle must resist and NOT dismiss
        composeRule.onNodeWithTag("morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, 18f),
                end = Offset(width * 0.5f + 160f, 18f),
                durationMillis = 220L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Sideways pull must not dismiss", 0, dismissCount)
        assertTrue("Popup must stay expanded after sideways pull", isExpanded)

        // 3. Slightly diagonal downward swipe on top handle must dismiss reliably
        composeRule.onNodeWithTag("morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, 18f),
                end = Offset(width * 0.5f + 42f, 300f),
                durationMillis = 260L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Diagonal downward swipe must dismiss once", 1, dismissCount)
        assertFalse("Popup must collapse after downward swipe", isExpanded)
        assertFalse("Expanded content must unmount after collapse settles", keepMounted)
    }

    @Test
    fun tabletFloatingCard_resistsUpAndLeft_andDismissesOnRightOrDownFlick() {
        var isExpanded by mutableStateOf(true)
        var dismissCount = 0
        var settled = false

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
                expandedHorizontalPadding = 0.dp,
                expandedMaxWidth = 408.dp,
                horizontalAnchor = androidx.compose.ui.Alignment.End,
                hideShellWhenCollapsed = true,
                animateInitialExpand = true,
                allowEndEdgeDismiss = true,
                onSwipeDismiss = {
                    dismissCount++
                    isExpanded = false
                },
                dockContent = null,
                expandedContent = {
                    Box(Modifier.fillMaxWidth().height(300.dp))
                },
                modifier = Modifier.testTag("tablet_morph_shell"),
            )
        }

        composeRule.waitForIdle()

        // 1. Upward pull on tablet handle must resist and NOT dismiss
        composeRule.onNodeWithTag("tablet_morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, 18f),
                end = Offset(width * 0.5f, -150f),
                durationMillis = 220L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Upward pull on tablet card must not dismiss", 0, dismissCount)
        assertTrue("Tablet card must stay expanded after upward pull", isExpanded)

        // 2. Leftward (inward toward map) pull on tablet handle must resist and NOT dismiss
        composeRule.onNodeWithTag("tablet_morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, 18f),
                end = Offset(width * 0.5f - 180f, 18f),
                durationMillis = 220L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Leftward pull on tablet card must not dismiss", 0, dismissCount)
        assertTrue("Tablet card must stay expanded after leftward pull", isExpanded)

        // 2b. Light short nudges rightward and downward (36dp) must NOT dismiss on tablet
        composeRule.onNodeWithTag("tablet_morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, 18f),
                end = Offset(width * 0.5f + 108f, 18f),
                durationMillis = 120L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Light rightward nudge on tablet card must not dismiss", 0, dismissCount)
        assertTrue("Tablet card must stay expanded after light rightward nudge", isExpanded)

        composeRule.onNodeWithTag("tablet_morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, 18f),
                end = Offset(width * 0.5f, 126f),
                durationMillis = 120L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Light downward nudge on tablet card must not dismiss", 0, dismissCount)
        assertTrue("Tablet card must stay expanded after light downward nudge", isExpanded)

        // 3. Rightward flick toward right edge must dismiss cleanly
        composeRule.onNodeWithTag("tablet_morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.35f, 18f),
                end = Offset(width * 0.35f + 300f, 24f),
                durationMillis = 200L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Rightward flick on tablet card must dismiss once", 1, dismissCount)
        assertFalse("Tablet card must collapse after rightward flick", isExpanded)
        assertTrue("Tablet card should settle cleanly after rightward flick", settled)

        // 4. Re-open and dismiss with downward flick
        composeRule.runOnIdle {
            settled = false
            isExpanded = true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tablet_morph_shell").performTouchInput {
            swipe(
                start = Offset(width * 0.5f, 18f),
                end = Offset(width * 0.5f, 280f),
                durationMillis = 200L,
            )
        }
        composeRule.waitForIdle()
        assertEquals("Downward flick on tablet card must dismiss again", 2, dismissCount)
        assertFalse("Tablet card must collapse after downward flick", isExpanded)
        assertTrue("Tablet card should settle cleanly after downward flick", settled)
    }

    @Test
    fun trailingDetachedIsland_tucksOnExpandAndPickerMorphAndRestoresOnCollapse() {
        var isExpanded by mutableStateOf(false)
        var isPickerMorph by mutableStateOf(false)
        var trailingInteractive = false

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                DynamicIslandMorphContainer(
                    isExpanded = isExpanded,
                    keepExpandedContentMounted = isExpanded,
                    accentTint = null,
                    isLightBasemap = false,
                    maxAvailableHeight = 800.dp,
                    onCollapseSettled = {},
                    dockWidth = 260.dp,
                    trailingIslandWidth = 58.dp,
                    trailingIslandGap = 10.dp,
                    isTrailingIslandTucked = isPickerMorph,
                    trailingIslandContent = { interactive ->
                        trailingInteractive = interactive
                        Box(Modifier.size(58.dp).testTag("detached_trailing_island"))
                    },
                    dockContent = {
                        Box(Modifier.fillMaxWidth().height(60.dp).testTag("primary_dock_island"))
                    },
                    expandedContent = {
                        Box(Modifier.fillMaxWidth().height(260.dp).testTag("expanded_inspector_body"))
                    },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("primary_dock_island").assertIsDisplayed()
        composeRule.onNodeWithTag("detached_trailing_island").assertIsDisplayed()
        assertTrue("Trailing island must be interactive when collapsed", trailingInteractive)

        // Expanding into inspector tucks trailing island
        composeRule.runOnIdle { isExpanded = true }
        composeRule.waitForIdle()
        assertFalse("Trailing island must not be interactive while inspector is expanded", trailingInteractive)

        // Collapsing back restores trailing island
        composeRule.runOnIdle { isExpanded = false }
        composeRule.waitForIdle()
        assertTrue("Trailing island must restore after inspector collapse", trailingInteractive)

        // Picker morph also tucks trailing island and restores cleanly
        composeRule.runOnIdle { isPickerMorph = true }
        composeRule.waitForIdle()
        assertFalse("Trailing island must tuck during LinePicker morph", trailingInteractive)

        composeRule.runOnIdle { isPickerMorph = false }
        composeRule.waitForIdle()
        assertTrue("Trailing island must restore after LinePicker morph ends", trailingInteractive)
    }

    @Test
    fun switchingFromInspectorCardToPicker_morphsHeightWithSpringInsteadOfSnapping() {
        var isPicker by mutableStateOf(false)
        var lastSize = IntSize.Zero

        composeRule.setContent {
            DynamicIslandMorphContainer(
                isExpanded = true,
                keepExpandedContentMounted = true,
                accentTint = null,
                isLightBasemap = false,
                maxAvailableHeight = 800.dp,
                maxExpandedHeightFraction = if (isPicker) 0.98f else 0.78f,
                followsKeyboard = isPicker,
                onCollapseSettled = {},
                dockContent = {
                    Box(Modifier.fillMaxWidth().height(60.dp))
                },
                expandedContent = {
                    AnimatedContent(
                        targetState = isPicker,
                        transitionSpec = {
                            fadeIn(tween(150, delayMillis = 15))
                                .togetherWith(fadeOut(tween(90)))
                                .using(SizeTransform(clip = false) { _, _ -> snap() })
                        },
                        label = "inspector_to_picker_test",
                    ) { pickerOpen ->
                        Box(Modifier.fillMaxWidth().height(if (pickerOpen) 520.dp else 160.dp))
                    }
                },
                modifier = Modifier.onSizeChanged { lastSize = it },
            )
        }

        composeRule.waitForIdle()
        val inspectorHeight = lastSize.height
        assertTrue("Expected initial inspector height > 0", inspectorHeight > 0)

        composeRule.mainClock.autoAdvance = false
        val sampledHeights = mutableListOf<Int>()
        composeRule.runOnIdle {
            isPicker = true
        }
        repeat(8) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            sampledHeights.add(lastSize.height)
        }

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        val settledPickerHeight = lastSize.height
        assertTrue(
            "Expected settled picker height ($settledPickerHeight) >> inspector height ($inspectorHeight)",
            settledPickerHeight > inspectorHeight + 400,
        )

        val intermediateSamples = sampledHeights.filter {
            it > inspectorHeight + 30 && it < settledPickerHeight - 80
        }
        assertTrue(
            "Expected smooth intermediate morph frames between $inspectorHeight and $settledPickerHeight, but sampled=$sampledHeights",
            intermediateSamples.isNotEmpty(),
        )
    }

    @Test
    fun keyboardResizeWhilePickerOpen_tracksHeightInSameFrameWithoutSpringLag() {
        var keyboardPx by mutableStateOf(0)
        var maxAvailHeight by mutableStateOf(800.dp)
        var pickerHeight by mutableStateOf(520.dp)
        var lastSize = IntSize.Zero

        composeRule.setContent {
            DynamicIslandMorphContainer(
                isExpanded = true,
                keepExpandedContentMounted = true,
                accentTint = null,
                isLightBasemap = false,
                maxAvailableHeight = maxAvailHeight,
                maxExpandedHeightFraction = 0.98f,
                followsKeyboard = true,
                keyboardHeightPx = keyboardPx,
                onCollapseSettled = {},
                dockContent = {
                    Box(Modifier.fillMaxWidth().height(60.dp))
                },
                expandedContent = {
                    Box(Modifier.fillMaxWidth().height(pickerHeight))
                },
                modifier = Modifier.onSizeChanged { lastSize = it },
            )
        }

        composeRule.waitForIdle()
        val restingHeight = lastSize.height
        assertTrue("Expected resting picker height > 1000px", restingHeight > 1000)

        composeRule.mainClock.autoAdvance = false
        val frames = mutableListOf<Int>()
        composeRule.runOnIdle {
            keyboardPx = 300
            maxAvailHeight = 600.dp
            pickerHeight = 320.dp
        }
        repeat(4) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            frames.add(lastSize.height)
        }

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        val settledHeight = lastSize.height

        assertTrue("Expected keyboard-shortened height ($settledHeight) < resting ($restingHeight)", settledHeight < restingHeight - 400)
        val intermediateFrames = frames.filter { it > settledHeight + 2 && it < restingHeight - 2 }
        assertTrue(
            "Expected keyboard resize to track height directly without spring lag (frames=$frames, resting=$restingHeight, settled=$settledHeight)",
            intermediateFrames.isEmpty() && frames.any { kotlin.math.abs(it - settledHeight) <= 2 },
        )
    }
}
