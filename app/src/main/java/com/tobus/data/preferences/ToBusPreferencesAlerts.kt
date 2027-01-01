// Stop-arrival alert rules, favorite-alert seen/read fingerprints, and alert alarm schedules.
package com.tobus.data.preferences

import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import org.json.JSONObject

fun ToBusPreferences.upsertStopArrivalAlertRule(rule: StopArrivalAlertRule): List<StopArrivalAlertRule> {
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        val current = readStopArrivalAlertRules().toMutableList()
        val idx = current.indexOfFirst { it.id == rule.id }
        if (idx >= 0) {
            current[idx] = rule
        } else {
            current.add(0, rule)
        }
        val capped = current.take(ToBusPreferences.MAX_ARRIVAL_ALERT_RULES)
        saveStopArrivalAlertRules(capped)
        _stopArrivalAlertRules.value = capped
        return capped
    }
}

/** Only if the user has not edited or deleted [expected] meanwhile. */
fun ToBusPreferences.replaceStopArrivalAlertRule(expected: StopArrivalAlertRule, replacement: StopArrivalAlertRule) {
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        val current = readStopArrivalAlertRules()
        if (expected !in current) return
        val updated = current.map { if (it == expected) replacement else it }
        saveStopArrivalAlertRules(updated)
        _stopArrivalAlertRules.value = updated
    }
}

/** Alerts whose direction has been checked. Outside the backup: a restored alert must be checked again. */
fun ToBusPreferences.checkedAlertDirections(): Set<String> =
    deviceLocalPrefs.getStringSet(ToBusPreferences.KEY_CHECKED_ALERT_DIRECTIONS, null).orEmpty().toSet()

fun ToBusPreferences.saveCheckedAlertDirections(keys: Set<String>) {
    deviceLocalPrefs.edit().putStringSet(ToBusPreferences.KEY_CHECKED_ALERT_DIRECTIONS, keys).apply()
}

fun ToBusPreferences.setStopArrivalAlertRuleEnabled(ruleId: String, enabled: Boolean): List<StopArrivalAlertRule> {
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        val updated = readStopArrivalAlertRules().map { r ->
            if (r.id == ruleId) r.copy(enabled = enabled) else r
        }
        saveStopArrivalAlertRules(updated)
        _stopArrivalAlertRules.value = updated
        return updated
    }
}

fun ToBusPreferences.deleteStopArrivalAlertRule(ruleId: String): List<StopArrivalAlertRule> {
    synchronized(ToBusPreferences.arrivalAlertsLock) {
        val updated = readStopArrivalAlertRules().filterNot { it.id == ruleId }
        saveStopArrivalAlertRules(updated)
        _stopArrivalAlertRules.value = updated
        removeActiveLiveTrackStateLocked(ruleId)
        clearOneShotEmptySinceLocked(ruleId)
        forgetVehicleLostByAlert(ruleId)
        return updated
    }
}


fun ToBusPreferences.isAlertBaselineSeeded(): Boolean = prefs.getBoolean(ToBusPreferences.KEY_ALERT_BASELINE_SEEDED, false)

fun ToBusPreferences.setAlertBaselineSeeded(seeded: Boolean) {
    prefs.edit().putBoolean(ToBusPreferences.KEY_ALERT_BASELINE_SEEDED, seeded).apply()
}

