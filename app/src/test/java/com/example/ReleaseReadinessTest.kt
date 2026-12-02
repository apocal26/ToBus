package com.example

import com.example.data.model.TransitStop
import com.example.data.network.AppUpdateChecker
import com.example.data.network.AppUpdateDownloader
import com.example.ui.screens.buildExactStopMapsGeoUriString
import com.example.ui.screens.buildExactStopMapsWebUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReleaseReadinessTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun releaseVersionAndPackageIdentityAreAligned() {
        assertEquals("com.tobus", BuildConfig.APPLICATION_ID)
        assertTrue(
            "Expected non-blank semantic VERSION_NAME, got '${BuildConfig.VERSION_NAME}'",
            Regex("""^\d+\.\d+(\.\d+)?([-+][0-9A-Za-z.-]+)?$""").matches(BuildConfig.VERSION_NAME),
        )
        assertEquals("apocal26/ToBus", BuildConfig.GITHUB_REPO)
        assertTrue(
            "Expected monotonic versionCode >= 10000000, got ${BuildConfig.VERSION_CODE}",
            BuildConfig.VERSION_CODE >= 10_000_000,
        )
    }

    @Test
    fun updaterVersionComparisonWorksForReleaseSeries() {
        assertFalse(AppUpdateChecker.isRemoteNewer("1.0", "v1.0"))
        assertFalse(AppUpdateChecker.isRemoteNewer("1.0", "v1.0.0"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0", "v1.0.1"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0", "v1.1.0"))
        assertFalse(AppUpdateChecker.isRemoteNewer("1.1.0", "v1.0.4"))
        assertFalse(AppUpdateChecker.isRemoteNewer("1.1.0", "v1.1.0"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.1.0", "v1.1.1"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.1.0", "v1.2.0"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.1.0", "v2.0.0"))
    }

    @Test
    fun updaterValidatesHostsFilenamesAndApkHeader() {
        assertTrue(AppUpdateDownloader.isAllowedDownloadHost("github.com"))
        assertTrue(AppUpdateDownloader.isAllowedDownloadHost("release-assets.githubusercontent.com"))
        assertFalse(AppUpdateDownloader.isAllowedDownloadHost("evil-example.com"))

        assertEquals("ToBus-v1.0.apk", AppUpdateDownloader.sanitizeApkFileName("v1.0"))
        assertEquals("ToBus-v1.0_hotfix.apk", AppUpdateDownloader.sanitizeApkFileName("v1.0/hotfix"))

        val validApk = tempFolder.newFile("valid.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
        }
        val corruptApk = tempFolder.newFile("corrupt.apk").apply {
            writeText("<html>not an apk</html>")
        }
        assertTrue(AppUpdateDownloader.hasValidApkHeader(validApk))
        assertFalse(AppUpdateDownloader.hasValidApkHeader(corruptApk))
    }

    @Test
    fun exactStopMapsUriPinsExactCoordinatesAndSanitizesLabel() {
        val stop = TransitStop(
            stopId = "gtt:670",
            stopCode = "670",
            name = "Politecnico (Nord)",
            lat = 45.0623456,
            lon = 7.6612344,
            directionId = 0,
        )
        val geoUri = buildExactStopMapsGeoUriString(stop, "Politecnico (Nord)")
        assertEquals(
            "geo:45.062346,7.661234?q=45.062346,7.661234(Politecnico%20Nord%20%23670)",
            geoUri,
        )
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=45.062346,7.661234",
            buildExactStopMapsWebUrl(stop),
        )

        val invalidStop = stop.copy(lat = 0.0, lon = 0.0)
        assertNull(buildExactStopMapsGeoUriString(invalidStop, "Politecnico"))
        assertNull(buildExactStopMapsWebUrl(invalidStop))
    }
}
