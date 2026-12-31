// Exact-coordinate geo: URI, web fallback URL, and Google Maps launcher for physical transit stops.
package com.tobus.ui.stopcard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.tobus.core.tr
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

internal fun hasValidStopCoordinates(lat: Double, lon: Double): Boolean =
    lat.isFinite() &&
        lon.isFinite() &&
        lat in -90.0..90.0 &&
        lon in -180.0..180.0 &&
        (abs(lat) > 0.0001 || abs(lon) > 0.0001)

/**
 * Builds an exact-coordinate `geo:` URI (`geo:lat,lon?q=lat,lon(Label)`) so Google Maps pins
 * the exact pole/sidewalk of this GTFS stop without running a fuzzy text search that could
 * snap to the opposite direction or another similarly named stop.
 */
internal fun buildExactStopMapsGeoUriString(
    stop: TransitStop,
    displayStopName: String = shortTurinPlaceName(stop.name),
): String? {
    if (!hasValidStopCoordinates(stop.lat, stop.lon)) return null
    val latStr = String.format(Locale.US, "%.6f", stop.lat)
    val lonStr = String.format(Locale.US, "%.6f", stop.lon)
    val cleanName = displayStopName
        .replace('(', ' ')
        .replace(')', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
    val code = stop.displayCode
        .replace('(', ' ')
        .replace(')', ' ')
        .trim()
    val rawLabel = when {
        cleanName.isNotEmpty() && code.isNotEmpty() -> "$cleanName #$code"
        cleanName.isNotEmpty() -> cleanName
        code.isNotEmpty() -> "${tr("Fermata", "Stop")} #$code"
        else -> ""
    }
    if (rawLabel.isEmpty()) {
        return "geo:$latStr,$lonStr?q=$latStr,$lonStr"
    }
    val encodedLabel = URLEncoder.encode(rawLabel, "UTF-8").replace("+", "%20")
    return "geo:$latStr,$lonStr?q=$latStr,$lonStr($encodedLabel)"
}

/**
 * Exact-coordinate Google Maps web fallback URL when no native maps app is installed.
 */
internal fun buildExactStopMapsWebUrl(stop: TransitStop): String? {
    if (!hasValidStopCoordinates(stop.lat, stop.lon)) return null
    val latStr = String.format(Locale.US, "%.6f", stop.lat)
    val lonStr = String.format(Locale.US, "%.6f", stop.lon)
    return "https://www.google.com/maps/search/?api=1&query=$latStr,$lonStr"
}

internal fun openStopInGoogleMaps(
    context: Context,
    stop: TransitStop,
    displayStopName: String = shortTurinPlaceName(stop.name),
): Boolean {
    val geoUriString = buildExactStopMapsGeoUriString(stop, displayStopName) ?: return false
    val geoUri = Uri.parse(geoUriString)
    val extraFlags = if (context !is Activity) Intent.FLAG_ACTIVITY_NEW_TASK else 0

    // 1. Prefer Google Maps directly for immediate exact-pin + Directions access
    val googleMapsIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
        setPackage("com.google.android.apps.maps")
        if (extraFlags != 0) addFlags(extraFlags)
    }
    try {
        context.startActivity(googleMapsIntent)
        return true
    } catch (_: ActivityNotFoundException) {
        // Google Maps not installed; try any registered geo: handler
    }

    // 2. Fallback to any installed map app supporting geo: URIs
    val genericGeoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
        if (extraFlags != 0) addFlags(extraFlags)
    }
    try {
        context.startActivity(genericGeoIntent)
        return true
    } catch (_: ActivityNotFoundException) {
        // No map app installed; fall back to exact-coordinate Google Maps web URL
    }

    // 3. Final browser fallback using exact coordinates (never text search)
    val webUrl = buildExactStopMapsWebUrl(stop) ?: return false
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
        if (extraFlags != 0) addFlags(extraFlags)
    }
    return try {
        context.startActivity(webIntent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
