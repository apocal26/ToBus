// Decodes Turin GTT fleet serial numbers into recognizable vehicle model names.
package com.tobus.data.model.fleet

import com.tobus.core.tr

object GttFleetVehicleModels {

    /**
     * Decodes common Turin GTT fleet serial numbers into recognizable vehicle categories.
     */
    fun decodeFleetModel(rawLabel: String): String? {
        val num = rawLabel.trim().filter { it.isDigit() }.toIntOrNull() ?: return null
        return when (num) {
            in 100..199 -> tr("Elettrico BYD / E-Way", "Electric BYD / E-Way")
            in 790..879 -> tr("Autosnodato 18m", "Articulated 18m")
            in 1000..1199 -> "Mercedes Conecto 12m"
            in 1200..1399 -> tr("Autosnodato 18m", "Articulated 18m")
            in 2200..2499 -> tr("Bus elettrico BYD", "BYD Electric Bus")
            in 2500..2699 -> "Iveco Urbanway"
            in 2700..2799 -> tr("Bus urbano 12m", "City Bus 12m")
            in 2800..2902 -> tr("Tram serie 2800", "2800-series Tram")
            in 3000..3199 -> "Iveco Crossway / Citelis"
            in 3200..3499 -> "Mercedes Citaro"
            in 3500..3699 -> tr("Iveco E-Way Elettrico", "Iveco E-Way Electric")
            in 5000..5053 -> tr("Tram serie 5000", "5000-series Tram")
            in 6000..6054 -> tr("Tram Alstom Cityway", "Alstom Cityway Tram")
            in 8001..8070 -> tr("Tram Hitachi", "Hitachi Tram")
            in 9000..9199 -> tr("Bus elettrico GTT", "GTT Electric Bus")
            else -> null
        }
    }
}
