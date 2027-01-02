// Gives back its real line to a vehicle that GTT's positions label with the sister line.
package com.tobus.data.realtime.merge

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TripDelayInfo

/**
 * GTT sends the position of most buses of the 72/ with the line "72", while its own TripUpdates tie the same bus to a run of
 * the 72/. The map of the 72/ stayed almost empty, and at stop 2319 (Segantini), which only the 72 serves, the card gave the
 * time of a 72/ that turns off 200 m before it: 13 times on 02/01/2027, about ten minutes too early.
 *
 * Measured on six recordings (27/12/2026-02/01/2027) by looking at the road each bus then took: of 129 runs in
 * contradiction, 113 went the way of the 72/, 2 the way of the 72, and 14 stayed where the two lines share the road.
 *
 * The rule is a list on purpose. The same contradiction exists on 59 and 59/, but there the only run that tells them apart
 * followed the 59: a new pair goes in only after the same measure.
 */
internal object GttLineFromRun {

    /** Line written on the position -> line whose runs are to be believed instead. Codes as in [BusVehicle.lineCode]. */
    private val SISTER_LINES = mapOf("72" to "72B")

    /** The same limit as the direction taken from the run: GTT keeps publishing the run of a vehicle that went silent. */
    private const val RUN_MAX_AGE_SEC = 600L

    /** Lines whose runs have to be in memory for [correct] to work. */
    val linesToLoad: Collection<String> = SISTER_LINES.values

    fun concerns(lineCode: String): Boolean =
        SISTER_LINES.any { (from, to) -> from.equals(lineCode, ignoreCase = true) || to.equals(lineCode, ignoreCase = true) }

    /**
     * Moves a vehicle to the sister line only when its last departed run is in [runsOf] that line, i.e. in GTT's timetable.
     * A run still to depart does not count: GTT ties it to the bus while this is finishing the previous one. Without runs,
     * without timetable or with an old answer nothing changes.
     *
     * @param runsOf direction of every run (normalized trip id) of a line, null or empty when the timetable is not ready.
     */
    fun correct(
        vehicles: List<BusVehicle>,
        activeTripUpdates: List<TripDelayInfo>,
        nowMillis: Long,
        runsOf: (String) -> Map<String, Int>?,
    ): List<BusVehicle> {
        if (activeTripUpdates.isEmpty() || vehicles.none { it.lineCode in SISTER_LINES }) return vehicles
        val runsBySister = SISTER_LINES.values.associateWith { runsOf(it).orEmpty() }
        if (runsBySister.values.all { it.isEmpty() }) return vehicles

        val nowSec = nowMillis / 1000L
        val departedRunByVehicle = activeTripUpdates
            .filter { run ->
                run.vehicleId != null &&
                    run.startEpochSeconds != null && run.startEpochSeconds <= nowSec &&
                    nowSec - run.timestampSeconds <= RUN_MAX_AGE_SEC
            }
            .sortedBy { it.startEpochSeconds }
            .associateBy { it.vehicleId } // the last one departed wins

        return vehicles.map { bus ->
            val sister = SISTER_LINES[bus.lineCode] ?: return@map bus
            val tripId = GttIdentifiers.normalizeTripId(departedRunByVehicle[GttIdentifiers.canonicalFleetId(bus.vehicleId)]?.tripId)
                ?: return@map bus
            val direction = runsBySister[sister]?.get(tripId) ?: return@map bus
            bus.copy(lineCode = sister, rawRouteId = sister + "U", tripId = tripId, directionId = direction)
        }
    }
}
