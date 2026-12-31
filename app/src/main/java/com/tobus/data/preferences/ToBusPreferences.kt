package com.tobus.data.preferences

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import com.tobus.BuildConfig
import com.tobus.core.ServiceArea
import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopSearchEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class ToBusPreferences private constructor(context: Context) {

    private val appContext: Context = context.applicationContext

    internal val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    internal val deviceLocalPrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(DEVICE_LOCAL_PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrateDeviceLocalKeysIfNeeded()
    }

    private fun migrateDeviceLocalKeysIfNeeded() {
        if (deviceLocalPrefs.getBoolean(KEY_DEVICE_LOCAL_MIGRATED, false)) return
        synchronized(deviceLocalMigrationLock) {
            if (deviceLocalPrefs.getBoolean(KEY_DEVICE_LOCAL_MIGRATED, false)) return
            val allLegacy = prefs.all
            val localEditor = deviceLocalPrefs.edit()
            val keysToRemoveFromBackup = ArrayList<String>()
            for ((key, value) in allLegacy) {
                if (!isDeviceLocalOnlyKey(key)) continue
                when (value) {
                    is String -> localEditor.putString(key, value)
                    is Long -> localEditor.putLong(key, value)
                    is Int -> localEditor.putInt(key, value)
                    is Boolean -> localEditor.putBoolean(key, value)
                    is Float -> localEditor.putFloat(key, value)
                }
                keysToRemoveFromBackup.add(key)
            }
            localEditor.putBoolean(KEY_DEVICE_LOCAL_MIGRATED, true)
            if (localEditor.commit() && keysToRemoveFromBackup.isNotEmpty()) {
                val backupEditor = prefs.edit()
                for (k in keysToRemoveFromBackup) {
                    backupEditor.remove(k)
                }
                backupEditor.commit()
            }
        }
    }

    private fun isDeviceLocalOnlyKey(key: String): Boolean =
        key == KEY_LAST_USER_LAT ||
            key == KEY_LAST_USER_LON ||
            key == KEY_LAST_USER_LOC_TS ||
            key == KEY_STOP_WIDGET_IDX ||
            key.startsWith("${KEY_STOP_WIDGET_IDX}_") ||
            key.startsWith(KEY_STOP_WIDGET_CONFIG_PREFIX) ||
            key.startsWith(KEY_MAP_WIDGET_LINE_PREFIX) ||
            key.startsWith(KEY_MAP_WIDGET_RENDERED_LINE_PREFIX) ||
            key.startsWith(KEY_MAP_WIDGET_SHOWN_DATA_PREFIX) ||
            key.startsWith(KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX) ||
            key.startsWith(KEY_MAP_WIDGET_CONFIG_PREFIX) ||
            key == KEY_LAST_WIDGET_REFRESH_MS ||
            key == KEY_LAST_WIDGET_RENDERED_LINE ||
            key == KEY_LAST_WIDGET_SUCCESS_MS ||
            key == KEY_PENDING_PIN_WIDGET_LINE ||
            key == KEY_PENDING_PIN_WIDGET_CONFIG ||
            key == KEY_PENDING_PIN_WIDGET_TS ||
            key == KEY_PENDING_PIN_STOP_WIDGET_CONFIG ||
            key == KEY_PENDING_PIN_STOP_WIDGET_TS

    private val _dismissedNoticeIds = MutableStateFlow(
        deviceLocalPrefs.getStringSet(KEY_DISMISSED_NOTICE_IDS, null).orEmpty().toSet(),
    )

    /** Notices of ToBus already read on this phone. Kept apart from the backup: a new phone may show them once more. */
    val dismissedNoticeIds: StateFlow<Set<String>> = _dismissedNoticeIds.asStateFlow()

    fun dismissNotice(id: String) {
        val ids = _dismissedNoticeIds.value + id
        _dismissedNoticeIds.value = ids
        deviceLocalPrefs.edit().putStringSet(KEY_DISMISSED_NOTICE_IDS, ids).apply()
    }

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

    /** Only if the user has not edited or deleted [expected] meanwhile. */
    fun replaceStopArrivalAlertRule(expected: StopArrivalAlertRule, replacement: StopArrivalAlertRule) {
        synchronized(arrivalAlertsLock) {
            val current = readStopArrivalAlertRules()
            if (expected !in current) return
            val updated = current.map { if (it == expected) replacement else it }
            saveStopArrivalAlertRules(updated)
            _stopArrivalAlertRules.value = updated
        }
    }

    /** Alerts whose direction has been checked. Outside the backup: a restored alert must be checked again. */
    fun checkedAlertDirections(): Set<String> =
        deviceLocalPrefs.getStringSet(KEY_CHECKED_ALERT_DIRECTIONS, null).orEmpty().toSet()

    fun saveCheckedAlertDirections(keys: Set<String>) {
        deviceLocalPrefs.edit().putStringSet(KEY_CHECKED_ALERT_DIRECTIONS, keys).apply()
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
            forgetVehicleLostByAlert(ruleId)
            return updated
        }
    }

    /**
     * The vehicle an alert was following when its signal went missing, to take it back when it returns. On disk because the
     * tracking service stops with the signal and the process may end; outside the backup because it is worth minutes.
     * Valid until the given time only: later the same vehicle is on another run, or on another day of a repeated alert.
     */
    fun vehicleLostByAlert(ruleId: String, nowMillis: Long): String? {
        val saved = deviceLocalPrefs.getString(KEY_LOST_VEHICLE_PREFIX + ruleId, null) ?: return null
        val validUntilMillis = saved.substringBefore('|').toLongOrNull() ?: return null
        return saved.substringAfter('|', "").takeIf { it.isNotBlank() && nowMillis < validUntilMillis }
    }

    fun rememberVehicleLostByAlert(ruleId: String, vehicleId: String, validUntilMillis: Long) {
        deviceLocalPrefs.edit().putString(KEY_LOST_VEHICLE_PREFIX + ruleId, "$validUntilMillis|$vehicleId").apply()
    }

    fun forgetVehicleLostByAlert(ruleId: String) {
        deviceLocalPrefs.edit().remove(KEY_LOST_VEHICLE_PREFIX + ruleId).apply()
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
                    !clean.startsWith(com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator.PRE_DEPARTURE_SYNTHETIC_VEHICLE_PREFIX) &&
                    clean != com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator.PRE_DEPARTURE_DISPLAY_LABEL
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

    /**
     * Adds or removes a favourite; the second value says whether it was added. With [MAX_FAVORITE_LINES] already saved nothing
     * changes: the new line used to push out the last one, and a favourite disappeared without a word.
     * [atEnd] keeps the order of the taps: in the first run 3, 16CD, 18, 10 came back in the picker as 10, 18, 16CD, 3.
     */
    fun toggleFavoriteLine(lineCode: String, atEnd: Boolean = false): Pair<List<String>, Boolean> {
        val raw = lineCode.trim().uppercase()
        if (raw.isEmpty()) return _favoriteLines.value to false
        val cleaned = com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
        synchronized(settingsLock) {
            val current = _favoriteLines.value.toMutableList()
            val idx = current.indexOfFirst { it.equals(cleaned, ignoreCase = true) }
            val added: Boolean
            if (idx >= 0) {
                current.removeAt(idx)
                added = false
            } else {
                if (current.size >= MAX_FAVORITE_LINES) return _favoriteLines.value to false
                current.add(if (atEnd) current.size else 0, cleaned)
                added = true
            }
            saveFavoriteLines(current)
            _favoriteLines.value = current
            return current to added
        }
    }

    fun reorderFavoriteLines(orderedLines: List<String>): List<String> {
        synchronized(settingsLock) {
            val existing = _favoriteLines.value
            if (existing.size < 2) return existing
            val normalized = ArrayList<String>(existing.size)
            for (raw in orderedLines) {
                val cleaned = raw.trim().uppercase()
                    .takeIf { it.isNotEmpty() }
                    ?.let {
                        com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(it)
                            .takeIf { c -> c.isNotBlank() && c != "?" } ?: it
                    }
                    ?: continue
                if (existing.any { it.equals(cleaned, ignoreCase = true) } &&
                    normalized.none { it.equals(cleaned, ignoreCase = true) }
                ) {
                    normalized.add(cleaned)
                }
            }
            // Append any existing favorites omitted by caller so reordering never loses lines
            for (item in existing) {
                if (normalized.none { it.equals(item, ignoreCase = true) }) {
                    normalized.add(item)
                }
            }
            val capped = if (normalized.size > MAX_FAVORITE_LINES) {
                normalized.subList(0, MAX_FAVORITE_LINES).toList()
            } else {
                normalized
            }
            if (capped == existing) return existing
            saveFavoriteLines(capped)
            _favoriteLines.value = capped
            return capped
        }
    }

    fun updateSettings(transform: (UserWidgetSettings) -> UserWidgetSettings): UserWidgetSettings {
        synchronized(settingsLock) {
            val updated = transform(_settings.value)
            saveSettings(updated)
            _settings.value = updated
            return updated
        }
    }

    /** Same rule as [toggleFavoriteLine]: with [MAX_FAVORITES] saved a new stop is refused, it does not push the oldest out. */
    fun toggleFavoriteStop(stop: FavoriteStop): Pair<List<FavoriteStop>, Boolean> {
        synchronized(settingsLock) {
            val current = readFavoriteStops().toMutableList()
            val existingIdx = current.indexOfFirst {
                it.stopId.equals(stop.stopId, ignoreCase = true)
            }
            val added: Boolean
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                added = false
            } else {
                if (current.size >= MAX_FAVORITES) return current to false
                current.add(0, stop)
                added = true
            }
            saveFavoriteStops(current)
            _favoriteStops.value = current
            return current to added
        }
    }

    fun removeFavoriteStop(stopId: String): List<FavoriteStop> {
        synchronized(settingsLock) {
            val updated = readFavoriteStops().filterNot { it.stopId.equals(stopId, ignoreCase = true) }
            saveFavoriteStops(updated)
            _favoriteStops.value = updated
            return updated
        }
    }

    /** Only if the user has not removed or saved again [expected] meanwhile. Its place in the list does not change. */
    fun replaceFavoriteStop(expected: FavoriteStop, replacement: FavoriteStop): Boolean {
        synchronized(settingsLock) {
            val current = readFavoriteStops()
            if (expected !in current) return false
            val updated = current.map { if (it == expected) replacement else it }
            saveFavoriteStops(updated)
            _favoriteStops.value = updated
            return true
        }
    }

    /** Favourites whose direction has been checked. Outside the backup, like [checkedAlertDirections]. */
    fun checkedFavoriteDirections(): Set<String> =
        deviceLocalPrefs.getStringSet(KEY_CHECKED_FAVORITE_DIRECTIONS, null).orEmpty().toSet()

    fun saveCheckedFavoriteDirections(keys: Set<String>) {
        deviceLocalPrefs.edit().putStringSet(KEY_CHECKED_FAVORITE_DIRECTIONS, keys).apply()
    }

    fun currentRecentSearchedStops(): List<StopSearchEntry> = readRecentSearchedStops()

    fun recordRecentSearchedStop(entry: StopSearchEntry): List<StopSearchEntry> {
        val current = readRecentSearchedStops().toMutableList()
        current.removeAll { it.stopId.equals(entry.stopId, ignoreCase = true) }
        current.add(0, entry)
        val capped = if (current.size > MAX_RECENT_SEARCHED_STOPS) {
            current.subList(0, MAX_RECENT_SEARCHED_STOPS).toList()
        } else {
            current.toList()
        }
        saveRecentSearchedStops(capped)
        return capped
    }

    fun clearRecentSearchedStops(): List<StopSearchEntry> {
        deviceLocalPrefs.edit().remove(KEY_RECENT_SEARCHED_STOPS).apply()
        return emptyList()
    }

    private fun readRecentSearchedStops(): List<StopSearchEntry> {
        val raw = deviceLocalPrefs.getString(KEY_RECENT_SEARCHED_STOPS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<StopSearchEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val stopId = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                val lat = obj.optDouble("lat", Double.NaN)
                val lon = obj.optDouble("lon", Double.NaN)
                if (stopId.isEmpty() || name.isEmpty() || lat.isNaN() || lon.isNaN()) continue
                val stopCode = obj.optString("code").trim().ifEmpty { stopId }
                val linesArr = obj.optJSONArray("lines")
                val lines = if (linesArr != null) {
                    List(linesArr.length()) { idx -> linesArr.optString(idx) }.filter { it.isNotBlank() }
                } else {
                    emptyList()
                }
                val headsArr = obj.optJSONArray("heads")
                val heads = if (headsArr != null) {
                    List(headsArr.length()) { idx -> headsArr.optString(idx) }.filter { it.isNotBlank() }
                } else {
                    emptyList()
                }
                val lhObj = obj.optJSONObject("lh")
                val lhMap = if (lhObj != null) {
                    val map = LinkedHashMap<String, String>(lhObj.length())
                    val keys = lhObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = lhObj.optString(k).trim()
                        if (k.isNotBlank() && v.isNotBlank()) map[k] = v
                    }
                    map
                } else {
                    emptyMap()
                }
                out.add(
                    StopSearchEntry(
                        stopId = stopId,
                        stopCode = stopCode,
                        name = name,
                        lat = lat,
                        lon = lon,
                        lines = lines,
                        headsigns = heads,
                        lineHeadsigns = lhMap,
                    ),
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun saveRecentSearchedStops(entries: List<StopSearchEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            val obj = JSONObject()
            obj.put("id", e.stopId)
            obj.put("code", e.stopCode)
            obj.put("name", e.name)
            obj.put("lat", e.lat)
            obj.put("lon", e.lon)
            obj.put("lines", JSONArray(e.lines))
            obj.put("heads", JSONArray(e.headsigns))
            if (e.lineHeadsigns.isNotEmpty()) {
                val lh = JSONObject()
                for ((k, v) in e.lineHeadsigns) lh.put(k, v)
                obj.put("lh", lh)
            }
            arr.put(obj)
        }
        deviceLocalPrefs.edit().putString(KEY_RECENT_SEARCHED_STOPS, arr.toString()).apply()
    }

    fun getActiveStopWidgetIndex(): Int = deviceLocalPrefs.getInt(KEY_STOP_WIDGET_IDX, 0).coerceAtLeast(0)

    fun getStopWidgetIndex(appWidgetId: Int): Int {
        val perWidgetKey = "${KEY_STOP_WIDGET_IDX}_$appWidgetId"
        return if (deviceLocalPrefs.contains(perWidgetKey)) {
            deviceLocalPrefs.getInt(perWidgetKey, 0).coerceAtLeast(0)
        } else {
            getActiveStopWidgetIndex()
        }
    }

    fun cycleStopWidgetIndex(delta: Int): Int {
        val count = readFavoriteStops().size
        if (count <= 1) {
            deviceLocalPrefs.edit().putInt(KEY_STOP_WIDGET_IDX, 0).apply()
            return 0
        }
        val cur = getActiveStopWidgetIndex() % count
        val next = ((cur + delta) % count + count) % count
        deviceLocalPrefs.edit().putInt(KEY_STOP_WIDGET_IDX, next).apply()
        return next
    }

    fun cycleStopWidgetIndex(appWidgetId: Int, delta: Int): Int {
        val count = readFavoriteStops().size
        val perWidgetKey = "${KEY_STOP_WIDGET_IDX}_$appWidgetId"
        if (count <= 1) {
            deviceLocalPrefs.edit().putInt(perWidgetKey, 0).apply()
            return 0
        }
        val cur = getStopWidgetIndex(appWidgetId) % count
        val next = ((cur + delta) % count + count) % count
        deviceLocalPrefs.edit().putInt(perWidgetKey, next).apply()
        return next
    }

    fun clearStopWidgetIndex(appWidgetId: Int) {
        deviceLocalPrefs.edit().remove("${KEY_STOP_WIDGET_IDX}_$appWidgetId").apply()
    }

    fun getStopWidgetConfig(appWidgetId: Int): WidgetStopConfig? {
        if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val raw = deviceLocalPrefs.getString("${KEY_STOP_WIDGET_CONFIG_PREFIX}$appWidgetId", null) ?: return null
        return parseWidgetStopConfigJson(raw)
    }

    fun setStopWidgetConfig(appWidgetId: Int, config: WidgetStopConfig) {
        if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return
        val normalized = WidgetStopConfig(
            stopId = config.stopId?.trim()?.takeIf { it.isNotEmpty() },
            selectedLines = config.selectedLines
                .mapNotNull { normalizeLineCode(it) }
                .toSet(),
        )
        deviceLocalPrefs.edit()
            .putString("${KEY_STOP_WIDGET_CONFIG_PREFIX}$appWidgetId", serializeWidgetStopConfigJson(normalized))
            .commit()
    }

    fun clearStopWidgetPrefs(appWidgetId: Int) {
        deviceLocalPrefs.edit()
            .remove("${KEY_STOP_WIDGET_IDX}_$appWidgetId")
            .remove("${KEY_STOP_WIDGET_CONFIG_PREFIX}$appWidgetId")
            .apply()
    }

    fun setPendingPinStopWidgetConfig(
        config: WidgetStopConfig,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val normalized = WidgetStopConfig(
            stopId = config.stopId?.trim()?.takeIf { it.isNotEmpty() },
            selectedLines = config.selectedLines
                .mapNotNull { normalizeLineCode(it) }
                .toSet(),
        )
        synchronized(pendingPinLock) {
            deviceLocalPrefs.edit()
                .putString(KEY_PENDING_PIN_STOP_WIDGET_CONFIG, serializeWidgetStopConfigJson(normalized))
                .putLong(KEY_PENDING_PIN_STOP_WIDGET_TS, nowMillis)
                .commit()
        }
    }

    fun consumePendingPinStopWidgetConfigIfFresh(
        nowMillis: Long = System.currentTimeMillis(),
    ): WidgetStopConfig? {
        synchronized(pendingPinLock) {
            val raw = deviceLocalPrefs.getString(KEY_PENDING_PIN_STOP_WIDGET_CONFIG, null) ?: return null
            val ts = deviceLocalPrefs.getLong(KEY_PENDING_PIN_STOP_WIDGET_TS, 0L)
            deviceLocalPrefs.edit()
                .remove(KEY_PENDING_PIN_STOP_WIDGET_CONFIG)
                .remove(KEY_PENDING_PIN_STOP_WIDGET_TS)
                .commit()
            if (nowMillis - ts !in 0L..PENDING_PIN_LINE_TTL_MS) return null
            return parseWidgetStopConfigJson(raw)
        }
    }

    fun clearPendingPinStopWidgetConfig() {
        synchronized(pendingPinLock) {
            deviceLocalPrefs.edit()
                .remove(KEY_PENDING_PIN_STOP_WIDGET_CONFIG)
                .remove(KEY_PENDING_PIN_STOP_WIDGET_TS)
                .commit()
        }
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

    fun isIncludeBetaUpdatesEnabled(): Boolean = prefs.getBoolean(KEY_INCLUDE_BETA_UPDATES, false)

    fun setIncludeBetaUpdatesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_INCLUDE_BETA_UPDATES, enabled).apply()
    }

    /** Trial of the drawn detours before they are on for everybody: see [com.tobus.data.remote.DetourFeed.IS_ON]. */
    fun isDetourTrialEnabled(): Boolean = prefs.getBoolean(KEY_DETOUR_TRIAL, false)

    fun setDetourTrialEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DETOUR_TRIAL, enabled).apply()
    }

    /** Which services know the open vehicle: useful when checking the data, only noise for who is waiting for a bus. */
    fun isVehicleSourcesShown(): Boolean = prefs.getBoolean(KEY_VEHICLE_SOURCES, false)

    fun setVehicleSourcesShown(shown: Boolean) {
        prefs.edit().putBoolean(KEY_VEHICLE_SOURCES, shown).apply()
    }

    /** Set when the introduction ends, cleared by the first vehicle or stop opened: who updates the app never sees the hint. */
    fun isMapHintPending(): Boolean = prefs.getBoolean(KEY_MAP_HINT_PENDING, false)

    fun setMapHintPending(pending: Boolean) {
        prefs.edit().putBoolean(KEY_MAP_HINT_PENDING, pending).apply()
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

    fun getReadAlertFingerprints(nowMillis: Long = System.currentTimeMillis()): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_READ_ALERT_FINGERPRINTS, null) ?: return LinkedHashMap()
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

    fun markAlertFingerprintsRead(
        fingerprints: Collection<String>,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        if (fingerprints.isEmpty()) return
        synchronized(seenAlertsLock) {
            val map = getReadAlertFingerprints(nowMillis)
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
            prefs.edit().putString(KEY_READ_ALERT_FINGERPRINTS, obj.toString()).apply()
        }
    }

    fun getLastFavoriteAlertCheckMillis(): Long =
        prefs.getLong(KEY_LAST_FAV_ALERT_CHECK_MS, 0L)

    fun setLastFavoriteAlertCheckMillis(millis: Long) {
        prefs.edit().putLong(KEY_LAST_FAV_ALERT_CHECK_MS, millis).apply()
    }

    fun getNextFavoriteAlertAlarmAtMillis(): Long =
        deviceLocalPrefs.getLong(KEY_NEXT_FAV_ALERT_ALARM_AT_MS, 0L)

    fun setNextFavoriteAlertAlarmAtMillis(epochMillis: Long) {
        deviceLocalPrefs.edit().putLong(KEY_NEXT_FAV_ALERT_ALARM_AT_MS, epochMillis).apply()
    }

    fun clearNextFavoriteAlertAlarmAtMillis() {
        deviceLocalPrefs.edit().remove(KEY_NEXT_FAV_ALERT_ALARM_AT_MS).apply()
    }

    fun getNextWidgetPeriodicAlarmAtMillis(): Long =
        deviceLocalPrefs.getLong(KEY_NEXT_WIDGET_PERIODIC_ALARM_AT_MS, 0L)

    fun setNextWidgetPeriodicAlarmAtMillis(epochMillis: Long) {
        deviceLocalPrefs.edit().putLong(KEY_NEXT_WIDGET_PERIODIC_ALARM_AT_MS, epochMillis).apply()
    }

    fun clearNextWidgetPeriodicAlarmAtMillis() {
        deviceLocalPrefs.edit().remove(KEY_NEXT_WIDGET_PERIODIC_ALARM_AT_MS).apply()
    }

    fun getLastWidgetRefreshAttemptMillis(): Long =
        deviceLocalPrefs.getLong(KEY_LAST_WIDGET_REFRESH_MS, 0L)

    fun setLastWidgetRefreshAttemptMillis(millis: Long) {
        deviceLocalPrefs.edit().putLong(KEY_LAST_WIDGET_REFRESH_MS, millis).apply()
    }

    fun getLastWidgetRenderedLine(): String =
        deviceLocalPrefs.getString(KEY_LAST_WIDGET_RENDERED_LINE, "")?.trim()?.uppercase().orEmpty()

    fun setLastWidgetRenderedLine(lineCode: String) {
        deviceLocalPrefs.edit().putString(KEY_LAST_WIDGET_RENDERED_LINE, lineCode.trim().uppercase()).apply()
    }

    fun getLastWidgetSuccessMillis(): Long =
        deviceLocalPrefs.getLong(KEY_LAST_WIDGET_SUCCESS_MS, 0L)

    fun setLastWidgetSuccessMillis(millis: Long) {
        deviceLocalPrefs.edit().putLong(KEY_LAST_WIDGET_SUCCESS_MS, millis).apply()
    }

    /**
     * Returns the fixed GTT line configured for a specific Home Screen map widget instance,
     * or `null` if this widget ID has not been assigned a line yet.
     */
    fun getMapWidgetLine(appWidgetId: Int): String? {
        if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val raw = deviceLocalPrefs.getString("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId", null)?.trim()?.uppercase()
            ?: return null
        if (raw.isEmpty()) return null
        return com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(raw)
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
        val clean = com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
        deviceLocalPrefs.edit()
            .putString("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId", clean)
            .commit()
    }

    /**
     * Android empties every widget when the app is updated and when the phone restarts, so a drawing made before then is
     * no longer on screen. Believing it was, a refresh without data "kept" a blank widget whose buttons did nothing
     * (seen on 25/12 with 1.1.0 too: update at night, while the GTT feed is empty).
     */
    private val widgetDrawingEpoch: String by lazy {
        val updatedAt = runCatching {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
        val boots = runCatching {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)
        "$updatedAt:$boots"
    }

    /** Line drawn on the widget, or empty when nothing of ours is on screen. */
    fun getMapWidgetRenderedLine(appWidgetId: Int): String {
        if (deviceLocalPrefs.getString(KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX + appWidgetId, null) != widgetDrawingEpoch) return ""
        return deviceLocalPrefs.getString("${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId", "")?.trim()?.uppercase().orEmpty()
    }

    fun setMapWidgetRenderedLine(appWidgetId: Int, lineCode: String) {
        val clean = lineCode.trim().uppercase()
        deviceLocalPrefs.edit()
            .putString("${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId", clean)
            .putString(KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX + appWidgetId, widgetDrawingEpoch)
            .putString(KEY_LAST_WIDGET_RENDERED_LINE, clean)
            .apply()
    }

    /** Time of the data the map widget is showing (its clock pill); 0 = never drawn by this version. */
    fun getMapWidgetShownDataMillis(appWidgetId: Int): Long =
        deviceLocalPrefs.getLong("${KEY_MAP_WIDGET_SHOWN_DATA_PREFIX}$appWidgetId", 0L)

    fun setMapWidgetShownDataMillis(appWidgetId: Int, dataMillis: Long) {
        deviceLocalPrefs.edit().putLong("${KEY_MAP_WIDGET_SHOWN_DATA_PREFIX}$appWidgetId", dataMillis).apply()
    }

    fun clearMapWidgetPrefs(appWidgetId: Int) {
        deviceLocalPrefs.edit()
            .remove("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId")
            .remove("${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId")
            .remove("${KEY_MAP_WIDGET_SHOWN_DATA_PREFIX}$appWidgetId")
            .remove(KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX + appWidgetId)
            .remove("${KEY_MAP_WIDGET_CONFIG_PREFIX}$appWidgetId")
            .apply()
    }

    /**
     * Returns the full per-widget display configuration (line, direction filter, framing mode,
     * framing radius, anchor favorite stop) if explicitly configured for [appWidgetId].
     */
    fun getMapWidgetConfig(appWidgetId: Int): WidgetMapConfig? {
        if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val rawJson = deviceLocalPrefs.getString("${KEY_MAP_WIDGET_CONFIG_PREFIX}$appWidgetId", null)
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
        deviceLocalPrefs.edit()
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
        deviceLocalPrefs.edit()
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
        deviceLocalPrefs.edit()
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
            val rawConfig = deviceLocalPrefs.getString(KEY_PENDING_PIN_WIDGET_CONFIG, null)
            val line = deviceLocalPrefs.getString(KEY_PENDING_PIN_WIDGET_LINE, null)?.trim()?.uppercase()
                ?.takeIf { it.isNotEmpty() }
            if (rawConfig.isNullOrBlank() && line == null) return null
            val ts = deviceLocalPrefs.getLong(KEY_PENDING_PIN_WIDGET_TS, 0L)
            deviceLocalPrefs.edit()
                .remove(KEY_PENDING_PIN_WIDGET_LINE)
                .remove(KEY_PENDING_PIN_WIDGET_CONFIG)
                .remove(KEY_PENDING_PIN_WIDGET_TS)
                .commit()
            if (nowMillis - ts !in 0L..PENDING_PIN_LINE_TTL_MS) return null
            val parsed = rawConfig?.let { parseWidgetMapConfigJson(it) }
            if (parsed != null && parsed.lineCode.isNotEmpty()) return parsed
            return line?.let { WidgetMapConfig(lineCode = it) }
        }
    }

    fun clearPendingPinWidgetLine() {
        synchronized(pendingPinLock) {
            deviceLocalPrefs.edit()
                .remove(KEY_PENDING_PIN_WIDGET_LINE)
                .remove(KEY_PENDING_PIN_WIDGET_CONFIG)
                .remove(KEY_PENDING_PIN_WIDGET_TS)
                .commit()
        }
    }

    /**
     * Caches the user's most recent foreground GPS fix in strictly device-local storage
     * (excluded from Android Auto Backup) so "Around me" widget framing works without
     * requesting background location permissions.
     */
    fun setLastKnownUserLocation(lat: Double, lon: Double, timestampMillis: Long = System.currentTimeMillis()) {
        if (!lat.isFinite() || !lon.isFinite()) return
        if (!ServiceArea.contains(lat, lon)) return
        deviceLocalPrefs.edit()
            .putLong(KEY_LAST_USER_LAT, java.lang.Double.doubleToRawLongBits(lat))
            .putLong(KEY_LAST_USER_LON, java.lang.Double.doubleToRawLongBits(lon))
            .putLong(KEY_LAST_USER_LOC_TS, timestampMillis)
            .apply()
    }

    data class CommuterStats(
        val firstSeenMillis: Long = 0L,
        val appOpenCount: Int = 0,
        val activeDaysCount: Int = 0,
        val topLine: String? = null,
        val topLineCount: Int = 0,
        val topLines: List<Pair<String, Int>> = emptyList(),
        val topStopName: String? = null,
        val topStopCount: Int = 0,
        val historicTramsSpottedCount: Int = 0,
        val historicTramLabels: List<String> = emptyList(),
    )

    fun recordCommuterAppOpen(nowMillis: Long = System.currentTimeMillis()) {
        synchronized(commuterStatsLock) {
            runCatching {
                val editor = deviceLocalPrefs.edit()
                val existingFirst = deviceLocalPrefs.getLong(KEY_COMMUTER_FIRST_SEEN_MS, 0L)
                if (existingFirst <= 0L) {
                    editor.putLong(KEY_COMMUTER_FIRST_SEEN_MS, nowMillis)
                }
                val opens = deviceLocalPrefs.getInt(KEY_COMMUTER_APP_OPENS, 0) + 1
                editor.putInt(KEY_COMMUTER_APP_OPENS, opens)
                val todayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("Europe/Rome")
                }.format(java.util.Date(nowMillis))
                val days = deviceLocalPrefs.getStringSet(KEY_COMMUTER_ACTIVE_DAYS, null)
                    ?.toMutableSet()
                    ?: mutableSetOf()
                if (days.add(todayKey)) {
                    editor.putStringSet(KEY_COMMUTER_ACTIVE_DAYS, days)
                }
                editor.apply()
            }
        }
    }

    fun recordCommuterLineView(lineCode: String) {
        val clean = lineCode.trim().uppercase()
        if (clean.isEmpty()) return
        synchronized(commuterStatsLock) {
            runCatching {
                val obj = readStatsJsonObject(KEY_COMMUTER_LINE_COUNTS)
                obj.put(clean, obj.optInt(clean, 0) + 1)
                trimJsonCountMap(obj, MAX_COMMUTER_STAT_ENTRIES)
                deviceLocalPrefs.edit().putString(KEY_COMMUTER_LINE_COUNTS, obj.toString()).apply()
            }
        }
    }

    fun recordCommuterStopView(stopId: String, stopName: String) {
        val cleanId = stopId.trim()
        val cleanName = stopName.trim()
        if (cleanId.isEmpty() || cleanName.isEmpty()) return
        synchronized(commuterStatsLock) {
            runCatching {
                val counts = readStatsJsonObject(KEY_COMMUTER_STOP_COUNTS)
                val names = readStatsJsonObject(KEY_COMMUTER_STOP_NAMES)
                counts.put(cleanId, counts.optInt(cleanId, 0) + 1)
                names.put(cleanId, cleanName)
                val removed = trimJsonCountMap(counts, MAX_COMMUTER_STAT_ENTRIES)
                removed.forEach { names.remove(it) }
                deviceLocalPrefs.edit()
                    .putString(KEY_COMMUTER_STOP_COUNTS, counts.toString())
                    .putString(KEY_COMMUTER_STOP_NAMES, names.toString())
                    .apply()
            }
        }
    }

    fun recordCommuterHistoricTramSpot(fleetLabelOrId: String) {
        val clean = fleetLabelOrId.trim().uppercase()
        if (clean.isEmpty()) return
        synchronized(commuterStatsLock) {
            runCatching {
                val existing = deviceLocalPrefs.getStringSet(KEY_COMMUTER_HISTORIC_TRAMS, null)
                    ?.toMutableSet()
                    ?: mutableSetOf()
                if (existing.add(clean)) {
                    deviceLocalPrefs.edit().putStringSet(KEY_COMMUTER_HISTORIC_TRAMS, existing).apply()
                }
            }
        }
    }

    fun readCommuterStats(): CommuterStats = synchronized(commuterStatsLock) {
        runCatching {
            val firstSeen = deviceLocalPrefs.getLong(KEY_COMMUTER_FIRST_SEEN_MS, 0L)
            val opens = deviceLocalPrefs.getInt(KEY_COMMUTER_APP_OPENS, 0)
            val storedDays = deviceLocalPrefs.getStringSet(KEY_COMMUTER_ACTIVE_DAYS, null)?.size ?: 0
            val activeDays = if (storedDays > 0) storedDays else if (opens > 0 || firstSeen > 0L) 1 else 0
            val lineCounts = readStatsJsonObject(KEY_COMMUTER_LINE_COUNTS)
            val rankedLines = mutableListOf<Pair<String, Int>>()
            val lineKeys = lineCounts.keys()
            while (lineKeys.hasNext()) {
                val key = lineKeys.next()
                val value = lineCounts.optInt(key, 0)
                if (value > 0) rankedLines += key to value
            }
            rankedLines.sortWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
            val top3Lines = rankedLines.take(3)
            val topLine = top3Lines.firstOrNull()?.first
            val topLineCount = top3Lines.firstOrNull()?.second ?: 0

            val stopCounts = readStatsJsonObject(KEY_COMMUTER_STOP_COUNTS)
            val stopNames = readStatsJsonObject(KEY_COMMUTER_STOP_NAMES)
            var topStopName: String? = null
            var topStopCount = 0
            val stopKeys = stopCounts.keys()
            while (stopKeys.hasNext()) {
                val key = stopKeys.next()
                val value = stopCounts.optInt(key, 0)
                val name = stopNames.optString(key, "").trim()
                if (value > topStopCount && name.isNotEmpty()) {
                    topStopCount = value
                    topStopName = name
                }
            }
            val historicTrams = deviceLocalPrefs.getStringSet(KEY_COMMUTER_HISTORIC_TRAMS, null)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.sorted()
                ?: emptyList()
            CommuterStats(
                firstSeenMillis = firstSeen,
                appOpenCount = opens,
                activeDaysCount = activeDays,
                topLine = topLine,
                topLineCount = topLineCount,
                topLines = top3Lines,
                topStopName = topStopName,
                topStopCount = topStopCount,
                historicTramsSpottedCount = historicTrams.size,
                historicTramLabels = historicTrams,
            )
        }.getOrDefault(CommuterStats())
    }

    private fun readStatsJsonObject(key: String): JSONObject {
        val raw = deviceLocalPrefs.getString(key, null) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
    }

    private fun trimJsonCountMap(obj: JSONObject, maxEntries: Int): List<String> {
        if (obj.length() <= maxEntries) return emptyList()
        val entries = mutableListOf<Pair<String, Int>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            entries.add(k to obj.optInt(k, 0))
        }
        val toRemove = entries.sortedBy { it.second }.take(entries.size - maxEntries).map { it.first }
        toRemove.forEach { obj.remove(it) }
        return toRemove
    }

    fun getLastKnownUserLocation(): Triple<Double, Double, Long>? {
        if (!deviceLocalPrefs.contains(KEY_LAST_USER_LOC_TS)) return null
        val ts = deviceLocalPrefs.getLong(KEY_LAST_USER_LOC_TS, 0L)
        if (ts <= 0L) return null
        val lat = java.lang.Double.longBitsToDouble(deviceLocalPrefs.getLong(KEY_LAST_USER_LAT, 0L))
        val lon = java.lang.Double.longBitsToDouble(deviceLocalPrefs.getLong(KEY_LAST_USER_LON, 0L))
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (!ServiceArea.contains(lat, lon)) return null
        return Triple(lat, lon, ts)
    }

    fun exportConfigBackupJson(nowMillis: Long = System.currentTimeMillis()): String {
        val currentRules = synchronized(arrivalAlertsLock) {
            readStopArrivalAlertRules()
        }
        return ToBusConfigBackupCodec.encodeToJson(
            settings = currentSettings(),
            favoriteStops = readFavoriteStops(),
            favoriteLines = readFavoriteLines(),
            stopArrivalAlertRules = currentRules,
            nowMillis = nowMillis,
        )
    }

    fun importConfigBackup(
        backup: ToBusConfigBackup,
        nowMillis: Long = System.currentTimeMillis(),
    ): ToBusConfigBackup {
        val sanitizedBase = ToBusConfigBackupCodec.sanitizeSettings(backup.settings)
        val sanitizedStops = ToBusConfigBackupCodec.sanitizeFavoriteStops(backup.favoriteStops)
        val sanitizedLines = ToBusConfigBackupCodec.sanitizeFavoriteLines(backup.favoriteLines)
        val sanitizedRules = ToBusConfigBackupCodec.sanitizeAlertRules(backup.stopArrivalAlertRules, nowMillis)

        synchronized(settingsLock) {
            val sanitizedSettings = sanitizedBase.copy(
                hasCompletedOnboarding = currentSettings().hasCompletedOnboarding || sanitizedBase.hasCompletedOnboarding,
            )
            saveSettings(sanitizedSettings)
            _settings.value = sanitizedSettings

            saveFavoriteStops(sanitizedStops)
            _favoriteStops.value = sanitizedStops

            saveFavoriteLines(sanitizedLines)
            _favoriteLines.value = sanitizedLines

            synchronized(arrivalAlertsLock) {
                saveStopArrivalAlertRules(sanitizedRules)
                _stopArrivalAlertRules.value = sanitizedRules
                val validRuleIds = sanitizedRules.asSequence()
                    .filter { it.enabled }
                    .mapTo(HashSet(sanitizedRules.size)) { it.id }
                val currentTracks = readActiveLiveTrackStates()
                val retainedTracks = currentTracks.filterKeys { it in validRuleIds }
                if (retainedTracks.size != currentTracks.size) {
                    saveActiveLiveTrackStates(retainedTracks)
                    _activeLiveAlertRuleIds.value = retainedTracks.keys.toSet()
                }
            }

            return backup.copy(
                settings = sanitizedSettings,
                favoriteStops = sanitizedStops,
                favoriteLines = sanitizedLines,
                stopArrivalAlertRules = sanitizedRules,
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "tobus_torino_prefs"
        private const val DEVICE_LOCAL_PREFS_NAME = "tobus_device_local_prefs"
        private const val KEY_CHECKED_ALERT_DIRECTIONS = "checked_alert_directions"
        private const val KEY_CHECKED_FAVORITE_DIRECTIONS = "checked_favorite_directions"
        private const val KEY_DISMISSED_NOTICE_IDS = "dismissed_notice_ids"
        private const val KEY_DEVICE_LOCAL_MIGRATED = "device_local_migrated_v1"
        private const val KEY_NEXT_FAV_ALERT_ALARM_AT_MS = "next_fav_alert_alarm_at_ms"
        private const val KEY_NEXT_WIDGET_PERIODIC_ALARM_AT_MS = "next_widget_periodic_alarm_at_ms"
        internal const val KEY_LINE = "selected_line"
        internal const val KEY_MAP_STYLE = "map_style"
        internal const val KEY_AUTO_MAP_STYLE = "auto_map_style"
        internal const val KEY_APP_VISUAL_STYLE = "app_visual_style"
        internal const val KEY_HAS_COMPLETED_ONBOARDING = "has_completed_onboarding"
        internal const val KEY_CAMERA_MODE = "camera_mode"
        internal const val KEY_FIXED_LAT = "fixed_lat"
        internal const val KEY_FIXED_LON = "fixed_lon"
        internal const val KEY_FIXED_ZOOM = "fixed_zoom"
        internal const val KEY_SHOW_LABELS = "show_vehicle_labels"
        internal const val KEY_SHOW_NEARBY_VEHICLES = "show_nearby_vehicles"
        internal const val KEY_SHOW_ROUTE = "show_route_line"
        internal const val KEY_SHOW_STOPS_MAP = "show_stops_on_map"
        internal const val KEY_SHOW_DEPOTS_MAP = "show_depots_on_map"
        internal const val KEY_COLOR_BY_DIR = "color_by_direction"
        internal const val KEY_ROUTE_COLOR_PALETTE = "route_color_palette"
        internal const val KEY_SHOW_ROUTE_WIDGET = "show_route_in_widget"
        internal const val KEY_SHOW_FAV_STOPS_WIDGET = "show_fav_stops_in_widget"
        internal const val KEY_HIDE_INACTIVE_WIDGET = "hide_inactive_widget"
        internal const val KEY_REFRESH_MIN = "refresh_minutes"
        internal const val KEY_DATA_SOURCE_MODE = "data_source_mode"
        internal const val KEY_LIVE_POLL_SEC = "live_poll_seconds"
        internal const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        internal const val KEY_SHOW_SERVICE_ALERTS = "show_service_alerts"
        internal const val KEY_NOTIFY_FAVORITE_ALERTS = "notify_favorite_line_alerts"
        internal const val KEY_NOTIFY_ALERT_CATEGORIES = "notify_alert_categories_v1"
        private const val KEY_SEEN_ALERT_FINGERPRINTS = "seen_alert_fingerprints_v1"
        private const val KEY_READ_ALERT_FINGERPRINTS = "read_alert_fingerprints_v1"
        private const val KEY_ALERT_BASELINE_SEEDED = "alert_baseline_seeded_v1"
        private const val KEY_LAST_FAV_ALERT_CHECK_MS = "last_favorite_alert_check_ms"
        internal const val KEY_HIDE_INACTIVE_MAP = "hide_inactive_map"
        internal const val KEY_FAVORITE_STOPS = "favorite_stops_v1"
        internal const val KEY_FAVORITE_LINES = "favorite_lines_v1"
        private const val KEY_RECENT_SEARCHED_STOPS = "recent_searched_stops_v1"
        private const val KEY_STOP_WIDGET_IDX = "stop_widget_fav_idx"
        private const val KEY_GITHUB_REPO = "github_update_repo"
        private const val KEY_LAST_UPDATE_CHECK_MS = "github_last_update_check_ms"
        private const val KEY_LAST_WIDGET_REFRESH_MS = "last_widget_refresh_attempt_ms"
        private const val KEY_LAST_WIDGET_RENDERED_LINE = "last_widget_rendered_line"
        private const val KEY_LAST_WIDGET_SUCCESS_MS = "last_widget_success_ms"
        private const val KEY_MAP_WIDGET_LINE_PREFIX = "map_widget_line_"
        private const val KEY_MAP_WIDGET_RENDERED_LINE_PREFIX = "map_widget_rendered_line_"
        private const val KEY_MAP_WIDGET_SHOWN_DATA_PREFIX = "map_widget_shown_data_ms_"
        private const val KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX = "map_widget_drawing_epoch_"
        private const val KEY_MAP_WIDGET_CONFIG_PREFIX = "map_widget_config_"
        private const val KEY_STOP_WIDGET_CONFIG_PREFIX = "stop_widget_config_"
        private const val KEY_PENDING_PIN_WIDGET_LINE = "pending_pin_widget_line"
        private const val KEY_PENDING_PIN_WIDGET_CONFIG = "pending_pin_widget_config"
        private const val KEY_PENDING_PIN_WIDGET_TS = "pending_pin_widget_ts"
        private const val KEY_PENDING_PIN_STOP_WIDGET_CONFIG = "pending_pin_stop_widget_config"
        private const val KEY_PENDING_PIN_STOP_WIDGET_TS = "pending_pin_stop_widget_ts"
        internal const val KEY_WIDGET_FRAMING_RADIUS = "widget_framing_radius"
        internal const val KEY_WIDGET_DIRECTION_FILTER = "widget_direction_filter"
        internal const val KEY_WIDGET_ANCHOR_STOP_ID = "widget_anchor_stop_id"
        private const val KEY_LAST_USER_LAT = "last_user_lat"
        private const val KEY_LAST_USER_LON = "last_user_lon"
        private const val KEY_LAST_USER_LOC_TS = "last_user_loc_ts"
        private const val KEY_COMMUTER_FIRST_SEEN_MS = "commuter_first_seen_ms"
        private const val KEY_COMMUTER_APP_OPENS = "commuter_app_opens"
        private const val KEY_COMMUTER_ACTIVE_DAYS = "commuter_active_days_set"
        private const val KEY_COMMUTER_LINE_COUNTS = "commuter_line_counts_json"
        private const val KEY_COMMUTER_STOP_COUNTS = "commuter_stop_counts_json"
        private const val KEY_COMMUTER_STOP_NAMES = "commuter_stop_names_json"
        private const val KEY_COMMUTER_HISTORIC_TRAMS = "commuter_historic_trams_set"
        private const val MAX_COMMUTER_STAT_ENTRIES = 60
        private val commuterStatsLock = Any()
        private const val PENDING_PIN_LINE_TTL_MS = 30_000L
        private const val KEY_DISMISSED_UPDATE_TAG = "github_dismissed_update_tag"
        private const val KEY_VEHICLE_SOURCES = "debug_vehicle_sources_v1"
        private const val KEY_MAP_HINT_PENDING = "map_hint_pending_v1"
        private const val KEY_DETOUR_TRIAL = "debug_drawn_detours_v1"
        private const val KEY_INCLUDE_BETA_UPDATES = "debug_include_beta_updates_v1"
        internal const val KEY_STOP_ARRIVAL_RULES = "stop_arrival_alert_rules_v1"
        internal const val KEY_ACTIVE_LIVE_TRACKS = "active_live_arrival_tracks_v1"
        internal const val KEY_COMPLETED_ARRIVAL_WINDOWS = "completed_arrival_windows_v1"
        internal const val KEY_COMPLETED_WINDOW_VEHICLES = "completed_window_vehicles_v1"
        private const val KEY_LOST_VEHICLE_PREFIX = "alert_lost_vehicle_"
        private const val KEY_ONE_SHOT_EMPTY_SINCE = "one_shot_empty_since_v1"
        internal const val MAX_FAVORITES = 6
        internal const val MAX_FAVORITE_LINES = 12
        internal const val MAX_RECENT_SEARCHED_STOPS = 6
        internal const val MAX_ARRIVAL_ALERT_RULES = 24
        private const val MAX_SEEN_ALERT_FINGERPRINTS = 600
        private const val SEEN_ALERT_RETENTION_MS = 90L * 24L * 60L * 60L * 1_000L
        internal const val COMPLETED_WINDOW_RETENTION_MS = 3L * 24L * 60L * 60L * 1_000L
        private val seenAlertsLock = Any()
        private val pendingPinLock = Any()
        private val arrivalAlertsLock = Any()
        private val settingsLock = Any()
        private val deviceLocalMigrationLock = Any()

        @Volatile
        private var instance: ToBusPreferences? = null

        fun getInstance(context: Context): ToBusPreferences {
            return instance ?: synchronized(this) {
                instance ?: ToBusPreferences(context).also { instance = it }
            }
        }
    }
}
