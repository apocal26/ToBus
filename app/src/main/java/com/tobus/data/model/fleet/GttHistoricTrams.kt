// Historical metadata for Turin vintage trams and heritage Line 7.
package com.tobus.data.model.fleet

import com.tobus.core.GttIdentifiers
import com.tobus.core.isTurinTramLine
import com.tobus.core.tr

object GttHistoricTrams {

    /** Verified metadata for Turin's historic trams and heritage Line 7. */
    data class HistoricTramInfo(
        val badgeLabel: String,
        val ticketTitle: String,
        val ticketSubtitle: String,
        val stampText: String,
        val detailText: String,
    )

    /**
     * Resolves verified historical metadata for Turin trams:
     * - Dedicated heritage fleet IDs (116, 502, 2592, 2595, 2598, 3104, 3203, 3279) are ONLY
     *   matched on tramway lines so they never collide with modern bus numbering ranges.
     * - Series 2800 (2800..2902) is split accurately into 1st subseries (`2800..2857`, 1958-1960)
     *   and 2nd subseries (`2858..2902`, 1982-1983), with specific notes for restored cars 2847/2848.
     * - Heritage Line 7 (inaugurated 2011) is accurately tagged without attributing "1958" to it.
     */
    fun resolveHistoricTramInfo(lineCode: String?, rawLabel: String): HistoricTramInfo? {
        val num = rawLabel.trim().filter { it.isDigit() }.toIntOrNull()
        val normalizedLine = lineCode?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { GttIdentifiers.normalizeGttLineCode(it) }
        val isLine7 = normalizedLine == "7"
        val isOnTramLine = isTurinTramLine(normalizedLine)
        val ticketTitle = if (isLine7) {
            tr("TORINO · LINEA 7 STORICA", "TURIN · HISTORIC LINE 7")
        } else {
            tr("TORINO · TRAM STORICO", "TURIN · VINTAGE TRAM")
        }
        val line7PrefixIt = if (isLine7) "Linea 7 (dal 2011) · " else ""
        val line7PrefixEn = if (isLine7) "Line 7 (since 2011) · " else ""
        fun capIfStandalone(text: String): String =
            if (isLine7) text else text.replaceFirstChar { it.uppercaseChar() }

        // Verified ATTS/GTT heritage single cars — gated strictly to tramway lines to avoid bus ID collisions
        if (isOnTramLine && num != null) {
            when (num) {
                116 -> return HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Diatto Due Assi · 1911", "Diatto Two-Axle · 1911"),
                    stampText = "1911",
                    detailText = tr(
                        capIfStandalone("${line7PrefixIt}vettura 116 del 1911, la più antica circolante a Torino"),
                        capIfStandalone("${line7PrefixEn}car 116 from 1911, Turin's oldest operating tram"),
                    ),
                )
                502 -> return HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Storica Due Assi · 1924", "Historic Two-Axle · 1924"),
                    stampText = "1924",
                    detailText = tr(
                        capIfStandalone("${line7PrefixIt}motrice storica a due assi costruita nel 1924"),
                        capIfStandalone("${line7PrefixEn}historic two-axle tram built in 1924"),
                    ),
                )
                2592, 2595, 2598 -> return HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Serie 2500 · 1933", "2500-Series · 1933"),
                    stampText = "1933",
                    detailText = tr(
                        capIfStandalone("${line7PrefixIt}motrice a carrelli serie 2500 del 1933"),
                        capIfStandalone("${line7PrefixEn}2500-series bogie tram built in 1933"),
                    ),
                )
                3104 -> return HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Motrice 3104 · 1949", "Car 3104 · 1949"),
                    stampText = "1949",
                    detailText = tr(
                        capIfStandalone("${line7PrefixIt}motrice storica del 1949 restaurata da ATTS e GTT"),
                        capIfStandalone("${line7PrefixEn}1949 historic tram restored by ATTS and GTT"),
                    ),
                )
                3203, 3279 -> return HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Elettromotrice · Anni '50", "Bogie Tram · 1950s"),
                    stampText = "1950s",
                    detailText = tr(
                        capIfStandalone("${line7PrefixIt}elettromotrice storica a carrelli degli anni '50"),
                        capIfStandalone("${line7PrefixEn}1950s historic bogie tramcar"),
                    ),
                )
            }
        }

        // Real GTT 2800 series (2800..2902) — split accurately between 1st (1958-60) and 2nd (1982-83) subseries
        if (num != null && num in 2800..2902) {
            return when {
                num == 2847 -> HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Serie 2800 · Restauro ATTS", "2800-Series · ATTS Restored"),
                    stampText = "1960",
                    detailText = tr(
                        capIfStandalone("${line7PrefixIt}motrice 2847 (1960), restaurata allo stato d'origine del 1959"),
                        capIfStandalone("${line7PrefixEn}car 2847 (1960), restored to 1959 original livery"),
                    ),
                )
                num == 2848 -> HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Serie 2800 · 1ª Sottoserie", "2800-Series · 1st Subseries"),
                    stampText = "1959",
                    detailText = tr(
                        if (isLine7) {
                            "Linea 7 · motrice 2848 (1959–60, Off. Moncenisio) · livrea storica dal 2011"
                        } else {
                            "Motrice 2848 (1959–60, Off. Moncenisio) · livrea storica dal 2011"
                        },
                        if (isLine7) {
                            "Line 7 · car 2848 (1959–60, Off. Moncenisio) · heritage livery since 2011"
                        } else {
                            "Car 2848 (1959–60, Off. Moncenisio) · heritage livery since 2011"
                        },
                    ),
                )
                num in 2800..2857 -> HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Serie 2800 · 1ª Sottoserie", "2800-Series · 1st Subseries"),
                    stampText = "58-60",
                    detailText = tr(
                        capIfStandalone("${line7PrefixIt}articolata serie 2800 (1ª sottoserie, 1958–1960)"),
                        capIfStandalone("${line7PrefixEn}articulated 2800-series (1st subseries, 1958–1960)"),
                    ),
                )
                else -> HistoricTramInfo(
                    badgeLabel = tr("Storico", "Vintage"),
                    ticketTitle = ticketTitle,
                    ticketSubtitle = tr("Serie 2800 · 2ª Sottoserie", "2800-Series · 2nd Subseries"),
                    stampText = "82-83",
                    detailText = tr(
                        capIfStandalone("${line7PrefixIt}articolata serie 2800 (2ª sottoserie, 1982–1983)"),
                        capIfStandalone("${line7PrefixEn}articulated 2800-series (2nd subseries, 1982–1983)"),
                    ),
                )
            }
        }

        if (isLine7) {
            return HistoricTramInfo(
                badgeLabel = tr("Storico", "Vintage"),
                ticketTitle = ticketTitle,
                ticketSubtitle = tr("Circolare Storica · GTT/ATTS", "Heritage Circle · GTT/ATTS"),
                stampText = "2011",
                detailText = tr(
                    "Linea 7 storica inaugurata nel 2011 · capolinea Piazza Castello",
                    "Historic Line 7 launched in 2011 · Piazza Castello terminus",
                ),
            )
        }

        return null
    }
}
