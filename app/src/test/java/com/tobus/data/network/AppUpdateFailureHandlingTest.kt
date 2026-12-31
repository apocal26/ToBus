package com.tobus.data.network

import com.tobus.core.AppLocale
import com.tobus.data.update.AppUpdateChecker
import com.tobus.data.update.AppUpdateDownloader
import java.io.IOException
import java.net.SocketException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Update check and download when the phone clock or the connection misbehave. */
class AppUpdateFailureHandlingTest {

    private val day = AppUpdateChecker.CHECK_INTERVAL_MS
    private val now = 1_798_149_600_000L // 24/12/2026

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restoreLocale() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun checkRunsOncePerDay() {
        assertFalse("never checked", AppUpdateChecker.isThrottled(0L, now, day))
        assertTrue(AppUpdateChecker.isThrottled(now, now, day))
        assertTrue(AppUpdateChecker.isThrottled(now - day + 1, now, day))
        assertFalse(AppUpdateChecker.isThrottled(now - day, now, day))
    }

    @Test
    fun checkSavedWithTheClockAheadDoesNotBlockTheNextOnes() {
        // Clock 30 days ahead during the last check, then corrected: v1.1.0 stayed silent for 30 days
        assertFalse(AppUpdateChecker.isThrottled(now + 30 * day, now, day))
    }

    @Test
    fun downloadErrorsNeverShowSystemText() {
        // Real message seen on screen when the network drops during the download
        assertEquals(
            "Connessione interrotta, riprova",
            AppUpdateDownloader.downloadErrorMessage(SocketException("Software caused connection abort")),
        )
        assertEquals(
            "Spazio insufficiente sul telefono",
            AppUpdateDownloader.downloadErrorMessage(
                IOException("write failed", IOException("write failed: ENOSPC (No space left on device)")),
            ),
        )
        assertEquals(
            "Errore durante il download",
            AppUpdateDownloader.downloadErrorMessage(IllegalStateException("closed")),
        )
    }
}
