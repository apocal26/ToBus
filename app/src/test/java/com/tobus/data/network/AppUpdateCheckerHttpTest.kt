package com.tobus.data.network

import com.tobus.data.preferences.getLastUpdateCheckMillis
import com.tobus.data.preferences.setGithubRepo
import com.tobus.data.preferences.setLastUpdateCheckMillis
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.update.AppUpdateChecker
import com.tobus.data.update.UpdateCheckResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Captive portals and proxies often return HTTP 200 HTML for GitHub API URLs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateCheckerHttpTest {

    private fun mockClient(code: Int, body: String): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Mock")
                .body(body.toResponseBody(null))
                .build()
        }.build()

    @Test
    fun `HTTP 200 HTML captive portal returns Error and does not throttle checks for 24h`() = runBlocking {
        val prefs = ToBusPreferences.getInstance(RuntimeEnvironment.getApplication())
        prefs.setGithubRepo("apocal26/ToBus")
        prefs.setLastUpdateCheckMillis(0L)
        val now = 1_798_149_600_000L

        val result = AppUpdateChecker.checkForUpdate(
            preferences = prefs,
            force = true,
            nowMillis = now,
            currentVersionName = "1.2.0",
            httpClient = mockClient(200, "<html><body>Wi-Fi login</body></html>"),
        )

        assertTrue("Expected UpdateCheckResult.Error for HTML 200, got $result", result is UpdateCheckResult.Error)
        assertEquals("Failed HTML 200 check must not persist 24h throttle timestamp", 0L, prefs.getLastUpdateCheckMillis())
    }

    @Test
    fun `valid empty JSON release list still returns UpToDate and records timestamp`() = runBlocking {
        val prefs = ToBusPreferences.getInstance(RuntimeEnvironment.getApplication())
        prefs.setGithubRepo("apocal26/ToBus")
        prefs.setLastUpdateCheckMillis(0L)
        val now = 1_798_149_600_000L
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.toString()
            val (code, body) = if (url.endsWith("/latest")) 404 to "{}" else 200 to "[]"
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Mock")
                .body(body.toResponseBody(null))
                .build()
        }.build()

        val result = AppUpdateChecker.checkForUpdate(
            preferences = prefs,
            force = true,
            nowMillis = now,
            currentVersionName = "1.2.0",
            httpClient = client,
        )

        assertEquals(UpdateCheckResult.UpToDate, result)
        assertEquals(now, prefs.getLastUpdateCheckMillis())
    }
}
