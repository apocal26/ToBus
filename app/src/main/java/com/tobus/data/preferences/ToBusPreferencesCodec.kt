package com.tobus.data.preferences

import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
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
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.model.transit.FavoriteStop
import org.json.JSONArray
import org.json.JSONObject

internal fun ToBusPreferences.normalizeLineCode(rawLine: String): String? {
    val raw = rawLine.trim().uppercase()
    if (raw.isEmpty()) return null
    return com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(raw)
        .takeIf { it.isNotBlank() && it != "?" } ?: raw
}

internal fun ToBusPreferences.serializeWidgetMapConfigJson(config: WidgetMapConfig): String = JSONObject()
    .put("line", config.lineCode)
    .put("dir", config.directionFilter.id)
    .put("cam", config.cameraMode?.id.orEmpty())
    .put("rad", config.framingRadius?.id.orEmpty())
    .put("stopId", config.anchorStopId.orEmpty())
    .put("theme", config.themeMode.id)
    .toString()

internal fun ToBusPreferences.parseWidgetMapConfigJson(raw: String): WidgetMapConfig? = runCatching {
    val obj = JSONObject(raw)
    val line = normalizeLineCode(obj.optString("line", "")) ?: return null
    val dir = WidgetDirectionFilter.fromId(obj.optString("dir", WidgetDirectionFilter.BOTH.id))
    val camRaw = obj.optString("cam", "").trim()
    val cam = camRaw.takeIf { it.isNotEmpty() }?.let { WidgetCameraMode.fromId(it) }
    val radRaw = obj.optString("rad", "").trim()
    val rad = radRaw.takeIf { it.isNotEmpty() }?.let { WidgetFramingRadius.fromId(it) }
    val stopId = obj.optString("stopId", "").trim().takeIf { it.isNotEmpty() }
    val themeMode = WidgetThemeMode.fromId(obj.optString("theme", WidgetThemeMode.AUTO.id))
    WidgetMapConfig(
        lineCode = line,
        directionFilter = dir,
        cameraMode = cam,
        framingRadius = rad,
        anchorStopId = stopId,
        themeMode = themeMode,
    )
}.getOrNull()

internal fun ToBusPreferences.serializeWidgetStopConfigJson(config: WidgetStopConfig): String {
    val arr = JSONArray()
    config.selectedLines
        .mapNotNull { normalizeLineCode(it) }
        .distinct()
        .sorted()
        .forEach { arr.put(it) }
    return JSONObject()
        .put("stopId", config.stopId?.trim().orEmpty())
        .put("lines", arr)
        .toString()
}

internal fun ToBusPreferences.parseWidgetStopConfigJson(raw: String): WidgetStopConfig? = runCatching {
    val obj = JSONObject(raw)
    val stopId = obj.optString("stopId", "").trim().takeIf { it.isNotEmpty() }
    val linesArr = obj.optJSONArray("lines")
    val lines = LinkedHashSet<String>()
    if (linesArr != null) {
        for (i in 0 until linesArr.length()) {
            val cleaned = normalizeLineCode(linesArr.optString(i, ""))
            if (cleaned != null) lines.add(cleaned)
        }
    }
    WidgetStopConfig(
        stopId = stopId,
        selectedLines = lines,
    )
}.getOrNull()

