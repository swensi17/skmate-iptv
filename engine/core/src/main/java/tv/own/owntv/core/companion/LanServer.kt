package tv.own.owntv.core.companion

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Semaphore

/** What one window with a QR is open for. */
internal class LanWindow(
    /** The whole page: nothing in it comes from anywhere else. */
    val page: () -> String,
    /** Takes what the phone sent: null when it is taken, else what is wrong with it, for the page to say. */
    val receive: ((LanMail) -> String?)? = null,
    /** A page that sends a file may send much more than a form. */
    val takesFiles: Boolean = false,
    /** The file the page takes away, and its name. */
    val give: (() -> Pair<String, ByteArray>?)? = null,
    /** Too many wrong PINs: from now on only the key of the QR opens the page. */
    val onPinLocked: () -> Unit = {},
)

/**
 * The TV's own page for a phone in the same network, up while its window is on the screen: no internet and no server of
 * ours. The protocol is shared with LG and Samsung.
 *
 * It listens on the home address alone and answers only to it: another `Host` (a name that leads here) and another
 * site's `Origin` are refused. The key is in the QR after the `#`, so it is in no request and no log; the phone names it
 * in a header ([LanSeal.id]) and closes what it sends with it. One window takes one parcel, so what was overheard cannot
 * be sent again. An address typed by hand gets a key of its own for the six digits, five tries in all.
 */
internal class LanServer(private val lifeMs: Long = LIFE_MS) {
    class Opened(val host: String, val port: Int, val key: String, val pin: String) {
        val address: String get() = "http://$host:$port/"
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(THREADS))

    @Volatile private var now: Session? = null

    /** Opens [window] on [host]: on [port], on one of the next two when it is taken, or on any free one. */
    @Throws(IOException::class)
    fun open(host: String, port: Int, window: LanWindow): Opened {
        close()
        val session = Session(host, listen(host, port), window)
        now = session
        scope.launch { session.accept() }
        return session.opened
    }

    fun close() {
        now?.close()
        now = null
    }

