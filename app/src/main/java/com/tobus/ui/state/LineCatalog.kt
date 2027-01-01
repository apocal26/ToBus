package com.tobus.ui.state

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.transit.LineSummary

/**
 * True while no line list could be loaded. The metro does not count: the app always adds it by itself, so without a
 * connection it was the only tile and the picker said "1 lines available" instead of explaining and offering a retry.
 */
internal fun isLineCatalogMissing(lines: List<LineSummary>): Boolean =
    lines.all { it.lineCode.equals(GttIdentifiers.LINE_CODE_METRO, ignoreCase = true) }
