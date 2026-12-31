package com.tobus.data.model.settings

import androidx.compose.runtime.Immutable
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.model.transit.LineSummary

enum class GttOutageKind(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
) {
    SERVERS_UNREACHABLE("servers_unreachable", "Server GTT irraggiungibili", "GTT servers unreachable"),
    CITYWIDE_STALE_FEED("citywide_stale_feed", "Dati GTT non aggiornati", "Outdated GTT feed"),
    CITYWIDE_FROZEN_FLEET("citywide_frozen_fleet", "GPS fermi su tutta la rete", "Network-wide frozen GPS"),
    OFFICIAL_GPS_EMPTY_PARTIAL("official_gps_empty_partial", "Posizioni bus parziali", "Partial bus positions");

    val labelIt: String
        get() = tr(itLabel, enLabel)
}

@Immutable
data class GttDataOutageReport(
    val kind: GttOutageKind,
    val title: String,
    val detail: String,
    val detectedAtMillis: Long,
    val isSimulated: Boolean = false,
) {
    val stableKey: String
        get() = "${kind.id}:${if (isSimulated) "sim" else "live"}"
}

data class LiveFeedSnapshot(
    val feedTimestampSeconds: Long,
    val fetchedAtMillis: Long,
    val allVehicles: List<BusVehicle>,
    val availableLines: List<LineSummary>,
    val sourceStatuses: List<DataSourceStatus> = emptyList(),
    val alerts: List<ServiceAlertInfo> = emptyList(),
    val outageReport: GttDataOutageReport? = null,
    val healthyOfficialGtfsOnline: Boolean = false,
)

