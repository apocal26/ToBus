// Home screen stop-widget and map-widget configuration, rendered state, and pending pin handoff.
package com.tobus.data.preferences

import com.tobus.data.preferences.ToBusPreferences.Companion.KEY_MAP_WIDGET_CONFIG_PREFIX
import com.tobus.data.preferences.ToBusPreferences.Companion.KEY_MAP_WIDGET_LINE_PREFIX
import com.tobus.data.preferences.ToBusPreferences.Companion.KEY_MAP_WIDGET_RENDERED_LINE_PREFIX
import com.tobus.data.preferences.ToBusPreferences.Companion.KEY_MAP_WIDGET_SHOWN_DATA_PREFIX
import com.tobus.data.preferences.ToBusPreferences.Companion.KEY_STOP_WIDGET_CONFIG_PREFIX
import com.tobus.core.GttIdentifiers
import com.tobus.core.normalizePreferenceLineCode
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetStopConfig

fun ToBusPreferences.getActiveStopWidgetIndex(): Int = deviceLocalPrefs.getInt(ToBusPreferences.KEY_STOP_WIDGET_IDX, 0).coerceAtLeast(0)

fun ToBusPreferences.getStopWidgetIndex(appWidgetId: Int): Int {
    val perWidgetKey = "${ToBusPreferences.KEY_STOP_WIDGET_IDX}_$appWidgetId"
    return if (deviceLocalPrefs.contains(perWidgetKey)) {
        deviceLocalPrefs.getInt(perWidgetKey, 0).coerceAtLeast(0)
    } else {
        getActiveStopWidgetIndex()
    }
}

fun ToBusPreferences.cycleStopWidgetIndex(delta: Int): Int {
    val count = readFavoriteStops().size
    if (count <= 1) {
        deviceLocalPrefs.edit().putInt(ToBusPreferences.KEY_STOP_WIDGET_IDX, 0).apply()
        return 0
    }
    val cur = getActiveStopWidgetIndex() % count
    val next = ((cur + delta) % count + count) % count
    deviceLocalPrefs.edit().putInt(ToBusPreferences.KEY_STOP_WIDGET_IDX, next).apply()
    return next
}

fun ToBusPreferences.cycleStopWidgetIndex(appWidgetId: Int, delta: Int): Int {
    val count = readFavoriteStops().size
    val perWidgetKey = "${ToBusPreferences.KEY_STOP_WIDGET_IDX}_$appWidgetId"
    if (count <= 1) {
        deviceLocalPrefs.edit().putInt(perWidgetKey, 0).apply()
        return 0
    }
    val cur = getStopWidgetIndex(appWidgetId) % count
    val next = ((cur + delta) % count + count) % count
    deviceLocalPrefs.edit().putInt(perWidgetKey, next).apply()
    return next
}

fun ToBusPreferences.clearStopWidgetIndex(appWidgetId: Int) {
    deviceLocalPrefs.edit().remove("${ToBusPreferences.KEY_STOP_WIDGET_IDX}_$appWidgetId").apply()
}

fun ToBusPreferences.getStopWidgetConfig(appWidgetId: Int): WidgetStopConfig? {
    if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return null
    val raw = deviceLocalPrefs.getString("${KEY_STOP_WIDGET_CONFIG_PREFIX}$appWidgetId", null) ?: return null
    return parseWidgetStopConfigJson(raw)
}

fun ToBusPreferences.setStopWidgetConfig(appWidgetId: Int, config: WidgetStopConfig) {
    if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return
    val normalized = WidgetStopConfig(
        stopId = config.stopId?.trim()?.takeIf { it.isNotEmpty() },
        selectedLines = config.selectedLines
            .mapNotNull { normalizePreferenceLineCode(it) }
            .toSet(),
    )
    deviceLocalPrefs.edit()
        .putString("${KEY_STOP_WIDGET_CONFIG_PREFIX}$appWidgetId", serializeWidgetStopConfigJson(normalized))
        .commit()
}

