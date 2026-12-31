package com.tobus.core

import com.tobus.data.model.transit.isTurinMetroLine
import com.tobus.data.model.transit.isTurinTramLine

/**
 * What kind of service a line is, for the sections of the line picker.
 *
 * Read from the code alone, because the lists of lines arrive from sources that do not always carry a type. Checked on the
 * 215 lines of the GTT timetable of 29/12/2026:
 * - night lines are one letter of the four night branches and a number (N04, S18, W60, E68): not "SE1", "VE2" or "STAR 1";
 * - suburban lines are the numbers from 1000 up (1068, 3432, 5150). The 74, run by the suburban branch, stays among the
 *   buses: for who waits at the stop it is one of the city numbers.
 * Everything else, named lines included (VEX, SPX, CP1, M1S), is a bus.
 */
enum class LineCategory { METRO, TRAM, BUS, NIGHT, SUBURBAN }

private val NIGHT_LINE_REGEX = Regex("^[NSWE][0-9]{1,2}$")
private const val FIRST_SUBURBAN_NUMBER = 1000

fun lineCategory(lineCode: String): LineCategory {
    val code = lineCode.trim().uppercase()
    val number = code.takeWhile { it.isDigit() }.toIntOrNull()
    return when {
        isTurinMetroLine(code) -> LineCategory.METRO
        isTurinTramLine(code) -> LineCategory.TRAM
        NIGHT_LINE_REGEX.matches(code) -> LineCategory.NIGHT
        number != null && number >= FIRST_SUBURBAN_NUMBER -> LineCategory.SUBURBAN
        else -> LineCategory.BUS
    }
}
