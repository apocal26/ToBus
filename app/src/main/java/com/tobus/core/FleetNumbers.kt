package com.tobus.core

/**
 * Returns true when [rawLabel] falls into one of Turin GTT's active or historic tram series
 * (2800-2902 motrici articolate, 5000-5053, 6000-6054 Alstom Cityway, 8001-8070 Hitachi Rail).
 */
fun isTramFleetNumber(rawLabel: String): Boolean {
    val num = rawLabel.trim().filter { it.isDigit() }.toIntOrNull() ?: return false
    return num in 2800..2902 ||
        num in 5000..5053 ||
        num in 6000..6054 ||
        num in 8001..8070
}
