package tv.own.owntv.core.companion

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException

/** An MQTT broker reached over `wss`: [at] is host, port and path without a scheme. */
data class MailWay(val id: String, val at: String)

/**
 * The way past a closed service: the phone leaves the playlist with an MQTT broker, the TV waits there. Anyone may listen
 * on such a broker, so nothing readable goes through it: the topic is made from the key in the QR (256 bits, nobody
 * comes upon it), the playlist is closed with that key, nothing is kept there, and there are no digits to type, which
 * could be guessed. Which brokers, the site's list says (`mqtt` in ways.json, see [RelayWays]); none is built in.
 */
object MqttMail {
    private const val INFO = "skmate-mail-v1"
    private const val INFO_TOPIC = "skmate-mail-v1 topic"
    private const val INFO_ANSWER = "skmate-mail-v1 tv"
    private const val TOPIC_BYTES = 16

    /** One QR: made anew each time the window is opened. */
    class Box internal constructor(val way: MailWay, internal val key: String) {
        constructor(way: MailWay) : this(way, LanSeal.newKey())

        val pageUrl: String get() = "${PhoneRelay.PAGE}?s=${way.id}#m=$key"
        internal val topic: String get() = "skmate/" + LanSeal.b64(LanSeal.derive(key, INFO_TOPIC, TOPIC_BYTES))
    }

    sealed interface Event {
        /** The broker holds the TV's place: the QR can be shown. */
        data object Ready : Event
        data class Got(val payload: CompanionPayload) : Event
    }

    /** The playlist in a message, or null: closed with another key, or no playlist. */
    internal fun payload(box: Box, message: String): CompanionPayload? = try {
        LanSeal.unbox(box.key, INFO, message)?.let { PhoneRelay.toPayload(JSONObject(it)) }
    } catch (_: JSONException) {
        null
    }

    /** Waits at the broker until the playlist comes; fails with an [IOException] when the line is cut or never opened. */
    fun wait(client: OkHttpClient, box: Box, scheme: String = "https"): Flow<Event> = callbackFlow {
        val request = Request.Builder().url("$scheme://${box.way.at}").header("Sec-WebSocket-Protocol", "mqtt").build()
        val reader = MqttReader()
        var got = false
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(MqttPacket.connect("skmate-" + LanSeal.newKey().take(CLIENT_ID), KEEP_ALIVE_SEC).toByteString())
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val packets = reader.take(bytes.toByteArray()) ?: return fail(webSocket, "not MQTT")
                for (p in packets) when (p.type) {
                    MqttPacket.CONNACK ->
                        if (p.accepted) webSocket.send(MqttPacket.subscribe("${box.topic}/tv").toByteString()) else return fail(webSocket, "refused")
                    MqttPacket.SUBACK -> if (p.subscribed) trySendBlocking(Event.Ready) else return fail(webSocket, "no place")
                    MqttPacket.PUBLISH -> {
                        val payload = p.message()?.let { payload(box, it) }
                        if (payload != null && !got) {
                            got = true
                            webSocket.send(MqttPacket.publish("${box.topic}/phone", LanSeal.box(box.key, INFO_ANSWER, "{\"ok\":true}")).toByteString())
                            trySendBlocking(Event.Got(payload))
                            close()
                        }
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(t as? IOException ?: IOException(t))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = fail(webSocket, "closed by the broker")

            private fun fail(webSocket: WebSocket, why: String) {
                webSocket.cancel()
                close(IOException(why))
            }
        })
        val ping = launch {
            while (true) {
                delay(KEEP_ALIVE_SEC * MS / 2)
                socket.send(MqttPacket.PING.toByteString())
            }
        }
        // What was sent leaves first, then the line is closed.
        awaitClose {
            ping.cancel()
            if (!socket.close(NORMAL, null)) socket.cancel()
        }
    }

    private const val KEEP_ALIVE_SEC = 60
    private const val MS = 1000L
    private const val NORMAL = 1000
    private const val CLIENT_ID = 16
}