internal fun ToBusPreferences.readSettings(): UserWidgetSettings {
    val rawSelected = prefs.getString(ToBusPreferences.KEY_LINE, "")?.trim()?.uppercase().orEmpty()
    val migratedSelected = if (rawSelected.isNotEmpty()) {
        com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(rawSelected)
            .takeIf { it.isNotBlank() && it != "?" } ?: rawSelected
    } else {
        ""
    }
    return UserWidgetSettings(
        selectedLine = migratedSelected,
        mapStyle = MapStyle.fromId(prefs.getString(ToBusPreferences.KEY_MAP_STYLE, MapStyle.DARK.id)),
        autoMapStyle = prefs.getBoolean(ToBusPreferences.KEY_AUTO_MAP_STYLE, true),
        appVisualStyle = AppVisualStyle.fromId(
            prefs.getString(ToBusPreferences.KEY_APP_VISUAL_STYLE, AppVisualStyle.LIQUID_GLASS.id),
        ),
        cameraMode = WidgetCameraMode.fromId(
            prefs.getString(ToBusPreferences.KEY_CAMERA_MODE, WidgetCameraMode.AUTO_FIT_BUSES.id),
        ),
        fixedCamera = CameraState(
            centerLat = java.lang.Double.longBitsToDouble(
                prefs.getLong(ToBusPreferences.KEY_FIXED_LAT, java.lang.Double.doubleToRawLongBits(CameraState.TURIN_CENTER_LAT)),
            ).takeIf { it.isFinite() } ?: CameraState.TURIN_CENTER_LAT,
            centerLon = java.lang.Double.longBitsToDouble(
                prefs.getLong(ToBusPreferences.KEY_FIXED_LON, java.lang.Double.doubleToRawLongBits(CameraState.TURIN_CENTER_LON)),
            ).takeIf { it.isFinite() } ?: CameraState.TURIN_CENTER_LON,
            zoom = (java.lang.Double.longBitsToDouble(
                prefs.getLong(ToBusPreferences.KEY_FIXED_ZOOM, java.lang.Double.doubleToRawLongBits(13.2)),
            ).takeIf { it.isFinite() } ?: 13.2).coerceIn(CameraState.MIN_ZOOM, CameraState.MAX_ZOOM),
        ),
        showVehicleLabels = prefs.getBoolean(ToBusPreferences.KEY_SHOW_LABELS, false),
        showNearbyVehicles = prefs.getBoolean(ToBusPreferences.KEY_SHOW_NEARBY_VEHICLES, true),
        showRouteLine = prefs.getBoolean(ToBusPreferences.KEY_SHOW_ROUTE, true),
        showStopsOnMap = prefs.getBoolean(ToBusPreferences.KEY_SHOW_STOPS_MAP, true),
        showDepotsOnMap = prefs.getBoolean(ToBusPreferences.KEY_SHOW_DEPOTS_MAP, true),
        colorByDirection = prefs.getBoolean(ToBusPreferences.KEY_COLOR_BY_DIR, true),
        routeColorPalette = RouteColorPalette.fromId(
            prefs.getString(ToBusPreferences.KEY_ROUTE_COLOR_PALETTE, RouteColorPalette.TURIN_GOLD.id),
        ),
        showRouteInWidget = prefs.getBoolean(ToBusPreferences.KEY_SHOW_ROUTE_WIDGET, true),
        showFavoriteStopsInWidget = prefs.getBoolean(ToBusPreferences.KEY_SHOW_FAV_STOPS_WIDGET, true),
        hideInactiveInWidget = prefs.getBoolean(ToBusPreferences.KEY_HIDE_INACTIVE_WIDGET, true),
        refreshInterval = RefreshInterval.fromMinutes(prefs.getInt(ToBusPreferences.KEY_REFRESH_MIN, 5)),
        dataSourceMode = DataSourceMode.fromId(prefs.getString(ToBusPreferences.KEY_DATA_SOURCE_MODE, DataSourceMode.AUTO.id)),
        livePollInterval = LivePollInterval.fromSeconds(prefs.getInt(ToBusPreferences.KEY_LIVE_POLL_SEC, LivePollInterval.SEC_25.seconds)),
        keepScreenOn = prefs.getBoolean(ToBusPreferences.KEY_KEEP_SCREEN_ON, false),
        showServiceAlerts = prefs.getBoolean(ToBusPreferences.KEY_SHOW_SERVICE_ALERTS, true),
        notifyFavoriteLineAlerts = prefs.getBoolean(ToBusPreferences.KEY_NOTIFY_FAVORITE_ALERTS, false),
        notifyAlertCategories = readNotifyAlertCategories(),
        hideInactiveOnMap = prefs.getBoolean(ToBusPreferences.KEY_HIDE_INACTIVE_MAP, false),
        widgetFramingRadius = WidgetFramingRadius.fromId(
            prefs.getString(ToBusPreferences.KEY_WIDGET_FRAMING_RADIUS, WidgetFramingRadius.BALANCED.id),
        ),
        widgetDirectionFilter = WidgetDirectionFilter.fromId(
            prefs.getString(ToBusPreferences.KEY_WIDGET_DIRECTION_FILTER, WidgetDirectionFilter.BOTH.id),
        ),
        widgetAnchorStopId = prefs.getString(ToBusPreferences.KEY_WIDGET_ANCHOR_STOP_ID, null)?.trim()?.takeIf { it.isNotEmpty() },
        hasCompletedOnboarding = if (prefs.contains(ToBusPreferences.KEY_HAS_COMPLETED_ONBOARDING)) {
            prefs.getBoolean(ToBusPreferences.KEY_HAS_COMPLETED_ONBOARDING, false)
        } else {
            migratedSelected.isNotEmpty() ||
                readFavoriteLines().isNotEmpty() ||
                readFavoriteStops().isNotEmpty() ||
                readStopArrivalAlertRules().isNotEmpty()
        },
    )
}

