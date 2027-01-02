package com.tobus.ui.debug

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BugReportScreenshotsTest {
    @Test
    fun threeAtMost_andTheFirstOnesStay() {
        assertEquals(listOf("a", "b", "c"), addScreenshots(listOf("a", "b"), listOf("b", "c", "d")))
    }

    /** One picture that cannot be read must not lose the others, nor the report. */
    @Test
    fun whatCannotBeReadIsLeftOut_andTheOldOnesAreNotSentAgain() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val good = File(context.cacheDir, "good.png").apply {
            outputStream().use { Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val missing = Uri.fromFile(File(context.cacheDir, "missing.png")).toString()
        assertEquals(1, screenshotsToSend(context, listOf(missing, Uri.fromFile(good).toString())).size)
        val sent = File(context.cacheDir, "bug_reports")
        assertTrue(BitmapFactory.decodeFile(File(sent, "screenshot_2.jpg").path) != null)
        screenshotsToSend(context, emptyList())
        assertEquals(0, sent.listFiles { f -> f.name.startsWith("screenshot_") }!!.size)
    }
}
