// Favorite lines, favorite stops, checked favorite directions, and recent searched stops persistence.
package com.tobus.data.preferences

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopSearchEntry
import org.json.JSONArray
import org.json.JSONObject

/**
 * Adds or removes a favourite; the second value says whether it was added. With [ToBusPreferences.MAX_FAVORITE_LINES] already saved nothing
 * changes: the new line used to push out the last one, and a favourite disappeared without a word.
 * [atEnd] keeps the order of the taps: in the first run 3, 16CD, 18, 10 came back in the picker as 10, 18, 16CD, 3.
 */
fun ToBusPreferences.toggleFavoriteLine(lineCode: String, atEnd: Boolean = false): Pair<List<String>, Boolean> {
    val raw = lineCode.trim().uppercase()
    if (raw.isEmpty()) return _favoriteLines.value to false
    val cleaned = GttIdentifiers.normalizeGttLineCode(raw)
        .takeIf { it.isNotBlank() && it != "?" } ?: raw
    synchronized(ToBusPreferences.settingsLock) {
        val current = _favoriteLines.value.toMutableList()
        val idx = current.indexOfFirst { it.equals(cleaned, ignoreCase = true) }
        val added: Boolean
        if (idx >= 0) {
            current.removeAt(idx)
            added = false
        } else {
            if (current.size >= ToBusPreferences.MAX_FAVORITE_LINES) return _favoriteLines.value to false
            current.add(if (atEnd) current.size else 0, cleaned)
            added = true
        }
        saveFavoriteLines(current)
        _favoriteLines.value = current
        return current to added
    }
}

fun ToBusPreferences.reorderFavoriteLines(orderedLines: List<String>): List<String> {
    synchronized(ToBusPreferences.settingsLock) {
        val existing = _favoriteLines.value
        if (existing.size < 2) return existing
        val normalized = ArrayList<String>(existing.size)
        for (raw in orderedLines) {
            val cleaned = raw.trim().uppercase()
                .takeIf { it.isNotEmpty() }
                ?.let {
                    GttIdentifiers.normalizeGttLineCode(it)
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
        val capped = if (normalized.size > ToBusPreferences.MAX_FAVORITE_LINES) {
            normalized.subList(0, ToBusPreferences.MAX_FAVORITE_LINES).toList()
        } else {
            normalized
        }
        if (capped == existing) return existing
        saveFavoriteLines(capped)
        _favoriteLines.value = capped
        return capped
    }
}


/** Same rule as [toggleFavoriteLine]: with [ToBusPreferences.MAX_FAVORITES] saved a new stop is refused, it does not push the oldest out. */
fun ToBusPreferences.toggleFavoriteStop(stop: FavoriteStop): Pair<List<FavoriteStop>, Boolean> {
    synchronized(ToBusPreferences.settingsLock) {
        val current = readFavoriteStops().toMutableList()
        val existingIdx = current.indexOfFirst {
            it.stopId.equals(stop.stopId, ignoreCase = true)
        }
        val added: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            added = false
        } else {
            if (current.size >= ToBusPreferences.MAX_FAVORITES) return current to false
            current.add(0, stop)
            added = true
        }
        saveFavoriteStops(current)
        _favoriteStops.value = current
        return current to added
    }
}

fun ToBusPreferences.removeFavoriteStop(stopId: String): List<FavoriteStop> {
    synchronized(ToBusPreferences.settingsLock) {
        val updated = readFavoriteStops().filterNot { it.stopId.equals(stopId, ignoreCase = true) }
        saveFavoriteStops(updated)
        _favoriteStops.value = updated
        return updated
    }
}

/** Only if the user has not removed or saved again [expected] meanwhile. Its place in the list does not change. */
fun ToBusPreferences.replaceFavoriteStop(expected: FavoriteStop, replacement: FavoriteStop): Boolean {
    synchronized(ToBusPreferences.settingsLock) {
        val current = readFavoriteStops()
        if (expected !in current) return false
        val updated = current.map { if (it == expected) replacement else it }
        saveFavoriteStops(updated)
        _favoriteStops.value = updated
        return true
    }
}

/** Favourites whose direction has been checked. Outside the backup, like [checkedAlertDirections]. */
fun ToBusPreferences.checkedFavoriteDirections(): Set<String> =
    deviceLocalPrefs.getStringSet(ToBusPreferences.KEY_CHECKED_FAVORITE_DIRECTIONS, null).orEmpty().toSet()

fun ToBusPreferences.saveCheckedFavoriteDirections(keys: Set<String>) {
    deviceLocalPrefs.edit().putStringSet(ToBusPreferences.KEY_CHECKED_FAVORITE_DIRECTIONS, keys).apply()
}

fun ToBusPreferences.currentRecentSearchedStops(): List<StopSearchEntry> = readRecentSearchedStops()

fun ToBusPreferences.recordRecentSearchedStop(entry: StopSearchEntry): List<StopSearchEntry> {
    val current = readRecentSearchedStops().toMutableList()
    current.removeAll { it.stopId.equals(entry.stopId, ignoreCase = true) }
    current.add(0, entry)
    val capped = if (current.size > ToBusPreferences.MAX_RECENT_SEARCHED_STOPS) {
        current.subList(0, ToBusPreferences.MAX_RECENT_SEARCHED_STOPS).toList()
    } else {
        current.toList()
    }
    saveRecentSearchedStops(capped)
    return capped
}

fun ToBusPreferences.clearRecentSearchedStops(): List<StopSearchEntry> {
    deviceLocalPrefs.edit().remove(ToBusPreferences.KEY_RECENT_SEARCHED_STOPS).apply()
    return emptyList()
}

private fun ToBusPreferences.readRecentSearchedStops(): List<StopSearchEntry> {
    val raw = deviceLocalPrefs.getString(ToBusPreferences.KEY_RECENT_SEARCHED_STOPS, null) ?: return emptyList()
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

private fun ToBusPreferences.saveRecentSearchedStops(entries: List<StopSearchEntry>) {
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
    deviceLocalPrefs.edit().putString(ToBusPreferences.KEY_RECENT_SEARCHED_STOPS, arr.toString()).apply()
}

