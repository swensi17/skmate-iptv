package tv.own.owntv.core.companion

import android.content.Context
import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import tv.own.owntv.core.R
import tv.own.owntv.core.i18n.AppLocale
import tv.own.owntv.core.i18n.LocaleStore

/**
 * The listener behind the sync between two devices with this app ([tv.own.owntv.core.sync.local.LocalSyncClient] talks
 * to it). The windows with a QR for a phone have a server of their own, [LanServer].
 *
 * Every request must carry the 6-digit PIN shown on the screen (`X-Companion-Pin`, or `?pin=` from older versions) or a
 * secret issued to a device that once presented it, else it receives 401. Everything happens off the main thread.
 */
class CompanionHttpServer(
    private val context: Context,
    private val localeStore: LocaleStore,
) {

    /**
     * The server's **own** slice of the IO pool. Every accepted socket used to be handled on the
     * shared `Dispatchers.IO`, where each one holds a thread for up to its `soTimeout` (10 s, or 30 s
     * for uploads) — so a connection flood, or just a browser pre-connecting aggressively, could park
     * the whole pool and stall the app's own syncs, downloads and image loading. A limited view caps
     * the blast radius at [MAX_PARALLELISM] threads. It's a view of `Dispatchers.IO`, not a pool of
     * its own, so there is nothing extra to release in [close].
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(MAX_PARALLELISM)

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val running = AtomicBoolean(false)

    /** In-flight connections. Beyond the cap a socket is closed at once rather than queued. */
    private val inFlight = java.util.concurrent.Semaphore(MAX_IN_FLIGHT)

    /**
     * Consecutive wrong PINs this session. A 6-digit PIN is a million possibilities, which a
     * script on a LAN exhausts in minutes; the constant-time compare stops timing leakage but says
     * nothing about volume. Reset by any correct PIN.
     */
    private val failedPins = java.util.concurrent.atomic.AtomicInteger(0)

    /** Fired when [MAX_PIN_ATTEMPTS] is reached and the server shuts itself down. */
    @Volatile private var onLocked: () -> Unit = {}

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var pin: String = ""

    /** Receives an uploaded backup. */
    @Volatile private var onBackup: (String) -> Unit = {}

    /** The backup file served at `/backup.own`. */
    @Volatile private var downloadFile: File? = null

    /**
     * [syncInfo] answers `/sync/hello`, [onPair]
     * mints and stores a secret for a device that just typed the right PIN, and [pairedSecrets] are
     * the secrets already issued — any one of them is accepted in place of the PIN, which is what
     * makes the second sync one tap instead of a fresh six digits.
     */
    @Volatile private var syncInfo: () -> String = { "{}" }
    @Volatile private var onPair: (name: String, address: String, deviceId: String) -> String? = { _, _, _ -> null }
    @Volatile private var pairedSecrets: () -> Set<String> = { emptySet() }

    /**
     * Bind [port] and start accepting; [pin] gates every endpoint, [onBackup] receives an uploaded backup, [downloadFile]
     * is this device's own. Returns the LAN URLs to show. Throws on bind failure (the caller maps that to
     * [CompanionServerState.Failed]).
     */
    fun start(
        port: Int,
        pin: String,
        downloadFile: File?,
        syncInfo: () -> String,
        onPair: (name: String, address: String, deviceId: String) -> String?,
        pairedSecrets: () -> Set<String>,
        onBackup: (String) -> Unit,
        onLocked: () -> Unit,
    ): List<String> {
        stop()
        this.pin = pin
        this.onLocked = onLocked
        failedPins.set(0)
        this.onBackup = onBackup
        this.downloadFile = downloadFile
        this.syncInfo = syncInfo
        this.onPair = onPair
        this.pairedSecrets = pairedSecrets
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(port))
        serverSocket = socket
        running.set(true)
        scope.launch { acceptLoop(socket) }
        return CompanionLink.lanUrls(port)
    }

    fun stop() {
        running.set(false)
        pin = ""
        onBackup = {}
        onLocked = {}
        downloadFile = null
        syncInfo = { "{}" }
        onPair = { _, _, _ -> null }
        pairedSecrets = { emptySet() }
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    /** Permanent teardown — cancels the I/O scope. Call when the owning singleton is disposed. */
    fun close() {
        stop()
        scope.cancel()
    }

    private suspend fun acceptLoop(socket: ServerSocket) {
        try {
            while (running.get() && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    // A restart (New PIN, the page shown again) closes this socket on purpose and has
                    // already bound the next one: only the live socket's failure is worth a warning.
                    if (running.get() && socket === serverSocket) Log.w(TAG, "Companion accept failed", e)
                    break
                }
                // Shed rather than queue. A queued connection still holds a socket and would be
                // served long after the client gave up; closing it immediately keeps the cap honest.
                if (!inFlight.tryAcquire()) {
                    Log.w(TAG, "Companion connection refused — $MAX_IN_FLIGHT already in flight")
                    runCatching { client.close() }
                    continue
                }
                scope.launch {
                    try {
                        handleClient(client)
                    } catch (e: IOException) {
                        // A cut-off upload or a read timeout. The socket closes unanswered, so the phone
                        // page reports it could not reach the TV and offers to send again.
                        Log.w(TAG, "Companion request dropped: ${e.javaClass.simpleName}")
                    } finally {
                        inFlight.release()
                    }
                }
            }
        } finally {
            // Only when this loop's socket is still the server's: after a restart the old loop ends here
            // too, and stopping then tore down the new server — the phone page could never connect.
            if (socket === serverSocket) stop()
        }
    }

    private suspend fun handleClient(client: Socket) {
        client.use { socket ->
            // A backup can be several MB over Wi-Fi.
            socket.soTimeout = READ_TIMEOUT_MS
            val input = BufferedInputStream(socket.getInputStream())
            // Resolve one locale context for the whole request. This keeps every error and page in a
            // single effective locale even if the user changes the app language while a request is
            // being parsed, and avoids rebuilding a ContextWrapper for each field/error branch.
            val pageContext = localizedContext()
            fun localized(id: Int): String = pageContext.getString(id)
            val requestLine = readLine(input) ?: return sendText(socket, 400, localized(R.string.companion_error_bad_request))
            val parts = requestLine.split(' ')
            if (parts.size < 3) return sendText(socket, 400, localized(R.string.companion_error_bad_request))

            val method = parts[0].uppercase()
            val rawPath = parts[1]
            val path = rawPath.substringBefore('?')
            val query = rawPath.substringAfter('?', "")
            val queryPin = CompanionHttpProtocol.parseQuery(query)["pin"].orEmpty()

            val headers = LinkedHashMap<String, String>()
            var headerLines = 0
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                // Read before any PIN check: a sender that never stops must not fill the heap.
                if (++headerLines > MAX_HEADER_LINES) return sendText(socket, 431, localized(R.string.companion_error_bad_request))
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }

            // Nothing for a browser here, but the address is on the screen, so someone will type it in.
            if (method == "GET" && (path == "/" || path == "/index.html")) {
                return sendBytes(socket, 200, "text/html; charset=utf-8", LanPage.localSync(pageContext).toByteArray())
            }

            // Who is this? Answered to a device holding the PIN or an already-issued pairing secret,
            // so a phone can show "Living Room TV" before anyone commits to anything.
            if (method == "GET" && path == "/sync/hello") {
                if (!requireSyncAuth(queryPin.ifBlank { headers["x-companion-pin"].orEmpty() })) {
                    return sendText(socket, 401, localized(R.string.companion_error_unauthorized))
                }
                return sendJson(socket, 200, syncInfo())
            }

            // Pairing. The PIN and only the PIN: a secret cannot mint another secret, so one leaked
            // pairing can never widen itself into a second device the user never approved.
            if (method == "POST" && path == "/sync/pair") {
                if (!requirePin(queryPin.ifBlank { headers["x-companion-pin"].orEmpty() })) {
                    return sendText(socket, 401, localized(R.string.companion_error_unauthorized))
                }
                val body = CompanionHttpProtocol.readBody(input, headers, CompanionHttpProtocol.maxBodyBytes(path))
                    ?: return sendText(socket, 413, localized(R.string.companion_error_body_too_large))
                val fields = CompanionHttpProtocol.parseQuery(body)
                val name = fields["name"].orEmpty().take(64)
                // Who the caller is, so re-pairing updates its row instead of adding a second one.
                // Blank from a build older than this one — the caller then gets a random id as before.
                val deviceId = fields["id"].orEmpty().take(64)
                // The address is the socket's, not something the caller claims: a host has to be
                // able to reach back later, and a device that lies about where it is would only be
                // making itself unreachable.
                val remoteAddress = socket.inetAddress?.hostAddress.orEmpty()
                val secret = onPair(name, remoteAddress, deviceId)
                    ?: return sendText(socket, 500, localized(R.string.companion_error_pair_failed))
                return sendJson(socket, 200, org.json.JSONObject().put("secret", secret).toString())
            }

            // Backup download — PIN required, streams the exported container.
            // `/backup.json` stays routed here: the old path costs nothing to keep and a remote browser that
            // bookmarked it still works. What it serves is whatever export produced — a `.own` file.
            if (method == "GET" && (path == "/backup.own" || path == "/backup.json")) {
                val headerPin = headers["x-companion-pin"].orEmpty()
                if (!requireSyncAuth(queryPin.ifBlank { headerPin })) return sendText(socket, 401, localized(R.string.companion_error_unauthorized))
                val file = downloadFile
                val bytes = file?.takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
                    ?: return sendText(socket, 404, localized(R.string.companion_error_no_backup))
                return sendDownload(socket, bytes, file.name)
            }

            // Backup upload — PIN required, the body is the backup file.
            if (method == "POST" && path == "/backup") {
                val headerPin = headers["x-companion-pin"].orEmpty()
                if (!requireSyncAuth(queryPin.ifBlank { headerPin })) return sendText(socket, 401, localized(R.string.companion_error_unauthorized))
                val body = CompanionHttpProtocol.readBody(input, headers, CompanionHttpProtocol.maxBodyBytes(path))
                    ?: return sendText(socket, 413, localized(R.string.companion_error_backup_too_large))
                if (body.isBlank()) return sendText(socket, 400, localized(R.string.companion_error_empty_backup))
                onBackup(body)
                return sendText(socket, 200, "")
            }

            sendText(socket, 404, localized(R.string.companion_error_not_found))
        }
    }

    private fun pinOk(candidate: String): Boolean = pin.isNotBlank() && CompanionHttpProtocol.pinEquals(candidate, pin)

    /**
     * PIN check for the direct POST endpoints, with the wrong-PIN counting applied. Returns true
     * when the caller may proceed.
     */
    private suspend fun requirePin(candidate: String): Boolean {
        if (pinOk(candidate)) {
            pinAccepted()
            return true
        }
        pinRejected()
        return false
    }

    /**
     * [requirePin], widened for local sync: a paired device's stored secret is accepted in place of
     * the six digits, so only the FIRST sync between two devices asks the user for anything.
     *
     * The secret is 256 random bits against the PIN's million, and it is only ever issued to a caller
     * that already typed the PIN — so this widens who may connect, never how easily.
     */
    private suspend fun requireSyncAuth(candidate: String): Boolean {
        if (candidate.isNotBlank() &&
            pairedSecrets().any { CompanionHttpProtocol.pinEquals(candidate, it) }
        ) {
            pinAccepted()
            return true
        }
        return requirePin(candidate)
    }

    /** A correct PIN clears the strike count — the limit is on *consecutive* failures. */
    private fun pinAccepted() {
        failedPins.set(0)
    }

    /**
     * Records a wrong PIN. Returns true once the session is locked out.
     *
     * The delay is **fixed**, not proportional to the attempt number: a variable delay would leak a
     * timing signal, which is exactly what `pinEquals` exists to avoid. On the cap the server stops
     * itself — reopening the screen on the TV mints a fresh PIN, so a lockout costs an attacker a
     * complete restart and the legitimate user one button press.
     */
    private suspend fun pinRejected(): Boolean {
        val attempts = failedPins.incrementAndGet()
        kotlinx.coroutines.delay(FAILED_PIN_DELAY_MS)
        if (attempts < MAX_PIN_ATTEMPTS) return false
        Log.w(TAG, "Companion link locked after $attempts incorrect PIN attempts")
        onLocked()
        stop()
        return true
    }

    private fun sendJson(socket: Socket, code: Int, body: String) =
        sendBytes(socket, code, "application/json; charset=utf-8", body.toByteArray(StandardCharsets.UTF_8))

    private fun sendText(socket: Socket, code: Int, body: String) =
        sendBytes(socket, code, "text/plain; charset=utf-8", body.toByteArray(StandardCharsets.UTF_8))

    /** Streams [bytes] as a file download so the browser saves it rather than rendering it. */
    private fun sendDownload(socket: Socket, bytes: ByteArray, filename: String) {
        runCatching {
            socket.getOutputStream().use { out ->
                val header = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/json; charset=utf-8\r\n")
                    append("Content-Disposition: attachment; filename=\"").append(filename).append("\"\r\n")
                    append("Content-Length: ").append(bytes.size).append("\r\n")
                    append("Cache-Control: no-store\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(StandardCharsets.UTF_8))
                out.write(bytes)
                out.flush()
            }
        }
    }

    private fun sendBytes(socket: Socket, code: Int, contentType: String, bytes: ByteArray) {
        val status = when (code) {
            200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 404 -> "Not Found"
            413 -> "Payload Too Large"; else -> "OK"
        }
        runCatching {
            socket.getOutputStream().use { out ->
                val header = buildString {
                    append("HTTP/1.1 ").append(code).append(' ').append(status).append("\r\n")
                    append("Content-Type: ").append(contentType).append("\r\n")
                    append("Content-Length: ").append(bytes.size).append("\r\n")
                    append("Cache-Control: no-store\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(StandardCharsets.UTF_8))
                out.write(bytes)
                out.flush()
            }
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val next = input.read()
            if (next == -1) {
                if (buffer.size() == 0) return null
                break
            }
            if (next == '\n'.code) break
            if (next != '\r'.code) buffer.write(next)
            // A line that never ends is not a request: give up rather than grow without limit.
            if (buffer.size() > MAX_LINE_BYTES) return null
        }
        return buffer.toString(StandardCharsets.UTF_8.name())
    }

    /**
     * Companion pages are a named final renderer. Wrap at request/render time rather than retaining
     * the Application's startup resources: a language change must affect the next remote page without
     * restarting the server. Context and LocaleStore are mandatory production dependencies, so an
     * instance cannot start listening and fail only when its first page is rendered.
     */
    private fun localizedContext(): Context = AppLocale.wrap(context, localeStore.readBlocking())

    companion object {
        private const val TAG = "CompanionServer"

        /** The longest request or header line read; a browser's are well under 1 KB. */
        private const val MAX_LINE_BYTES = 8 * 1024

        /** The most header lines read before a request is refused. */
        private const val MAX_HEADER_LINES = 64

        internal const val UPLOAD_BODY_LIMIT = CompanionHttpProtocol.UPLOAD_BODY_LIMIT
        private const val READ_TIMEOUT_MS = 30_000

        /** Consecutive wrong PINs before the link closes itself. */
        internal const val MAX_PIN_ATTEMPTS = 10

        /** Fixed pause before answering a wrong PIN — fixed so it carries no timing signal. */
        internal const val FAILED_PIN_DELAY_MS = 500L


        /** Threads the companion server may take from the shared IO pool. */
        private const val MAX_PARALLELISM = 6

        /** Connections served at once; further ones are closed immediately rather than queued. */
        private const val MAX_IN_FLIGHT = 16

    }
}