fun ToBusPreferences.getSeenAlertFingerprints(nowMillis: Long = System.currentTimeMillis()): MutableMap<String, Long> {
    val raw = prefs.getString(ToBusPreferences.KEY_SEEN_ALERT_FINGERPRINTS, null) ?: return LinkedHashMap()
    val cutoff = nowMillis - ToBusPreferences.SEEN_ALERT_RETENTION_MS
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

fun ToBusPreferences.markAlertFingerprintsSeen(
    fingerprints: Collection<String>,
    nowMillis: Long = System.currentTimeMillis(),
) {
    if (fingerprints.isEmpty()) return
    synchronized(ToBusPreferences.seenAlertsLock) {
        val map = getSeenAlertFingerprints(nowMillis)
        for (fp in fingerprints) {
            val clean = fp.trim()
            if (clean.isNotEmpty()) {
                map[clean] = nowMillis
            }
        }
        val pruned = if (map.size > ToBusPreferences.MAX_SEEN_ALERT_FINGERPRINTS) {
            map.entries
                .sortedByDescending { it.value }
                .take(ToBusPreferences.MAX_SEEN_ALERT_FINGERPRINTS)
                .associateTo(LinkedHashMap()) { it.key to it.value }
        } else {
            map
        }
        val obj = JSONObject()
        for ((k, v) in pruned) {
            obj.put(k, v)
        }
        prefs.edit().putString(ToBusPreferences.KEY_SEEN_ALERT_FINGERPRINTS, obj.toString()).apply()
    }
}

fun ToBusPreferences.clearSeenAlertFingerprints(keepBaselineSeeded: Boolean = true) {
    synchronized(ToBusPreferences.seenAlertsLock) {
        prefs.edit()
            .remove(ToBusPreferences.KEY_SEEN_ALERT_FINGERPRINTS)
            .putBoolean(ToBusPreferences.KEY_ALERT_BASELINE_SEEDED, keepBaselineSeeded)
            .apply()
    }
}

fun ToBusPreferences.getReadAlertFingerprints(nowMillis: Long = System.currentTimeMillis()): MutableMap<String, Long> {
    val raw = prefs.getString(ToBusPreferences.KEY_READ_ALERT_FINGERPRINTS, null) ?: return LinkedHashMap()
    val cutoff = nowMillis - ToBusPreferences.SEEN_ALERT_RETENTION_MS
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

fun ToBusPreferences.markAlertFingerprintsRead(
    fingerprints: Collection<String>,
    nowMillis: Long = System.currentTimeMillis(),
) {
    if (fingerprints.isEmpty()) return
    synchronized(ToBusPreferences.seenAlertsLock) {
        val map = getReadAlertFingerprints(nowMillis)
        for (fp in fingerprints) {
            val clean = fp.trim()
            if (clean.isNotEmpty()) {
                map[clean] = nowMillis
            }
        }
        val pruned = if (map.size > ToBusPreferences.MAX_SEEN_ALERT_FINGERPRINTS) {
            map.entries
                .sortedByDescending { it.value }
                .take(ToBusPreferences.MAX_SEEN_ALERT_FINGERPRINTS)
                .associateTo(LinkedHashMap()) { it.key to it.value }
        } else {
            map
        }
        val obj = JSONObject()
        for ((k, v) in pruned) {
            obj.put(k, v)
        }
        prefs.edit().putString(ToBusPreferences.KEY_READ_ALERT_FINGERPRINTS, obj.toString()).apply()
    }
}

fun ToBusPreferences.getLastFavoriteAlertCheckMillis(): Long =
    prefs.getLong(ToBusPreferences.KEY_LAST_FAV_ALERT_CHECK_MS, 0L)

fun ToBusPreferences.setLastFavoriteAlertCheckMillis(millis: Long) {
    prefs.edit().putLong(ToBusPreferences.KEY_LAST_FAV_ALERT_CHECK_MS, millis).apply()
}

fun ToBusPreferences.getNextFavoriteAlertAlarmAtMillis(): Long =
    deviceLocalPrefs.getLong(ToBusPreferences.KEY_NEXT_FAV_ALERT_ALARM_AT_MS, 0L)

fun ToBusPreferences.setNextFavoriteAlertAlarmAtMillis(epochMillis: Long) {
    deviceLocalPrefs.edit().putLong(ToBusPreferences.KEY_NEXT_FAV_ALERT_ALARM_AT_MS, epochMillis).apply()
}

fun ToBusPreferences.clearNextFavoriteAlertAlarmAtMillis() {
    deviceLocalPrefs.edit().remove(ToBusPreferences.KEY_NEXT_FAV_ALERT_ALARM_AT_MS).apply()
}

