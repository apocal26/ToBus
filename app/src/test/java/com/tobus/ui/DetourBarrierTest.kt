package com.tobus.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.tobus.core.AppLocale
import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.ui.servicealerts.AlertItemCard
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The roadworks barrier on the detours of the lines the reader follows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class DetourBarrierTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val now = 1_798_204_000L

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restore() = AppLocale.setTestLocaleOverride(null)

    private fun show(
        header: String = "Linea 35 capolinea spostato",
        text: String = "Causa lavori stradali in via Artom.\n".repeat(6),
        startsIn: Long = -86_400L,
        favorites: Set<String> = setOf("35"),
        oldNotice: String? = null,
    ) = composeRule.setContent {
        ToBusTheme {
            AlertItemCard(
                alert = ServiceAlertInfo("a", header, text, setOf("35"), listOf(AlertTimeRange(now + startsIn, null))),
                selectedLine = "9",
                favoriteSet = favorites,
                nowSec = now,
                highlightForLine = false,
                validityOverride = oldNotice,
            )
        }
    }

    private fun barriers() = composeRule.onAllNodesWithTag("detour_barrier", useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun aDetourOnAFollowedLineHasItAndATapStillOpensTheText() {
        show()
        assertEquals(1, barriers())
        val barrier = composeRule.onNodeWithTag("detour_barrier", useUnmergedTree = true)
        // Pulled aside it only leans; a tap goes to the card
        barrier.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(12f, 0f)) }
            up()
        }
        composeRule.onNodeWithText("Leggi tutto", useUnmergedTree = true).assertIsDisplayed()
        barrier.performTouchInput { click(center) }
        composeRule.onNodeWithText("Riduci", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aDetourOnAnotherLineHasNone() {
        show(favorites = setOf("4"))
        assertEquals(0, barriers())
    }

    @Test
    fun aDetourThatHasNotStartedHasNone() {
        show(startsIn = 3 * 86_400L)
        assertEquals(0, barriers())
    }

    @Test
    fun anOldNoticeOrAnotherKindHasNone() {
        show(oldNotice = "Dal 16/09/2026")
        assertEquals(0, barriers())
    }

    @Test
    fun extraServiceHasNone() {
        show(header = "Linea 35 potenziata", text = "Corse aggiuntive nei festivi.")
        assertEquals(0, barriers())
    }
}