    private fun listen(host: String, port: Int): ServerSocket {
        val address = InetAddress.getByName(host)
        for (next in listOf(port, port + 1, port + 2, 0)) {
            val socket = ServerSocket()
            try {
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(address, next), WAITING)
                return socket
            } catch (e: IOException) {
                socket.close()
                if (next == 0) throw e
            }
        }
        throw BindException()
    }

    private inner class Session(host: String, private val socket: ServerSocket, private val window: LanWindow) {
        val opened = Opened(host, socket.localPort, LanSeal.newKey(), SecureRandom().nextInt(PINS).toString().padStart(PIN_LENGTH, '0'))
        private val own = "$host:${socket.localPort}"
        private val id = LanSeal.id(opened.key)
        private val pinKey = LanSeal.newKey()
        private val pinId = LanSeal.id(pinKey)
        private val until = System.nanoTime() + lifeMs * NANOS
        private val served = Semaphore(AT_ONCE)

        // All under the session's lock.
        private var wrongPins = 0
        private var pinGiven = false
        private var spent = false

        @Volatile private var closed = false
        private val over: Boolean get() = closed || System.nanoTime() - until > 0

        fun close() {
            closed = true
            runCatching { socket.close() }
        }

        fun accept() {
            while (!over) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    if (!closed) Log.w(TAG, "The phone's page stopped listening", e)
                    break
                }
                if (!served.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                scope.launch {
                    try {
                        client.use(::serve)
                    } catch (e: IOException) {
                        Log.w(TAG, "The phone went away: ${e.javaClass.simpleName}")
                    } finally {
                        served.release()
                    }
                }
            }
            close()
        }

        private fun serve(client: Socket) {
            client.soTimeout = READ_MS
            val input = BufferedInputStream(client.getInputStream())
            val request = LanHttp.read(input) ?: return LanHttp.answer(client, input, LanReply(BAD))
            LanHttp.answer(client, input, reply(client, request, input))
        }

        private fun reply(client: Socket, request: LanRequest, input: BufferedInputStream): LanReply {
            val origin = request.headers["origin"]
            val near = client.inetAddress?.let { it.isSiteLocalAddress || it.isLoopbackAddress } == true
            return when {
                over -> LanReply(GONE)
                !near || request.headers["host"] != own || (origin != null && origin != "http://$own") -> LanReply(REFUSED)
                request.method == "GET" && request.path == "/" -> LanReply(OK, window.page().toByteArray(), LanReply.HTML)
                request.method == "GET" && request.path == "/ping" -> LanReply.json(OK, JSONObject().put("app", "skmate").put("v", 1))
                request.method == "POST" && request.path == "/pin" -> pin(request, input)
                request.method == "POST" && request.path == "/send" && window.receive != null -> send(request, input, window.receive)
                request.method == "POST" && request.path == "/take" && window.give != null -> take(request, window.give)
                else -> LanReply(NOT_FOUND)
            }
        }

        /** The key the phone named, or null. Asked before a byte of the body is read. */
        private fun keyOf(request: LanRequest): String? {
            val named = request.headers["x-skmate-key"].orEmpty()
            return when {
                CompanionHttpProtocol.pinEquals(named, id) -> opened.key
                synchronized(this) { pinGiven } && CompanionHttpProtocol.pinEquals(named, pinId) -> pinKey
                else -> null
            }
        }

        private fun pin(request: LanRequest, input: BufferedInputStream): LanReply {
            if (synchronized(this) { wrongPins >= PIN_TRIES }) return LanReply(TOO_MANY)
            val body = LanHttp.body(request, input, PIN_BODY) ?: return LanReply(TOO_BIG)
            val typed = runCatching { JSONObject(String(body)).optString("pin") }.getOrDefault("")
            synchronized(this) {
                // Asked again under the lock: many tries at once are still five.
                if (wrongPins >= PIN_TRIES) return LanReply(TOO_MANY)
                if (CompanionHttpProtocol.pinEquals(typed, opened.pin)) {
                    pinGiven = true
                    return LanReply.json(OK, JSONObject().put("key", pinKey))
                }
                if (++wrongPins < PIN_TRIES) return LanReply(REFUSED)
            }
            window.onPinLocked()
            return LanReply(TOO_MANY)
        }

        private fun send(request: LanRequest, input: BufferedInputStream, receive: (LanMail) -> String?): LanReply {
            val key = keyOf(request) ?: return LanReply(REFUSED)
            if (synchronized(this) { spent }) return LanReply(GONE)
            val asFile = request.headers["content-type"]?.startsWith(LanReply.BYTES) == true
            if (asFile && !window.takesFiles) return LanReply(BAD)
            val body = LanHttp.body(request, input, if (asFile) FILE_BODY else FORM_BODY) ?: return LanReply(TOO_BIG)
            val mail = (if (asFile) LanSeal.openFile(key, LanSeal.SEND, body) else form(key, String(body))) ?: return LanReply(REFUSED)
            synchronized(this) {
                if (spent || over) return LanReply(GONE)
                val wrong = receive(mail)
                if (wrong != null) return LanReply.json(BAD, JSONObject().put("error", wrong))
                spent = true
            }
            return LanReply.json(OK, JSONObject().put("ok", true))
        }

        private fun form(key: String, body: String): LanMail? = try {
            LanSeal.unbox(key, LanSeal.SEND, body)?.let { LanMail(JSONObject(it)) }
        } catch (_: JSONException) {
            null
        }

        private fun take(request: LanRequest, give: () -> Pair<String, ByteArray>?): LanReply {
            val key = keyOf(request) ?: return LanReply(REFUSED)
            val (name, bytes) = give() ?: return LanReply(NOT_FOUND)
            return LanReply(OK, LanSeal.closeFile(key, LanSeal.TAKE, JSONObject().put("fileName", name), bytes), LanReply.BYTES)
        }
    }

    companion object {
        private const val TAG = "LanServer"

        /** How long a window's page lives when nobody closes it. */
        const val LIFE_MS = 600_000L
        const val PIN_TRIES = 5
        const val FORM_BODY = 64 * 1024

        /** A backup with its pictures, a playlist's file, a photo; and the few bytes around it. */
        const val FILE_BODY = 16 * 1024 * 1024 + 4 * 1024
        private const val PIN_BODY = 256
        private const val PINS = 1_000_000
        private const val PIN_LENGTH = 6
        private const val NANOS = 1_000_000L
        private const val READ_MS = 15_000
        private const val THREADS = 6
        private const val AT_ONCE = 16
        private const val WAITING = 16

        private const val OK = 200
        private const val BAD = 400
        private const val REFUSED = 403
        private const val NOT_FOUND = 404
        private const val GONE = 410
        private const val TOO_BIG = 413
        private const val TOO_MANY = 429
    }
}
