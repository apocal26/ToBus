// App settings, update/debug flags, last known location, commuter stats, and backup import/export.
package com.tobus.data.preferences

import com.tobus.BuildConfig
import com.tobus.core.ServiceArea
import com.tobus.data.model.settings.UserWidgetSettings
import org.json.JSONObject

fun ToBusPreferences.dismissNotice(id: String) {
    val ids = _dismissedNoticeIds.value + id
    _dismissedNoticeIds.value = ids
    deviceLocalPrefs.edit().putStringSet(ToBusPreferences.KEY_DISMISSED_NOTICE_IDS, ids).apply()
}


fun ToBusPreferences.updateSettings(transform: (UserWidgetSettings) -> UserWidgetSettings): UserWidgetSettings {
    synchronized(ToBusPreferences.settingsLock) {
        val updated = transform(_settings.value)
        saveSettings(updated)
        _settings.value = updated
        return updated
    }
}


fun ToBusPreferences.getGithubRepo(): String {
    val saved = prefs.getString(ToBusPreferences.KEY_GITHUB_REPO, null)?.trim().orEmpty()
    return if (saved.isNotEmpty()) saved else BuildConfig.GITHUB_REPO
}

fun ToBusPreferences.setGithubRepo(repoSlug: String) {
    val cleaned = repoSlug.trim()
    prefs.edit().apply {
        if (cleaned.isEmpty()) remove(ToBusPreferences.KEY_GITHUB_REPO) else putString(ToBusPreferences.KEY_GITHUB_REPO, cleaned)
    }.apply()
}

fun ToBusPreferences.getLastUpdateCheckMillis(): Long = prefs.getLong(ToBusPreferences.KEY_LAST_UPDATE_CHECK_MS, 0L)

fun ToBusPreferences.setLastUpdateCheckMillis(millis: Long) {
    prefs.edit().putLong(ToBusPreferences.KEY_LAST_UPDATE_CHECK_MS, millis).apply()
}

fun ToBusPreferences.getDismissedUpdateTag(): String? = prefs.getString(ToBusPreferences.KEY_DISMISSED_UPDATE_TAG, null)

fun ToBusPreferences.setDismissedUpdateTag(tag: String?) {
    prefs.edit().putString(ToBusPreferences.KEY_DISMISSED_UPDATE_TAG, tag?.trim()).apply()
}

fun ToBusPreferences.isIncludeBetaUpdatesEnabled(): Boolean = prefs.getBoolean(ToBusPreferences.KEY_INCLUDE_BETA_UPDATES, false)

fun ToBusPreferences.setIncludeBetaUpdatesEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(ToBusPreferences.KEY_INCLUDE_BETA_UPDATES, enabled).apply()
}

/** Trial of the drawn detours before they are on for everybody: see [com.tobus.data.remote.DetourFeed.IS_ON]. */
fun ToBusPreferences.isDetourTrialEnabled(): Boolean = prefs.getBoolean(ToBusPreferences.KEY_DETOUR_TRIAL, false)

fun ToBusPreferences.setDetourTrialEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(ToBusPreferences.KEY_DETOUR_TRIAL, enabled).apply()
}

/** Which services know the open vehicle: useful when checking the data, only noise for who is waiting for a bus. */
fun ToBusPreferences.isVehicleSourcesShown(): Boolean = prefs.getBoolean(ToBusPreferences.KEY_VEHICLE_SOURCES, false)

fun ToBusPreferences.setVehicleSourcesShown(shown: Boolean) {
    prefs.edit().putBoolean(ToBusPreferences.KEY_VEHICLE_SOURCES, shown).apply()
}

/** Set when the introduction ends, cleared by the first vehicle or stop opened: who updates the app never sees the hint. */
fun ToBusPreferences.isMapHintPending(): Boolean = prefs.getBoolean(ToBusPreferences.KEY_MAP_HINT_PENDING, false)

fun ToBusPreferences.setMapHintPending(pending: Boolean) {
    prefs.edit().putBoolean(ToBusPreferences.KEY_MAP_HINT_PENDING, pending).apply()
}


/**
 * Caches the user's most recent foreground GPS fix in strictly device-local storage
 * (excluded from Android Auto Backup) so "Around me" widget framing works without
 * requesting background location permissions.
 */
