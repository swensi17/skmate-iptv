package tv.own.owntv.player

import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The channel the viewer is about to open, already coming in. Its last seconds wait in memory from a key picture on
 * ([StreamTail]); opened, the player gets them at once over a loopback address and the same connection goes on under
 * it. A server sends a live channel at the speed it is watched, so a player opening it afresh holds the first picture
 * still until its buffer has come in, a second or more; here it already has.
 *
 * It costs the playlist a second connection, so it is asked for only where the playlist is known to allow one more
 * ([allows]), and is let go when it was not opened within [HOLD_MS]. A server that refused it, or on which the picture
 * stalled meanwhile, is not asked again for the rest of the run ([blame]). Only MPEG-TS over HTTP: a playlist of
 * segments fills its buffer at once by itself. Call it from one thread.
 */
class ReadyChannel(
    private val scope: CoroutineScope,
    private val client: () -> OkHttpClient,
    private val defaultAgent: (String) -> String,
) {
    data class Target(val url: String, val userAgent: String?, val headers: Map<String, String>)

    private var waiting: Job? = null
    private var next: Stream? = null
    private var playing: Stream? = null
    private val quiet = java.util.Collections.synchronizedSet(HashSet<String>())

    /** A channel is coming in ahead of being opened. */
    internal val holding: Boolean get() = next != null

    /** Starts on [target] in [afterMs], in place of the channel held till now, if the one on screen plays [well] then. */
    fun soon(target: Target, keepMs: Long, afterMs: Long, well: () -> Boolean) {
        waiting?.cancel()
        if (!canHold(target.url) || hostOf(target.url) in quiet) { cancel(); return }
        val held = next?.target?.url == target.url && next?.tail?.usable == true
        waiting = scope.launch {
            // Asked for again, the one coming in stays, and its time starts anew: it is always let go in the end.
            if (!held) {
                delay(afterMs)
                next?.close()
                next = null
                if (!well()) return@launch
                next = Stream(target, keepMs).also { it.start() }
            }
            delay(HOLD_MS)
            cancel()
        }
    }

    /**
     * [url] is being opened: the address to play it from, or null to open it as usual. Whatever else was coming in is
     * let go, the channel left included.
     */
    fun take(url: String): String? {
        val stream = next?.takeIf { it.target.url == url && it.tail.startable }
        if (stream != null) next = null
        cancel()
        playing?.close()
        playing = stream
        return stream?.serve()
    }

    /** The channel held ready is not wanted; the one playing goes on. */
    fun cancel() {
        waiting?.cancel()
        next?.close()
        next = null
    }

    fun close() {
        cancel()
        playing?.close()
        playing = null
    }

    /** The picture of [url] stalled: with another channel coming in from its server, that one may be why. */
    fun blame(url: String) {
        val held = next ?: return
        if (hostOf(held.target.url) == hostOf(url)) quiet += hostOf(url)
        cancel()
    }

    private inner class Stream(val target: Target, keepMs: Long) {
        val tail = StreamTail(keepMs, MAX_BYTES)

        @Volatile private var call: Call? = null

        @Volatile private var door: ServerSocket? = null

        @Volatile private var closed = false

        fun start() {
            thread(name = "ready-channel", isDaemon = true) {
                runCatching { read() }
                if (!tail.usable && !closed) quiet += hostOf(target.url)
                tail.close()
            }
        }

        private fun read() {
            val request = Request.Builder().url(target.url).apply {
                target.headers.forEach { (k, v) -> header(k, v) }
                header("User-Agent", target.userAgent?.takeIf { it.isNotBlank() } ?: defaultAgent(target.url))
            }.build()
            val asked = client().newCall(request).also { call = it }
            if (closed) return
            asked.execute().use { response ->
                if (!response.isSuccessful) { quiet += hostOf(target.url); return }
                val input = response.body.byteStream()
                val buffer = ByteArray(READ_BYTES)
                while (!closed && tail.usable) {
                    val n = input.read(buffer)
                    if (n < 0) return
                    tail.feed(buffer, n)
                }
            }
        }

        /** One player, one request: a second one finds the door shut and the channel is opened as usual. */
        fun serve(): String? {
            val server = runCatching { ServerSocket(0, 1, InetAddress.getByAddress(LOOPBACK)) }.getOrNull()
            if (server == null) { close(); return null }
            tail.take()
            door = server
            val token = UUID.randomUUID().toString()
            server.soTimeout = OPEN_WAIT_MS
            thread(name = "ready-player", isDaemon = true) {
                runCatching {
                    server.accept().use { s ->
                        server.close()
                        s.tcpNoDelay = true
                        val asked = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val line = asked.readLine().orEmpty()
                        while (!asked.readLine().isNullOrEmpty()) Unit
                        if (token !in line) return@use
                        val out = s.getOutputStream()
                        out.write(ANSWER.toByteArray(Charsets.ISO_8859_1))
                        tail.copyTo(out)
                    }
                }
                close()
            }
            return "http://$HOST:${server.localPort}/$token.ts"
        }

        fun close() {
            closed = true
            tail.close()
            val asked = call
            val opened = door
            // Closing a connection may touch the network, which the interface thread must not.
            thread(name = "ready-close", isDaemon = true) { asked?.cancel(); runCatching { opened?.close() } }
        }
    }

    companion object {
        /** The channel on screen plays this long before the next one is asked for. */
        const val NEXT_MS = 2_000L

        /** The cursor rests on a channel this long before it is. */
        const val REST_MS = 600L

        /** Not opened by then: the viewer stays where they are, and the second stream only costs them. */
        const val HOLD_MS = 60_000L
        private const val MAX_BYTES = 16 * 1024 * 1024
        private const val READ_BYTES = 32 * 1024
        private const val OPEN_WAIT_MS = 10_000
        private const val HOST = "127.0.0.1"
        private val LOOPBACK = byteArrayOf(127, 0, 0, 1)
        private const val ANSWER = "HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n"

        private val NOT_ONE_STREAM = Regex("\\.(m3u8?|mpd|mp4|mkv)$", RegexOption.IGNORE_CASE)

        /** May one more stream be opened beside the channel on screen? [max]: what the playlist allows, 0 unknown;
         *  [others]: its recordings and Multiview tiles. An unknown limit may be one, and is taken for one. */
        fun allows(max: Int, others: Int): Boolean = max - others - 1 >= 1

        internal fun canHold(url: String): Boolean = url.startsWith("http", ignoreCase = true) && !url.startsWith("http://$HOST:") &&
            !NOT_ONE_STREAM.containsMatchIn(url.substringBefore('?').substringBefore('#'))

        private fun hostOf(url: String): String =
            url.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@').lowercase()
    }
}
