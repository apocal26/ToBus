// Derived state, remembered labels, and historic-tram color palette for SelectedBusInspectorCard.
package com.tobus.ui.vehiclecard

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.tobus.core.AppLocale
import com.tobus.data.model.fleet.GttFleetAccessibility
import com.tobus.data.model.fleet.GttHistoricTrams
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleFreshness
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens

@Immutable
internal data class VehicleCardHistoricColors(
    val accent: Color,
    val titleInk: Color,
    val bodyInk: Color,
    val subtitleInk: Color,
    val pillBg: Color,
    val pillBorder: Color,
    val actionFillActive: Color,
    val actionBorderActive: Color,
    val actionFillIdle: Color,
    val actionBorderIdle: Color,
)

private val LightHistoricVehicleColors = VehicleCardHistoricColors(
    accent = HistoricTramPalette.LightBorderGold,
    titleInk = HistoricTramPalette.LightBurgundyInk,
    bodyInk = HistoricTramPalette.TicketInk,
    subtitleInk = HistoricTramPalette.TicketInkMuted,
    pillBg = HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.07f),
    pillBorder = Color.Transparent,
    actionFillActive = HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.14f),
    actionBorderActive = HistoricTramPalette.LightBorderGold.copy(alpha = 0.50f),
    actionFillIdle = HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.06f),
    actionBorderIdle = Color.Transparent,
)

private val DarkHistoricVehicleColors = VehicleCardHistoricColors(
    accent = HistoricTramPalette.AntiqueGold,
    titleInk = HistoricTramPalette.WarmIvory,
    bodyInk = HistoricTramPalette.WarmCream,
    subtitleInk = HistoricTramPalette.AntiqueGoldSoft.copy(alpha = 0.88f),
    pillBg = HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.56f),
    pillBorder = Color.Transparent,
    actionFillActive = HistoricTramPalette.BurgundyChassisLight.copy(alpha = 0.48f),
    actionBorderActive = HistoricTramPalette.AntiqueGold.copy(alpha = 0.48f),
    actionFillIdle = HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.52f),
    actionBorderIdle = Color.Transparent,
)

@Immutable
internal data class VehicleCardValues(
    val isExpressive: Boolean,
    val isDarkSurface: Boolean,
    val colorScheme: ColorScheme,
    val liveEmerald: Color,
    val amberInk: Color,
    val warningText: String?,
    val ageSeconds: Long?,
    val badgeAccent: Color,
    val shortTerminus: String?,
    val shortCurrentStop: String?,
    val shortTerminusStop: String?,
    val stationarySeconds: Long,
    val isActuallyStationary: Boolean,
    val historicTramInfo: GttHistoricTrams.HistoricTramInfo?,
    val wheelchairAccess: GttFleetAccessibility.VehicleWheelchairAccess?,
    val isHistoricCard: Boolean,
    val isLightHistoric: Boolean,
    val effectiveWarningRedInk: Color,
    val freshness: VehicleFreshness,
    val freshnessColor: Color,
    val historic: VehicleCardHistoricColors,
    val effectiveCardAccent: Color,
    val effectiveTitleColor: Color,
)

@Composable
internal fun rememberVehicleCardValues(
    bus: BusVehicle,
    isExternal: Boolean,
    resolvedDirectionId: Int?,
    health: VehicleHealthAssessment,
    terminusName: String?,
    currentStopName: String?,
    nowMillis: Long,
    colorByDirection: Boolean,
    routeColorPalette: RouteColorPalette,
): VehicleCardValues {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val amberInk = ToBusThemeTokens.amberInk
    @Suppress("UNUSED_VARIABLE")
    val cyanInk = ToBusThemeTokens.cyanInk
    val isItalian = AppLocale.isItalian()
    val warningText = remember(health, isItalian) { health.warningMessage() }
    val ageSeconds = bus.gpsAgeSeconds(nowMillis)
    val isAltDir = colorByDirection && resolvedDirectionId == 1
    val badgeAccent = when {
        isExternal -> liveEmerald
        isAltDir -> Color(routeColorPalette.secondaryArgb)
        else -> Color(routeColorPalette.primaryArgb)
    }
    val shortTerminus = remember(terminusName) { terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName) }
    val shortCurrentStop = remember(currentStopName) {
        currentStopName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }
    val shortTerminusStop = remember(health.terminusStopName) {
        health.terminusStopName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }

    val stationarySeconds = remember(bus.stationarySinceMillis, nowMillis) {
        val since = bus.stationarySinceMillis ?: return@remember 0L
        ((nowMillis - since) / 1000L).coerceAtLeast(0L)
    }
    val isActuallyStationary = stationarySeconds >= 25L

    val historicTramInfo = remember(bus.lineCode, bus.label, isItalian) {
        GttHistoricTrams.resolveHistoricTramInfo(bus.lineCode, bus.label)
    }
    val wheelchairAccess = remember(bus.lineCode, bus.label) {
        GttFleetAccessibility.resolveWheelchairAccessibility(bus.lineCode, bus.label)
    }
    val isHistoricCard = historicTramInfo != null
    val isLightHistoric = isHistoricCard && isExpressive && !isDarkSurface
    val effectiveWarningRedInk = ToBusThemeTokens.redTextInk
    val freshness = bus.freshness(nowMillis)
    val freshnessColor = when {
        health.showBlockedWarningOnMap -> effectiveWarningRedInk
        health.isInDepot || health.isOffRoute -> amberInk
        freshness == VehicleFreshness.LIVE -> liveEmerald
        else -> amberInk
    }
    val historic = if (isLightHistoric) LightHistoricVehicleColors else DarkHistoricVehicleColors
    val effectiveCardAccent = if (isHistoricCard) historic.accent else badgeAccent
    val effectiveTitleColor = if (isHistoricCard) historic.titleInk else TextPrimary

    return VehicleCardValues(
        isExpressive = isExpressive,
        isDarkSurface = isDarkSurface,
        colorScheme = colorScheme,
        liveEmerald = liveEmerald,
        amberInk = amberInk,
        warningText = warningText,
        ageSeconds = ageSeconds,
        badgeAccent = badgeAccent,
        shortTerminus = shortTerminus,
        shortCurrentStop = shortCurrentStop,
        shortTerminusStop = shortTerminusStop,
        stationarySeconds = stationarySeconds,
        isActuallyStationary = isActuallyStationary,
        historicTramInfo = historicTramInfo,
        wheelchairAccess = wheelchairAccess,
        isHistoricCard = isHistoricCard,
        isLightHistoric = isLightHistoric,
        effectiveWarningRedInk = effectiveWarningRedInk,
        freshness = freshness,
        freshnessColor = freshnessColor,
        historic = historic,
        effectiveCardAccent = effectiveCardAccent,
        effectiveTitleColor = effectiveTitleColor,
    )
}
