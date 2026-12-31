package com.tobus.data.preferences

import androidx.compose.runtime.Immutable
import com.tobus.BuildConfig
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LivePollInterval
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

@Immutable
data class ToBusBackupSummary(
    val exportedAtMillis: Long,
    val favoriteStopsCount: Int,
    val favoriteLinesCount: Int,
    val alertRulesCount: Int,
    val selectedLine: String,
)

@Immutable
data class ToBusConfigBackup(
    val schemaVersion: Int,
    val appVersion: String,
    val exportedAtMillis: Long,
    val settings: UserWidgetSettings,
    val favoriteStops: List<FavoriteStop>,
    val favoriteLines: List<String>,
    val stopArrivalAlertRules: List<StopArrivalAlertRule>,
) {
    val summary: ToBusBackupSummary
        get() = ToBusBackupSummary(
            exportedAtMillis = exportedAtMillis,
            favoriteStopsCount = favoriteStops.size,
            favoriteLinesCount = favoriteLines.size,
            alertRulesCount = stopArrivalAlertRules.size,
            selectedLine = settings.selectedLine,
        )

    /**
     * True when the restored configuration can only work with notifications allowed.
     * A backup is mostly restored on a new phone, where the permission was never asked: without
     * asking, the alerts look enabled and never ring.
     */
    val needsNotificationPermission: Boolean
        get() = settings.notifyFavoriteLineAlerts || stopArrivalAlertRules.any { it.enabled }
}

/**
 * Versioned JSON codec for exporting and importing user configuration backups (`.json`).
 *
 * Intentionally excludes ephemeral or device/launcher-bound state:
 * route/stop caches, active live-tracking states, last refresh timestamps,
 * alert fingerprint history, last user GPS fix, and per-`appWidgetId` bindings.
 */
object ToBusConfigBackupCodec {

    const val CURRENT_SCHEMA_VERSION = 1
    const val APP_IDENTIFIER = "ToBus"
    const val MAX_BACKUP_FILE_BYTES = 2 * 1024 * 1024

