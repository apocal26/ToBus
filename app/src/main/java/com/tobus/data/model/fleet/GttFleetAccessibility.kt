// Verified wheelchair accessibility classification for Turin GTT tram and bus series.
package com.tobus.data.model.fleet

import com.tobus.core.GttIdentifiers
import com.tobus.core.isTurinTramLine

object GttFleetAccessibility {

    /** Verified wheelchair accessibility state from known GTT tram construction specs. */
    enum class VehicleWheelchairAccess {
        ACCESSIBLE,
        NOT_ACCESSIBLE,
    }

    /**
     * Returns wheelchair accessibility when reliably established by Turin GTT fleet construction:
     *
     * **Trams** (on tramway lines, or when `lineCode` is missing except ambiguous heritage IDs):
     * - `NOT_ACCESSIBLE`: 2800-series articulated trams (`2800..2902`) and ATTS/GTT historic single
     *   cars on tramway lines (all high-floor with steps).
     * - `ACCESSIBLE`: 5000 (`5000..5053`, partially low-floor), 6000 Cityway (`6000..6054`), and
     *   8000 Hitachi (`8001..8070`, fully low-floor).
     *
     * **Buses** (on non-tramway lines, or when `lineCode` is missing for unambiguous bus ranges):
     * - `ACCESSIBLE`: verified GTT Classe I / Low-Entry urban & suburban fleets with ramp &
     *   wheelchair bay (BYD `30E..57E`, `9000..9121`; Crossway LE `366..406`; Citelis `790..797`,
     *   `800..874`, `1310..1313`, `3000..3099`, `3300..3380`; CityClass `1020..1089`, `1280..1306`,
     *   `2300..2349`, `2500..2599`, `2600..2699`, `2700..2787`; Conecto `1350..1396`, `3400..3440`;
     *   Citymood `9200..9261`; Urbanway `9300..9318`, `9320..9356`; Iveco E-Way `9400..9535`,
     *   `9600..9661`, `9700..9727`).
     *
     * Returns `null` for unverified/ambiguous fleet IDs, private contractor series, or older
     * Classe II interurban coaches (`751..782`, `320..365`, `651..692`, `4000..4099`). Note that
     * live per-vehicle ramp faults or occupied wheelchair spaces are not provided by GTFS-RT.
     */
    fun resolveWheelchairAccessibility(
        lineCode: String?,
        rawLabel: String,
    ): VehicleWheelchairAccess? {
        val normalizedLabel = rawLabel.trim().removePrefix("#").trim().uppercase()
        val num = normalizedLabel.filter { it.isDigit() }.toIntOrNull()
        val normalizedLine = lineCode?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { GttIdentifiers.normalizeGttLineCode(it) }
        val isOnTramLine = isTurinTramLine(normalizedLine)

        // 1. Strict tram-line branch (handles tram series & ATTS heritage single cars;
        //    falls through to verified low-floor bus series for tram-line replacement buses)
        if (isOnTramLine) {
            if (num != null) {
                if (num in HISTORIC_SINGLE_CAR_IDS || (normalizedLine == "7" && num in LINE_7_EXTRA_HERITAGE_IDS)) {
                    return VehicleWheelchairAccess.NOT_ACCESSIBLE
                }
                when (num) {
                    in 2800..2902 -> return VehicleWheelchairAccess.NOT_ACCESSIBLE
                    in 5000..5053,
                    in 6000..6054,
                    in 8001..8070 -> return VehicleWheelchairAccess.ACCESSIBLE
                }
            }
            if (normalizedLine == "7") {
                return VehicleWheelchairAccess.NOT_ACCESSIBLE
            }
        }

        // 2. When line code is missing, avoid colliding with historic single-car IDs (e.g. 2592)
        if (normalizedLine == null && num != null && num !in HISTORIC_SINGLE_CAR_IDS) {
            when (num) {
                in 2800..2902 -> return VehicleWheelchairAccess.NOT_ACCESSIBLE
                in 5000..5053,
                in 6000..6054,
                in 8001..8070 -> return VehicleWheelchairAccess.ACCESSIBLE
            }
        }

        // 3. Verified GTT urban/suburban low-floor & low-entry bus fleets
        if (GTT_ELECTRIC_E_SERIES_REGEX.matches(normalizedLabel)) {
            return VehicleWheelchairAccess.ACCESSIBLE
        }
        if (num == null) return null
        if (normalizedLine == null && num in HISTORIC_SINGLE_CAR_IDS) {
            return null
        }

        return when (num) {
            in 366..406,     // Iveco Bus Crossway 12 LE (2019)
            in 790..797,     // Irisbus Citelis 18m Diesel EEV (2010)
            in 800..874,     // Irisbus Citelis 18m Diesel EEV (2011-2014)
            in 1020..1089,   // Irisbus 491.18 CityClass CNG 18m (2002-2004)
            in 1280..1306,   // Irisbus 491.18 CityClass CNG 18m (2005)
            in 1310..1313,   // Irisbus Citelis 18m CNG Stop & Start (2011)
            in 1350..1396,   // Mercedes-Benz O 345 Conecto G 18m (2019-2020)
            in 2300..2349,   // Irisbus 491E.12 CityClass Cursor (2005)
            in 2500..2599,   // Iveco 491E.12 CityClass 4P (1998-1999)
            in 2600..2699,   // Iveco 491E.12 CityClass CNG (2001-2002)
            in 2700..2787,   // Irisbus 491E.12 CityClass Cursor CNG (2006-2008)
            in 3000..3099,   // Irisbus Citelis 12m Diesel EEV (2009-2010)
            in 3300..3380,   // Irisbus Citelis 12m Diesel EEV (2012-2014)
            in 3400..3440,   // Mercedes-Benz Conecto 12m (2019)
            in 9000..9121,   // BYD K9UB-DW / K9UD 12m electric (2021-2024)
            in 9200..9261,   // Menarinibus Citymood 12 CNG (2022-2024)
            in 9300..9318,   // Iveco Bus Urbanway 18 CNG (2023-2024)
            in 9320..9356,   // Iveco Bus Urbanway 18 CNG (2023-2024)
            in 9400..9535,   // Iveco Bus Heuliez E-Way 12m electric (2024-2025)
            in 9600..9661,   // Iveco Bus Heuliez E-Way 18m electric (2026)
            in 9700..9727 -> // Iveco Bus Heuliez E-Way 18m BRT electric (2026)
                VehicleWheelchairAccess.ACCESSIBLE
            else -> null
        }
    }

    private val GTT_ELECTRIC_E_SERIES_REGEX = Regex("^(3[0-9]|4[0-9]|5[0-7])E$")
    private val HISTORIC_SINGLE_CAR_IDS = setOf(116, 502, 2592, 2595, 2598, 3104, 3203, 3279)
    private val LINE_7_EXTRA_HERITAGE_IDS = setOf(201, 401, 2759, 3501)
}
