package com.tobus.core


/**
 * The part of the world the map shows. The stops of the GTT timetable of 24/12/2026 go from Mondovi' (44.385) to Piamprato
 * (45.554) and from Bussoleno (7.144) to Casale (8.460); 15-20 km are left around them, for lines and detours to come.
 */
internal object ServiceArea {
    const val SOUTH = 44.22
    const val NORTH = 45.72
    const val WEST = 6.92
    const val EAST = 8.68

    fun contains(lat: Double, lon: Double): Boolean = lat in SOUTH..NORTH && lon in WEST..EAST
}