internal fun ToBusPreferences.readNotifyAlertCategories(): Set<ServiceAlertCategory> {
    if (!prefs.contains(ToBusPreferences.KEY_NOTIFY_ALERT_CATEGORIES)) {
        return ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES
    }
    val raw = prefs.getString(ToBusPreferences.KEY_NOTIFY_ALERT_CATEGORIES, null)
        ?: return ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES
    if (raw.isBlank()) return emptySet()
    return raw.split(',')
        .mapNotNull { token ->
            val clean = token.trim()
            ServiceAlertCategory.entries.firstOrNull { it.id.equals(clean, ignoreCase = true) }
        }
        .toSet()
}

internal fun ToBusPreferences.saveSettings(s: UserWidgetSettings) {
    prefs.edit()
        .putString(ToBusPreferences.KEY_LINE, s.selectedLine.trim().uppercase())
        .putString(ToBusPreferences.KEY_MAP_STYLE, s.mapStyle.id)
        .putBoolean(ToBusPreferences.KEY_AUTO_MAP_STYLE, s.autoMapStyle)
        .putString(ToBusPreferences.KEY_APP_VISUAL_STYLE, s.appVisualStyle.id)
        .putString(ToBusPreferences.KEY_CAMERA_MODE, s.cameraMode.id)
        .putLong(ToBusPreferences.KEY_FIXED_LAT, java.lang.Double.doubleToRawLongBits(s.fixedCamera.centerLat))
        .putLong(ToBusPreferences.KEY_FIXED_LON, java.lang.Double.doubleToRawLongBits(s.fixedCamera.centerLon))
        .putLong(ToBusPreferences.KEY_FIXED_ZOOM, java.lang.Double.doubleToRawLongBits(s.fixedCamera.zoom))
        .putBoolean(ToBusPreferences.KEY_SHOW_LABELS, s.showVehicleLabels)
        .putBoolean(ToBusPreferences.KEY_SHOW_NEARBY_VEHICLES, s.showNearbyVehicles)
        .putBoolean(ToBusPreferences.KEY_SHOW_ROUTE, s.showRouteLine)
        .putBoolean(ToBusPreferences.KEY_SHOW_STOPS_MAP, s.showStopsOnMap)
        .putBoolean(ToBusPreferences.KEY_SHOW_DEPOTS_MAP, s.showDepotsOnMap)
        .putBoolean(ToBusPreferences.KEY_COLOR_BY_DIR, s.colorByDirection)
        .putString(ToBusPreferences.KEY_ROUTE_COLOR_PALETTE, s.routeColorPalette.id)
        .putBoolean(ToBusPreferences.KEY_SHOW_ROUTE_WIDGET, s.showRouteInWidget)
        .putBoolean(ToBusPreferences.KEY_SHOW_FAV_STOPS_WIDGET, s.showFavoriteStopsInWidget)
        .putBoolean(ToBusPreferences.KEY_HIDE_INACTIVE_WIDGET, s.hideInactiveInWidget)
        .putInt(ToBusPreferences.KEY_REFRESH_MIN, s.refreshInterval.minutes)
        .putString(ToBusPreferences.KEY_DATA_SOURCE_MODE, s.dataSourceMode.id)
        .putInt(ToBusPreferences.KEY_LIVE_POLL_SEC, s.livePollInterval.seconds)
        .putBoolean(ToBusPreferences.KEY_KEEP_SCREEN_ON, s.keepScreenOn)
        .putBoolean(ToBusPreferences.KEY_SHOW_SERVICE_ALERTS, s.showServiceAlerts)
        .putBoolean(ToBusPreferences.KEY_NOTIFY_FAVORITE_ALERTS, s.notifyFavoriteLineAlerts)
        .putString(
            ToBusPreferences.KEY_NOTIFY_ALERT_CATEGORIES,
            s.notifyAlertCategories.joinToString(",") { it.id },
        )
        .putBoolean(ToBusPreferences.KEY_HIDE_INACTIVE_MAP, s.hideInactiveOnMap)
        .putString(ToBusPreferences.KEY_WIDGET_FRAMING_RADIUS, s.widgetFramingRadius.id)
        .putString(ToBusPreferences.KEY_WIDGET_DIRECTION_FILTER, s.widgetDirectionFilter.id)
        .putString(ToBusPreferences.KEY_WIDGET_ANCHOR_STOP_ID, s.widgetAnchorStopId.orEmpty())
        .putBoolean(ToBusPreferences.KEY_HAS_COMPLETED_ONBOARDING, s.hasCompletedOnboarding)
        .apply()
}

