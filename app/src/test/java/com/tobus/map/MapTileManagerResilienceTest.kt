package com.tobus.map

import android.content.Context
import com.tobus.data.model.MapStyle
import com.tobus.ui.components.TurinVectorStyleBuilder
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapTileManagerResilienceTest {

    private val context: Context = RuntimeEnvironment.getApplication()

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
}
