package com.tobus.data.realtime.feeds

import android.os.SystemClock
import android.util.Log
import com.tobus.core.awaitResponse
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import java.io.IOException
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class VehicleSourceResult(
    val snapshot: LiveFeedSnapshot?,
    val status: DataSourceStatus,
    val error: Exception?,
)

internal data class TripUpdatesSourceResult(
    val updates: List<TripDelayInfo>,
    val status: DataSourceStatus,
)

internal data class AlertsSourceResult(
    val alerts: List<ServiceAlertInfo>?,
    val status: DataSourceStatus,
    val longRunning: List<ServiceAlertInfo> = emptyList(),
)

/**
 * Encapsulates GTFS-RT HTTP feed fetching (GTT Official, BusOne Proxy, TripUpdates, Service Alerts)
 * and diagnostic status formatting for [GttRealtimeRepository].
 */
internal class GttRealtimeHttpFeeds(
    private val httpClient: OkHttpClient,
    private val userAgent: String,
) {
    suspend fun fetchVehicleSource(
        id: String,
        name: String,
        urls: List<String>,
        nowMillis: Long,
    ): VehicleSourceResult {
        val start = SystemClock.elapsedRealtime()
        var lastErr: Exception? = null
        for (url in urls) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/x-protobuf, application/octet-stream, */*")
                    .header("Cache-Control", "no-cache")
                if (url.contains("busone.app")) {
                    reqBuilder
                        .header("X-BusOne-Client", "ToBusTorino; tobus.support@gmail.com")
                        .header("X-BusOne-Use", "nonprofit")
                }
                val req = reqBuilder.build()

                httpClient.newCall(req).awaitResponse().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val bytes = resp.body?.bytes() ?: throw IOException("Corpo vuoto")
                    if (!GtfsRtProtobufParser.isValidFeedMessage(bytes)) throw IOException("Feed GTFS-RT non valido")
                    val snap = GtfsRtProtobufParser.parseFeedMessage(bytes, name, nowMillis)
                    val latency = SystemClock.elapsedRealtime() - start
                    return VehicleSourceResult(
                        snapshot = snap,
                        status = DataSourceStatus(
                            id = id,
                            name = name,
                            isOnline = true,
                            latencyMs = latency,
                            itemCount = snap.allVehicles.size,
                            detail = "${snap.allVehicles.size} mezzi · ${latency}ms",
                        ),
                        error = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Fonte $name fallita ($url): ${e.message}")
                lastErr = e
            }
        }
        val latency = SystemClock.elapsedRealtime() - start
        return VehicleSourceResult(
            snapshot = null,
            status = DataSourceStatus(
                id = id,
                name = name,
                isOnline = false,
                latencyMs = latency,
                itemCount = 0,
                detail = lastErr?.message?.take(36) ?: "Non raggiungibile",
            ),
            error = lastErr,
        )
    }

    suspend fun fetchTripUpdatesSource(): TripUpdatesSourceResult {
        val start = SystemClock.elapsedRealtime()
        for (url in TRIP_UPDATES_URLS) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/x-protobuf, application/octet-stream, */*")
                if (url.contains("busone.app")) {
                    reqBuilder
                        .header("X-BusOne-Client", "ToBusTorino; tobus.support@gmail.com")
                        .header("X-BusOne-Use", "nonprofit")
                }
                val req = reqBuilder.build()
                httpClient.newCall(req).awaitResponse().use { resp ->
                    if (!resp.isSuccessful) continue
                    val bytes = resp.body?.bytes() ?: continue
                    if (!GtfsRtProtobufParser.isValidFeedMessage(bytes)) continue
                    val list = GtfsRtProtobufParser.parseTripUpdates(bytes)
                    val latency = SystemClock.elapsedRealtime() - start
                    return TripUpdatesSourceResult(
                        updates = list,
                        status = DataSourceStatus(
                            id = "gtt_trip_updates",
                            name = "Ritardi & Corse",
                            isOnline = true,
                            latencyMs = latency,
                            itemCount = list.size,
                            detail = "${list.size} corse · ${latency}ms",
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "TripUpdates skip $url: ${e.message}")
            }
        }
        val latency = SystemClock.elapsedRealtime() - start
        return TripUpdatesSourceResult(
            updates = emptyList(),
            status = DataSourceStatus(
                id = "gtt_trip_updates",
                name = "Ritardi & Corse",
                isOnline = false,
                latencyMs = latency,
                itemCount = 0,
                detail = "Non disponibile",
            ),
        )
    }

    suspend fun fetchAlertsSource(cachedAlertsCount: Int): AlertsSourceResult {
        val start = SystemClock.elapsedRealtime()
        for (url in ALERTS_URLS) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/x-protobuf, application/octet-stream, */*")
                if (url.contains("busone.app")) {
                    reqBuilder
                        .header("X-BusOne-Client", "ToBusTorino; tobus.support@gmail.com")
                        .header("X-BusOne-Use", "nonprofit")
                }
                val req = reqBuilder.build()
                httpClient.newCall(req).awaitResponse().use { resp ->
                    if (!resp.isSuccessful) continue
                    val bytes = resp.body?.bytes() ?: continue
                    if (!GtfsRtProtobufParser.isValidFeedMessage(bytes)) continue
                    val rawList = GtfsRtProtobufParser.parseServiceAlerts(bytes)
                    val nowSec = System.currentTimeMillis() / 1000L
                    val list = ServiceAlertOrganizer.cleanAndDeduplicate(
                        rawAlerts = rawList,
                        nowEpochSeconds = nowSec,
                        maxHorizonDays = 7,
                    )
                    val latency = SystemClock.elapsedRealtime() - start
                    val capCount = list.count { it.isSingleVehicleCapacityNotice() }
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.ALERTS,
                        message = "Avvisi GTT scaricati: ${list.size} unici (su ${rawList.size} nel feed)",
                        detail = "${latency}ms · cap=$capCount · ${url.substringAfter("://").substringBefore("/")}",
                        severity = DiagSeverity.OK,
                    )
                    return AlertsSourceResult(
                        alerts = list,
                        status = DataSourceStatus(
                            id = "gtt_alerts",
                            name = "Avvisi GTT",
                            isOnline = true,
                            latencyMs = latency,
                            itemCount = list.size,
                            detail = "${list.size} avvisi attuali",
                        ),
                        longRunning = ServiceAlertOrganizer.longRunning(rawList, nowSec),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Alerts skip $url: ${e.message}")
            }
        }
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "Feed avvisi GTT non raggiungibile",
            detail = "cache=$cachedAlertsCount avvisi",
            severity = DiagSeverity.WARN,
        )
        return AlertsSourceResult(
            alerts = null,
            status = DataSourceStatus(
                id = "gtt_alerts",
                name = "Avvisi GTT",
                isOnline = false,
                latencyMs = SystemClock.elapsedRealtime() - start,
                itemCount = cachedAlertsCount,
                detail = "Offline",
            ),
        )
    }

    companion object {
        private const val TAG = "GttRealtimeRepo"

        val GTT_VP_URLS = listOf(
            "https://percorsieorari.gtt.to.it/das_gtfsrt/vehicle_position.aspx",
        )
        val BUSONE_VP_URLS = listOf(
            "https://proxy.busone.app/gtt/gtfs-rt/vehicle-positions.pb",
        )
        val TRIP_UPDATES_URLS = listOf(
            "https://percorsieorari.gtt.to.it/das_gtfsrt/trip_update.aspx",
            "https://percorsieorari.gtt.to.it/das_gtfsrt/trip_updates.aspx",
            "https://proxy.busone.app/gtt/gtfs-rt/trip-updates.pb",
        )
        val ALERTS_URLS = listOf(
            "https://percorsieorari.gtt.to.it/das_gtfsrt/alerts.aspx",
            "https://proxy.busone.app/gtt/gtfs-rt/service-alerts.pb",
        )
        /**
         * Stop boards and line catalog. It is the only MaTO address that answers questions: `mato.muoversiatorino.it`,
         * asked by 1.1.0 too, is just the web page (its server refuses every POST with 403, checked 24-25/12/2026).
         * Not for routes on the map: it also serves other Piedmont operators, whose lines share GTT numbers.
         */
        val MATO_GRAPHQL_ENDPOINTS = listOf("https://plan.muoversiatorino.it/otp/routers/mato/index/graphql")
        /** Only for routes when the GTT file cannot be downloaded (it has all 215 lines) and for refreshing depots by hand. */
        val OVERPASS_ENDPOINTS = listOf("https://overpass-api.de/api/interpreter")
    }
}