fun ToBusPreferences.clearStopWidgetPrefs(appWidgetId: Int) {
    deviceLocalPrefs.edit()
        .remove("${ToBusPreferences.KEY_STOP_WIDGET_IDX}_$appWidgetId")
        .remove("${KEY_STOP_WIDGET_CONFIG_PREFIX}$appWidgetId")
        .apply()
}

fun ToBusPreferences.setPendingPinStopWidgetConfig(
    config: WidgetStopConfig,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val normalized = WidgetStopConfig(
        stopId = config.stopId?.trim()?.takeIf { it.isNotEmpty() },
        selectedLines = config.selectedLines
            .mapNotNull { normalizePreferenceLineCode(it) }
            .toSet(),
    )
    synchronized(ToBusPreferences.pendingPinLock) {
        deviceLocalPrefs.edit()
            .putString(ToBusPreferences.KEY_PENDING_PIN_STOP_WIDGET_CONFIG, serializeWidgetStopConfigJson(normalized))
            .putLong(ToBusPreferences.KEY_PENDING_PIN_STOP_WIDGET_TS, nowMillis)
            .commit()
    }
}

fun ToBusPreferences.consumePendingPinStopWidgetConfigIfFresh(
    nowMillis: Long = System.currentTimeMillis(),
): WidgetStopConfig? {
    synchronized(ToBusPreferences.pendingPinLock) {
        val raw = deviceLocalPrefs.getString(ToBusPreferences.KEY_PENDING_PIN_STOP_WIDGET_CONFIG, null) ?: return null
        val ts = deviceLocalPrefs.getLong(ToBusPreferences.KEY_PENDING_PIN_STOP_WIDGET_TS, 0L)
        deviceLocalPrefs.edit()
            .remove(ToBusPreferences.KEY_PENDING_PIN_STOP_WIDGET_CONFIG)
            .remove(ToBusPreferences.KEY_PENDING_PIN_STOP_WIDGET_TS)
            .commit()
        if (nowMillis - ts !in 0L..ToBusPreferences.PENDING_PIN_LINE_TTL_MS) return null
        return parseWidgetStopConfigJson(raw)
    }
}

fun ToBusPreferences.clearPendingPinStopWidgetConfig() {
    synchronized(ToBusPreferences.pendingPinLock) {
        deviceLocalPrefs.edit()
            .remove(ToBusPreferences.KEY_PENDING_PIN_STOP_WIDGET_CONFIG)
            .remove(ToBusPreferences.KEY_PENDING_PIN_STOP_WIDGET_TS)
            .commit()
    }
}


fun ToBusPreferences.getNextWidgetPeriodicAlarmAtMillis(): Long =
    deviceLocalPrefs.getLong(ToBusPreferences.KEY_NEXT_WIDGET_PERIODIC_ALARM_AT_MS, 0L)

fun ToBusPreferences.setNextWidgetPeriodicAlarmAtMillis(epochMillis: Long) {
    deviceLocalPrefs.edit().putLong(ToBusPreferences.KEY_NEXT_WIDGET_PERIODIC_ALARM_AT_MS, epochMillis).apply()
}

fun ToBusPreferences.clearNextWidgetPeriodicAlarmAtMillis() {
    deviceLocalPrefs.edit().remove(ToBusPreferences.KEY_NEXT_WIDGET_PERIODIC_ALARM_AT_MS).apply()
}

fun ToBusPreferences.getLastWidgetRefreshAttemptMillis(): Long =
    deviceLocalPrefs.getLong(ToBusPreferences.KEY_LAST_WIDGET_REFRESH_MS, 0L)

fun ToBusPreferences.setLastWidgetRefreshAttemptMillis(millis: Long) {
    deviceLocalPrefs.edit().putLong(ToBusPreferences.KEY_LAST_WIDGET_REFRESH_MS, millis).apply()
}

fun ToBusPreferences.getLastWidgetRenderedLine(): String =
    deviceLocalPrefs.getString(ToBusPreferences.KEY_LAST_WIDGET_RENDERED_LINE, "")?.trim()?.uppercase().orEmpty()

