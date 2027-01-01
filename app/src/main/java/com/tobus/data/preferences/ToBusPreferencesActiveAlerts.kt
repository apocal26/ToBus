// Active live arrival tracking state, lost-vehicle memory, one-shot empty timers, and completed windows.
package com.tobus.data.preferences

import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import org.json.JSONObject

/**
 * The vehicle an alert was following when its signal went missing, to take it back when it returns. On disk because the
 * tracking service stops with the signal and the process may end; outside the backup because it is worth minutes.
 * Valid until the given time only: later the same vehicle is on another run, or on another day of a repeated alert.
 */
fun ToBusPreferences.vehicleLostByAlert(ruleId: String, nowMillis: Long): String? {
    val saved = deviceLocalPrefs.getString(ToBusPreferences.KEY_LOST_VEHICLE_PREFIX + ruleId, null) ?: return null
    val validUntilMillis = saved.substringBefore('|').toLongOrNull() ?: return null
    return saved.substringAfter('|', "").takeIf { it.isNotBlank() && nowMillis < validUntilMillis }
}

fun ToBusPreferences.rememberVehicleLostByAlert(ruleId: String, vehicleId: String, validUntilMillis: Long) {
    deviceLocalPrefs.edit().putString(ToBusPreferences.KEY_LOST_VEHICLE_PREFIX + ruleId, "$validUntilMillis|$vehicleId").apply()
}

fun ToBusPreferences.forgetVehicleLostByAlert(ruleId: String) {
    deviceLocalPrefs.edit().remove(ToBusPreferences.KEY_LOST_VEHICLE_PREFIX + ruleId).apply()
}

fun ToBusPreferences.getOneShotEmptySinceMillis(ruleId: String): Long? {
    if (ruleId.isBlank()) return null
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        return readOneShotEmptySinceMap()[ruleId]?.takeIf { it > 0L }
    }
}

fun ToBusPreferences.setOneShotEmptySinceMillis(ruleId: String, epochMillis: Long) {
    if (ruleId.isBlank() || epochMillis <= 0L) return
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        val map = readOneShotEmptySinceMap()
        map[ruleId] = epochMillis
        saveOneShotEmptySinceMap(map)
    }
}

fun ToBusPreferences.clearOneShotEmptySince(ruleId: String) {
    if (ruleId.isBlank()) return
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        clearOneShotEmptySinceLocked(ruleId)
    }
}

internal fun ToBusPreferences.clearOneShotEmptySinceLocked(ruleId: String) {
    val map = readOneShotEmptySinceMap()
    if (map.remove(ruleId) != null) {
        saveOneShotEmptySinceMap(map)
    }
}

private fun ToBusPreferences.readOneShotEmptySinceMap(): MutableMap<String, Long> {
    val raw = prefs.getString(ToBusPreferences.KEY_ONE_SHOT_EMPTY_SINCE, null) ?: return LinkedHashMap()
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

private fun ToBusPreferences.saveOneShotEmptySinceMap(map: Map<String, Long>) {
    if (map.isEmpty()) {
        prefs.edit().remove(ToBusPreferences.KEY_ONE_SHOT_EMPTY_SINCE).commit()
        return
    }
    val obj = JSONObject()
    for ((k, v) in map) {
        obj.put(k, v)
    }
    prefs.edit().putString(ToBusPreferences.KEY_ONE_SHOT_EMPTY_SINCE, obj.toString()).commit()
}

fun ToBusPreferences.getActiveLiveTrackStates(): Map<String, ActiveLiveTrackState> {
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        return readActiveLiveTrackStates()
    }
}

fun ToBusPreferences.getActiveLiveTrackState(ruleId: String): ActiveLiveTrackState? =
    getActiveLiveTrackStates()[ruleId]

fun ToBusPreferences.upsertActiveLiveTrackState(state: ActiveLiveTrackState) {
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        val current = readActiveLiveTrackStates().toMutableMap()
        current[state.ruleId] = state
        saveActiveLiveTrackStates(current)
        _activeLiveAlertRuleIds.value = current.keys.toSet()
    }
}

fun ToBusPreferences.removeActiveLiveTrackState(ruleId: String) {
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        removeActiveLiveTrackStateLocked(ruleId)
    }
}

internal fun ToBusPreferences.removeActiveLiveTrackStateLocked(ruleId: String) {
    val current = readActiveLiveTrackStates().toMutableMap()
    if (current.remove(ruleId) != null) {
        saveActiveLiveTrackStates(current)
        _activeLiveAlertRuleIds.value = current.keys.toSet()
    }
}

fun ToBusPreferences.getCompletedArrivalWindowKeys(nowMillis: Long = System.currentTimeMillis()): Set<String> {
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        return readCompletedArrivalWindows(nowMillis).keys
    }
}

fun ToBusPreferences.markArrivalWindowCompleted(windowKey: String, nowMillis: Long = System.currentTimeMillis()) {
    val clean = windowKey.trim()
    if (clean.isEmpty()) return
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        val map = readCompletedArrivalWindows(nowMillis)
        map[clean] = nowMillis
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, v)
        }
        prefs.edit().putString(ToBusPreferences.KEY_COMPLETED_ARRIVAL_WINDOWS, obj.toString()).commit()
    }
}

fun ToBusPreferences.getCompletedVehiclesForWindow(
    windowKey: String,
    nowMillis: Long = System.currentTimeMillis(),
): Set<String> {
    val cleanWin = windowKey.trim()
    if (cleanWin.isEmpty()) return emptySet()
    val prefix = "$cleanWin|V:"
    synchronized(ToBusPreferences.arrivalAlertsLock) {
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

fun ToBusPreferences.getCompletedScheduledEpochsForWindow(
    windowKey: String,
    nowMillis: Long = System.currentTimeMillis(),
): Set<Long> {
    val cleanWin = windowKey.trim()
    if (cleanWin.isEmpty()) return emptySet()
    val prefix = "$cleanWin|E:"
    synchronized(ToBusPreferences.arrivalAlertsLock) {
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

fun ToBusPreferences.markWindowVehicleCompleted(
    windowKey: String,
    vararg vehicleTokens: String,
    scheduledEpochSec: Long = 0L,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val cleanWin = windowKey.trim()
    if (cleanWin.isEmpty()) return
    synchronized(ToBusPreferences.arrivalAlertsLock) {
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
        prefs.edit().putString(ToBusPreferences.KEY_COMPLETED_WINDOW_VEHICLES, obj.toString()).commit()
    }
}

