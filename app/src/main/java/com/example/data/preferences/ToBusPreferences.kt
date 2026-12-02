package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import com.example.data.model.CameraState
import com.example.data.model.DataSourceMode
import com.example.data.model.FavoriteStop
import com.example.data.model.LivePollInterval
import com.example.data.model.MapStyle
import com.example.data.model.RefreshInterval
import com.example.data.model.RouteColorPalette
import com.example.data.model.ActiveLiveTrackState
import com.example.data.model.ServiceAlertCategory
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.TimeWindow
import com.example.data.model.UserWidgetSettings
import com.example.data.model.WidgetCameraMode
import com.example.data.model.WidgetDirectionFilter
import com.example.data.model.WidgetFramingRadius
import com.example.data.model.WidgetMapConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class ToBusPreferences private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<UserWidgetSettings> = _settings.asStateFlow()

    private val _favoriteStops = MutableStateFlow(readFavoriteStops())
    val favoriteStops: StateFlow<List<FavoriteStop>> = _favoriteStops.asStateFlow()

    private val _favoriteLines = MutableStateFlow(readFavoriteLines())
    val favoriteLines: StateFlow<List<String>> = _favoriteLines.asStateFlow()

    private val _stopArrivalAlertRules = MutableStateFlow(readStopArrivalAlertRules())
    val stopArrivalAlertRules: StateFlow<List<StopArrivalAlertRule>> = _stopArrivalAlertRules.asStateFlow()

    private val _activeLiveAlertRuleIds = MutableStateFlow(readActiveLiveTrackStates().keys.toSet())
    val activeLiveAlertRuleIds: StateFlow<Set<String>> = _activeLiveAlertRuleIds.asStateFlow()

    fun currentSettings(): UserWidgetSettings = _settings.value

    fun currentFavoriteStops(): List<FavoriteStop> = _favoriteStops.value

    fun currentFavoriteLines(): List<String> = _favoriteLines.value

    fun currentStopArrivalAlertRules(): List<StopArrivalAlertRule> = readStopArrivalAlertRules()

    fun upsertStopArrivalAlertRule(rule: StopArrivalAlertRule): List<StopArrivalAlertRule> {
        synchronized(arrivalAlertsLock) {
            val current = readStopArrivalAlertRules().toMutableList()
            val idx = current.indexOfFirst { it.id == rule.id }
            if (idx >= 0) {
                current[idx] = rule
            } else {
                current.add(0, rule)
            }
            val capped = current.take(MAX_ARRIVAL_ALERT_RULES)
            saveStopArrivalAlertRules(capped)
            _stopArrivalAlertRules.value = capped
            return capped
        }
    }

    fun setStopArrivalAlertRuleEnabled(ruleId: String, enabled: Boolean): List<StopArrivalAlertRule> {
        synchronized(arrivalAlertsLock) {
            val updated = readStopArrivalAlertRules().map { r ->
                if (r.id == ruleId) r.copy(enabled = enabled) else r
            }
            saveStopArrivalAlertRules(updated)
            _stopArrivalAlertRules.value = updated
            return updated
        }
    }

    fun deleteStopArrivalAlertRule(ruleId: String): List<StopArrivalAlertRule> {
        synchronized(arrivalAlertsLock) {
            val updated = readStopArrivalAlertRules().filterNot { it.id == ruleId }
            saveStopArrivalAlertRules(updated)
            _stopArrivalAlertRules.value = updated
            removeActiveLiveTrackStateLocked(ruleId)
            clearOneShotEmptySinceLocked(ruleId)
            return updated
        }
    }

    fun getOneShotEmptySinceMillis(ruleId: String): Long? {
        if (ruleId.isBlank()) return null
        synchronized(arrivalAlertsLock) {
            return readOneShotEmptySinceMap()[ruleId]?.takeIf { it > 0L }
        }
    }

    fun setOneShotEmptySinceMillis(ruleId: String, epochMillis: Long) {
        if (ruleId.isBlank() || epochMillis <= 0L) return
        synchronized(arrivalAlertsLock) {
            val map = readOneShotEmptySinceMap()
            map[ruleId] = epochMillis
            saveOneShotEmptySinceMap(map)
        }
    }

    fun clearOneShotEmptySince(ruleId: String) {
        if (ruleId.isBlank()) return
        synchronized(arrivalAlertsLock) {
            clearOneShotEmptySinceLocked(ruleId)
        }
    }

    private fun clearOneShotEmptySinceLocked(ruleId: String) {
        val map = readOneShotEmptySinceMap()
        if (map.remove(ruleId) != null) {
            saveOneShotEmptySinceMap(map)
        }
    }

    private fun readOneShotEmptySinceMap(): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_ONE_SHOT_EMPTY_SINCE, null) ?: return LinkedHashMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, Long>(obj.length())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val ts = obj.optLong(key, 0L)
                if (key.isNotBlank() && ts > 0L) result[key] = ts
            }
            result
        }.getOrDefault(LinkedHashMap())
    }

    private fun saveOneShotEmptySinceMap(map: Map<String, Long>) {
        if (map.isEmpty()) {
            prefs.edit().remove(KEY_ONE_SHOT_EMPTY_SINCE).commit()
            return
        }
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, v)
        }
        prefs.edit().putString(KEY_ONE_SHOT_EMPTY_SINCE, obj.toString()).commit()
    }

    fun getActiveLiveTrackStates(): Map<String, ActiveLiveTrackState> {
        synchronized(arrivalAlertsLock) {
            return readActiveLiveTrackStates()
        }
    }

    fun getActiveLiveTrackState(ruleId: String): ActiveLiveTrackState? =
        getActiveLiveTrackStates()[ruleId]

    fun upsertActiveLiveTrackState(state: ActiveLiveTrackState) {
        synchronized(arrivalAlertsLock) {
            val current = readActiveLiveTrackStates().toMutableMap()
            current[state.ruleId] = state
            saveActiveLiveTrackStates(current)
            _activeLiveAlertRuleIds.value = current.keys.toSet()
        }
    }

    fun removeActiveLiveTrackState(ruleId: String) {
        synchronized(arrivalAlertsLock) {
            removeActiveLiveTrackStateLocked(ruleId)
        }
    }

    private fun removeActiveLiveTrackStateLocked(ruleId: String) {
        val current = readActiveLiveTrackStates().toMutableMap()
        if (current.remove(ruleId) != null) {
            saveActiveLiveTrackStates(current)
            _activeLiveAlertRuleIds.value = current.keys.toSet()
        }
    }

    fun getCompletedArrivalWindowKeys(nowMillis: Long = System.currentTimeMillis()): Set<String> {
        synchronized(arrivalAlertsLock) {
            return readCompletedArrivalWindows(nowMillis).keys
        }
    }

    fun markArrivalWindowCompleted(windowKey: String, nowMillis: Long = System.currentTimeMillis()) {
        val clean = windowKey.trim()
        if (clean.isEmpty()) return
        synchronized(arrivalAlertsLock) {
            val map = readCompletedArrivalWindows(nowMillis)
            map[clean] = nowMillis
            val obj = JSONObject()
            for ((k, v) in map) {
                obj.put(k, v)
            }
            prefs.edit().putString(KEY_COMPLETED_ARRIVAL_WINDOWS, obj.toString()).commit()
        }
    }

    fun getCompletedVehiclesForWindow(
        windowKey: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Set<String> {
        val cleanWin = windowKey.trim()
        if (cleanWin.isEmpty()) return emptySet()
        val prefix = "$cleanWin|V:"
        synchronized(arrivalAlertsLock) {
            val map = readCompletedWindowTokens(nowMillis)
            val result = LinkedHashSet<String>()
            for (k in map.keys) {
                if (k.startsWith(prefix)) {
                    val token = k.removePrefix(prefix).trim()
                    if (token.isNotEmpty()) result.add(token)
                }
            }
            return result
        }
    }

    fun getCompletedScheduledEpochsForWindow(
        windowKey: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Set<Long> {
        val cleanWin = windowKey.trim()
        if (cleanWin.isEmpty()) return emptySet()
        val prefix = "$cleanWin|E:"
        synchronized(arrivalAlertsLock) {
            val map = readCompletedWindowTokens(nowMillis)
            val result = LinkedHashSet<Long>()
            for (k in map.keys) {
                if (k.startsWith(prefix)) {
                    val epoch = k.removePrefix(prefix).trim().toLongOrNull()
                    if (epoch != null && epoch > 0L) result.add(epoch)
                }
            }
            return result
        }
    }

    fun markWindowVehicleCompleted(
        windowKey: String,
        vararg vehicleTokens: String,
        scheduledEpochSec: Long = 0L,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val cleanWin = windowKey.trim()
        if (cleanWin.isEmpty()) return
        synchronized(arrivalAlertsLock) {
            val map = readCompletedWindowTokens(nowMillis)
            for (token in vehicleTokens) {
                val clean = token.trim().uppercase()
                if (clean.isNotEmpty() &&
                    !clean.startsWith(com.example.data.model.ArrivalScheduleCalculator.PRE_DEPARTURE_SYNTHETIC_VEHICLE_PREFIX) &&
                    clean != com.example.data.model.ArrivalScheduleCalculator.PRE_DEPARTURE_DISPLAY_LABEL
                ) {
                    map["$cleanWin|V:$clean"] = nowMillis
                }
            }
            if (scheduledEpochSec > 0L) {
                map["$cleanWin|E:$scheduledEpochSec"] = nowMillis
            }
            val obj = JSONObject()
            for ((k, v) in map) {
                obj.put(k, v)
            }
            prefs.edit().putString(KEY_COMPLETED_WINDOW_VEHICLES, obj.toString()).commit()
        }
    }

    fun toggleFavoriteLine(lineCode: String): Pair<List<String>, Boolean> {
        val raw = lineCode.trim().uppercase()
        if (raw.isEmpty()) return _favoriteLines.value to false
        val cleaned = com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
        val current = _favoriteLines.value.toMutableList()
        val idx = current.indexOfFirst { it.equals(cleaned, ignoreCase = true) }
        val added: Boolean
        if (idx >= 0) {
            current.removeAt(idx)
            added = false
        } else {
            current.add(0, cleaned)
            if (current.size > MAX_FAVORITE_LINES) {
                current.subList(MAX_FAVORITE_LINES, current.size).clear()
            }
            added = true
        }
        saveFavoriteLines(current)
        _favoriteLines.value = current
        return current to added
    }

    fun updateSettings(transform: (UserWidgetSettings) -> UserWidgetSettings): UserWidgetSettings {
        val updated = transform(_settings.value)
        saveSettings(updated)
        _settings.value = updated
        return updated
    }

    fun toggleFavoriteStop(stop: FavoriteStop): Pair<List<FavoriteStop>, Boolean> {
        val current = readFavoriteStops().toMutableList()
        val existingIdx = current.indexOfFirst {
            it.stopId.equals(stop.stopId, ignoreCase = true)
        }
        val added: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            added = false
        } else {
            // Keep up to 6 favorites, newest first
            current.add(0, stop)
            if (current.size > MAX_FAVORITES) {
                current.subList(MAX_FAVORITES, current.size).clear()
            }
            added = true
        }
        saveFavoriteStops(current)
        _favoriteStops.value = current
        return current to added
    }

    fun removeFavoriteStop(stopId: String): List<FavoriteStop> {
        val updated = readFavoriteStops().filterNot { it.stopId.equals(stopId, ignoreCase = true) }
        saveFavoriteStops(updated)
        _favoriteStops.value = updated
        return updated
    }

    fun getActiveStopWidgetIndex(): Int = prefs.getInt(KEY_STOP_WIDGET_IDX, 0).coerceAtLeast(0)

    fun getStopWidgetIndex(appWidgetId: Int): Int {
        val perWidgetKey = "${KEY_STOP_WIDGET_IDX}_$appWidgetId"
        return if (prefs.contains(perWidgetKey)) {
            prefs.getInt(perWidgetKey, 0).coerceAtLeast(0)
        } else {
            getActiveStopWidgetIndex()
        }
    }

    fun cycleStopWidgetIndex(delta: Int): Int {
        val count = readFavoriteStops().size
        if (count <= 1) {
            prefs.edit().putInt(KEY_STOP_WIDGET_IDX, 0).apply()
            return 0
        }
        val cur = getActiveStopWidgetIndex() % count
        val next = ((cur + delta) % count + count) % count
        prefs.edit().putInt(KEY_STOP_WIDGET_IDX, next).apply()
        return next
    }

    fun cycleStopWidgetIndex(appWidgetId: Int, delta: Int): Int {
        val count = readFavoriteStops().size
        val perWidgetKey = "${KEY_STOP_WIDGET_IDX}_$appWidgetId"
        if (count <= 1) {
            prefs.edit().putInt(perWidgetKey, 0).apply()
            return 0
        }
        val cur = getStopWidgetIndex(appWidgetId) % count
        val next = ((cur + delta) % count + count) % count
        prefs.edit().putInt(perWidgetKey, next).apply()
        return next
    }

    fun clearStopWidgetIndex(appWidgetId: Int) {
        prefs.edit().remove("${KEY_STOP_WIDGET_IDX}_$appWidgetId").apply()
    }

    fun getGithubRepo(): String {
        val saved = prefs.getString(KEY_GITHUB_REPO, null)?.trim().orEmpty()
        return if (saved.isNotEmpty()) saved else BuildConfig.GITHUB_REPO
    }

    fun setGithubRepo(repoSlug: String) {
        val cleaned = repoSlug.trim()
        prefs.edit().apply {
            if (cleaned.isEmpty()) remove(KEY_GITHUB_REPO) else putString(KEY_GITHUB_REPO, cleaned)
        }.apply()
    }

    fun getLastUpdateCheckMillis(): Long = prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)

    fun setLastUpdateCheckMillis(millis: Long) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK_MS, millis).apply()
    }

    fun getDismissedUpdateTag(): String? = prefs.getString(KEY_DISMISSED_UPDATE_TAG, null)

    fun setDismissedUpdateTag(tag: String?) {
        prefs.edit().putString(KEY_DISMISSED_UPDATE_TAG, tag?.trim()).apply()
    }

    fun isAlertBaselineSeeded(): Boolean = prefs.getBoolean(KEY_ALERT_BASELINE_SEEDED, false)

    fun setAlertBaselineSeeded(seeded: Boolean) {
        prefs.edit().putBoolean(KEY_ALERT_BASELINE_SEEDED, seeded).apply()
    }

    fun getSeenAlertFingerprints(nowMillis: Long = System.currentTimeMillis()): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_SEEN_ALERT_FINGERPRINTS, null) ?: return LinkedHashMap()
        val cutoff = nowMillis - SEEN_ALERT_RETENTION_MS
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

    fun markAlertFingerprintsSeen(
        fingerprints: Collection<String>,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        if (fingerprints.isEmpty()) return
        synchronized(seenAlertsLock) {
            val map = getSeenAlertFingerprints(nowMillis)
            for (fp in fingerprints) {
                val clean = fp.trim()
                if (clean.isNotEmpty()) {
                    map[clean] = nowMillis
                }
            }
            val pruned = if (map.size > MAX_SEEN_ALERT_FINGERPRINTS) {
                map.entries
                    .sortedByDescending { it.value }
                    .take(MAX_SEEN_ALERT_FINGERPRINTS)
                    .associateTo(LinkedHashMap()) { it.key to it.value }
            } else {
                map
            }
            val obj = JSONObject()
            for ((k, v) in pruned) {
                obj.put(k, v)
            }
            prefs.edit().putString(KEY_SEEN_ALERT_FINGERPRINTS, obj.toString()).apply()
        }
    }

    fun clearSeenAlertFingerprints(keepBaselineSeeded: Boolean = true) {
        synchronized(seenAlertsLock) {
            prefs.edit()
                .remove(KEY_SEEN_ALERT_FINGERPRINTS)
                .putBoolean(KEY_ALERT_BASELINE_SEEDED, keepBaselineSeeded)
                .apply()
        }
    }

    fun getLastWidgetRefreshAttemptMillis(): Long =
        prefs.getLong(KEY_LAST_WIDGET_REFRESH_MS, 0L)

    fun setLastWidgetRefreshAttemptMillis(millis: Long) {
        prefs.edit().putLong(KEY_LAST_WIDGET_REFRESH_MS, millis).apply()
    }

    fun getLastWidgetRenderedLine(): String =
        prefs.getString(KEY_LAST_WIDGET_RENDERED_LINE, "")?.trim()?.uppercase().orEmpty()

    fun setLastWidgetRenderedLine(lineCode: String) {
        prefs.edit().putString(KEY_LAST_WIDGET_RENDERED_LINE, lineCode.trim().uppercase()).apply()
    }

    fun getLastWidgetSuccessMillis(): Long =
        prefs.getLong(KEY_LAST_WIDGET_SUCCESS_MS, 0L)

    fun setLastWidgetSuccessMillis(millis: Long) {
        prefs.edit().putLong(KEY_LAST_WIDGET_SUCCESS_MS, millis).apply()
    }

    /**
     * Returns the fixed GTT line configured for a specific Home Screen map widget instance,
     * or `null` if this widget ID has not been assigned a line yet.
     */
    fun getMapWidgetLine(appWidgetId: Int): String? {
        if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val raw = prefs.getString("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId", null)?.trim()?.uppercase()
            ?: return null
        if (raw.isEmpty()) return null
        return com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
    }

    /**
     * Permanently binds a Home Screen map widget instance to a fixed GTT line.
     * Uses synchronous commit so immediate broadcasts / Activity results never race on read.
     */
    fun setMapWidgetLine(appWidgetId: Int, lineCode: String) {
        if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return
        val raw = lineCode.trim().uppercase()
        if (raw.isEmpty()) return
        val clean = com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
        prefs.edit()
            .putString("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId", clean)
            .commit()
    }

    fun getMapWidgetRenderedLine(appWidgetId: Int): String {
        val perWidgetKey = "${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId"
        return if (prefs.contains(perWidgetKey)) {
            prefs.getString(perWidgetKey, "")?.trim()?.uppercase().orEmpty()
        } else {
            getLastWidgetRenderedLine()
        }
    }

    fun setMapWidgetRenderedLine(appWidgetId: Int, lineCode: String) {
        val clean = lineCode.trim().uppercase()
        prefs.edit()
            .putString("${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId", clean)
            .putString(KEY_LAST_WIDGET_RENDERED_LINE, clean)
            .apply()
    }

    fun clearMapWidgetPrefs(appWidgetId: Int) {
        prefs.edit()
            .remove("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId")
            .remove("${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId")
            .remove("${KEY_MAP_WIDGET_CONFIG_PREFIX}$appWidgetId")
            .apply()
    }

    /**
     * Returns the full per-widget display configuration (line, direction filter, framing mode,
     * framing radius, anchor favorite stop) if explicitly configured for [appWidgetId].
     */
    fun getMapWidgetConfig(appWidgetId: Int): WidgetMapConfig? {
        if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val rawJson = prefs.getString("${KEY_MAP_WIDGET_CONFIG_PREFIX}$appWidgetId", null)
        if (!rawJson.isNullOrBlank()) {
            val parsed = parseWidgetMapConfigJson(rawJson)
            if (parsed != null && parsed.lineCode.isNotEmpty()) {
                return parsed
            }
        }
        val legacyLine = getMapWidgetLine(appWidgetId) ?: return null
        return WidgetMapConfig(lineCode = legacyLine)
    }

    /**
     * Persists a per-widget display configuration synchronously and keeps the legacy
     * per-widget line binding in sync for older callers and fast lookup.
     */
    fun setMapWidgetConfig(appWidgetId: Int, config: WidgetMapConfig) {
        if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return
        val normalizedLine = normalizeLineCode(config.lineCode) ?: return
        val normalized = config.copy(
            lineCode = normalizedLine,
            anchorStopId = config.anchorStopId?.trim()?.takeIf { it.isNotEmpty() },
        )
        prefs.edit()
            .putString("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId", normalizedLine)
            .putString("${KEY_MAP_WIDGET_CONFIG_PREFIX}$appWidgetId", serializeWidgetMapConfigJson(normalized))
            .commit()
    }

    /**
     * Stores a short-lived line selection made inside the app right before calling
     * `AppWidgetManager.requestPinAppWidget`, bridging launchers that fire `onUpdate`
     * or `android:configure` before/instead of the pin `successCallback`.
     */
    fun setPendingPinWidgetLine(lineCode: String, nowMillis: Long = System.currentTimeMillis()) {
        val clean = normalizeLineCode(lineCode) ?: return
        prefs.edit()
            .putString(KEY_PENDING_PIN_WIDGET_LINE, clean)
            .putLong(KEY_PENDING_PIN_WIDGET_TS, nowMillis)
            .commit()
    }

    fun setPendingPinWidgetConfig(config: WidgetMapConfig, nowMillis: Long = System.currentTimeMillis()) {
        val clean = normalizeLineCode(config.lineCode) ?: return
        val normalized = config.copy(
            lineCode = clean,
            anchorStopId = config.anchorStopId?.trim()?.takeIf { it.isNotEmpty() },
        )
        prefs.edit()
            .putString(KEY_PENDING_PIN_WIDGET_LINE, clean)
            .putString(KEY_PENDING_PIN_WIDGET_CONFIG, serializeWidgetMapConfigJson(normalized))
            .putLong(KEY_PENDING_PIN_WIDGET_TS, nowMillis)
            .commit()
    }

    fun consumePendingPinWidgetLineIfFresh(nowMillis: Long = System.currentTimeMillis()): String? {
        return consumePendingPinWidgetConfigIfFresh(nowMillis)?.lineCode
    }

    fun consumePendingPinWidgetConfigIfFresh(nowMillis: Long = System.currentTimeMillis()): WidgetMapConfig? {
        synchronized(pendingPinLock) {
            val rawConfig = prefs.getString(KEY_PENDING_PIN_WIDGET_CONFIG, null)
            val line = prefs.getString(KEY_PENDING_PIN_WIDGET_LINE, null)?.trim()?.uppercase()
                ?.takeIf { it.isNotEmpty() }
            if (rawConfig.isNullOrBlank() && line == null) return null
            val ts = prefs.getLong(KEY_PENDING_PIN_WIDGET_TS, 0L)
            prefs.edit()
                .remove(KEY_PENDING_PIN_WIDGET_LINE)
                .remove(KEY_PENDING_PIN_WIDGET_CONFIG)
                .remove(KEY_PENDING_PIN_WIDGET_TS)
                .commit()
            if (nowMillis - ts !in 0L..PENDING_PIN_LINE_TTL_MS) return null
            val parsed = rawConfig?.let(::parseWidgetMapConfigJson)
            if (parsed != null && parsed.lineCode.isNotEmpty()) return parsed
            return line?.let { WidgetMapConfig(lineCode = it) }
        }
    }

    fun clearPendingPinWidgetLine() {
        synchronized(pendingPinLock) {
            prefs.edit()
                .remove(KEY_PENDING_PIN_WIDGET_LINE)
                .remove(KEY_PENDING_PIN_WIDGET_CONFIG)
                .remove(KEY_PENDING_PIN_WIDGET_TS)
                .commit()
        }
    }

    /**
     * Caches the user's most recent foreground GPS fix so "Around me" widget framing
     * works seamlessly without requesting background location permissions.
     */
    fun setLastKnownUserLocation(lat: Double, lon: Double, timestampMillis: Long = System.currentTimeMillis()) {
        if (!lat.isFinite() || !lon.isFinite()) return
        if (lat !in 44.85..45.30 || lon !in 7.35..8.05) return
        prefs.edit()
            .putLong(KEY_LAST_USER_LAT, java.lang.Double.doubleToRawLongBits(lat))
            .putLong(KEY_LAST_USER_LON, java.lang.Double.doubleToRawLongBits(lon))
            .putLong(KEY_LAST_USER_LOC_TS, timestampMillis)
            .apply()
    }

    fun getLastKnownUserLocation(): Triple<Double, Double, Long>? {
        if (!prefs.contains(KEY_LAST_USER_LOC_TS)) return null
        val ts = prefs.getLong(KEY_LAST_USER_LOC_TS, 0L)
        if (ts <= 0L) return null
        val lat = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_USER_LAT, 0L))
        val lon = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_LAST_USER_LON, 0L))
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (lat !in 44.85..45.30 || lon !in 7.35..8.05) return null
        return Triple(lat, lon, ts)
    }

    private fun normalizeLineCode(rawLine: String): String? {
        val raw = rawLine.trim().uppercase()
        if (raw.isEmpty()) return null
        return com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
    }

    private fun serializeWidgetMapConfigJson(config: WidgetMapConfig): String = JSONObject()
        .put("line", config.lineCode)
        .put("dir", config.directionFilter.id)
        .put("cam", config.cameraMode?.id.orEmpty())
        .put("rad", config.framingRadius?.id.orEmpty())
        .put("stopId", config.anchorStopId.orEmpty())
        .toString()

    private fun parseWidgetMapConfigJson(raw: String): WidgetMapConfig? = runCatching {
        val obj = JSONObject(raw)
        val line = normalizeLineCode(obj.optString("line", "")) ?: return null
        val dir = WidgetDirectionFilter.fromId(obj.optString("dir", WidgetDirectionFilter.BOTH.id))
        val camRaw = obj.optString("cam", "").trim()
        val cam = camRaw.takeIf { it.isNotEmpty() }?.let { WidgetCameraMode.fromId(it) }
        val radRaw = obj.optString("rad", "").trim()
        val rad = radRaw.takeIf { it.isNotEmpty() }?.let { WidgetFramingRadius.fromId(it) }
        val stopId = obj.optString("stopId", "").trim().takeIf { it.isNotEmpty() }
        WidgetMapConfig(
            lineCode = line,
            directionFilter = dir,
            cameraMode = cam,
            framingRadius = rad,
            anchorStopId = stopId,
        )
    }.getOrNull()

    private fun readSettings(): UserWidgetSettings {
        val rawSelected = prefs.getString(KEY_LINE, "")?.trim()?.uppercase().orEmpty()
        val migratedSelected = if (rawSelected.isNotEmpty()) {
            com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(rawSelected)
                .takeIf { it.isNotBlank() && it != "?" } ?: rawSelected
        } else {
            ""
        }
        return UserWidgetSettings(
            selectedLine = migratedSelected,
            mapStyle = MapStyle.fromId(prefs.getString(KEY_MAP_STYLE, MapStyle.DARK.id)),
            cameraMode = WidgetCameraMode.fromId(
                prefs.getString(KEY_CAMERA_MODE, WidgetCameraMode.AUTO_FIT_BUSES.id),
            ),
            fixedCamera = CameraState(
                centerLat = java.lang.Double.longBitsToDouble(
                    prefs.getLong(KEY_FIXED_LAT, java.lang.Double.doubleToRawLongBits(CameraState.TURIN_CENTER_LAT)),
                ),
                centerLon = java.lang.Double.longBitsToDouble(
                    prefs.getLong(KEY_FIXED_LON, java.lang.Double.doubleToRawLongBits(CameraState.TURIN_CENTER_LON)),
                ),
                zoom = java.lang.Double.longBitsToDouble(
                    prefs.getLong(KEY_FIXED_ZOOM, java.lang.Double.doubleToRawLongBits(13.2)),
                ).coerceIn(CameraState.MIN_ZOOM, CameraState.MAX_ZOOM),
            ),
            showVehicleLabels = prefs.getBoolean(KEY_SHOW_LABELS, false),
            showRouteLine = prefs.getBoolean(KEY_SHOW_ROUTE, true),
            showStopsOnMap = prefs.getBoolean(KEY_SHOW_STOPS_MAP, true),
            showDepotsOnMap = prefs.getBoolean(KEY_SHOW_DEPOTS_MAP, true),
            colorByDirection = prefs.getBoolean(KEY_COLOR_BY_DIR, true),
            routeColorPalette = RouteColorPalette.fromId(
                prefs.getString(KEY_ROUTE_COLOR_PALETTE, RouteColorPalette.TURIN_GOLD.id),
            ),
            showRouteInWidget = prefs.getBoolean(KEY_SHOW_ROUTE_WIDGET, true),
            showFavoriteStopsInWidget = prefs.getBoolean(KEY_SHOW_FAV_STOPS_WIDGET, true),
            hideInactiveInWidget = prefs.getBoolean(KEY_HIDE_INACTIVE_WIDGET, true),
            refreshInterval = RefreshInterval.fromMinutes(prefs.getInt(KEY_REFRESH_MIN, 5)),
            dataSourceMode = DataSourceMode.fromId(prefs.getString(KEY_DATA_SOURCE_MODE, DataSourceMode.AUTO.id)),
            livePollInterval = LivePollInterval.fromSeconds(prefs.getInt(KEY_LIVE_POLL_SEC, LivePollInterval.SEC_25.seconds)),
            keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false),
            showServiceAlerts = prefs.getBoolean(KEY_SHOW_SERVICE_ALERTS, true),
            notifyFavoriteLineAlerts = prefs.getBoolean(KEY_NOTIFY_FAVORITE_ALERTS, false),
            notifyAlertCategories = readNotifyAlertCategories(),
            hideInactiveOnMap = prefs.getBoolean(KEY_HIDE_INACTIVE_MAP, false),
            widgetFramingRadius = WidgetFramingRadius.fromId(
                prefs.getString(KEY_WIDGET_FRAMING_RADIUS, WidgetFramingRadius.BALANCED.id),
            ),
            widgetDirectionFilter = WidgetDirectionFilter.fromId(
                prefs.getString(KEY_WIDGET_DIRECTION_FILTER, WidgetDirectionFilter.BOTH.id),
            ),
            widgetAnchorStopId = prefs.getString(KEY_WIDGET_ANCHOR_STOP_ID, null)?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    private fun readNotifyAlertCategories(): Set<ServiceAlertCategory> {
        if (!prefs.contains(KEY_NOTIFY_ALERT_CATEGORIES)) {
            return ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES
        }
        val raw = prefs.getString(KEY_NOTIFY_ALERT_CATEGORIES, null)
            ?: return ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES
        if (raw.isBlank()) return emptySet()
        return raw.split(',')
            .mapNotNull { token ->
                val clean = token.trim()
                ServiceAlertCategory.entries.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            }
            .toSet()
    }

    private fun saveSettings(s: UserWidgetSettings) {
        prefs.edit()
            .putString(KEY_LINE, s.selectedLine.trim().uppercase())
            .putString(KEY_MAP_STYLE, s.mapStyle.id)
            .putString(KEY_CAMERA_MODE, s.cameraMode.id)
            .putLong(KEY_FIXED_LAT, java.lang.Double.doubleToRawLongBits(s.fixedCamera.centerLat))
            .putLong(KEY_FIXED_LON, java.lang.Double.doubleToRawLongBits(s.fixedCamera.centerLon))
            .putLong(KEY_FIXED_ZOOM, java.lang.Double.doubleToRawLongBits(s.fixedCamera.zoom))
            .putBoolean(KEY_SHOW_LABELS, s.showVehicleLabels)
            .putBoolean(KEY_SHOW_ROUTE, s.showRouteLine)
            .putBoolean(KEY_SHOW_STOPS_MAP, s.showStopsOnMap)
            .putBoolean(KEY_SHOW_DEPOTS_MAP, s.showDepotsOnMap)
            .putBoolean(KEY_COLOR_BY_DIR, s.colorByDirection)
            .putString(KEY_ROUTE_COLOR_PALETTE, s.routeColorPalette.id)
            .putBoolean(KEY_SHOW_ROUTE_WIDGET, s.showRouteInWidget)
            .putBoolean(KEY_SHOW_FAV_STOPS_WIDGET, s.showFavoriteStopsInWidget)
            .putBoolean(KEY_HIDE_INACTIVE_WIDGET, s.hideInactiveInWidget)
            .putInt(KEY_REFRESH_MIN, s.refreshInterval.minutes)
            .putString(KEY_DATA_SOURCE_MODE, s.dataSourceMode.id)
            .putInt(KEY_LIVE_POLL_SEC, s.livePollInterval.seconds)
            .putBoolean(KEY_KEEP_SCREEN_ON, s.keepScreenOn)
            .putBoolean(KEY_SHOW_SERVICE_ALERTS, s.showServiceAlerts)
            .putBoolean(KEY_NOTIFY_FAVORITE_ALERTS, s.notifyFavoriteLineAlerts)
            .putString(
                KEY_NOTIFY_ALERT_CATEGORIES,
                s.notifyAlertCategories.joinToString(",") { it.id },
            )
            .putBoolean(KEY_HIDE_INACTIVE_MAP, s.hideInactiveOnMap)
            .putString(KEY_WIDGET_FRAMING_RADIUS, s.widgetFramingRadius.id)
            .putString(KEY_WIDGET_DIRECTION_FILTER, s.widgetDirectionFilter.id)
            .putString(KEY_WIDGET_ANCHOR_STOP_ID, s.widgetAnchorStopId.orEmpty())
            .apply()
    }

    private fun readFavoriteLines(): List<String> {
        val raw = prefs.getString(KEY_FAVORITE_LINES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val rawCode = arr.optString(i).trim().uppercase()
                val code = if (rawCode.isNotEmpty()) {
                    com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(rawCode)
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

    private fun saveFavoriteLines(lines: List<String>) {
        val arr = JSONArray()
        lines.forEach { arr.put(it) }
        prefs.edit().putString(KEY_FAVORITE_LINES, arr.toString()).apply()
    }

    private fun readFavoriteStops(): List<FavoriteStop> {
        val raw = prefs.getString(KEY_FAVORITE_STOPS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<FavoriteStop>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val stopId = obj.optString("id").trim()
                if (stopId.isEmpty()) continue
                val rawStopLine = obj.optString("line", "").trim()
                val migratedStopLine = if (rawStopLine.isNotEmpty()) {
                    com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(rawStopLine)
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

    private fun saveFavoriteStops(stops: List<FavoriteStop>) {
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
        prefs.edit().putString(KEY_FAVORITE_STOPS, arr.toString()).apply()
    }

    private fun readStopArrivalAlertRules(): List<StopArrivalAlertRule> {
        val raw = prefs.getString(KEY_STOP_ARRIVAL_RULES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<StopArrivalAlertRule>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val line = obj.optString("line", "").trim().uppercase()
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

    private fun saveStopArrivalAlertRules(rules: List<StopArrivalAlertRule>) {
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
        prefs.edit().putString(KEY_STOP_ARRIVAL_RULES, arr.toString()).commit()
    }

    private fun readActiveLiveTrackStates(): Map<String, ActiveLiveTrackState> {
        val raw = prefs.getString(KEY_ACTIVE_LIVE_TRACKS, null) ?: return emptyMap()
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

    private fun saveActiveLiveTrackStates(states: Map<String, ActiveLiveTrackState>) {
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
        prefs.edit().putString(KEY_ACTIVE_LIVE_TRACKS, arr.toString()).commit()
    }

    private fun readCompletedArrivalWindows(nowMillis: Long): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_COMPLETED_ARRIVAL_WINDOWS, null) ?: return LinkedHashMap()
        val cutoff = nowMillis - COMPLETED_WINDOW_RETENTION_MS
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

    private fun readCompletedWindowTokens(nowMillis: Long): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_COMPLETED_WINDOW_VEHICLES, null) ?: return LinkedHashMap()
        val cutoff = nowMillis - COMPLETED_WINDOW_RETENTION_MS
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

    companion object {
        private const val PREFS_NAME = "tobus_torino_prefs"
        private const val KEY_LINE = "selected_line"
        private const val KEY_MAP_STYLE = "map_style"
        private const val KEY_CAMERA_MODE = "camera_mode"
        private const val KEY_FIXED_LAT = "fixed_lat"
        private const val KEY_FIXED_LON = "fixed_lon"
        private const val KEY_FIXED_ZOOM = "fixed_zoom"
        private const val KEY_SHOW_LABELS = "show_vehicle_labels"
        private const val KEY_SHOW_ROUTE = "show_route_line"
        private const val KEY_SHOW_STOPS_MAP = "show_stops_on_map"
        private const val KEY_SHOW_DEPOTS_MAP = "show_depots_on_map"
        private const val KEY_COLOR_BY_DIR = "color_by_direction"
        private const val KEY_ROUTE_COLOR_PALETTE = "route_color_palette"
        private const val KEY_SHOW_ROUTE_WIDGET = "show_route_in_widget"
        private const val KEY_SHOW_FAV_STOPS_WIDGET = "show_fav_stops_in_widget"
        private const val KEY_HIDE_INACTIVE_WIDGET = "hide_inactive_widget"
        private const val KEY_REFRESH_MIN = "refresh_minutes"
        private const val KEY_DATA_SOURCE_MODE = "data_source_mode"
        private const val KEY_LIVE_POLL_SEC = "live_poll_seconds"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_SHOW_SERVICE_ALERTS = "show_service_alerts"
        private const val KEY_NOTIFY_FAVORITE_ALERTS = "notify_favorite_line_alerts"
        private const val KEY_NOTIFY_ALERT_CATEGORIES = "notify_alert_categories_v1"
        private const val KEY_SEEN_ALERT_FINGERPRINTS = "seen_alert_fingerprints_v1"
        private const val KEY_ALERT_BASELINE_SEEDED = "alert_baseline_seeded_v1"
        private const val KEY_HIDE_INACTIVE_MAP = "hide_inactive_map"
        private const val KEY_FAVORITE_STOPS = "favorite_stops_v1"
        private const val KEY_FAVORITE_LINES = "favorite_lines_v1"
        private const val KEY_STOP_WIDGET_IDX = "stop_widget_fav_idx"
        private const val KEY_GITHUB_REPO = "github_update_repo"
        private const val KEY_LAST_UPDATE_CHECK_MS = "github_last_update_check_ms"
        private const val KEY_LAST_WIDGET_REFRESH_MS = "last_widget_refresh_attempt_ms"
        private const val KEY_LAST_WIDGET_RENDERED_LINE = "last_widget_rendered_line"
        private const val KEY_LAST_WIDGET_SUCCESS_MS = "last_widget_success_ms"
        private const val KEY_MAP_WIDGET_LINE_PREFIX = "map_widget_line_"
        private const val KEY_MAP_WIDGET_RENDERED_LINE_PREFIX = "map_widget_rendered_line_"
        private const val KEY_MAP_WIDGET_CONFIG_PREFIX = "map_widget_config_"
        private const val KEY_PENDING_PIN_WIDGET_LINE = "pending_pin_widget_line"
        private const val KEY_PENDING_PIN_WIDGET_CONFIG = "pending_pin_widget_config"
        private const val KEY_PENDING_PIN_WIDGET_TS = "pending_pin_widget_ts"
        private const val KEY_WIDGET_FRAMING_RADIUS = "widget_framing_radius"
        private const val KEY_WIDGET_DIRECTION_FILTER = "widget_direction_filter"
        private const val KEY_WIDGET_ANCHOR_STOP_ID = "widget_anchor_stop_id"
        private const val KEY_LAST_USER_LAT = "last_user_lat"
        private const val KEY_LAST_USER_LON = "last_user_lon"
        private const val KEY_LAST_USER_LOC_TS = "last_user_loc_ts"
        private const val PENDING_PIN_LINE_TTL_MS = 30_000L
        private const val KEY_DISMISSED_UPDATE_TAG = "github_dismissed_update_tag"
        private const val KEY_STOP_ARRIVAL_RULES = "stop_arrival_alert_rules_v1"
        private const val KEY_ACTIVE_LIVE_TRACKS = "active_live_arrival_tracks_v1"
        private const val KEY_COMPLETED_ARRIVAL_WINDOWS = "completed_arrival_windows_v1"
        private const val KEY_COMPLETED_WINDOW_VEHICLES = "completed_window_vehicles_v1"
        private const val KEY_ONE_SHOT_EMPTY_SINCE = "one_shot_empty_since_v1"
        private const val MAX_FAVORITES = 6
        private const val MAX_FAVORITE_LINES = 12
        private const val MAX_ARRIVAL_ALERT_RULES = 24
        private const val MAX_SEEN_ALERT_FINGERPRINTS = 600
        private const val SEEN_ALERT_RETENTION_MS = 90L * 24L * 60L * 60L * 1_000L
        private const val COMPLETED_WINDOW_RETENTION_MS = 3L * 24L * 60L * 60L * 1_000L
        private val seenAlertsLock = Any()
        private val pendingPinLock = Any()
        private val arrivalAlertsLock = Any()

        @Volatile
        private var instance: ToBusPreferences? = null

        fun getInstance(context: Context): ToBusPreferences {
            return instance ?: synchronized(this) {
                instance ?: ToBusPreferences(context).also { instance = it }
            }
        }
    }
}