internal fun ToBusPreferences.readFavoriteLines(): List<String> {
    val raw = prefs.getString(ToBusPreferences.KEY_FAVORITE_LINES, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val rawCode = arr.optString(i).trim().uppercase()
            val code = if (rawCode.isNotEmpty()) {
                com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(rawCode)
                    .takeIf { it.isNotBlank() && it != "?" } ?: rawCode
            } else {
                ""
            }
            if (code.isNotEmpty() && list.none { it.equals(code, ignoreCase = true) }) {
                list.add(code)
            }
        }
        list
    }.getOrDefault(emptyList())
}

internal fun ToBusPreferences.saveFavoriteLines(lines: List<String>) {
    val arr = JSONArray()
    lines.forEach { arr.put(it) }
    prefs.edit().putString(ToBusPreferences.KEY_FAVORITE_LINES, arr.toString()).apply()
}

internal fun ToBusPreferences.readFavoriteStops(): List<FavoriteStop> {
    val raw = prefs.getString(ToBusPreferences.KEY_FAVORITE_STOPS, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        val list = ArrayList<FavoriteStop>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val stopId = obj.optString("id").trim()
            if (stopId.isEmpty()) continue
            val rawStopLine = obj.optString("line", "").trim()
            val migratedStopLine = if (rawStopLine.isNotEmpty()) {
                com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(rawStopLine)
                    .takeIf { it.isNotBlank() && it != "?" } ?: rawStopLine.uppercase()
            } else {
                ""
            }
            list.add(
                FavoriteStop(
                    stopId = stopId,
                    stopCode = obj.optString("code", stopId),
                    name = obj.optString("name", "Fermata $stopId"),
                    lat = obj.optDouble("lat", CameraState.TURIN_CENTER_LAT),
                    lon = obj.optDouble("lon", CameraState.TURIN_CENTER_LON),
                    lineCode = migratedStopLine,
                    directionId = obj.optInt("dir", 0),
                    terminusName = obj.optString("terminus", "").ifBlank { null },
                ),
            )
        }
        list
    }.getOrDefault(emptyList())
}

internal fun ToBusPreferences.saveFavoriteStops(stops: List<FavoriteStop>) {
    val arr = JSONArray()
    for (st in stops) {
        arr.put(
            JSONObject()
                .put("id", st.stopId)
                .put("code", st.stopCode)
                .put("name", st.name)
                .put("lat", st.lat)
                .put("lon", st.lon)
                .put("line", st.lineCode)
                .put("dir", st.directionId)
                .put("terminus", st.terminusName.orEmpty()),
        )
    }
    prefs.edit().putString(ToBusPreferences.KEY_FAVORITE_STOPS, arr.toString()).apply()
}