fun ToBusPreferences.setLastKnownUserLocation(lat: Double, lon: Double, timestampMillis: Long = System.currentTimeMillis()) {
    if (!lat.isFinite() || !lon.isFinite()) return
    if (!ServiceArea.contains(lat, lon)) return
    deviceLocalPrefs.edit()
        .putLong(ToBusPreferences.KEY_LAST_USER_LAT, java.lang.Double.doubleToRawLongBits(lat))
        .putLong(ToBusPreferences.KEY_LAST_USER_LON, java.lang.Double.doubleToRawLongBits(lon))
        .putLong(ToBusPreferences.KEY_LAST_USER_LOC_TS, timestampMillis)
        .apply()
}


fun ToBusPreferences.recordCommuterAppOpen(nowMillis: Long = System.currentTimeMillis()) {
    synchronized(ToBusPreferences.commuterStatsLock) {
        runCatching {
            val editor = deviceLocalPrefs.edit()
            val existingFirst = deviceLocalPrefs.getLong(ToBusPreferences.KEY_COMMUTER_FIRST_SEEN_MS, 0L)
            if (existingFirst <= 0L) {
                editor.putLong(ToBusPreferences.KEY_COMMUTER_FIRST_SEEN_MS, nowMillis)
            }
            val opens = deviceLocalPrefs.getInt(ToBusPreferences.KEY_COMMUTER_APP_OPENS, 0) + 1
            editor.putInt(ToBusPreferences.KEY_COMMUTER_APP_OPENS, opens)
            val todayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("Europe/Rome")
            }.format(java.util.Date(nowMillis))
            val days = deviceLocalPrefs.getStringSet(ToBusPreferences.KEY_COMMUTER_ACTIVE_DAYS, null)
                ?.toMutableSet()
                ?: mutableSetOf()
            if (days.add(todayKey)) {
                editor.putStringSet(ToBusPreferences.KEY_COMMUTER_ACTIVE_DAYS, days)
            }
            editor.apply()
        }
    }
}

fun ToBusPreferences.recordCommuterLineView(lineCode: String) {
    val clean = lineCode.trim().uppercase()
    if (clean.isEmpty()) return
    synchronized(ToBusPreferences.commuterStatsLock) {
        runCatching {
            val obj = readStatsJsonObject(ToBusPreferences.KEY_COMMUTER_LINE_COUNTS)
            obj.put(clean, obj.optInt(clean, 0) + 1)
            trimJsonCountMap(obj, ToBusPreferences.MAX_COMMUTER_STAT_ENTRIES)
            deviceLocalPrefs.edit().putString(ToBusPreferences.KEY_COMMUTER_LINE_COUNTS, obj.toString()).apply()
        }
    }
}

fun ToBusPreferences.recordCommuterStopView(stopId: String, stopName: String) {
    val cleanId = stopId.trim()
    val cleanName = stopName.trim()
    if (cleanId.isEmpty() || cleanName.isEmpty()) return
    synchronized(ToBusPreferences.commuterStatsLock) {
        runCatching {
            val counts = readStatsJsonObject(ToBusPreferences.KEY_COMMUTER_STOP_COUNTS)
            val names = readStatsJsonObject(ToBusPreferences.KEY_COMMUTER_STOP_NAMES)
            counts.put(cleanId, counts.optInt(cleanId, 0) + 1)
            names.put(cleanId, cleanName)
            val removed = trimJsonCountMap(counts, ToBusPreferences.MAX_COMMUTER_STAT_ENTRIES)
            removed.forEach { names.remove(it) }
            deviceLocalPrefs.edit()
                .putString(ToBusPreferences.KEY_COMMUTER_STOP_COUNTS, counts.toString())
                .putString(ToBusPreferences.KEY_COMMUTER_STOP_NAMES, names.toString())
                .apply()
        }
    }
}

fun ToBusPreferences.recordCommuterHistoricTramSpot(fleetLabelOrId: String) {
    val clean = fleetLabelOrId.trim().uppercase()
    if (clean.isEmpty()) return
    synchronized(ToBusPreferences.commuterStatsLock) {
        runCatching {
            val existing = deviceLocalPrefs.getStringSet(ToBusPreferences.KEY_COMMUTER_HISTORIC_TRAMS, null)
                ?.toMutableSet()
                ?: mutableSetOf()
            if (existing.add(clean)) {
                deviceLocalPrefs.edit().putStringSet(ToBusPreferences.KEY_COMMUTER_HISTORIC_TRAMS, existing).apply()
            }
        }
    }
}

