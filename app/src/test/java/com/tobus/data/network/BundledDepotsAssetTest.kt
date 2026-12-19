package com.tobus.data.network

import com.tobus.data.model.GttFleetAnalyzer
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BundledDepotsAssetTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @After
    fun tearDown() {
        GttFleetAnalyzer.resetDepotsForTest()
    }

    private fun readBundledAssetText(): String {
        val candidates = listOf(
            File("src/main/assets/${GttDepotGeometryService.BUNDLED_ASSET_FILE_NAME}"),
            File("app/src/main/assets/${GttDepotGeometryService.BUNDLED_ASSET_FILE_NAME}"),
        )
        val asset = candidates.firstOrNull { it.isFile }
            ?: error("Bundled depot asset not found in ${candidates.map { it.path }}")
        return asset.readText(Charsets.UTF_8)
    }

    @Test
    fun bundledAssetContainsEightVerifiedClosedTurinDepotPolygons() = runBlocking {
        val bundledJson = readBundledAssetText()
        val cacheFile = File(tempFolder.root, GttDepotGeometryService.CACHE_FILE_NAME)
        val httpHits = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    httpHits.incrementAndGet()
                    error("Unexpected network request: ${chain.request().url}")
                },
            )
            .build()

        val service = GttDepotGeometryService(
            cacheFileProvider = { cacheFile },
            httpClientProvider = { client },
            userAgent = "ToBusTest/1.0",
            overpassEndpoints = listOf("https://overpass.example/api/interpreter"),
            nominatimSearchUrl = "https://nominatim.example/search",
            nominatimDelayMillis = 0L,
            bundledDepotsJsonProvider = { bundledJson },
        )

        val fastDepots = service.loadCachedDepotsFast()
        val loadedNames = fastDepots.map { it.name }.toSet()
        val expected = setOf(
            "Deposito Gerbido",
            "Deposito San Paolo",
            "Deposito Venaria",
            "Deposito Tortona",
            "Deposito Nizza",
            "Deposito Novara",
            "Deposito Fiochetto",
            "Deposito Sassi",
        )

        assertEquals(expected, loadedNames)
        assertTrue(fastDepots.all { it.hasVerifiedPolygon && it.polygon.first() == it.polygon.last() })
        assertTrue(service.lastDepotLoadSummary.contains("Poligoni integrati OSM"))
        assertEquals(0, httpHits.get())

        val fetched = service.fetchOrLoadDepots(forceRefresh = false)
        assertEquals(8, fetched.size)
        assertEquals(0, httpHits.get())
    }

    @Test
    fun bundledAssetUpgradesPartialDiskCacheAndMergesOnForceRefresh() = runBlocking {
        val bundledJson = readBundledAssetText()
        val cacheFile = File(tempFolder.root, GttDepotGeometryService.CACHE_FILE_NAME)
        val recentMs = System.currentTimeMillis()
        // Simulate an older device disk cache with only 1 depot (Venaria)
        cacheFile.writeText(
            """{"version":5,"fetchedAtMillis":$recentMs,"depots":[{"name":"Deposito Venaria","lat":45.116444,"lon":7.651136,"radiusMeters":180.8,"polygon":[[45.1165864,7.6494792],[45.1148462,7.6514932],[45.1158849,7.6532989],[45.1178222,7.6510054],[45.1165864,7.6494792]]}]}""",
            Charsets.UTF_8,
        )

        val httpHits = AtomicInteger(0)
        val overpassVenariaOnly = """
            {
              "elements": [
                {
                  "type": "way",
                  "id": 93887839,
                  "tags": { "name": "Deposito GTT Venaria", "landuse": "depot", "operator": "GTT" },
                  "geometry": [
                    { "lat": 45.1165864, "lon": 7.6494792 },
                    { "lat": 45.1148462, "lon": 7.6514932 },
                    { "lat": 45.1158849, "lon": 7.6532989 },
                    { "lat": 45.1178222, "lon": 7.6510054 },
                    { "lat": 45.1165864, "lon": 7.6494792 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    httpHits.incrementAndGet()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(overpassVenariaOnly.toResponseBody("application/json".toMediaType()))
                        .build()
                },
            )
            .build()

        val service = GttDepotGeometryService(
            cacheFileProvider = { cacheFile },
            httpClientProvider = { client },
            userAgent = "ToBusTest/1.0",
            overpassEndpoints = listOf("https://overpass.example/api/interpreter"),
            nominatimSearchUrl = null,
            nominatimDelayMillis = 0L,
            bundledDepotsJsonProvider = { bundledJson },
        )

        // Fresh disk (1) + bundled (8) = 8 unique depots (7/7 core + Sassi) with ZERO network calls
        val mergedFast = service.loadCachedDepotsFast()
        assertEquals(8, mergedFast.size)
        assertEquals(0, httpHits.get())
        assertTrue(GttFleetAnalyzer.TURIN_DEPOTS.all { it.hasVerifiedPolygon })

        // Explicit forceRefresh keeps all 8 bundled even when live Overpass only returns Venaria
        val refreshed = service.fetchOrLoadDepots(forceRefresh = true)
        assertEquals(8, refreshed.size)
        assertTrue(httpHits.get() >= 1)
    }
}
