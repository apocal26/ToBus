package com.tobus.data.model.arrivalalerts

import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop

/** Request payload to open the one-shot arrival alert sheet for a stop and line. */
data class QuickOneShotAlertRequest(
    val stop: TransitStop,
    val lineCode: String,
    val headsign: String?,
    val lineArrivals: List<StopArrival>,
    val preselectedArrivalEpochSeconds: Long? = null,
    val preselectedArrivalClockLabel: String? = null,
)
