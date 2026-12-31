package com.tobus.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.remote.AppNotice
import com.tobus.data.remote.AppNoticeText
import com.tobus.data.remote.SourceSwitch
import com.tobus.ui.servicealerts.GttAlertsDialog
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.update.AppNoticeDialog
import com.tobus.ui.update.AppNoticeHost
import com.tobus.ui.update.noticeLine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it-w360dp-h640dp")
class AppNoticeUiTest {
    @get:Rule val composeRule = createComposeRule()

    @After fun clean() = SourceSwitch.resetForTest()

    private fun notice(id: String, lines: List<String> = listOf("Testo.")) =
        AppNotice(id, 2_000_000_000L, null, null, AppNoticeText("Titolo $id", lines), AppNoticeText("Title $id", lines))

    /** The styled words of a line: "b:" bold, "i:" italic. */
    private fun styled(line: String) = noticeLine(line).run {
        spanStyles.map { (if (it.item.fontWeight == FontWeight.Bold) "b:" else "") + (if (it.item.fontStyle == FontStyle.Italic) "i:" else "") + text.substring(it.start, it.end) }
    }

    @Test fun boldItalicAndListsAreDrawn() {
        assertEquals("Una parola forte e una lieve", noticeLine("Una **parola forte** e *una lieve*").text)
        assertEquals(listOf("b:parola forte", "i:una lieve"), styled("Una **parola forte** e *una lieve*"))
        assertEquals("• Voce uno", noticeLine("- Voce **uno**").text)
        assertEquals(listOf("b:uno"), styled("- Voce **uno**"))
        for (plain in listOf("2 * 3 * 4", "**aperto", "*aperto", "a - b", "-senza spazio", "****", "")) {
            assertEquals(plain, noticeLine(plain).text)
            assertTrue(plain, styled(plain).isEmpty())
        }
    }

    @Test fun linksAndHtmlStayWords() {
        for (line in listOf("[link](https://example.com)", "<b>html</b>", "<a href=\"https://example.com\">x</a>", "https://example.com/a", "# Titolo", "`codice`")) {
            val drawn = noticeLine(line)
            assertEquals(line, drawn.text)
            assertTrue(drawn.spanStyles.isEmpty())
            assertTrue(drawn.getLinkAnnotations(0, drawn.length).isEmpty())
            assertTrue(drawn.getStringAnnotations(0, drawn.length).isEmpty())
        }
        assertTrue(noticeLine("- **[x](https://example.com)**").run { getLinkAnnotations(0, length) }.isEmpty())
    }

    @Test fun theWindowWaitsForTheFirstStepsAndIsShownOncePerNotice() {
        var canShow by mutableStateOf(false)
        SourceSwitch.resetForTest(notice = notice("uno"))
        composeRule.setContent { ToBusTheme { AppNoticeHost(canShow, nowMillis = 1_900_000_000_000L) } }
        composeRule.onNodeWithTag("app_notice_dialog").assertDoesNotExist()
        canShow = true
        composeRule.onNodeWithText("Avviso ToBus").assertIsDisplayed()
        composeRule.onNodeWithText("Titolo uno").assertIsDisplayed()
        composeRule.onNodeWithText("Ho capito").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_notice_dialog").assertDoesNotExist()
        SourceSwitch.resetForTest(notice = notice("uno"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_notice_dialog").assertDoesNotExist()
        SourceSwitch.resetForTest(notice = notice("due"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Titolo due").assertIsDisplayed()
    }

    @Test fun anExpiredNoticeIsNotShown() {
        SourceSwitch.resetForTest(notice = notice("scaduto"))
        composeRule.setContent { ToBusTheme { AppNoticeHost(true, nowMillis = 2_000_000_000_000L) } }
        composeRule.onNodeWithTag("app_notice_dialog").assertDoesNotExist()
    }

    /** The longest text allowed, with the largest letters of Android, on a small phone lying down. */
    @Test
    @Config(qualifiers = "it-w640dp-h360dp-land")
    fun theButtonStaysInReachWithALongTextAndLargeLetters() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                ToBusTheme { AppNoticeDialog(notice("lungo", List(10) { "- " + "parola ".repeat(13) })) {} }
            }
        }
        composeRule.onNodeWithTag("app_notice_ok").assertIsDisplayed()
    }

    @Test fun theCardIsAboveTheAlertsWithOrWithoutThem() {
        var alerts by mutableStateOf(emptyList<ServiceAlertInfo>())
        var shown by mutableStateOf<AppNotice?>(notice("uno"))
        composeRule.setContent {
            ToBusTheme {
                GttAlertsDialog("4", emptyList(), emptyList(), alerts, appNotice = shown, onDismiss = {})
            }
        }
        composeRule.onNodeWithTag("app_notice_card").assertIsDisplayed()
        composeRule.onNodeWithText("ToBus").assertIsDisplayed()
        alerts = listOf(ServiceAlertInfo("a", "Linea 4 deviata", "Lavori.", setOf("4"), emptyList()))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_notice_card").assertIsDisplayed()
        composeRule.onNodeWithText("Linea 4 deviata").assertIsDisplayed()
        shown = null
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_notice_card").assertDoesNotExist()
    }
}