internal fun ToBusPreferences.readStopArrivalAlertRules(): List<StopArrivalAlertRule> {
    val raw = prefs.getString(ToBusPreferences.KEY_STOP_ARRIVAL_RULES, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        val result = ArrayList<StopArrivalAlertRule>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            // Same conversion as favorites: v1.1.0 could save "13+" or "STAR2", names no live vehicle carries.
            val line = normalizeLineCode(obj.optString("line", "")).orEmpty()
            val stopId = obj.optString("stopId", "").trim()
            if (id.isEmpty() || line.isEmpty() || stopId.isEmpty()) continue
            val daysArr = obj.optJSONArray("days")
            val days = LinkedHashSet<Int>()
            if (daysArr != null) {
                for (j in 0 until daysArr.length()) {
                    val d = daysArr.optInt(j, -1)
                    if (d in 1..7) days.add(d)
                }
            }
            val defStart = obj.optInt("startMin", 12 * 60 + 45).coerceIn(0, 1434)
            val defEnd = obj.optInt("endMin", 13 * 60 + 5).coerceIn(defStart + 5, 1440)
            val perDayObj = obj.optJSONObject("perDay")
            val perDay = LinkedHashMap<Int, TimeWindow>()
            if (perDayObj != null) {
                val keys = perDayObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val isoDay = k.toIntOrNull() ?: continue
                    val wObj = perDayObj.optJSONObject(k) ?: continue
                    val s = wObj.optInt("s", defStart).coerceIn(0, 1434)
                    val e = wObj.optInt("e", defEnd).coerceIn(s + 5, 1440)
                    if (isoDay in 1..7) {
                        perDay[isoDay] = TimeWindow(s, e)
                    }
                }
            }
            result.add(
                StopArrivalAlertRule(
                    id = id,
                    enabled = obj.optBoolean("enabled", true),
                    lineCode = line,
                    stopId = stopId,
                    stopCode = obj.optString("stopCode", stopId),
                    stopName = obj.optString("stopName", "Fermata $stopId"),
                    directionId = obj.optInt("dir", 0),
                    terminusName = obj.optString("terminus", "").ifBlank { null },
                    lat = obj.optDouble("lat", CameraState.TURIN_CENTER_LAT),
                    lon = obj.optDouble("lon", CameraState.TURIN_CENTER_LON),
                    daysOfWeek = days,
                    defaultWindow = TimeWindow(defStart, defEnd),
                    usePerDayWindows = obj.optBoolean("usePerDay", false),
                    perDayWindows = perDay,
                    leadMinutes = obj.optInt("leadMin", StopArrivalAlertRule.DEFAULT_LEAD_MINUTES).coerceIn(3, 30),
                    notifyAllBusesInWindow = obj.optBoolean("allBuses", false),
                    isOneShot = obj.optBoolean("oneShot", false),
                    oneShotStartEpochMillis = obj.optLong("oneShotStart", 0L),
                    oneShotEndEpochMillis = obj.optLong("oneShotEnd", 0L),
                ),
            )
        }
        result
    }.getOrDefault(emptyList())
}

internal fun ToBusPreferences.saveStopArrivalAlertRules(rules: List<StopArrivalAlertRule>) {
    val arr = JSONArray()
    for (r in rules) {
        val daysArr = JSONArray()
        r.daysOfWeek.sorted().forEach { daysArr.put(it) }
        val perDayObj = JSONObject()
        for ((day, win) in r.perDayWindows) {
            perDayObj.put(
                day.toString(),
                JSONObject().put("s", win.startMinuteOfDay).put("e", win.endMinuteOfDay),
            )
        }
        arr.put(
            JSONObject()
                .put("id", r.id)
                .put("enabled", r.enabled)
                .put("line", r.lineCode)
                .put("stopId", r.stopId)
                .put("stopCode", r.stopCode)
                .put("stopName", r.stopName)
                .put("dir", r.directionId)
                .put("terminus", r.terminusName.orEmpty())
                .put("lat", r.lat)
                .put("lon", r.lon)
                .put("days", daysArr)
                .put("startMin", r.defaultWindow.startMinuteOfDay)
                .put("endMin", r.defaultWindow.endMinuteOfDay)
                .put("usePerDay", r.usePerDayWindows)
                .put("perDay", perDayObj)
                .put("leadMin", r.leadMinutes)
                .put("allBuses", r.notifyAllBusesInWindow)
                .put("oneShot", r.isOneShot)
                .put("oneShotStart", r.oneShotStartEpochMillis)
                .put("oneShotEnd", r.oneShotEndEpochMillis),
        )
    }
    prefs.edit().putString(ToBusPreferences.KEY_STOP_ARRIVAL_RULES, arr.toString()).commit()
}