    fun suggestedBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowMillis))
        return "ToBus-backup-$dateStamp.json"
    }

    fun encodeToJson(
        settings: UserWidgetSettings,
        favoriteStops: List<FavoriteStop>,
        favoriteLines: List<String>,
        stopArrivalAlertRules: List<StopArrivalAlertRule>,
        nowMillis: Long = System.currentTimeMillis(),
        appVersion: String = BuildConfig.VERSION_NAME,
    ): String {
        val sanitizedSettings = sanitizeSettings(settings)
        val sanitizedStops = sanitizeFavoriteStops(favoriteStops)
        val sanitizedLines = sanitizeFavoriteLines(favoriteLines)
        val sanitizedRules = sanitizeAlertRules(stopArrivalAlertRules, nowMillis)

        val root = JSONObject()
            .put("schemaVersion", CURRENT_SCHEMA_VERSION)
            .put("app", APP_IDENTIFIER)
            .put("appVersion", appVersion)
            .put("exportedAtMillis", nowMillis)
            .put("settings", encodeSettings(sanitizedSettings))
            .put("favoriteStops", encodeFavoriteStops(sanitizedStops))
            .put("favoriteLines", encodeFavoriteLines(sanitizedLines))
            .put("stopArrivalAlertRules", encodeAlertRules(sanitizedRules))

        return root.toString(2)
    }

    fun parseFromJson(
        rawJson: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Result<ToBusConfigBackup> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    tr("Il file selezionato è vuoto.", "The selected file is empty."),
                ),
            )
        }

        val root = try {
            JSONObject(trimmed)
        } catch (_: JSONException) {
            return Result.failure(
                IllegalArgumentException(
                    tr("Il file non è un JSON valido.", "The file is not valid JSON."),
                ),
            )
        } catch (_: StackOverflowError) {
            return Result.failure(
                IllegalArgumentException(
                    tr("Il file JSON è troppo complesso o danneggiato.", "The JSON file is too deeply nested or corrupted."),
                ),
            )
        }

        val appName = root.optString("app", "").trim()
        if (appName != APP_IDENTIFIER) {
            return Result.failure(
                IllegalArgumentException(
                    tr(
                        "File non compatibile: non è un backup di ToBus.",
                        "Incompatible file: not a ToBus backup.",
                    ),
                ),
            )
        }

        val schemaVersion = root.optInt("schemaVersion", CURRENT_SCHEMA_VERSION)
            .takeIf { it >= 1 } ?: CURRENT_SCHEMA_VERSION
        val appVersion = root.optString("appVersion", "").trim()
        val exportedAtMillis = root.optLong("exportedAtMillis", 0L).coerceAtLeast(0L)

        val settings = parseSettings(root.optJSONObject("settings"))
        val favoriteStops = parseFavoriteStops(root.optJSONArray("favoriteStops"))
        val favoriteLines = parseFavoriteLines(root.optJSONArray("favoriteLines"))
        val alertRules = parseAlertRules(root.optJSONArray("stopArrivalAlertRules"), nowMillis)

        return Result.success(
            ToBusConfigBackup(
                schemaVersion = schemaVersion,
                appVersion = appVersion,
                exportedAtMillis = exportedAtMillis,
                settings = settings,
                favoriteStops = favoriteStops,
                favoriteLines = favoriteLines,
                stopArrivalAlertRules = alertRules,
            ),
        )
    }

    internal fun normalizeLineCode(rawLine: String): String? {
        val raw = rawLine.trim().uppercase()
        if (raw.isEmpty()) return null
        return GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
    }

    internal fun sanitizeSettings(settings: UserWidgetSettings): UserWidgetSettings {
        val normalizedLine = normalizeLineCode(settings.selectedLine).orEmpty()
        val safeLat = settings.fixedCamera.centerLat
            .takeIf { it.isFinite() && it in -90.0..90.0 } ?: CameraState.TURIN_CENTER_LAT
        val safeLon = settings.fixedCamera.centerLon
            .takeIf { it.isFinite() && it in -180.0..180.0 } ?: CameraState.TURIN_CENTER_LON
        val safeZoom = settings.fixedCamera.zoom
            .takeIf { it.isFinite() }
            ?.coerceIn(CameraState.MIN_ZOOM, CameraState.MAX_ZOOM) ?: 13.2
        return settings.copy(
            selectedLine = normalizedLine,
            fixedCamera = CameraState(
                centerLat = safeLat,
                centerLon = safeLon,
                zoom = safeZoom,
            ),
            widgetAnchorStopId = settings.widgetAnchorStopId?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    internal fun sanitizeFavoriteStops(stops: List<FavoriteStop>): List<FavoriteStop> {
        val result = ArrayList<FavoriteStop>(stops.size.coerceAtMost(ToBusPreferences.MAX_FAVORITES))
        for (st in stops) {
            val cleanId = st.stopId.trim()
            if (cleanId.isEmpty()) continue
            if (result.any { it.stopId.equals(cleanId, ignoreCase = true) }) continue
            val normalizedLine = if (st.lineCode.isNotBlank()) {
                normalizeLineCode(st.lineCode).orEmpty()
            } else {
                ""
            }
            val safeLat = st.lat.takeIf { it.isFinite() && it in -90.0..90.0 } ?: CameraState.TURIN_CENTER_LAT
            val safeLon = st.lon.takeIf { it.isFinite() && it in -180.0..180.0 } ?: CameraState.TURIN_CENTER_LON
            result.add(
                FavoriteStop(
                    stopId = cleanId,
                    stopCode = st.stopCode.trim().ifEmpty { cleanId },
                    name = st.name.trim().ifEmpty { "Fermata $cleanId" },
                    lat = safeLat,
                    lon = safeLon,
                    lineCode = normalizedLine,
                    directionId = st.directionId,
                    terminusName = st.terminusName?.trim()?.ifBlank { null },
                ),
            )
            if (result.size >= ToBusPreferences.MAX_FAVORITES) break
        }
        return result
    }

    internal fun sanitizeFavoriteLines(lines: List<String>): List<String> {
        val result = ArrayList<String>(lines.size.coerceAtMost(ToBusPreferences.MAX_FAVORITE_LINES))
        for (raw in lines) {
            val normalized = normalizeLineCode(raw) ?: continue
            if (result.none { it.equals(normalized, ignoreCase = true) }) {
                result.add(normalized)
            }
            if (result.size >= ToBusPreferences.MAX_FAVORITE_LINES) break
        }
        return result
    }

    internal fun sanitizeAlertRules(
        rules: List<StopArrivalAlertRule>,
        nowMillis: Long,
    ): List<StopArrivalAlertRule> {
        val result = ArrayList<StopArrivalAlertRule>(rules.size.coerceAtMost(ToBusPreferences.MAX_ARRIVAL_ALERT_RULES))
        for (rule in rules) {
            val id = rule.id.trim()
            val line = normalizeLineCode(rule.lineCode).orEmpty()
            val stopId = rule.stopId.trim()
            if (id.isEmpty() || line.isEmpty() || stopId.isEmpty()) continue
            if (result.any { it.id == id }) continue
            if (isExpiredOneShotRule(rule, nowMillis)) continue

            val defStart = rule.defaultWindow.startMinuteOfDay.coerceIn(0, 1434)
            val defEnd = rule.defaultWindow.endMinuteOfDay.coerceIn(defStart + TimeWindow.MIN_DURATION_MINUTES, 1440)
            val cleanDays = rule.daysOfWeek.filterTo(LinkedHashSet()) { it in 1..7 }
            val cleanPerDay = LinkedHashMap<Int, TimeWindow>()
            for ((day, win) in rule.perDayWindows) {
                if (day !in 1..7) continue
                val s = win.startMinuteOfDay.coerceIn(0, 1434)
                val e = win.endMinuteOfDay.coerceIn(s + TimeWindow.MIN_DURATION_MINUTES, 1440)
                cleanPerDay[day] = TimeWindow(s, e)
            }
            val safeLat = rule.lat.takeIf { it.isFinite() && it in -90.0..90.0 } ?: CameraState.TURIN_CENTER_LAT
            val safeLon = rule.lon.takeIf { it.isFinite() && it in -180.0..180.0 } ?: CameraState.TURIN_CENTER_LON

            result.add(
                rule.copy(
                    id = id,
                    lineCode = line,
                    stopId = stopId,
                    stopCode = rule.stopCode.trim().ifEmpty { stopId },
                    stopName = rule.stopName.trim().ifEmpty { "Fermata $stopId" },
                    terminusName = rule.terminusName?.trim()?.ifBlank { null },
                    lat = safeLat,
                    lon = safeLon,
                    daysOfWeek = cleanDays,
                    defaultWindow = TimeWindow(defStart, defEnd),
                    perDayWindows = cleanPerDay,
                    leadMinutes = rule.leadMinutes.coerceIn(3, 30),
                    oneShotStartEpochMillis = if (rule.isOneShot) rule.oneShotStartEpochMillis.coerceAtLeast(0L) else 0L,
                    oneShotEndEpochMillis = if (rule.isOneShot) rule.oneShotEndEpochMillis.coerceAtLeast(0L) else 0L,
                ),
            )
            if (result.size >= ToBusPreferences.MAX_ARRIVAL_ALERT_RULES) break
        }
        return result
    }

    private fun isExpiredOneShotRule(rule: StopArrivalAlertRule, nowMillis: Long): Boolean {
        if (!rule.isOneShot) return false
        return rule.oneShotEndEpochMillis <= 0L || rule.oneShotEndEpochMillis <= nowMillis
    }

    private fun encodeSettings(s: UserWidgetSettings): JSONObject {
        val categoriesArr = JSONArray()
        ServiceAlertCategory.entries
            .filter { it in s.notifyAlertCategories }
            .forEach { categoriesArr.put(it.id) }

        val fixedCamObj = JSONObject()
            .put("centerLat", s.fixedCamera.centerLat)
            .put("centerLon", s.fixedCamera.centerLon)
            .put("zoom", s.fixedCamera.zoom)

        return JSONObject()
            .put("selectedLine", s.selectedLine)
            .put("mapStyle", s.mapStyle.id)
            .put("autoMapStyle", s.autoMapStyle)
            .put("appVisualStyle", s.appVisualStyle.id)
            .put("cameraMode", s.cameraMode.id)
            .put("fixedCamera", fixedCamObj)
            .put("showVehicleLabels", s.showVehicleLabels)
            .put("showNearbyVehicles", s.showNearbyVehicles)
            .put("showRouteLine", s.showRouteLine)
            .put("showStopsOnMap", s.showStopsOnMap)
            .put("showDepotsOnMap", s.showDepotsOnMap)
            .put("colorByDirection", s.colorByDirection)
            .put("routeColorPalette", s.routeColorPalette.id)
            .put("showRouteInWidget", s.showRouteInWidget)
            .put("showFavoriteStopsInWidget", s.showFavoriteStopsInWidget)
            .put("hideInactiveInWidget", s.hideInactiveInWidget)
            .put("hideInactiveOnMap", s.hideInactiveOnMap)
            .put("refreshIntervalMinutes", s.refreshInterval.minutes)
            .put("dataSourceMode", s.dataSourceMode.id)
            .put("livePollIntervalSeconds", s.livePollInterval.seconds)
            .put("keepScreenOn", s.keepScreenOn)
            .put("showServiceAlerts", s.showServiceAlerts)
            .put("notifyFavoriteLineAlerts", s.notifyFavoriteLineAlerts)
            .put("notifyAlertCategories", categoriesArr)
            .put("widgetFramingRadius", s.widgetFramingRadius.id)
            .put("widgetDirectionFilter", s.widgetDirectionFilter.id)
            .put("widgetAnchorStopId", s.widgetAnchorStopId.orEmpty())
            .put("hasCompletedOnboarding", s.hasCompletedOnboarding)
    }

    private fun parseSettings(obj: JSONObject?): UserWidgetSettings {
        val defaults = UserWidgetSettings()
        if (obj == null) return defaults

        val selectedLine = if (obj.has("selectedLine") && !obj.isNull("selectedLine")) {
            normalizeLineCode(obj.optString("selectedLine", "")).orEmpty()
        } else {
            defaults.selectedLine
        }

        val camObj = obj.optJSONObject("fixedCamera")
        val fixedCamera = if (camObj != null) {
            val lat = camObj.optDouble("centerLat", defaults.fixedCamera.centerLat)
                .takeIf { it.isFinite() && it in -90.0..90.0 } ?: defaults.fixedCamera.centerLat
            val lon = camObj.optDouble("centerLon", defaults.fixedCamera.centerLon)
                .takeIf { it.isFinite() && it in -180.0..180.0 } ?: defaults.fixedCamera.centerLon
            val zoom = camObj.optDouble("zoom", defaults.fixedCamera.zoom)
                .takeIf { it.isFinite() }
                ?.coerceIn(CameraState.MIN_ZOOM, CameraState.MAX_ZOOM) ?: defaults.fixedCamera.zoom
            CameraState(centerLat = lat, centerLon = lon, zoom = zoom)
        } else {
            defaults.fixedCamera
        }

        val notifyCategories: Set<ServiceAlertCategory> = if (obj.has("notifyAlertCategories") && !obj.isNull("notifyAlertCategories")) {
            val arr = obj.optJSONArray("notifyAlertCategories")
            if (arr != null) {
                val parsed = LinkedHashSet<ServiceAlertCategory>()
                for (i in 0 until arr.length()) {
                    val token = arr.optString(i, "").trim()
                    val cat = ServiceAlertCategory.entries.firstOrNull { it.id.equals(token, ignoreCase = true) }
                    if (cat != null) parsed.add(cat)
                }
                parsed
            } else {
                defaults.notifyAlertCategories
            }
        } else {
            defaults.notifyAlertCategories
        }

        val anchorStopId = if (obj.has("widgetAnchorStopId") && !obj.isNull("widgetAnchorStopId")) {
            obj.optString("widgetAnchorStopId", "").trim().takeIf { it.isNotEmpty() }
        } else {
            defaults.widgetAnchorStopId
        }

        return UserWidgetSettings(
            selectedLine = selectedLine,
            mapStyle = MapStyle.fromId(optStringOrNull(obj, "mapStyle") ?: defaults.mapStyle.id),
            autoMapStyle = obj.optBoolean("autoMapStyle", defaults.autoMapStyle),
            appVisualStyle = AppVisualStyle.fromId(
                optStringOrNull(obj, "appVisualStyle") ?: defaults.appVisualStyle.id,
            ),
            cameraMode = WidgetCameraMode.fromId(optStringOrNull(obj, "cameraMode") ?: defaults.cameraMode.id),
            fixedCamera = fixedCamera,
            showVehicleLabels = obj.optBoolean("showVehicleLabels", defaults.showVehicleLabels),
            showNearbyVehicles = obj.optBoolean("showNearbyVehicles", defaults.showNearbyVehicles),
            showRouteLine = obj.optBoolean("showRouteLine", defaults.showRouteLine),
            showStopsOnMap = obj.optBoolean("showStopsOnMap", defaults.showStopsOnMap),
            showDepotsOnMap = obj.optBoolean("showDepotsOnMap", defaults.showDepotsOnMap),
            colorByDirection = obj.optBoolean("colorByDirection", defaults.colorByDirection),
            routeColorPalette = RouteColorPalette.fromId(
                optStringOrNull(obj, "routeColorPalette") ?: defaults.routeColorPalette.id,
            ),
            showRouteInWidget = obj.optBoolean("showRouteInWidget", defaults.showRouteInWidget),
            showFavoriteStopsInWidget = obj.optBoolean(
                "showFavoriteStopsInWidget",
                defaults.showFavoriteStopsInWidget,
            ),
            hideInactiveInWidget = obj.optBoolean("hideInactiveInWidget", defaults.hideInactiveInWidget),
            hideInactiveOnMap = obj.optBoolean("hideInactiveOnMap", defaults.hideInactiveOnMap),
            refreshInterval = RefreshInterval.fromMinutes(
                obj.optInt("refreshIntervalMinutes", defaults.refreshInterval.minutes),
            ),
            dataSourceMode = DataSourceMode.fromId(
                optStringOrNull(obj, "dataSourceMode") ?: defaults.dataSourceMode.id,
            ),
            livePollInterval = LivePollInterval.fromSeconds(
                obj.optInt("livePollIntervalSeconds", defaults.livePollInterval.seconds),
            ),
            keepScreenOn = obj.optBoolean("keepScreenOn", defaults.keepScreenOn),
            showServiceAlerts = obj.optBoolean("showServiceAlerts", defaults.showServiceAlerts),
            notifyFavoriteLineAlerts = obj.optBoolean(
                "notifyFavoriteLineAlerts",
                defaults.notifyFavoriteLineAlerts,
            ),
            notifyAlertCategories = notifyCategories,
            widgetFramingRadius = WidgetFramingRadius.fromId(
                optStringOrNull(obj, "widgetFramingRadius") ?: defaults.widgetFramingRadius.id,
            ),
            widgetDirectionFilter = WidgetDirectionFilter.fromId(
                optStringOrNull(obj, "widgetDirectionFilter") ?: defaults.widgetDirectionFilter.id,
            ),
            widgetAnchorStopId = anchorStopId,
            hasCompletedOnboarding = obj.optBoolean("hasCompletedOnboarding", true),
        )
    }

    private fun encodeFavoriteStops(stops: List<FavoriteStop>): JSONArray {
        val arr = JSONArray()
        for (st in stops) {
            arr.put(
                JSONObject()
                    .put("stopId", st.stopId)
                    .put("stopCode", st.stopCode)
                    .put("name", st.name)
                    .put("lat", st.lat)
                    .put("lon", st.lon)
                    .put("lineCode", st.lineCode)
                    .put("directionId", st.directionId)
                    .put("terminusName", st.terminusName.orEmpty()),
            )
        }
        return arr
    }

    private fun parseFavoriteStops(arr: JSONArray?): List<FavoriteStop> {
        if (arr == null) return emptyList()
        val parsed = ArrayList<FavoriteStop>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val stopId = obj.optString("stopId", "").trim()
            if (stopId.isEmpty()) continue
            parsed.add(
                FavoriteStop(
                    stopId = stopId,
                    stopCode = obj.optString("stopCode", stopId),
                    name = obj.optString("name", "Fermata $stopId"),
                    lat = obj.optDouble("lat", CameraState.TURIN_CENTER_LAT),
                    lon = obj.optDouble("lon", CameraState.TURIN_CENTER_LON),
                    lineCode = obj.optString("lineCode", ""),
                    directionId = obj.optInt("directionId", 0),
                    terminusName = optStringOrNull(obj, "terminusName"),
                ),
            )
        }
        return sanitizeFavoriteStops(parsed)
    }

    private fun encodeFavoriteLines(lines: List<String>): JSONArray {
        val arr = JSONArray()
        for (line in lines) {
            arr.put(line)
        }
        return arr
    }

    private fun parseFavoriteLines(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val parsed = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val raw = arr.optString(i, "").trim()
            if (raw.isNotEmpty()) parsed.add(raw)
        }
        return sanitizeFavoriteLines(parsed)
    }

    private fun encodeAlertRules(rules: List<StopArrivalAlertRule>): JSONArray {
        val arr = JSONArray()
        for (r in rules) {
            val daysArr = JSONArray()
            r.daysOfWeek.sorted().forEach { daysArr.put(it) }
            val perDayObj = JSONObject()
            for ((day, win) in r.perDayWindows.toSortedMap()) {
                perDayObj.put(
                    day.toString(),
                    JSONObject()
                        .put("startMinuteOfDay", win.startMinuteOfDay)
                        .put("endMinuteOfDay", win.endMinuteOfDay),
                )
            }
            val defaultWindowObj = JSONObject()
                .put("startMinuteOfDay", r.defaultWindow.startMinuteOfDay)
                .put("endMinuteOfDay", r.defaultWindow.endMinuteOfDay)

            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("enabled", r.enabled)
                    .put("lineCode", r.lineCode)
                    .put("stopId", r.stopId)
                    .put("stopCode", r.stopCode)
                    .put("stopName", r.stopName)
                    .put("directionId", r.directionId)
                    .put("terminusName", r.terminusName.orEmpty())
                    .put("lat", r.lat)
                    .put("lon", r.lon)
                    .put("daysOfWeek", daysArr)
                    .put("defaultWindow", defaultWindowObj)
                    .put("usePerDayWindows", r.usePerDayWindows)
                    .put("perDayWindows", perDayObj)
                    .put("leadMinutes", r.leadMinutes)
                    .put("notifyAllBusesInWindow", r.notifyAllBusesInWindow)
                    .put("isOneShot", r.isOneShot)
                    .put("oneShotStartEpochMillis", r.oneShotStartEpochMillis)
                    .put("oneShotEndEpochMillis", r.oneShotEndEpochMillis),
            )
        }
        return arr
    }

    private fun parseAlertRules(arr: JSONArray?, nowMillis: Long): List<StopArrivalAlertRule> {
        if (arr == null) return emptyList()
        val parsed = ArrayList<StopArrivalAlertRule>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val rawLine = obj.optString("lineCode", "").trim()
            val stopId = obj.optString("stopId", "").trim()
            if (id.isEmpty() || rawLine.isEmpty() || stopId.isEmpty()) continue

            val daysArr = obj.optJSONArray("daysOfWeek")
            val days = LinkedHashSet<Int>()
            if (daysArr != null) {
                for (j in 0 until daysArr.length()) {
                    val d = daysArr.optInt(j, -1)
                    if (d in 1..7) days.add(d)
                }
            }

            val defaultWinObj = obj.optJSONObject("defaultWindow")
            val defStart = defaultWinObj?.optInt("startMinuteOfDay", 12 * 60 + 45) ?: (12 * 60 + 45)
            val defEnd = defaultWinObj?.optInt("endMinuteOfDay", 13 * 60 + 5) ?: (13 * 60 + 5)

            val perDayObj = obj.optJSONObject("perDayWindows")
            val perDay = LinkedHashMap<Int, TimeWindow>()
            if (perDayObj != null) {
                val keys = perDayObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val isoDay = k.toIntOrNull() ?: continue
                    val wObj = perDayObj.optJSONObject(k) ?: continue
                    val s = wObj.optInt("startMinuteOfDay", defStart)
                    val e = wObj.optInt("endMinuteOfDay", defEnd)
                    if (isoDay in 1..7) {
                        perDay[isoDay] = TimeWindow(s, e)
                    }
                }
            }

            parsed.add(
                StopArrivalAlertRule(
                    id = id,
                    enabled = obj.optBoolean("enabled", true),
                    lineCode = rawLine,
                    stopId = stopId,
                    stopCode = obj.optString("stopCode", stopId),
                    stopName = obj.optString("stopName", "Fermata $stopId"),
                    directionId = obj.optInt("directionId", 0),
                    terminusName = optStringOrNull(obj, "terminusName"),
                    lat = obj.optDouble("lat", CameraState.TURIN_CENTER_LAT),
                    lon = obj.optDouble("lon", CameraState.TURIN_CENTER_LON),
                    daysOfWeek = days,
                    defaultWindow = TimeWindow(defStart, defEnd),
                    usePerDayWindows = obj.optBoolean("usePerDayWindows", false),
                    perDayWindows = perDay,
                    leadMinutes = obj.optInt("leadMinutes", StopArrivalAlertRule.DEFAULT_LEAD_MINUTES),
                    notifyAllBusesInWindow = obj.optBoolean("notifyAllBusesInWindow", false),
                    isOneShot = obj.optBoolean("isOneShot", false),
                    oneShotStartEpochMillis = obj.optLong("oneShotStartEpochMillis", 0L),
                    oneShotEndEpochMillis = obj.optLong("oneShotEndEpochMillis", 0L),
                ),
            )
        }
        return sanitizeAlertRules(parsed, nowMillis)
    }

    private fun optStringOrNull(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optString(key, "").trim().takeIf { it.isNotEmpty() }
    }
}
