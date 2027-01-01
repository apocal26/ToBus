package com.tobus

import com.tobus.data.preferences.deleteStopArrivalAlertRule
import com.tobus.data.preferences.exportConfigBackupJson
import com.tobus.data.preferences.getMapWidgetConfig
import com.tobus.data.preferences.importConfigBackup
import com.tobus.data.preferences.setMapWidgetConfig
import com.tobus.data.preferences.updateSettings
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.servicealerts.ServiceAlertCategory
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
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.preferences.ToBusBackupSummary
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.data.preferences.ToBusPreferences
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ToBusConfigBackupCodecTest {

    @Test
    fun roundTripPreservesAllSettingsFavoritesAndActiveRules() {
        val nowMillis = 1_760_000_000_000L
        val settings = UserWidgetSettings(
            selectedLine = "15",
            mapStyle = MapStyle.SATELLITE,
            cameraMode = WidgetCameraMode.AROUND_FAVORITE_STOP,
            fixedCamera = CameraState(
                centerLat = 45.0628,
                centerLon = 7.6789,
                zoom = 15.4,
            ),
            showVehicleLabels = true,
            showNearbyVehicles = false,
            showRouteLine = false,
            showStopsOnMap = false,
            showDepotsOnMap = false,
            colorByDirection = false,
            routeColorPalette = RouteColorPalette.EMERALD_VIOLET,
            showRouteInWidget = false,
            showFavoriteStopsInWidget = false,
            hideInactiveInWidget = false,
            refreshInterval = RefreshInterval.MIN_15,
            dataSourceMode = DataSourceMode.MATO_LIVE,
            livePollInterval = LivePollInterval.SEC_15,
            keepScreenOn = true,
            showServiceAlerts = false,
            notifyFavoriteLineAlerts = true,
            notifyAlertCategories = setOf(
                ServiceAlertCategory.CRITICAL,
                ServiceAlertCategory.DISRUPTION,
            ),
            hideInactiveOnMap = true,
            widgetFramingRadius = WidgetFramingRadius.WIDE,
            widgetDirectionFilter = WidgetDirectionFilter.DIR_1,
            widgetAnchorStopId = "40",
        )
        val favoriteStops = listOf(
            FavoriteStop(
                stopId = "40",
                stopCode = "40",
                name = "PORTA NUOVA",
                lat = 45.0623,
                lon = 7.6786,
                lineCode = "4",
                directionId = 0,
                terminusName = "STRADA DEL DROSSO",
            ),
            FavoriteStop(
                stopId = "471",
                stopCode = "471",
                name = "CASTELLO",
                lat = 45.0709,
                lon = 7.6857,
                lineCode = "15",
                directionId = 1,
                terminusName = null,
            ),
        )
        val favoriteLines = listOf("4", "15", "SF2", "13N")
        val recurringRule = StopArrivalAlertRule(
            id = "rule-recurring-1",
            enabled = true,
            lineCode = "4",
            stopId = "40",
            stopCode = "40",
            stopName = "PORTA NUOVA",
            directionId = 0,
            terminusName = "FALCHERA",
            lat = 45.0623,
            lon = 7.6786,
            daysOfWeek = setOf(1, 2, 3, 4, 5),
            defaultWindow = TimeWindow(8 * 60, 8 * 60 + 30),
            usePerDayWindows = true,
            perDayWindows = mapOf(
                1 to TimeWindow(7 * 60 + 45, 8 * 60 + 15),
                5 to TimeWindow(9 * 60, 9 * 60 + 40),
            ),
            leadMinutes = 12,
            notifyAllBusesInWindow = true,
            isOneShot = false,
        )
        val futureOneShotRule = StopArrivalAlertRule(
            id = "rule-oneshot-future",
            enabled = true,
            lineCode = "15",
            stopId = "471",
            stopCode = "471",
            stopName = "CASTELLO",
            directionId = 1,
            terminusName = "BRIONE",
            lat = 45.0709,
            lon = 7.6857,
            daysOfWeek = emptySet(),
            defaultWindow = TimeWindow(18 * 60, 18 * 60 + 30),
            leadMinutes = 8,
            notifyAllBusesInWindow = false,
            isOneShot = true,
            oneShotStartEpochMillis = nowMillis + 600_000L,
            oneShotEndEpochMillis = nowMillis + 3_600_000L,
        )

        val json = ToBusConfigBackupCodec.encodeToJson(
            settings = settings,
            favoriteStops = favoriteStops,
            favoriteLines = favoriteLines,
            stopArrivalAlertRules = listOf(recurringRule, futureOneShotRule),
            nowMillis = nowMillis,
            appVersion = "2.9.0",
        )

        // Verify top-level schema metadata and exclusion of ephemeral keys
        val root = JSONObject(json)
        assertEquals(ToBusConfigBackupCodec.CURRENT_SCHEMA_VERSION, root.getInt("schemaVersion"))
        assertEquals("ToBus", root.getString("app"))
        assertEquals("2.9.0", root.getString("appVersion"))
        assertEquals(nowMillis, root.getLong("exportedAtMillis"))
        assertFalse(root.has("activeLiveTracks"))
        assertFalse(root.has("widgetMapConfigs"))
        assertFalse(root.has("lastRefreshAt"))

        val parsed = ToBusConfigBackupCodec.parseFromJson(json, nowMillis = nowMillis).getOrThrow()

        assertEquals(ToBusConfigBackupCodec.CURRENT_SCHEMA_VERSION, parsed.schemaVersion)
        assertEquals("2.9.0", parsed.appVersion)
        assertEquals(nowMillis, parsed.exportedAtMillis)
        assertEquals(settings, parsed.settings)
        assertEquals(favoriteStops, parsed.favoriteStops)
        assertEquals(favoriteLines, parsed.favoriteLines)
        assertEquals(listOf(recurringRule, futureOneShotRule), parsed.stopArrivalAlertRules)
        assertEquals(
            ToBusBackupSummary(
                exportedAtMillis = nowMillis,
                favoriteStopsCount = 2,
                favoriteLinesCount = 4,
                alertRulesCount = 2,
                selectedLine = "15",
            ),
            parsed.summary,
        )
    }

    @Test
    fun rejectsEmptyMalformedAndNonToBusFiles() {
        val emptyResult = ToBusConfigBackupCodec.parseFromJson("   \n\t  ")
        assertTrue(emptyResult.isFailure)
        assertTrue(emptyResult.exceptionOrNull()?.message.orEmpty().isNotBlank())

        val malformedResult = ToBusConfigBackupCodec.parseFromJson("{not valid json")
        assertTrue(malformedResult.isFailure)
        assertTrue(malformedResult.exceptionOrNull()?.message.orEmpty().isNotBlank())

        val missingAppResult = ToBusConfigBackupCodec.parseFromJson("""{"schemaVersion": 1, "settings": {}}""")
        assertTrue(missingAppResult.isFailure)
        assertTrue(missingAppResult.exceptionOrNull()?.message.orEmpty().isNotBlank())

        val wrongAppResult = ToBusConfigBackupCodec.parseFromJson("""{"schemaVersion": 1, "app": "OtherTransitApp"}""")
        assertTrue(wrongAppResult.isFailure)
        assertTrue(wrongAppResult.exceptionOrNull()?.message.orEmpty().isNotBlank())
    }

    @Test
    fun missingOptionalFieldsFallbackToSafeDefaultsWithoutFailing() {
        val minimalFutureJson = """
            {
              "schemaVersion": 3,
              "app": "ToBus",
              "settings": {
                "selectedLine": "4",
                "mapStyle": "unknown_future_style",
                "keepScreenOn": true
              }
            }
        """.trimIndent()

        val parsed = ToBusConfigBackupCodec.parseFromJson(minimalFutureJson).getOrThrow()
        val defaults = UserWidgetSettings()

        assertEquals(3, parsed.schemaVersion)
        assertEquals("4", parsed.settings.selectedLine)
        assertEquals(MapStyle.DARK, parsed.settings.mapStyle)
        assertTrue(parsed.settings.keepScreenOn)
        assertEquals(defaults.cameraMode, parsed.settings.cameraMode)
        assertEquals(defaults.fixedCamera, parsed.settings.fixedCamera)
        assertEquals(defaults.routeColorPalette, parsed.settings.routeColorPalette)
        assertEquals(defaults.refreshInterval, parsed.settings.refreshInterval)
        assertEquals(defaults.dataSourceMode, parsed.settings.dataSourceMode)
        assertEquals(defaults.livePollInterval, parsed.settings.livePollInterval)
        assertEquals(ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES, parsed.settings.notifyAlertCategories)
        assertEquals(defaults.widgetFramingRadius, parsed.settings.widgetFramingRadius)
        assertEquals(defaults.widgetDirectionFilter, parsed.settings.widgetDirectionFilter)
        assertNull(parsed.settings.widgetAnchorStopId)
        assertTrue(parsed.favoriteStops.isEmpty())
        assertTrue(parsed.favoriteLines.isEmpty())
        assertTrue(parsed.stopArrivalAlertRules.isEmpty())
    }

    @Test
    fun explicitEmptyNotifyAlertCategoriesIsPreserved() {
        val json = """
            {
              "schemaVersion": 1,
              "app": "ToBus",
              "settings": {
                "notifyAlertCategories": []
              }
            }
        """.trimIndent()

        val parsed = ToBusConfigBackupCodec.parseFromJson(json).getOrThrow()
        assertTrue(parsed.settings.notifyAlertCategories.isEmpty())
    }

    @Test
    fun excludesExpiredOneShotRulesOnBothExportAndImport() {
        val nowMillis = 1_760_000_000_000L
        val recurring = StopArrivalAlertRule(
            id = "recurring-ok",
            lineCode = "4",
            stopId = "40",
            stopCode = "40",
            stopName = "PORTA NUOVA",
            directionId = 0,
            lat = 45.0623,
            lon = 7.6786,
            isOneShot = false,
        )
        val expiredOneShot = StopArrivalAlertRule(
            id = "oneshot-expired",
            lineCode = "15",
            stopId = "471",
            stopCode = "471",
            stopName = "CASTELLO",
            directionId = 1,
            lat = 45.0709,
            lon = 7.6857,
            isOneShot = true,
            oneShotStartEpochMillis = nowMillis - 7_200_000L,
            oneShotEndEpochMillis = nowMillis - 1_000L,
        )
        val zeroEndOneShot = StopArrivalAlertRule(
            id = "oneshot-zero",
            lineCode = "55",
            stopId = "500",
            stopCode = "500",
            stopName = "VITTORIO",
            directionId = 0,
            lat = 45.0650,
            lon = 7.6950,
            isOneShot = true,
            oneShotStartEpochMillis = nowMillis - 1_000L,
            oneShotEndEpochMillis = 0L,
        )
        val activeOneShot = StopArrivalAlertRule(
            id = "oneshot-active",
            lineCode = "13",
            stopId = "200",
            stopCode = "200",
            stopName = "STATUTO",
            directionId = 0,
            lat = 45.0760,
            lon = 7.6700,
            isOneShot = true,
            oneShotStartEpochMillis = nowMillis - 300_000L,
            oneShotEndEpochMillis = nowMillis + 1_800_000L,
        )

        // Export filters out expired one-shot rules immediately
        val exported = ToBusConfigBackupCodec.encodeToJson(
            settings = UserWidgetSettings(selectedLine = "4"),
            favoriteStops = emptyList(),
            favoriteLines = emptyList(),
            stopArrivalAlertRules = listOf(recurring, expiredOneShot, zeroEndOneShot, activeOneShot),
            nowMillis = nowMillis,
        )
        val exportedArr = JSONObject(exported).getJSONArray("stopArrivalAlertRules")
        assertEquals(2, exportedArr.length())

        // Importing later (after activeOneShot expires) filters it out too
        val laterMillis = nowMillis + 2_000_000L
        val parsedLater = ToBusConfigBackupCodec.parseFromJson(exported, nowMillis = laterMillis).getOrThrow()
        assertEquals(listOf("recurring-ok"), parsedLater.stopArrivalAlertRules.map { it.id })
    }

    @Test
    fun normalizesGttLineCodesAcrossAllSectionsAndDeduplicates() {
        val rawJson = """
            {
              "schemaVersion": 1,
              "app": "ToBus",
              "settings": {
                "selectedLine": " 4u "
              },
              "favoriteLines": ["4U", " 4 ", "15u", "55U", "13n", "13N"],
              "favoriteStops": [
                {
                  "stopId": "40",
                  "stopCode": "40",
                  "name": "PORTA NUOVA",
                  "lat": 45.0623,
                  "lon": 7.6786,
                  "lineCode": "4U",
                  "directionId": 0
                }
              ],
              "stopArrivalAlertRules": [
                {
                  "id": "r1",
                  "lineCode": "15u",
                  "stopId": "471",
                  "stopCode": "471",
                  "stopName": "CASTELLO",
                  "directionId": 1,
                  "lat": 45.0709,
                  "lon": 7.6857,
                  "daysOfWeek": [1, 2, 3],
                  "defaultWindow": { "startMinuteOfDay": 480, "endMinuteOfDay": 510 }
                }
              ]
            }
        """.trimIndent()

        val parsed = ToBusConfigBackupCodec.parseFromJson(rawJson).getOrThrow()
        assertEquals("4", parsed.settings.selectedLine)
        assertEquals(listOf("4", "15", "55", "13N"), parsed.favoriteLines)
        assertEquals("4", parsed.favoriteStops.single().lineCode)
        assertEquals("15", parsed.stopArrivalAlertRules.single().lineCode)
    }

    @Test
    fun suggestedBackupFileNameFollowsExpectedPattern() {
        val fileName = ToBusConfigBackupCodec.suggestedBackupFileName(1_760_000_000_000L)
        assertTrue(
            "Unexpected filename: $fileName",
            Regex("""^ToBus-backup-\d{8}\.json$""").matches(fileName),
        )
    }

    @Test
    fun preferencesExportAndImportRoundTripSyncsStateAndPreservesWidgetBindings() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = ToBusPreferences.getInstance(context)
        val nowMillis = 1_760_000_000_000L

        val originalSettings = UserWidgetSettings(
            selectedLine = "55",
            mapStyle = MapStyle.VOYAGER,
            cameraMode = WidgetCameraMode.AROUND_ME,
            routeColorPalette = RouteColorPalette.CORAL_TEAL,
            refreshInterval = RefreshInterval.MIN_2,
            dataSourceMode = DataSourceMode.GTT_OFFICIAL,
            livePollInterval = LivePollInterval.SEC_45,
            keepScreenOn = true,
            showServiceAlerts = false,
            notifyFavoriteLineAlerts = true,
            notifyAlertCategories = setOf(ServiceAlertCategory.DISRUPTION),
            hideInactiveOnMap = true,
            hideInactiveInWidget = false,
            widgetFramingRadius = WidgetFramingRadius.COMPACT,
            widgetDirectionFilter = WidgetDirectionFilter.DIR_0,
            widgetAnchorStopId = "100",
        )
        val originalStop = FavoriteStop(
            stopId = "100",
            stopCode = "100",
            name = "BERNINI",
            lat = 45.0750,
            lon = 7.6560,
            lineCode = "55",
            directionId = 0,
            terminusName = "GRUGLIASCO",
        )
        val originalRule = StopArrivalAlertRule(
            id = "pref-rule-1",
            enabled = true,
            lineCode = "55",
            stopId = "100",
            stopCode = "100",
            stopName = "BERNINI",
            directionId = 0,
            terminusName = "GRUGLIASCO",
            lat = 45.0750,
            lon = 7.6560,
            daysOfWeek = setOf(1, 3, 5),
            defaultWindow = TimeWindow(450, 480),
            leadMinutes = 10,
        )

        // Seed preferences via import of a baseline backup
        val seedBackup = ToBusConfigBackupCodec.parseFromJson(
            ToBusConfigBackupCodec.encodeToJson(
                settings = originalSettings,
                favoriteStops = listOf(originalStop),
                favoriteLines = listOf("55", "4"),
                stopArrivalAlertRules = listOf(originalRule),
                nowMillis = nowMillis,
            ),
            nowMillis = nowMillis,
        ).getOrThrow()
        prefs.importConfigBackup(seedBackup, nowMillis = nowMillis)

        // Export JSON from preferences
        val exportedJson = prefs.exportConfigBackupJson(nowMillis = nowMillis)

        // Bind a launcher widget and overwrite current preferences with different values
        val widgetId = 777
        val widgetConfig = WidgetMapConfig(
            lineCode = "18",
            directionFilter = WidgetDirectionFilter.DIR_1,
            cameraMode = WidgetCameraMode.FIXED_AREA,
        )
        prefs.setMapWidgetConfig(widgetId, widgetConfig)
        prefs.updateSettings {
            UserWidgetSettings(
                selectedLine = "18",
                mapStyle = MapStyle.POSITRON,
                keepScreenOn = false,
            )
        }
        prefs.deleteStopArrivalAlertRule(originalRule.id)

        // Restore exported backup
        val parsed = ToBusConfigBackupCodec.parseFromJson(exportedJson, nowMillis = nowMillis).getOrThrow()
        val restored = prefs.importConfigBackup(parsed, nowMillis = nowMillis)

        assertEquals(originalSettings, restored.settings)
        assertEquals(originalSettings, prefs.settings.value)
        assertEquals(listOf(originalStop), restored.favoriteStops)
        assertEquals(listOf(originalStop), prefs.favoriteStops.value)
        assertEquals(listOf("55", "4"), restored.favoriteLines)
        assertEquals(listOf("55", "4"), prefs.favoriteLines.value)
        assertEquals(listOf(originalRule), restored.stopArrivalAlertRules)
        assertEquals(listOf(originalRule), prefs.stopArrivalAlertRules.value)

        // Launcher-specific per-appWidgetId binding must remain intact
        val preservedWidget = prefs.getMapWidgetConfig(widgetId)
        assertNotNull(preservedWidget)
        assertEquals(widgetConfig, preservedWidget)
    }

    @Test
    fun hasCompletedOnboardingRoundTripsAndDefaultsTrueForLegacyBackups() {
        val nowMillis = 1_760_000_000_000L

        val jsonFalse = ToBusConfigBackupCodec.encodeToJson(
            settings = UserWidgetSettings(selectedLine = "4", hasCompletedOnboarding = false),
            favoriteStops = emptyList(),
            favoriteLines = emptyList(),
            stopArrivalAlertRules = emptyList(),
            nowMillis = nowMillis,
        )
        val parsedFalse = ToBusConfigBackupCodec.parseFromJson(jsonFalse, nowMillis = nowMillis).getOrThrow()
        assertFalse(parsedFalse.settings.hasCompletedOnboarding)

        val jsonTrue = ToBusConfigBackupCodec.encodeToJson(
            settings = UserWidgetSettings(selectedLine = "4", hasCompletedOnboarding = true),
            favoriteStops = emptyList(),
            favoriteLines = emptyList(),
            stopArrivalAlertRules = emptyList(),
            nowMillis = nowMillis,
        )
        val parsedTrue = ToBusConfigBackupCodec.parseFromJson(jsonTrue, nowMillis = nowMillis).getOrThrow()
        assertTrue(parsedTrue.settings.hasCompletedOnboarding)

        val legacyJsonWithoutField = """
            {
              "schemaVersion": 1,
              "app": "ToBus",
              "settings": {
                "selectedLine": "15"
              }
            }
        """.trimIndent()
        val parsedLegacy = ToBusConfigBackupCodec.parseFromJson(legacyJsonWithoutField, nowMillis = nowMillis).getOrThrow()
        assertTrue(parsedLegacy.settings.hasCompletedOnboarding)
    }

    /** Restored on a new phone, an enabled alert never rings unless the app asks for notifications. */
    @Test
    fun onlyBackupsWithSomethingToNotifyNeedThePermission() {
        val nowMillis = 1_760_000_000_000L
        val rule = StopArrivalAlertRule(
            id = "r1",
            enabled = true,
            lineCode = "9",
            stopId = "1041",
            stopCode = "1949",
            stopName = "D'AZEGLIO",
            directionId = 0,
            terminusName = null,
            lat = 45.05958,
            lon = 7.68749,
            daysOfWeek = setOf(1, 2, 3),
            defaultWindow = TimeWindow(480, 540),
        )

        fun needs(notifyLines: Boolean, rules: List<StopArrivalAlertRule>): Boolean {
            val json = ToBusConfigBackupCodec.encodeToJson(
                settings = UserWidgetSettings(selectedLine = "4", notifyFavoriteLineAlerts = notifyLines),
                favoriteStops = emptyList(),
                favoriteLines = listOf("4"),
                stopArrivalAlertRules = rules,
                nowMillis = nowMillis,
            )
            return ToBusConfigBackupCodec.parseFromJson(json, nowMillis).getOrThrow().needsNotificationPermission
        }

        assertTrue(needs(notifyLines = false, rules = listOf(rule)))
        assertTrue(needs(notifyLines = true, rules = emptyList()))
        assertFalse(needs(notifyLines = false, rules = listOf(rule.copy(enabled = false))))
        assertFalse(needs(notifyLines = false, rules = emptyList()))
    }
}