fun ToBusPreferences.readCommuterStats(): ToBusPreferences.CommuterStats = synchronized(ToBusPreferences.commuterStatsLock) {
    runCatching {
        val firstSeen = deviceLocalPrefs.getLong(ToBusPreferences.KEY_COMMUTER_FIRST_SEEN_MS, 0L)
        val opens = deviceLocalPrefs.getInt(ToBusPreferences.KEY_COMMUTER_APP_OPENS, 0)
        val storedDays = deviceLocalPrefs.getStringSet(ToBusPreferences.KEY_COMMUTER_ACTIVE_DAYS, null)?.size ?: 0
        val activeDays = if (storedDays > 0) storedDays else if (opens > 0 || firstSeen > 0L) 1 else 0
        val lineCounts = readStatsJsonObject(ToBusPreferences.KEY_COMMUTER_LINE_COUNTS)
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

        val stopCounts = readStatsJsonObject(ToBusPreferences.KEY_COMMUTER_STOP_COUNTS)
        val stopNames = readStatsJsonObject(ToBusPreferences.KEY_COMMUTER_STOP_NAMES)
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
        val historicTrams = deviceLocalPrefs.getStringSet(ToBusPreferences.KEY_COMMUTER_HISTORIC_TRAMS, null)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.sorted()
            ?: emptyList()
        ToBusPreferences.CommuterStats(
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
    }.getOrDefault(ToBusPreferences.CommuterStats())
}

private fun ToBusPreferences.readStatsJsonObject(key: String): JSONObject {
    val raw = deviceLocalPrefs.getString(key, null) ?: return JSONObject()
    return runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
}

private fun ToBusPreferences.trimJsonCountMap(obj: JSONObject, maxEntries: Int): List<String> {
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

fun ToBusPreferences.getLastKnownUserLocation(): Triple<Double, Double, Long>? {
    if (!deviceLocalPrefs.contains(ToBusPreferences.KEY_LAST_USER_LOC_TS)) return null
    val ts = deviceLocalPrefs.getLong(ToBusPreferences.KEY_LAST_USER_LOC_TS, 0L)
    if (ts <= 0L) return null
    val lat = java.lang.Double.longBitsToDouble(deviceLocalPrefs.getLong(ToBusPreferences.KEY_LAST_USER_LAT, 0L))
    val lon = java.lang.Double.longBitsToDouble(deviceLocalPrefs.getLong(ToBusPreferences.KEY_LAST_USER_LON, 0L))
    if (!lat.isFinite() || !lon.isFinite()) return null
    if (!ServiceArea.contains(lat, lon)) return null
    return Triple(lat, lon, ts)
}

fun ToBusPreferences.exportConfigBackupJson(nowMillis: Long = System.currentTimeMillis()): String {
    val currentRules = synchronized(ToBusPreferences.arrivalAlertsLock) {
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

fun ToBusPreferences.importConfigBackup(
    backup: ToBusConfigBackup,
    nowMillis: Long = System.currentTimeMillis(),
): ToBusConfigBackup {
    val sanitizedBase = ToBusConfigBackupCodec.sanitizeSettings(backup.settings)
    val sanitizedStops = ToBusConfigBackupCodec.sanitizeFavoriteStops(backup.favoriteStops)
    val sanitizedLines = ToBusConfigBackupCodec.sanitizeFavoriteLines(backup.favoriteLines)
    val sanitizedRules = ToBusConfigBackupCodec.sanitizeAlertRules(backup.stopArrivalAlertRules, nowMillis)

    synchronized(ToBusPreferences.settingsLock) {
        val sanitizedSettings = sanitizedBase.copy(
            hasCompletedOnboarding = currentSettings().hasCompletedOnboarding || sanitizedBase.hasCompletedOnboarding,
        )
        saveSettings(sanitizedSettings)
        _settings.value = sanitizedSettings

        saveFavoriteStops(sanitizedStops)
        _favoriteStops.value = sanitizedStops

        saveFavoriteLines(sanitizedLines)
        _favoriteLines.value = sanitizedLines

        synchronized(ToBusPreferences.arrivalAlertsLock) {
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

