package com.tobus.data.preferences


import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.transit.FavoriteStop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

    internal val _dismissedNoticeIds = MutableStateFlow(
        deviceLocalPrefs.getStringSet(KEY_DISMISSED_NOTICE_IDS, null).orEmpty().toSet(),
    )

    /** Notices of ToBus already read on this phone. Kept apart from the backup: a new phone may show them once more. */
    val dismissedNoticeIds: StateFlow<Set<String>> = _dismissedNoticeIds.asStateFlow()

    internal val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<UserWidgetSettings> = _settings.asStateFlow()

    internal val _favoriteStops = MutableStateFlow(readFavoriteStops())
    val favoriteStops: StateFlow<List<FavoriteStop>> = _favoriteStops.asStateFlow()

    internal val _favoriteLines = MutableStateFlow(readFavoriteLines())
    val favoriteLines: StateFlow<List<String>> = _favoriteLines.asStateFlow()

    internal val _stopArrivalAlertRules = MutableStateFlow(readStopArrivalAlertRules())
    val stopArrivalAlertRules: StateFlow<List<StopArrivalAlertRule>> = _stopArrivalAlertRules.asStateFlow()

    internal val _activeLiveAlertRuleIds = MutableStateFlow(readActiveLiveTrackStates().keys.toSet())
    val activeLiveAlertRuleIds: StateFlow<Set<String>> = _activeLiveAlertRuleIds.asStateFlow()

    fun currentSettings(): UserWidgetSettings = _settings.value

    fun currentFavoriteStops(): List<FavoriteStop> = _favoriteStops.value

    fun currentFavoriteLines(): List<String> = _favoriteLines.value

    fun currentStopArrivalAlertRules(): List<StopArrivalAlertRule> = readStopArrivalAlertRules()


    /**
     * Android empties every widget when the app is updated and when the phone restarts, so a drawing made before then is
     * no longer on screen. Believing it was, a refresh without data "kept" a blank widget whose buttons did nothing
     * (seen on 25/12 with 1.1.0 too: update at night, while the GTT feed is empty).
     */
    internal val widgetDrawingEpoch: String by lazy {
        val updatedAt = runCatching {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
        val boots = runCatching {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)
        "$updatedAt:$boots"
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


    companion object {
        private const val PREFS_NAME = "tobus_torino_prefs"
        private const val DEVICE_LOCAL_PREFS_NAME = "tobus_device_local_prefs"
        internal const val KEY_CHECKED_ALERT_DIRECTIONS = "checked_alert_directions"
        internal const val KEY_CHECKED_FAVORITE_DIRECTIONS = "checked_favorite_directions"
        internal const val KEY_DISMISSED_NOTICE_IDS = "dismissed_notice_ids"
        private const val KEY_DEVICE_LOCAL_MIGRATED = "device_local_migrated_v1"
        internal const val KEY_NEXT_FAV_ALERT_ALARM_AT_MS = "next_fav_alert_alarm_at_ms"
        internal const val KEY_NEXT_WIDGET_PERIODIC_ALARM_AT_MS = "next_widget_periodic_alarm_at_ms"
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
        internal const val KEY_SEEN_ALERT_FINGERPRINTS = "seen_alert_fingerprints_v1"
        internal const val KEY_READ_ALERT_FINGERPRINTS = "read_alert_fingerprints_v1"
        internal const val KEY_ALERT_BASELINE_SEEDED = "alert_baseline_seeded_v1"
        internal const val KEY_LAST_FAV_ALERT_CHECK_MS = "last_favorite_alert_check_ms"
        internal const val KEY_HIDE_INACTIVE_MAP = "hide_inactive_map"
        internal const val KEY_FAVORITE_STOPS = "favorite_stops_v1"
        internal const val KEY_FAVORITE_LINES = "favorite_lines_v1"
        internal const val KEY_RECENT_SEARCHED_STOPS = "recent_searched_stops_v1"
        internal const val KEY_STOP_WIDGET_IDX = "stop_widget_fav_idx"
        internal const val KEY_GITHUB_REPO = "github_update_repo"
        internal const val KEY_LAST_UPDATE_CHECK_MS = "github_last_update_check_ms"
        internal const val KEY_LAST_WIDGET_REFRESH_MS = "last_widget_refresh_attempt_ms"
        internal const val KEY_LAST_WIDGET_RENDERED_LINE = "last_widget_rendered_line"
        internal const val KEY_LAST_WIDGET_SUCCESS_MS = "last_widget_success_ms"
        internal const val KEY_MAP_WIDGET_LINE_PREFIX = "map_widget_line_"
        internal const val KEY_MAP_WIDGET_RENDERED_LINE_PREFIX = "map_widget_rendered_line_"
        internal const val KEY_MAP_WIDGET_SHOWN_DATA_PREFIX = "map_widget_shown_data_ms_"
        internal const val KEY_MAP_WIDGET_DRAWING_EPOCH_PREFIX = "map_widget_drawing_epoch_"
        internal const val KEY_MAP_WIDGET_CONFIG_PREFIX = "map_widget_config_"
        internal const val KEY_STOP_WIDGET_CONFIG_PREFIX = "stop_widget_config_"
        internal const val KEY_PENDING_PIN_WIDGET_LINE = "pending_pin_widget_line"
        internal const val KEY_PENDING_PIN_WIDGET_CONFIG = "pending_pin_widget_config"
        internal const val KEY_PENDING_PIN_WIDGET_TS = "pending_pin_widget_ts"
        internal const val KEY_PENDING_PIN_STOP_WIDGET_CONFIG = "pending_pin_stop_widget_config"
        internal const val KEY_PENDING_PIN_STOP_WIDGET_TS = "pending_pin_stop_widget_ts"
        internal const val KEY_WIDGET_FRAMING_RADIUS = "widget_framing_radius"
        internal const val KEY_WIDGET_DIRECTION_FILTER = "widget_direction_filter"
        internal const val KEY_WIDGET_ANCHOR_STOP_ID = "widget_anchor_stop_id"
        internal const val KEY_LAST_USER_LAT = "last_user_lat"
        internal const val KEY_LAST_USER_LON = "last_user_lon"
        internal const val KEY_LAST_USER_LOC_TS = "last_user_loc_ts"
        internal const val KEY_COMMUTER_FIRST_SEEN_MS = "commuter_first_seen_ms"
        internal const val KEY_COMMUTER_APP_OPENS = "commuter_app_opens"
        internal const val KEY_COMMUTER_ACTIVE_DAYS = "commuter_active_days_set"
        internal const val KEY_COMMUTER_LINE_COUNTS = "commuter_line_counts_json"
        internal const val KEY_COMMUTER_STOP_COUNTS = "commuter_stop_counts_json"
        internal const val KEY_COMMUTER_STOP_NAMES = "commuter_stop_names_json"
        internal const val KEY_COMMUTER_HISTORIC_TRAMS = "commuter_historic_trams_set"
        internal const val MAX_COMMUTER_STAT_ENTRIES = 60
        internal val commuterStatsLock = Any()
        internal const val PENDING_PIN_LINE_TTL_MS = 30_000L
        internal const val KEY_DISMISSED_UPDATE_TAG = "github_dismissed_update_tag"
        internal const val KEY_VEHICLE_SOURCES = "debug_vehicle_sources_v1"
        internal const val KEY_MAP_HINT_PENDING = "map_hint_pending_v1"
        internal const val KEY_DETOUR_TRIAL = "debug_drawn_detours_v1"
        internal const val KEY_INCLUDE_BETA_UPDATES = "debug_include_beta_updates_v1"
        internal const val KEY_STOP_ARRIVAL_RULES = "stop_arrival_alert_rules_v1"
        internal const val KEY_ACTIVE_LIVE_TRACKS = "active_live_arrival_tracks_v1"
        internal const val KEY_COMPLETED_ARRIVAL_WINDOWS = "completed_arrival_windows_v1"
        internal const val KEY_COMPLETED_WINDOW_VEHICLES = "completed_window_vehicles_v1"
        internal const val KEY_LOST_VEHICLE_PREFIX = "alert_lost_vehicle_"
        internal const val KEY_ONE_SHOT_EMPTY_SINCE = "one_shot_empty_since_v1"
        internal const val MAX_FAVORITES = 6
        internal const val MAX_FAVORITE_LINES = 12
        internal const val MAX_RECENT_SEARCHED_STOPS = 6
        internal const val MAX_ARRIVAL_ALERT_RULES = 24
        internal const val MAX_SEEN_ALERT_FINGERPRINTS = 600
        internal const val SEEN_ALERT_RETENTION_MS = 90L * 24L * 60L * 60L * 1_000L
        internal const val COMPLETED_WINDOW_RETENTION_MS = 3L * 24L * 60L * 60L * 1_000L
        internal val seenAlertsLock = Any()
        internal val pendingPinLock = Any()
        internal val arrivalAlertsLock = Any()
        internal val settingsLock = Any()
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
