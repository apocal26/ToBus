package com.tobus.testing

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.mato.MatoEndpointHealth
import com.tobus.data.remote.SourceSwitch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * The real repository and the real preferences, both new for each test, with GTT, BusOne and MaTO answering from memory: for the tests of
 * what holds the app together (ViewModel, widgets, notifications), which the network would make slow and different each time.
 * What is not set here does not answer, as when the phone is offline.
 *
 * The clock of the app stands at 10:00 of Thursday 31/12/2026 until [later] moves it, if the test has @Config(instrumentedPackages = ["com.tobus"]).
 */
class FakeCity : ExternalResource() {
    data class Bus(val id: String, val line: String, val lat: Double, val lon: Double, val direction: Int = 0)

    val context: Context get() = RuntimeEnvironment.getApplication()
    lateinit var repository: GttRealtimeRepository
        private set
    lateinit var preferences: ToBusPreferences
        private set

    /** Vehicles of GTT's feed; null = GTT and BusOne do not answer. */
    @Volatile var buses: List<Bus>? = null

    /** Answer of GTT's stop board by number on the pole; no entry = no answer. */
    @Volatile var boards: Map<String, String> = emptyMap()

    /** GTT's notices; null = no answer. */
    @Volatile var alerts: List<ServiceAlertInfo>? = null

    /** Called when GTT is asked for the vehicles, before it answers: a test can keep it waiting here. */
    @Volatile var whileReadingVehicles: () -> Unit = {}

    val asked = CopyOnWriteArrayList<String>()
    private val mato = Mato()
    private val undo = mutableListOf<() -> Unit>()

    fun later(seconds: Long) = SystemClock.setCurrentTimeMillis(now() + seconds * 1000)

    fun now(): Long = System.currentTimeMillis()

    /**
     * The timetables, the depots, the detours and the map tiles have a client of their own, which this class does not replace: with a proxy where
     * nobody listens they fail at once. Without, every test downloaded GTT's whole archive, and passed or not depending on how long it took.
     */
    private val closedNetwork = listOf("http", "https").flatMap { listOf("$it.proxyHost" to "127.0.0.1", "$it.proxyPort" to "9") }

    override fun before() {
        for ((name, value) in closedNetwork) {
            val previous = System.getProperty(name)
            undo += { if (previous == null) System.clearProperty(name) else System.setProperty(name, previous) }
            System.setProperty(name, value)
        }
        SystemClock.setCurrentTimeMillis(START)
        MatoEndpointHealth.reset()
        SourceSwitch.resetForTest()
        preferences = fresh(ToBusPreferences::class.java)
        repository = fresh(GttRealtimeRepository::class.java)
        put(repository, "httpClient", OkHttpClient.Builder().addInterceptor { chain -> answer(chain.request()) }.build())
        put(repository.matoMqttClient, "wsClient", mato)
    }

    override fun after() {
        repository.stopMatoLiveStream()
        undo.forEach { it() }
        MatoEndpointHealth.reset()
        SourceSwitch.resetForTest()
    }

    /** A message of MaTO's live stream, as in the recordings: `/4/8033` with position, heading, speed, trip, direction, next stop. */
    fun matoSays(bus: Bus) = mato.deliver("/${bus.line}/${bus.id}", "[${bus.lat},${bus.lon},90,20,1${bus.id},${bus.direction},100]")

    val isMatoOpen: Boolean get() = repository.matoMqttClient.isConnected()