/** The five packets of MQTT 3.1.1 this needs. */
internal class MqttPacket(private val head: Int, private val body: ByteArray) {
    val type: Int get() = head shr TYPE_SHIFT
    val accepted: Boolean get() = body.size == 2 && body[1].toInt() == 0
    val subscribed: Boolean get() = body.size > 2 && body[2].toInt() and REFUSED == 0

    /** The text of a PUBLISH, or null when it is cut short. */
    fun message(): String? {
        if (body.size < 2) return null
        val topic = (body[0].toInt() and BYTE shl TYPE_BITS) or (body[1].toInt() and BYTE)
        val from = 2 + topic + if (head and QOS != 0) 2 else 0
        return if (from > body.size) null else String(body, from, body.size - from)
    }

    companion object {
        const val CONNACK = 2
        const val PUBLISH = 3
        const val SUBACK = 9
        private const val TYPE_SHIFT = 4
        private const val TYPE_BITS = 8
        private const val BYTE = 0xff
        private const val QOS = 0x06
        private const val REFUSED = 0x80
        private const val CONNECT_HEAD = 0x10
        private const val PUBLISH_HEAD = 0x30
        private const val SUBSCRIBE_HEAD = 0x82
        private const val PING_HEAD = 0xc0
        private const val MQTT_311 = 4
        private const val CLEAN = 2
        private const val SEVEN = 0x7f
        private const val MORE = 0x80
        val PING = byteArrayOf(PING_HEAD.toByte(), 0)

        fun connect(client: String, keepAliveSec: Int) =
            packet(CONNECT_HEAD, text("MQTT"), byteArrayOf(MQTT_311.toByte(), CLEAN.toByte(), (keepAliveSec shr TYPE_BITS).toByte(), keepAliveSec.toByte()), text(client))

        /** At most once: a playlist sent again by the phone would come as a new message anyway. */
        fun subscribe(topic: String) = packet(SUBSCRIBE_HEAD, byteArrayOf(0, 1), text(topic), byteArrayOf(0))

        /** Not kept by the broker (no retain flag). */
        fun publish(topic: String, message: String) = packet(PUBLISH_HEAD, text(topic), message.toByteArray())

        private fun text(value: String) = value.toByteArray().let { byteArrayOf((it.size shr TYPE_BITS).toByte(), it.size.toByte()) + it }

        private fun packet(head: Int, vararg parts: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(head)
            var length = parts.sumOf { it.size }
            do {
                val seven = length and SEVEN
                length = length ushr SEVEN_BITS
                out.write(if (length > 0) seven or MORE else seven)
            } while (length > 0)
            parts.forEach { out.write(it, 0, it.size) }
            return out.toByteArray()
        }

        private const val SEVEN_BITS = 7
    }
}

/** Cuts what comes into packets: a message of the socket may hold several of them, or a part of one. */
internal class MqttReader {
    private var left = ByteArray(0)

    /** The whole packets so far, or null when it is no MQTT or a packet is larger than any playlist's address. */
    fun take(bytes: ByteArray): List<MqttPacket>? {
        left += bytes
        val out = mutableListOf<MqttPacket>()
        var at = 0
        while (at < left.size) {
            var length = 0
            var n = 1
            while (true) {
                if (n > LENGTH_BYTES) return null
                val b = left.getOrNull(at + n)?.toInt() ?: return out.also { left = left.copyOfRange(at, left.size) }
                length = length or ((b and SEVEN) shl (SEVEN_BITS * (n - 1)))
                n++
                if (b and MORE == 0) break
            }
            if (length > MOST) return null
            val from = at + n
            if (from + length > left.size) break
            out += MqttPacket(left[at].toInt() and BYTE, left.copyOfRange(from, from + length))
            at = from + length
        }
        left = left.copyOfRange(at, left.size)
        return out
    }

    private companion object {
        const val MOST = 64 * 1024
        const val LENGTH_BYTES = 4
        const val SEVEN_BITS = 7
        const val SEVEN = 0x7f
        const val MORE = 0x80
        const val BYTE = 0xff
    }
}
