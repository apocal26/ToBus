package com.tobus

import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.ui.state.AlertNotificationsCoordinator
import com.tobus.widget.FavoriteAlertsWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Which notices concern line 4, said by the three that decide it: the app (red bell and stop card), the widget, the notifications. They use
 * three different rules and do not always agree: it is how they are today, side by side so that nobody merges them believing them the same.
 */
@RunWith(RobolectricTestRunner::class)
class AlertLineMatchingTest {
    private val now = System.currentTimeMillis() / 1000L

    private fun whoTells(lines: Set<String>, title: String, text: String = "", from: Long = now - 60, to: Long = now + 86_400): String {
        val alert = ServiceAlertInfo("a", title, text, lines, listOf(AlertTimeRange(from, to)))
        return listOfNotNull(
            "app".takeIf { AlertNotificationsCoordinator.filterAlertsForLine(listOf(alert), "4").isNotEmpty() },
            "widget".takeIf { FavoriteAlertsWidgetProvider.buildAlertRows(listOf(alert), listOf("4"), now).isNotEmpty() },
            FavoriteAlertNotifier.findNewFavoriteLineAlerts(listOf(alert), listOf("4"), emptySet(), now).firstOrNull()?.let { "notifica ${it.matchedLines.joinToString()}" },
        ).joinToString(", ").ifEmpty { "nessuno" }
    }

    @Test
    fun `who tells line 4 about each kind of notice`() {
        val detour = "Linea 4 deviata per lavori"
        val ten = (1..12).map { "$it" }.toSet()
        val table = listOf(
            "la linea è nell'elenco" to whoTells(setOf("4"), "Deviazione per lavori"),
            "la linea è nell'elenco, scritta con spazi" to whoTells(setOf(" 4 "), "Deviazione per lavori"),
            "un'altra linea nell'elenco, la 4 nel testo" to whoTells(setOf("9"), detour),
            "elenco vuoto, la 4 nel titolo" to whoTells(emptySet(), detour),
            "elenco vuoto, la 4 nel testo" to whoTells(emptySet(), "Lavori in corso Unione", "Le linee 4 e 63 deviano."),
            "elenco vuoto, la 40 nel testo" to whoTells(emptySet(), "Linea 40 deviata per lavori"),
            "elenco \"?\", la 4 nel testo" to whoTells(setOf("?"), detour),
            "elenco \"?\", nessuna linea nel testo" to whoTells(setOf("?"), "Lavori in corso Unione"),
            "dodici linee, la 4 non nel testo" to whoTells(ten, "Deviazione per la maratona"),
            "dodici linee, la 4 nel testo" to whoTells(ten, "Linee 4 e 9 deviate per la maratona"),
            "sciopero di tutta la rete" to whoTells(emptySet(), "Sciopero di 24 ore", "Sciopero del trasporto pubblico su tutta la rete GTT."),
            "finito ieri" to whoTells(setOf("4"), detour, from = now - 200_000, to = now - 86_400),
            "tra tre giorni" to whoTells(setOf("4"), detour, from = now + 3 * 86_400, to = now + 4 * 86_400),
            "tra dieci giorni" to whoTells(setOf("4"), detour, from = now + 10 * 86_400, to = now + 11 * 86_400),
        )
        assertEquals(EXPECTED.trimIndent(), table.joinToString("\n") { (case, who) -> "$case: $who" })
    }

    private companion object {
        const val EXPECTED = """
            la linea è nell'elenco: app, widget, notifica 4
            la linea è nell'elenco, scritta con spazi: widget, notifica 4
            un'altra linea nell'elenco, la 4 nel testo: nessuno
            elenco vuoto, la 4 nel titolo: app, widget, notifica 4
            elenco vuoto, la 4 nel testo: app, widget, notifica 4
            elenco vuoto, la 40 nel testo: nessuno
            elenco "?", la 4 nel testo: widget
            elenco "?", nessuna linea nel testo: nessuno
            dodici linee, la 4 non nel testo: app, widget
            dodici linee, la 4 nel testo: app, widget, notifica 4
            sciopero di tutta la rete: notifica RETE_GTT
            finito ieri: app
            tra tre giorni: app, widget, notifica 4
            tra dieci giorni: app
        """
    }
}
