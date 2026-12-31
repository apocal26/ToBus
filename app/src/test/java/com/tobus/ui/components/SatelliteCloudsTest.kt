package com.tobus.ui.components

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.tobus.core.ServiceArea
import com.tobus.ui.map.maplibre.SatelliteClouds
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SatelliteCloudsTest {

    private val picture: Bitmap =
        checkNotNull(SatelliteClouds.decode(ApplicationProvider.getApplicationContext<android.app.Application>().resources))

    private fun mercator(lat: Double) = ln(tan(PI / 4 + Math.toRadians(lat) / 2))

    private fun cloudAt(lat: Double, lon: Double): Int {
        val x = (lon - SatelliteClouds.WEST) / (SatelliteClouds.EAST - SatelliteClouds.WEST) * picture.width
        val top = mercator(SatelliteClouds.NORTH)
        val y = (top - mercator(lat)) / (top - mercator(SatelliteClouds.SOUTH)) * picture.height
        return Color.alpha(picture.getPixel(x.toInt(), y.toInt()))
    }

    /** The farthest stops of the network must be seen through clear air. */
    @Test
    fun noCloudOverTheFarthestStops() {
        val stops = listOf(45.07 to 7.68, 44.3852 to 7.83251, 45.55424 to 7.57528, 45.13569 to 7.14396, 45.134 to 8.45961)
        for ((lat, lon) in stops) assertTrue("$lat,$lon: ${cloudAt(lat, lon)}", cloudAt(lat, lon) < 40)
    }

    @Test
    fun cloudsCoverWhatThePhotoDoesNotShow() {
        val outside = listOf("Milano" to (45.46 to 9.19), "Aosta" to (45.737 to 7.315), "Savona" to (44.31 to 8.48), "Briancon" to (44.90 to 6.64))
        for ((name, at) in outside) assertEquals(name, 255, cloudAt(at.first, at.second))
    }

    /** At the smallest zoom a phone shows 0.2 x 0.35 degrees around its centre, a tablet up to 0.85 sideways. */
    @Test
    fun thePictureIsWiderThanWhatCanBeSeen() {
        assertTrue(SatelliteClouds.WEST < ServiceArea.WEST - 0.85 && SatelliteClouds.EAST > ServiceArea.EAST + 0.85)
        assertTrue(SatelliteClouds.SOUTH < ServiceArea.SOUTH - 0.5 && SatelliteClouds.NORTH > ServiceArea.NORTH + 0.5)
    }
}