    /** Lets the background and the main thread work until [condition] is true; the test fails if it never is. */
    fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(5)
        }
        throw AssertionError("never happened: $what")
    }

    /** For what must NOT happen. */
    fun letEverythingFinish() = repeat(40) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }

    private fun answer(request: Request): Response {
        val url = request.url.toString()
        asked += url
        val now = System.currentTimeMillis() / 1000L
        val body = when {
            "vehicle_position.aspx" in url -> {
                whileReadingVehicles()
                buses?.let { feed(now, it.map { bus -> bus.id to (4 to vehicle(bus, now)) }) }
            }
            "alerts.aspx" in url -> alerts?.let { feed(now, it.map { a -> a.id to (5 to notice(a)) }) }
            "getTransitiOld" in url -> boards.entries.firstOrNull { (number, _) -> "palina=$number" in url }?.value?.toByteArray()
            else -> null
        } ?: throw IOException("offline")
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody(null)).build()
    }

    /** A new instance in place of the only one of the process, which still has the files of the test before. */
    private fun <T : Any> fresh(type: Class<T>): T {
        val slot = type.declaredFields.single { it.type == type }.apply { isAccessible = true }
        val previous = slot.get(null)
        undo += { slot.set(null, previous) }
        val new = type.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(context)
        slot.set(null, new)
        return new
    }

    private fun put(owner: Any, field: String, value: Any) =
        owner.javaClass.getDeclaredField("$field\$delegate").apply { isAccessible = true }.set(owner, lazyOf(value))

    /** MaTO's server: accepts the connection and the subscriptions. */
    private class Mato : OkHttpClient() {
        @Volatile private var listener: WebSocketListener? = null
        @Volatile private var socket: WebSocket? = null

        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
            val here = object : WebSocket {
                override fun request() = request
                override fun queueSize() = 0L
                override fun send(text: String) = true
                override fun close(code: Int, reason: String?) = true
                override fun cancel() = Unit
                override fun send(bytes: ByteString): Boolean {
                    val reply = when (bytes[0].toInt() and 0xF0) {
                        0x10 -> byteArrayOf(0x20, 2, 0, 0)
                        0x80 -> byteArrayOf(0x90.toByte(), 3, 0, 1, 0)
                        0xC0 -> byteArrayOf(0xD0.toByte(), 0)
                        else -> return true
                    }
                    listener.onMessage(this, reply.toByteString())
                    return true
                }
            }
            this.listener = listener
            socket = here
            val opened = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(101).message("OK").build()
            thread { listener.onOpen(here, opened) }
            return here
        }

        fun deliver(topic: String, text: String) {
            val body = byteArrayOf(0, topic.length.toByte()) + topic.toByteArray() + text.toByteArray()
            check(body.size < 128)
            listener!!.onMessage(socket!!, (byteArrayOf(0x30, body.size.toByte()) + body).toByteString())
        }
    }

    /** As a phone where ToBus has just been installed, for the next row of a table. */
    fun renew() {
        after()
        undo.clear()
        asked.clear()
        File(context.applicationInfo.dataDir, "shared_prefs").listFiles()?.forEach {
            context.getSharedPreferences(it.nameWithoutExtension, Context.MODE_PRIVATE).edit().clear().commit()
        }
        listOf(context.filesDir, context.cacheDir).forEach { folder -> folder.listFiles()?.forEach { it.deleteRecursively() } }
        before()
    }

    companion object {
        const val START = 1_798_707_600_000L

        private fun ByteArrayOutputStream.varint(value: Long) {
            var v = value
            while (v and 0x7FL.inv() != 0L) {
                write((v.toInt() and 0x7F) or 0x80)
                v = v ushr 7
            }
            write(v.toInt())
        }

        private fun message(build: ByteArrayOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().apply(build).toByteArray()

        private fun ByteArrayOutputStream.number(field: Int, value: Long) {
            varint((field shl 3).toLong())
            varint(value)
        }

        private fun ByteArrayOutputStream.float(field: Int, value: Float) {
            varint((field shl 3 or 5).toLong())
            val bits = value.toRawBits()
            repeat(4) { write(bits ushr 8 * it and 0xFF) }
        }

        private fun ByteArrayOutputStream.bytes(field: Int, value: ByteArray) {
            varint((field shl 3 or 2).toLong())
            varint(value.size.toLong())
            write(value)
        }

        private fun ByteArrayOutputStream.text(field: Int, value: String) = bytes(field, value.toByteArray())

        private fun feed(now: Long, entities: List<Pair<String, Pair<Int, ByteArray>>>) = message {
            bytes(1, message { text(1, "2.0"); number(3, now) })
            for ((id, payload) in entities) bytes(2, message { text(1, id); bytes(payload.first, payload.second) })
        }

        private fun vehicle(bus: Bus, now: Long) = message {
            bytes(1, message { text(1, "1${bus.id}"); text(5, bus.line + "U"); number(6, bus.direction.toLong()) })
            bytes(2, message { float(1, bus.lat.toFloat()); float(2, bus.lon.toFloat()); float(3, 90f); float(5, 6f) })
            number(4, 2)
            number(5, now - 5)
            bytes(8, message { text(1, bus.id); text(2, bus.id) })
        }

        private fun notice(a: ServiceAlertInfo) = message {
            a.activePeriods.forEach { p -> bytes(1, message { p.startEpochSeconds?.let { number(1, it) }; p.endEpochSeconds?.let { number(2, it) } }) }
            a.affectedLines.forEach { bytes(5, message { text(2, it + "U") }) }
            bytes(10, message { bytes(1, message { text(1, a.headerText); text(2, "it") }) })
            bytes(11, message { bytes(1, message { text(1, a.descriptionText); text(2, "it") }) })
        }
    }
}
