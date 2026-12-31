package com.tobus

import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.notifications.FavoriteAlertNotifier
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Notices of the GTT feed of 25/12/2026 (shortened). Suspended lines and runs came with effect 7 "other" and were shown
 * as general info, which sends no notification; detours naming a car park were taken for lifts and ticket machines.
 */
class ServiceAlertCategoryFromTitleTest {

    private val now = 1_798_204_000L // 25/12/2026 14:06

    private fun notice(header: String, text: String, line: String, effect: Int) = ServiceAlertInfo(
        id = header,
        headerText = header,
        descriptionText = text,
        affectedLines = setOf(line),
        activePeriods = listOf(AlertTimeRange(now - 86_400L, null)),
        gtfsCause = 2,
        gtfsEffect = effect,
    )

    private val lineSuspended = notice("Linea 4154 temporaneamente sospesa", "Il giorno 25 dicembre 2026.", "4154", 7)
    private val runsSuspended = notice(
        "Linea 1085 corse sospese",
        "Giovedi’ 24 e giovedi' 31 dicembre 2026 Le seguenti corse saranno temporaneamente sospese:",
        "1085",
        7,
    )
    private val oneRunSuspended = notice(
        "Linea 3131 corsa sospesa",
        "Giovedi’ 24 e giovedi' 31 dicembre 2026 La seguente corsa sarà temporaneamente sospesa:",
        "3131",
        7,
    )
    private val detourAtCarPark = notice(
        "Linea 5145 Rivarolo - Ivrea deviata in entrambe le direzioni.",
        "Direzione Ivrea: da via Camillo Olivetti, via Bairo, corso Cavour, per ingresso nell’ area di parcheggio, segue percorso normale.",
        "5145",
        4,
    )

    @Test
    fun suspendedLinesAndRunsAreNotGeneralInfo() {
        assertEquals(ServiceAlertCategory.CRITICAL, lineSuspended.classifyCategory())
        assertEquals(ServiceAlertCategory.DISRUPTION, runsSuspended.classifyCategory())
        assertEquals(ServiceAlertCategory.DISRUPTION, oneRunSuspended.classifyCategory())
    }

    @Test
    fun whoFollowsTheLineIsTold() {
        val matched = FavoriteAlertNotifier.findNewFavoriteLineAlerts(
            alerts = listOf(lineSuspended, runsSuspended),
            favoriteLines = listOf("4154"),
            seenFingerprints = emptySet(),
            nowEpochSeconds = now,
            allowedCategories = ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES,
        )
        assertEquals(listOf(lineSuspended), matched.map { it.alert })
    }

    @Test
    fun aDetourAtACarParkIsADetour() {
        assertEquals(ServiceAlertCategory.DISRUPTION, detourAtCarPark.classifyCategory())
    }

    @Test
    fun theOthersKeepTheirPlace() {
        // Also in the feed that day: these run, or are about lifts
        val runsMade = notice("Linea 1511 Torino - Giaveno corse effettuate", "Il giorno 25 dicembre 2026: Corsa 1007N", "1511", 7)
        val lifts = notice("Situazione aggiornata ascensori metro.", "Tutti gli ascensori sono funzionanti.", "METRO", 7)
        val moved = notice("Linea 35 capolinea spostato", "Causa lavori stradali in via Artom.", "35", 7)
        val stop = notice("Fermata n. 1276 \"Vercelli\" temporaneamente sospesa", "Causa lavori edili", "50", 8)
        assertEquals(ServiceAlertCategory.INFO, runsMade.classifyCategory())
        assertEquals(ServiceAlertCategory.NOTICE, lifts.classifyCategory())
        assertEquals(ServiceAlertCategory.DISRUPTION, moved.classifyCategory())
        assertEquals(ServiceAlertCategory.DISRUPTION, stop.classifyCategory())
    }
}