internal fun ToBusPreferences.readActiveLiveTrackStates(): Map<String, ActiveLiveTrackState> {
    val raw = prefs.getString(ToBusPreferences.KEY_ACTIVE_LIVE_TRACKS, null) ?: return emptyMap()
    return runCatching {
        val arr = JSONArray(raw)
        val map = LinkedHashMap<String, ActiveLiveTrackState>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val ruleId = obj.optString("ruleId", "").trim()
            val vehicleId = obj.optString("vehicleId", "").trim()
            if (ruleId.isEmpty() || vehicleId.isEmpty()) continue
            map[ruleId] = ActiveLiveTrackState(
                ruleId = ruleId,
                windowInstanceKey = obj.optString("windowKey", ""),
                lockedVehicleId = vehicleId,
                vehicleLabel = obj.optString("vehicleLabel", vehicleId),
                initialRemainingMeters = obj.optDouble("initMeters", 1000.0),
                maxProgressPermille = obj.optInt("maxProg", 35),
                hasAlertedOnce = obj.optBoolean("alerted", false),
                lastSeenAtMillis = obj.optLong("lastSeen", 0L),
                lastRemainingMeters = obj.optDouble("lastMeters", 1000.0),
                lastEtaSeconds = obj.optLong("lastEta", 0L),
                lastIntermediateStops = obj.optInt("lastStops", 0),
                isManualTest = obj.optBoolean("manual", false),
                windowEndEpochMillis = obj.optLong("winEnd", 0L),
                lastBusTimestampSeconds = obj.optLong("lastBusTs", 0L),
                isPreDepartureCapolinea = obj.optBoolean("preDeparture", false),
                scheduledArrivalEpochSeconds = obj.optLong("schedEpoch", 0L),
            )
        }
        map
    }.getOrDefault(emptyMap())
}

internal fun ToBusPreferences.saveActiveLiveTrackStates(states: Map<String, ActiveLiveTrackState>) {
    val arr = JSONArray()
    for (st in states.values) {
        arr.put(
            JSONObject()
                .put("ruleId", st.ruleId)
                .put("windowKey", st.windowInstanceKey)
                .put("vehicleId", st.lockedVehicleId)
                .put("vehicleLabel", st.vehicleLabel)
                .put("initMeters", st.initialRemainingMeters)
                .put("maxProg", st.maxProgressPermille)
                .put("alerted", st.hasAlertedOnce)
                .put("lastSeen", st.lastSeenAtMillis)
                .put("lastMeters", st.lastRemainingMeters)
                .put("lastEta", st.lastEtaSeconds)
                .put("lastStops", st.lastIntermediateStops)
                .put("manual", st.isManualTest)
                .put("winEnd", st.windowEndEpochMillis)
                .put("lastBusTs", st.lastBusTimestampSeconds)
                .put("preDeparture", st.isPreDepartureCapolinea)
                .put("schedEpoch", st.scheduledArrivalEpochSeconds),
        )
    }
    prefs.edit().putString(ToBusPreferences.KEY_ACTIVE_LIVE_TRACKS, arr.toString()).commit()
}

internal fun ToBusPreferences.readCompletedArrivalWindows(nowMillis: Long): MutableMap<String, Long> {
    val raw = prefs.getString(ToBusPreferences.KEY_COMPLETED_ARRIVAL_WINDOWS, null) ?: return LinkedHashMap()
    val cutoff = nowMillis - ToBusPreferences.COMPLETED_WINDOW_RETENTION_MS
    return runCatching {
        val obj = JSONObject(raw)
        val result = LinkedHashMap<String, Long>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val ts = obj.optLong(key, 0L)
            if (key.isNotBlank() && ts >= cutoff) {
                result[key] = ts
            }
        }
        result
    }.getOrDefault(LinkedHashMap())
}

internal fun ToBusPreferences.readCompletedWindowTokens(nowMillis: Long): MutableMap<String, Long> {
    val raw = prefs.getString(ToBusPreferences.KEY_COMPLETED_WINDOW_VEHICLES, null) ?: return LinkedHashMap()
    val cutoff = nowMillis - ToBusPreferences.COMPLETED_WINDOW_RETENTION_MS
    return runCatching {
        val obj = JSONObject(raw)
        val result = LinkedHashMap<String, Long>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val ts = obj.optLong(key, 0L)
            if (key.isNotBlank() && ts >= cutoff) {
                result[key] = ts
            }
        }
        result
    }.getOrDefault(LinkedHashMap())
}
