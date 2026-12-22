package tv.own.owntv.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Wakes a channel before it is opened. Some providers start a channel's stream only when somebody asks for it: the
 * first request for its playlist waited 4 s on average and up to 9.6 s (1003 channels of one source, December 2026),
 * the next one 0.24 s. So the playlist of the channel the cursor rests on, or of the next one for CH+, is asked for
 * ahead: one small text, never a segment.
 *
 * A provider must not notice it: one request at a time, a pause between them, no channel twice in a row. An account
 * that counts connections (Xtream, a portal) is never asked, nor a server that refused once, nor one that answers at
 * once anyway. The same rules as the web app's `warm.ts`. Call it from one thread.
 */
class ChannelWarmer(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    /** Asks for the address and gives the HTTP status, or null when nothing answered. Off the main thread by itself. */
    private val ask: suspend (Target) -> Int?,
) {
    data class Target(val url: String, val userAgent: String?, val headers: Map<String, String>)

    private class Server(var fast: Int = 0, var quietUntil: Long = 0L)

    private var waiting: Job? = null
    private var running: Pair<String, Job>? = null
    private var lastAt: Long? = null
    private val warmed = LinkedHashMap<String, Long>()
    private val servers = HashMap<String, Server>()

    /** Wakes [target] in [afterMs], unless another channel is named or [cancel] is called first. */
    fun soon(target: Target, afterMs: Long) {
        waiting?.cancel()
        if (!canWarm(target.url) || !wants(target.url)) return
        val gap = lastAt?.let { it + GAP_MS - now() } ?: 0L
        waiting = scope.launch {
            delay(maxOf(afterMs, gap))
            go(target)
        }
    }

    /** The wait is over with nothing asked. [keep]: the channel being opened, whose request may go on. */
    fun cancel(keep: String? = null) {
        waiting?.cancel()
        val (url, job) = running ?: return
        if (url != keep) { job.cancel(); running = null }
    }

    private fun wants(url: String): Boolean {
        if (running?.takeIf { it.second.isActive }?.first == url) return false
        if (warmed[url]?.let { now() - it < FRESH_MS } == true) return false
        return (servers[hostOf(url)]?.quietUntil ?: 0L) <= now()
    }

    private fun go(target: Target) {
        if (!wants(target.url)) return
        running?.second?.cancel()
        val from = now()
        lastAt = from
        running = target.url to scope.launch {
            val status = withTimeoutOrNull(TIMEOUT_MS) { ask(target) } ?: return@launch
            learn(target.url, status, now() - from)
        }
    }

    private fun learn(url: String, status: Int, tookMs: Long) {
        warmed.remove(url)
        warmed[url] = now()
        if (warmed.size > MAX_WARMED) warmed.remove(warmed.keys.first())
        val server = servers.getOrPut(hostOf(url)) { Server() }
        if (status in REFUSED) { server.quietUntil = now() + REFUSED_MS; return }
        server.fast = if (tookMs < FAST_MS) server.fast + 1 else 0
        if (server.fast >= FAST_RUN) { server.fast = 0; server.quietUntil = now() + FAST_REST_MS }
    }

    companion object {
        /** The cursor has to rest this long on a channel. */
        const val REST_MS = 350L
        /** The channel on screen plays this long before the next one is woken. */
        const val NEXT_MS = 2_500L
        /** Between the starts of two requests. */
        const val GAP_MS = 1_000L
        /** A channel woken this recently is still awake. */
        const val FRESH_MS = 30_000L
        /** An answer quicker than this needs no waking; [FAST_RUN] in a row say it of the server, for [FAST_REST_MS]. */
        const val FAST_MS = 600L
        const val FAST_RUN = 5
        const val FAST_REST_MS = 10 * 60_000L
        /** A server that refused is left alone this long. */
        const val REFUSED_MS = 30 * 60_000L
        private const val TIMEOUT_MS = 12_000L
        private const val MAX_WARMED = 60
        private val REFUSED = setOf(401, 403, 429, 458, 503)

        private val ADDRESS = Regex("^https?://([^/?#]+)(/[^?#]*)(\\?[^#]*)?", RegexOption.IGNORE_CASE)
        private val XTREAM_KIND = Regex("^/(live|movie|series|timeshift)/", RegexOption.IGNORE_CASE)
        private val XTREAM_SHORT = Regex("^/[^/]+/[^/]+/\\d+\\.m3u8$", RegexOption.IGNORE_CASE)
        private val LOGIN = Regex("[?&](username|password|mac)=", RegexOption.IGNORE_CASE)

        private fun hostOf(url: String): String = ADDRESS.find(url)?.groupValues?.get(1)?.lowercase().orEmpty()

        /** A playlist (`.m3u8`) with no login in its address. */
        fun canWarm(url: String): Boolean {
            val (host, path, query) = ADDRESS.find(url)?.destructured ?: return false
            return '@' !in host && path.endsWith(".m3u8", ignoreCase = true) &&
                !XTREAM_KIND.containsMatchIn(path) && !XTREAM_SHORT.matches(path) && !LOGIN.containsMatchIn(query)
        }
    }
}

private const val PLAYLIST_BYTES = 64 * 1024L

/** One request for a channel's playlist, read and closed; cancelling the caller drops it. */
internal suspend fun askPlaylist(client: OkHttpClient, target: ChannelWarmer.Target, defaultAgent: String): Int? =
    withContext(Dispatchers.IO) {
        val request = runCatching {
            Request.Builder().url(target.url).apply {
                target.headers.forEach { (k, v) -> header(k, v) }
                header("User-Agent", target.userAgent?.takeIf { it.isNotBlank() } ?: defaultAgent)
            }.build()
        }.getOrNull() ?: return@withContext null
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resume(null) }
                override fun onResponse(call: Call, response: Response) {
                    val code = response.use {
                        runCatching { it.body.source().request(PLAYLIST_BYTES) }
                        it.code
                    }
                    if (cont.isActive) cont.resume(code)
                }
            })
        }
    }
