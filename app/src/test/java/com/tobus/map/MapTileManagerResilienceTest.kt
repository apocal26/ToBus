package com.tobus.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.tobus.data.model.settings.MapStyle
import com.tobus.ui.map.maplibre.TurinVectorStyleBuilder
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MapTileManagerResilienceTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun validPngBytes(): ByteArray {
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        for (x in 0 until 32) {
            for (y in 0 until 32) {
                bmp.setPixel(x, y, Color.rgb((x * 7) % 256, (y * 9) % 256, ((x + y) * 5) % 256))
            }
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        val bytes = out.toByteArray()
        assertTrue("Test PNG must exceed 100 bytes, got ${bytes.size}", bytes.size >= 100)
        return bytes
    }

    @Test
    fun `failed OpenFreeMap TileJSON enters short cooldown instead of retrying on every widget tile`() = runBlocking {
        val tileJsonHits = AtomicInteger(0)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.toString()
            if (url == TurinVectorStyleBuilder.TILEJSON_URL) {
                tileJsonHits.incrementAndGet()
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(503)
                .message("Unavailable")
                .body("<html>error</html>".toResponseBody(null))
                .build()
        }.build()

        val manager = MapTileManager(context, client)
        // Four distinct vector quadrants in a single widget render
        manager.loadCleanWidgetTile(14, 8540, 5880, MapStyle.DARK)
        manager.loadCleanWidgetTile(14, 8544, 5880, MapStyle.DARK)
        manager.loadCleanWidgetTile(14, 8540, 5884, MapStyle.DARK)
        manager.loadCleanWidgetTile(14, 8544, 5884, MapStyle.DARK)

        assertEquals(
            "TileJSON should be attempted once then backed off for subsequent tiles in the same render",
            1,
            tileJsonHits.get(),
        )
    }

    @Test
    fun `cancelling the first concurrent tile caller does not poison the second caller with null`() = runBlocking {
        val png = validPngBytes()
        val firstRequestStarted = CountDownLatch(1)
        val releaseFirstRequest = CountDownLatch(1)
        val callCount = AtomicInteger(0)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val n = callCount.incrementAndGet()
            if (n == 1) {
                firstRequestStarted.countDown()
                releaseFirstRequest.await(3, TimeUnit.SECONDS)
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(png.toResponseBody(null))
                .build()
        }.build()

        val manager = MapTileManager(context, client)
        val callerA = async(Dispatchers.IO) { manager.loadTile(15, 17081, 11761) }
        assertTrue("First request did not start", firstRequestStarted.await(3, TimeUnit.SECONDS))

        // Caller B joins the same in-flight CompletableDeferred while Caller A is suspended on HTTP
        val callerB = async(Dispatchers.IO) { manager.loadTile(15, 17081, 11761) }
        delay(80L)

        // Caller A is cancelled (e.g. user scrolled away / widget timed out) while Caller B stays active
        callerA.cancel()
        releaseFirstRequest.countDown()

        val bitmapB = callerB.await()
        assertNotNull("Active concurrent caller B must not receive null when caller A is cancelled", bitmapB)
        assertTrue("Caller B should have retried after caller A was cancelled", callCount.get() >= 2)
    }
}
