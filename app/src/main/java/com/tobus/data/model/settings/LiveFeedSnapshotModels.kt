// Live realtime feed snapshot and service outage report models.
package com.tobus.data.model.settings

import androidx.compose.runtime.Immutable
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.model.transit.LineSummary

enum class GttOutageKind(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
) {
    SERVERS_UNREACHABLE("servers_unreachable", "Server GTT irraggiungibili", "GTT servers unreachable"),
    CITYWIDE_STALE_FEED("citywide_stale_feed", "Dati GTT non aggiornati", "Outdated GTT feed"),
    CITYWIDE_FROZEN_FLEET("citywide_frozen_fleet", "GPS fermi su tutta la rete", "Network-wide frozen GPS"),
    OFFICIAL_GPS_EMPTY_PARTIAL("official_gps_empty_partial", "Posizioni bus parziali", "Partial bus positions");

    val labelIt: String
        get() = tr(itLabel, enLabel)
}

@Immutable
data class GttDataOutageReport(
    val kind: GttOutageKind,
    val title: String,
    val detail: String,
    val detectedAtMillis: Long,
    val isSimulated: Boolean = false,
) {
    val stableKey: String
        get() = "${kind.id}:${if (isSimulated) "sim" else "live"}"
}

data class LiveFeedSnapshot(
    val feedTimestampSeconds: Long,
    val fetchedAtMillis: Long,
    val allVehicles: List<BusVehicle>,
    val availableLines: List<LineSummary>,
    val sourceStatuses: List<DataSourceStatus> = emptyList(),
    val alerts: List<ServiceAlertInfo> = emptyList(),
    val outageReport: GttDataOutageReport? = null,
    val healthyOfficialGtfsOnline: Boolean = false,
)