enum class MapStyle(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    private val itSubtitle: String,
    private val enSubtitle: String,
    val isDark: Boolean,
) {
    DARK(
        id = "dark",
        itLabel = "Scuro",
        enLabel = "Dark",
        itSubtitle = "Contrasto scuro OLED",
        enSubtitle = "OLED dark contrast",
        isDark = true,
    ),
    POSITRON(
        id = "positron",
        itLabel = "Chiaro",
        enLabel = "Light",
        itSubtitle = "Minimalista morbido",
        enSubtitle = "Soft minimal",
        isDark = false,
    ),
    VOYAGER(
        id = "voyager",
        itLabel = "Classico",
        enLabel = "Classic",
        itSubtitle = "Vettoriale a colori",
        enSubtitle = "Full-color vector",
        isDark = false,
    ),
    SATELLITE(
        id = "satellite",
        itLabel = "Satellite",
        enLabel = "Satellite",
        itSubtitle = "Vista aerea ibrida HD",
        enSubtitle = "HD hybrid aerial view",
        isDark = true,
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    val subtitleIt: String
        get() = tr(itSubtitle, enSubtitle)

    companion object {
        fun fromId(id: String?): MapStyle = entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class WidgetCameraMode(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    private val itDescription: String,
    private val enDescription: String,
) {
    AUTO_FIT_BUSES(
        id = "auto_fit",
        itLabel = "Tutta la linea",
        enLabel = "Whole line",
        itDescription = "Inquadra l'intero percorso e tutti i mezzi attivi",
        enDescription = "Frames the entire route and all active vehicles",
    ),
    AROUND_FAVORITE_STOP(
        id = "around_stop",
        itLabel = "Intorno alla mia fermata",
        enLabel = "Around my stop",
        itDescription = "Centra sulla tua fermata preferita mostrando i mezzi in arrivo",
        enDescription = "Centers on your favorite stop showing approaching vehicles",
    ),
    AROUND_ME(
        id = "around_me",
        itLabel = "Intorno a me",
        enLabel = "Around me",
        itDescription = "Segue la tua zona a Torino con ampio raggio di avvicinamento",
        enDescription = "Centers on your area in Turin with a wide approach range",
    ),
    FIXED_AREA(
        id = "fixed_area",
        itLabel = "Area fissa personalizzata",
        enLabel = "Custom fixed area",
        itDescription = "Usa l'inquadratura salvata manualmente dalla mappa",
        enDescription = "Uses the framing manually saved from the map",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    val descriptionIt: String
        get() = tr(itDescription, enDescription)

    val supportsFramingRadius: Boolean
        get() = this == AROUND_FAVORITE_STOP || this == AROUND_ME

    companion object {
        fun fromId(id: String?): WidgetCameraMode =
            entries.firstOrNull { it.id == id } ?: AUTO_FIT_BUSES
    }
}

enum class WidgetFramingRadius(
    val id: String,
    val radiusMeters: Double,
    private val itLabel: String,
    private val enLabel: String,
    private val itHint: String,
    private val enHint: String,
) {
    COMPACT(
        id = "compact",
        radiusMeters = 1_500.0,
        itLabel = "1,5 km",
        enLabel = "1.5 km",
        itHint = "Quartiere · mezzi a ~5–9 min",
        enHint = "Neighborhood · vehicles ~5–9 min away",
    ),
    BALANCED(
        id = "balanced",
        radiusMeters = 2_500.0,
        itLabel = "2,5 km",
        enLabel = "2.5 km",
        itHint = "Equilibrato · mezzi a ~8–15 min",
        enHint = "Balanced · vehicles ~8–15 min away",
    ),
    WIDE(
        id = "wide",
        radiusMeters = 4_000.0,
        itLabel = "4 km",
        enLabel = "4 km",
        itHint = "Ampio · tratta estesa ~14–22 min",
        enHint = "Wide · extended corridor ~14–22 min",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    val hintIt: String
        get() = tr(itHint, enHint)

    companion object {
        fun fromId(id: String?): WidgetFramingRadius =
            entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

enum class WidgetDirectionFilter(
    val id: String,
    val directionId: Int?,
    private val itLabel: String,
    private val enLabel: String,
) {
    BOTH(
        id = "both",
        directionId = null,
        itLabel = "Entrambe",
        enLabel = "Both",
    ),
    DIR_0(
        id = "dir_0",
        directionId = 0,
        itLabel = "Direzione 1",
        enLabel = "Direction 1",
    ),
    DIR_1(
        id = "dir_1",
        directionId = 1,
        itLabel = "Direzione 2",
        enLabel = "Direction 2",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    companion object {
        fun fromId(id: String?): WidgetDirectionFilter =
            entries.firstOrNull { it.id == id } ?: BOTH

        fun fromDirectionId(directionId: Int?): WidgetDirectionFilter = when (directionId) {
            0 -> DIR_0
            1 -> DIR_1
            else -> BOTH
        }
    }
}

enum class WidgetThemeMode(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
) {
    AUTO(
        id = "auto",
        itLabel = "Auto",
        enLabel = "Auto",
    ),
    DARK(
        id = "dark",
        itLabel = "Scuro",
        enLabel = "Dark",
    ),
    LIGHT(
        id = "light",
        itLabel = "Chiaro",
        enLabel = "Light",
    ),
    CLASSIC(
        id = "classic",
        itLabel = "Classico",
        enLabel = "Classic",
    ),
    SATELLITE(
        id = "satellite",
        itLabel = "Satellite",
        enLabel = "Satellite",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    fun resolveMapStyle(isSystemDark: Boolean): MapStyle = when (this) {
        AUTO -> if (isSystemDark) MapStyle.DARK else MapStyle.VOYAGER
        DARK -> MapStyle.DARK
        LIGHT -> MapStyle.POSITRON
        CLASSIC -> MapStyle.VOYAGER
        SATELLITE -> MapStyle.SATELLITE
    }

    fun resolveIsDark(isSystemDark: Boolean): Boolean =
        resolveMapStyle(isSystemDark).isDark

    companion object {
        fun fromId(id: String?): WidgetThemeMode {
            val clean = id?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == clean } ?: AUTO
        }
    }
}

@Immutable
data class WidgetMapConfig(
    val lineCode: String = "",
    val directionFilter: WidgetDirectionFilter = WidgetDirectionFilter.BOTH,
    val cameraMode: WidgetCameraMode? = null,
    val framingRadius: WidgetFramingRadius? = null,
    val anchorStopId: String? = null,
    val themeMode: WidgetThemeMode = WidgetThemeMode.AUTO,
)

@Immutable
data class WidgetStopConfig(
    val stopId: String? = null,
    val selectedLines: Set<String> = emptySet(),
) {
    val hasLineFilter: Boolean
        get() = selectedLines.isNotEmpty()
}

enum class RefreshInterval(
    val minutes: Int,
    private val itLabel: String,
    private val enLabel: String,
) {
    MANUAL(0, "Manuale", "Manual"),
    MIN_2(2, "2 min", "2 min"),
    MIN_5(5, "5 min", "5 min"),
    MIN_15(15, "15 min", "15 min");

    val labelIt: String
        get() = tr(itLabel, enLabel)

    companion object {
        fun fromMinutes(minutes: Int): RefreshInterval =
            entries.firstOrNull { it.minutes == minutes } ?: MIN_5
    }
}

enum class DataSourceMode(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    private val itShortLabel: String,
    private val enShortLabel: String,
    private val itDescription: String,
    private val enDescription: String,
) {
    AUTO(
        id = "auto",
        itLabel = "Automatico",
        enLabel = "Automatic",
        itShortLabel = "Auto",
        enShortLabel = "Auto",
        itDescription = "Combina MaTO Live, GTT e BusOne con fallback automatico se i GPS si bloccano",
        enDescription = "Merges MaTO Live, GTT, and BusOne with automatic fallback if GPS stalls",
    ),
    MATO_LIVE(
        id = "mato_live",
        itLabel = "MaTO Live",
        enLabel = "MaTO Live",
        itShortLabel = "MaTO",
        enShortLabel = "MaTO",
        itDescription = "Usa solo Muoversi a Torino (MQTT + GraphQL in tempo reale)",
        enDescription = "Uses only Muoversi a Torino (real-time MQTT + GraphQL)",
    ),
    GTT_OFFICIAL(
        id = "gtt_official",
        itLabel = "GTT Ufficiale",
        enLabel = "GTT Official",
        itShortLabel = "GTT",
        enShortLabel = "GTT",
        itDescription = "Usa solo il feed GTFS-RT ufficiale GTT senza fallback",
        enDescription = "Uses only the official GTT GTFS-RT feed without fallback",
    ),
    BUSONE_PROXY(
        id = "busone_proxy",
        itLabel = "BusOne Proxy",
        enLabel = "BusOne Proxy",
        itShortLabel = "BusOne",
        enShortLabel = "BusOne",
        itDescription = "Usa solo il proxy GTFS-RT BusOne normalizzato",
        enDescription = "Uses only the normalized BusOne GTFS-RT proxy",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    val shortLabelIt: String
        get() = tr(itShortLabel, enShortLabel)

    val descriptionIt: String
        get() = tr(itDescription, enDescription)

    val isFixed: Boolean
        get() = this != AUTO

    companion object {
        fun fromId(id: String?): DataSourceMode =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class LivePollInterval(
    val seconds: Int,
    val labelIt: String,
) {
    SEC_15(15, "15 s"),
    SEC_25(25, "25 s"),
    SEC_45(45, "45 s");

    val millis: Long
        get() = seconds * 1_000L

    companion object {
        fun fromSeconds(seconds: Int): LivePollInterval =
            entries.firstOrNull { it.seconds == seconds } ?: SEC_25
    }
}

@Immutable
data class CameraState(
    val centerLat: Double = TURIN_CENTER_LAT,
    val centerLon: Double = TURIN_CENTER_LON,
    val zoom: Double = 13.2,
) {
    companion object {
        const val TURIN_CENTER_LAT = 45.0703
        const val TURIN_CENTER_LON = 7.6869
        const val MIN_ZOOM = 10.5
        const val MAX_ZOOM = 18.8
    }
}

enum class RouteColorPalette(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    val primaryHex: String,
    val secondaryHex: String,
    /** Same hues, deeper, for all that is drawn on light maps (line, vehicles, stops): there the bright ones fade (contrast 1.6-1.9) and sky blue is the colour of the rivers. */
    val primaryOnLightHex: String,
    val secondaryOnLightHex: String,
    val primaryGlowRgba: String,
    val secondaryGlowRgba: String,
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val onPrimaryArgb: Int = 0xFF0B0D12.toInt(),
    val onSecondaryArgb: Int = 0xFF0B0D12.toInt(),
) {
    TURIN_GOLD(
        id = "turin_gold",
        itLabel = "Classico",
        enLabel = "Classic",
        primaryHex = "#FFB300",
        secondaryHex = "#38BDF8",
        primaryOnLightHex = "#F59300",
        secondaryOnLightHex = "#0B78D1",
        primaryGlowRgba = "rgba(255, 179, 0, 0.24)",
        secondaryGlowRgba = "rgba(56, 189, 248, 0.24)",
        primaryArgb = 0xFFFFB300.toInt(),
        secondaryArgb = 0xFF38BDF8.toInt(),
        onPrimaryArgb = 0xFF0B0D12.toInt(),
        onSecondaryArgb = 0xFF0B0D12.toInt(),
    ),
    EMERALD_VIOLET(
        id = "emerald_violet",
        itLabel = "Smeraldo",
        enLabel = "Emerald",
        primaryHex = "#10B981",
        secondaryHex = "#A78BFA",
        primaryOnLightHex = "#05875C",
        secondaryOnLightHex = "#7C4DDB",
        primaryGlowRgba = "rgba(16, 185, 129, 0.24)",
        secondaryGlowRgba = "rgba(167, 139, 250, 0.24)",
        primaryArgb = 0xFF10B981.toInt(),
        secondaryArgb = 0xFFA78BFA.toInt(),
        onPrimaryArgb = 0xFF0B0D12.toInt(),
        onSecondaryArgb = 0xFF0B0D12.toInt(),
    ),
    CORAL_TEAL(
        id = "coral_teal",
        itLabel = "Corallo",
        enLabel = "Coral",
        primaryHex = "#FB7185",
        secondaryHex = "#2DD4BF",
        primaryOnLightHex = "#E03E5C",
        secondaryOnLightHex = "#0B8A80",
        primaryGlowRgba = "rgba(251, 113, 133, 0.24)",
        secondaryGlowRgba = "rgba(45, 212, 191, 0.24)",
        primaryArgb = 0xFFFB7185.toInt(),
        secondaryArgb = 0xFF2DD4BF.toInt(),
        onPrimaryArgb = 0xFF0B0D12.toInt(),
        onSecondaryArgb = 0xFF0B0D12.toInt(),
    ),
    COBALT_MAGENTA(
        id = "cobalt_magenta",
        itLabel = "Cobalto",
        enLabel = "Cobalt",
        primaryHex = "#5294FF",
        secondaryHex = "#EC4899",
        primaryOnLightHex = "#1F66E0",
        secondaryOnLightHex = "#CF1F7C",
        primaryGlowRgba = "rgba(82, 148, 255, 0.28)",
        secondaryGlowRgba = "rgba(236, 72, 153, 0.26)",
        primaryArgb = 0xFF5294FF.toInt(),
        secondaryArgb = 0xFFEC4899.toInt(),
        onPrimaryArgb = 0xFF080D18.toInt(),
        onSecondaryArgb = 0xFFFFFFFF.toInt(),
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    fun lineHex(directionId: Int, isDarkBasemap: Boolean): String = when {
        directionId == 1 -> if (isDarkBasemap) secondaryHex else secondaryOnLightHex
        else -> if (isDarkBasemap) primaryHex else primaryOnLightHex
    }

    /** [lineHex] for bitmaps and Compose. */
    fun lineArgb(directionId: Int, isDarkBasemap: Boolean): Int =
        lineHex(directionId, isDarkBasemap).removePrefix("#").toInt(16) or 0xFF000000.toInt()

    companion object {
        fun fromId(id: String?): RouteColorPalette {
            if (id.equals("cobalt_amber", ignoreCase = true)) return COBALT_MAGENTA
            return entries.firstOrNull { it.id == id } ?: TURIN_GOLD
        }
    }
}

enum class AppVisualStyle(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
) {
    LIQUID_GLASS(
        id = "liquid_glass",
        itLabel = "Liquid Glass",
        enLabel = "Liquid Glass",
    ),
    MATERIAL_EXPRESSIVE(
        id = "material_expressive",
        itLabel = "Material Expressive",
        enLabel = "Material Expressive",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    companion object {
        fun fromId(id: String?): AppVisualStyle {
            val normalized = id?.trim()
            return entries.firstOrNull { it.id.equals(normalized, ignoreCase = true) } ?: LIQUID_GLASS
        }
    }
}

@Immutable
data class UserWidgetSettings(
    val selectedLine: String = "",
    val mapStyle: MapStyle = MapStyle.DARK,
    val autoMapStyle: Boolean = true,
    val appVisualStyle: AppVisualStyle = AppVisualStyle.LIQUID_GLASS,
    val cameraMode: WidgetCameraMode = WidgetCameraMode.AUTO_FIT_BUSES,
    val fixedCamera: CameraState = CameraState(),
    val showVehicleLabels: Boolean = false,
    /** The row of vehicles above the line button, nearest first. See [showsVehicleChips] for when it really appears. */
    val showNearbyVehicles: Boolean = true,
    val showRouteLine: Boolean = true,
    val showStopsOnMap: Boolean = true,
    val showDepotsOnMap: Boolean = true,
    val colorByDirection: Boolean = true,
    val routeColorPalette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    val showRouteInWidget: Boolean = true,
    val showFavoriteStopsInWidget: Boolean = true,
    val hideInactiveInWidget: Boolean = true,
    val refreshInterval: RefreshInterval = RefreshInterval.MIN_5,
    val dataSourceMode: DataSourceMode = DataSourceMode.AUTO,
    val livePollInterval: LivePollInterval = LivePollInterval.SEC_25,
    val keepScreenOn: Boolean = false,
    val showServiceAlerts: Boolean = true,
    val notifyFavoriteLineAlerts: Boolean = false,
    val notifyAlertCategories: Set<ServiceAlertCategory> = ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES,
    val hideInactiveOnMap: Boolean = false,
    val widgetFramingRadius: WidgetFramingRadius = WidgetFramingRadius.BALANCED,
    val widgetDirectionFilter: WidgetDirectionFilter = WidgetDirectionFilter.BOTH,
    val widgetAnchorStopId: String? = null,
    val hasCompletedOnboarding: Boolean = false,
) {
    val hasSelectedLine: Boolean
        get() = selectedLine.isNotBlank()

    /**
     * Effective basemap style considering [autoMapStyle] against the OS dark mode state.
     * In Auto mode, follows Android's day/night setting using [MapStyle.VOYAGER] ("Classico")
     * during the day and [MapStyle.DARK] ("Scuro") at night.
     */
    fun resolvedMapStyle(isSystemDark: Boolean): MapStyle =
        if (autoMapStyle) {
            if (isSystemDark) MapStyle.DARK else MapStyle.VOYAGER
        } else {
            mapStyle
        }

    /**
     * Effective basemap style for Home Screen Map Widgets and their previews.
     * In [WidgetThemeMode.AUTO] (default), always stays coherent with the device's OS night mode
     * (`DARK` at night, `VOYAGER` during day), regardless of the in-app theme selection.
     * When the user explicitly selects a theme on a widget, honors that override directly.
     */
    fun resolvedWidgetMapStyle(
        isSystemDark: Boolean,
        widgetTheme: WidgetThemeMode = WidgetThemeMode.AUTO,
    ): MapStyle = widgetTheme.resolveMapStyle(isSystemDark)
}