fun ToBusPreferences.setLastWidgetRenderedLine(lineCode: String) {
    deviceLocalPrefs.edit().putString(ToBusPreferences.KEY_LAST_WIDGET_RENDERED_LINE, lineCode.trim().uppercase()).apply()
}

fun ToBusPreferences.getLastWidgetSuccessMillis(): Long =
    deviceLocalPrefs.getLong(ToBusPreferences.KEY_LAST_WIDGET_SUCCESS_MS, 0L)

fun ToBusPreferences.setLastWidgetSuccessMillis(millis: Long) {
    deviceLocalPrefs.edit().putLong(ToBusPreferences.KEY_LAST_WIDGET_SUCCESS_MS, millis).apply()
}

/**
 * Returns the fixed GTT line configured for a specific Home Screen map widget instance,
 * or `null` if this widget ID has not been assigned a line yet.
 */
fun ToBusPreferences.getMapWidgetLine(appWidgetId: Int): String? {
    if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return null
    val raw = deviceLocalPrefs.getString("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId", null)?.trim()?.uppercase()
        ?: return null
    if (raw.isEmpty()) return null
    return GttIdentifiers.normalizeGttLineCode(raw)
        .takeIf { it.isNotBlank() && it != "?" } ?: raw
}

/**
 * Permanently binds a Home Screen map widget instance to a fixed GTT line.
 * Uses synchronous commit so immediate broadcasts / Activity results never race on read.
 */
fun ToBusPreferences.setMapWidgetLine(appWidgetId: Int, lineCode: String) {
    if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return
    val raw = lineCode.trim().uppercase()
    if (raw.isEmpty()) return
    val clean = GttIdentifiers.normalizeGttLineCode(raw)
        .takeIf { it.isNotBlank() && it != "?" } ?: raw
    deviceLocalPrefs.edit()
        .putString("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId", clean)
        .commit()
}


/** Line drawn on the widget, or empty when nothing of ours is on screen. */
fun ToBusPreferences.getMapWidgetRenderedLine(appWidgetId: Int): String {
    if (deviceLocalPrefs.getString(ToBusPreferences.KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX + appWidgetId, null) != widgetDrawingEpoch) return ""
    return deviceLocalPrefs.getString("${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId", "")?.trim()?.uppercase().orEmpty()
}

fun ToBusPreferences.setMapWidgetRenderedLine(appWidgetId: Int, lineCode: String) {
    val clean = lineCode.trim().uppercase()
    deviceLocalPrefs.edit()
        .putString("${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId", clean)
        .putString(ToBusPreferences.KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX + appWidgetId, widgetDrawingEpoch)
        .putString(ToBusPreferences.KEY_LAST_WIDGET_RENDERED_LINE, clean)
        .apply()
}

/** Time of the data the map widget is showing (its clock pill); 0 = never drawn by this version. */
fun ToBusPreferences.getMapWidgetShownDataMillis(appWidgetId: Int): Long =
    deviceLocalPrefs.getLong("${KEY_MAP_WIDGET_SHOWN_DATA_PREFIX}$appWidgetId", 0L)

fun ToBusPreferences.setMapWidgetShownDataMillis(appWidgetId: Int, dataMillis: Long) {
    deviceLocalPrefs.edit().putLong("${KEY_MAP_WIDGET_SHOWN_DATA_PREFIX}$appWidgetId", dataMillis).apply()
}

fun ToBusPreferences.clearMapWidgetPrefs(appWidgetId: Int) {
    deviceLocalPrefs.edit()
        .remove("${KEY_MAP_WIDGET_LINE_PREFIX}$appWidgetId")
        .remove("${KEY_MAP_WIDGET_RENDERED_LINE_PREFIX}$appWidgetId")
        .remove("${KEY_MAP_WIDGET_SHOWN_DATA_PREFIX}$appWidgetId")
        .remove(ToBusPreferences.KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX + appWidgetId)
        .remove("${KEY_MAP_WIDGET_CONFIG_PREFIX}$appWidgetId")
        .apply()
}

