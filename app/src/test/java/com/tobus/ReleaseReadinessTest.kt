package com.tobus

import com.tobus.data.model.transit.TransitStop
import com.tobus.data.update.AppUpdateChecker
import com.tobus.data.update.AppUpdateDownloader
import com.tobus.ui.stopcard.buildExactStopMapsGeoUriString
import com.tobus.ui.stopcard.buildExactStopMapsWebUrl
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
            Regex("""^\d+\.\d+(\.\d+)?([-+_][0-9A-Za-z._-]+)?$""").matches(BuildConfig.VERSION_NAME),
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

        // Installed suffixed builds (e.g. 1.0.1_beta_1 / 1.0.1-rc.1) detect matching stable release
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.1_beta_1", "v1.0.1"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.1-beta.1", "v1.0.1"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.1_rc1", "v1.0.1"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.1rc1", "v1.0.1"))

        // Non-prerelease GitHub releases with newer core or higher suffix are detected cleanly
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.1", "v1.0.2_beta_2"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.2_beta_1", "v1.0.2_beta_2"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.2_beta_2", "v1.0.2_beta_10"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.2_beta_2", "v1.0.2"))

        // Never downgrades stable to same-core suffixed build or older beta
        assertFalse(AppUpdateChecker.isRemoteNewer("1.0.2", "v1.0.2_beta_2"))
        assertFalse(AppUpdateChecker.isRemoteNewer("1.0.2_beta_2", "v1.0.2_beta_1"))
        assertFalse(AppUpdateChecker.isRemoteNewer("1.0.2_beta_2", "v1.0.2_beta_2"))

        // GitHub JSON marked as prerelease is ignored by default, but accepted when beta opt-in is enabled
        val prereleaseJson = """
            {
              "tag_name": "v1.0.2",
              "name": "ToBus v1.0.2",
              "html_url": "https://github.com/apocal26/ToBus/releases/tag/v1.0.2",
              "draft": false,
              "prerelease": true,
              "assets": []
            }
        """.trimIndent()
        assertNull(AppUpdateChecker.parseLatestReleaseJson(prereleaseJson))
        assertEquals("v1.0.2", AppUpdateChecker.parseLatestReleaseJson(prereleaseJson, includePrereleases = true)?.tagName)

        // Draft releases are ALWAYS ignored even when includePrereleases = true
        val draftJson = """
            {
              "tag_name": "v9.9.9",
              "name": "ToBus v9.9.9",
              "html_url": "https://github.com/apocal26/ToBus/releases/tag/v9.9.9",
              "draft": true,
              "prerelease": true,
              "assets": []
            }
        """.trimIndent()
        assertNull(AppUpdateChecker.parseLatestReleaseJson(draftJson, includePrereleases = false))
        assertNull(AppUpdateChecker.parseLatestReleaseJson(draftJson, includePrereleases = true))

        // List endpoint picks highest non-draft, non-prerelease release by default, or prerelease when enabled
        val releasesListJson = """
            [
              {
                "tag_name": "v1.0.4_draft",
                "name": "ToBus v1.0.4_draft",
                "html_url": "https://github.com/apocal26/ToBus/releases/tag/v1.0.4_draft",
                "draft": true,
                "prerelease": false,
                "assets": []
              },
              {
                "tag_name": "v1.0.3_beta_1",
                "name": "ToBus v1.0.3_beta_1",
                "html_url": "https://github.com/apocal26/ToBus/releases/tag/v1.0.3_beta_1",
                "draft": false,
                "prerelease": true,
                "assets": []
              },
              {
                "tag_name": "v1.0.2_beta_2",
                "name": "ToBus v1.0.2_beta_2",
                "html_url": "https://github.com/apocal26/ToBus/releases/tag/v1.0.2_beta_2",
                "draft": false,
                "prerelease": false,
                "assets": []
              },
              {
                "tag_name": "v1.0.1",
                "name": "ToBus v1.0.1",
                "html_url": "https://github.com/apocal26/ToBus/releases/tag/v1.0.1",
                "draft": false,
                "prerelease": false,
                "assets": []
              }
            ]
        """.trimIndent()
        val bestFromList = AppUpdateChecker.parseBestReleaseFromListJson(releasesListJson)
        assertEquals("v1.0.2_beta_2", bestFromList?.tagName)
        assertTrue(AppUpdateChecker.isRemoteNewer("1.0.1", bestFromList!!.tagName))

        val bestWithBeta = AppUpdateChecker.parseBestReleaseFromListJson(releasesListJson, includePrereleases = true)
        assertEquals("v1.0.3_beta_1", bestWithBeta?.tagName)
    }

    @Test
    fun updaterValidatesHostsFilenamesAndApkHeader() {
        assertTrue(AppUpdateDownloader.isAllowedDownloadHost("github.com"))
        assertTrue(AppUpdateDownloader.isAllowedDownloadHost("objects.githubusercontent.com"))
        assertTrue(AppUpdateDownloader.isAllowedDownloadHost("release-assets.githubusercontent.com"))
        assertFalse(AppUpdateDownloader.isAllowedDownloadHost("raw.githubusercontent.com"))
        assertFalse(AppUpdateDownloader.isAllowedDownloadHost("gist.github.com"))
        assertFalse(AppUpdateDownloader.isAllowedDownloadHost("evil-example.com"))

        assertEquals("ToBus-v1.0.apk", AppUpdateDownloader.sanitizeApkFileName("v1.0"))
        assertEquals("ToBus-v1.0_hotfix.apk", AppUpdateDownloader.sanitizeApkFileName("v1.0/hotfix"))
        val stagingName = AppUpdateDownloader.stagingApkFileName("ToBus-v1.0.apk")
        assertEquals("ToBus-v1.0.verify.apk", stagingName)
        assertTrue(stagingName.endsWith(".apk"))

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