/**
 * Returns the full per-widget display configuration (line, direction filter, framing mode,
 * framing radius, anchor favorite stop) if explicitly configured for [appWidgetId].
 */
fun ToBusPreferences.getMapWidgetConfig(appWidgetId: Int): WidgetMapConfig? {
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
fun ToBusPreferences.setMapWidgetConfig(appWidgetId: Int, config: WidgetMapConfig) {
    if (appWidgetId == android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) return
    val normalizedLine = normalizePreferenceLineCode(config.lineCode) ?: return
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
fun ToBusPreferences.setPendingPinWidgetLine(lineCode: String, nowMillis: Long = System.currentTimeMillis()) {
    val clean = normalizePreferenceLineCode(lineCode) ?: return
    deviceLocalPrefs.edit()
        .putString(ToBusPreferences.KEY_PENDING_PIN_WIDGET_LINE, clean)
        .putLong(ToBusPreferences.KEY_PENDING_PIN_WIDGET_TS, nowMillis)
        .commit()
}

fun ToBusPreferences.setPendingPinWidgetConfig(config: WidgetMapConfig, nowMillis: Long = System.currentTimeMillis()) {
    val clean = normalizePreferenceLineCode(config.lineCode) ?: return
    val normalized = config.copy(
        lineCode = clean,
        anchorStopId = config.anchorStopId?.trim()?.takeIf { it.isNotEmpty() },
    )
    deviceLocalPrefs.edit()
        .putString(ToBusPreferences.KEY_PENDING_PIN_WIDGET_LINE, clean)
        .putString(ToBusPreferences.KEY_PENDING_PIN_WIDGET_CONFIG, serializeWidgetMapConfigJson(normalized))
        .putLong(ToBusPreferences.KEY_PENDING_PIN_WIDGET_TS, nowMillis)
        .commit()
}

fun ToBusPreferences.consumePendingPinWidgetLineIfFresh(nowMillis: Long = System.currentTimeMillis()): String? {
    return consumePendingPinWidgetConfigIfFresh(nowMillis)?.lineCode
}

fun ToBusPreferences.consumePendingPinWidgetConfigIfFresh(nowMillis: Long = System.currentTimeMillis()): WidgetMapConfig? {
    synchronized(ToBusPreferences.pendingPinLock) {
        val rawConfig = deviceLocalPrefs.getString(ToBusPreferences.KEY_PENDING_PIN_WIDGET_CONFIG, null)
        val line = deviceLocalPrefs.getString(ToBusPreferences.KEY_PENDING_PIN_WIDGET_LINE, null)?.trim()?.uppercase()
            ?.takeIf { it.isNotEmpty() }
        if (rawConfig.isNullOrBlank() && line == null) return null
        val ts = deviceLocalPrefs.getLong(ToBusPreferences.KEY_PENDING_PIN_WIDGET_TS, 0L)
        deviceLocalPrefs.edit()
            .remove(ToBusPreferences.KEY_PENDING_PIN_WIDGET_LINE)
            .remove(ToBusPreferences.KEY_PENDING_PIN_WIDGET_CONFIG)
            .remove(ToBusPreferences.KEY_PENDING_PIN_WIDGET_TS)
            .commit()
        if (nowMillis - ts !in 0L..ToBusPreferences.PENDING_PIN_LINE_TTL_MS) return null
        val parsed = rawConfig?.let { parseWidgetMapConfigJson(it) }
        if (parsed != null && parsed.lineCode.isNotEmpty()) return parsed
        return line?.let { WidgetMapConfig(lineCode = it) }
    }
}

fun ToBusPreferences.clearPendingPinWidgetLine() {
    synchronized(ToBusPreferences.pendingPinLock) {
        deviceLocalPrefs.edit()
            .remove(ToBusPreferences.KEY_PENDING_PIN_WIDGET_LINE)
            .remove(ToBusPreferences.KEY_PENDING_PIN_WIDGET_CONFIG)
            .remove(ToBusPreferences.KEY_PENDING_PIN_WIDGET_TS)
            .commit()
    }
}

