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
 * Only a server seen to be slow is asked at all ([opened]): where channels open quickly there is nothing to gain, and
 * one that allows a single connection would cut the picture for it.
 *
 * A provider must not notice it: one request at a time, a pause between them, no channel twice in a row. An account
 * that counts connections (Xtream, a portal) is never asked, nor a server that refused once, nor one that answers at
 * once anyway. An account may allow one connection without saying so: where the picture broke right after a neighbour
 * was woken, that server is left alone for a day ([blame]). The same rules as the web app's `warm.ts`. Call it from one thread.
 */
class ChannelWarmer(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    /** The servers a picture broke on and until when (wall clock) they are left alone; kept between runs. */
    private val blamed: Marks = NoMarks(),
    /** The servers seen to open channels slowly, kept the same way. */
    private val slow: Marks = NoMarks(),
    /** Asks for the address and gives the HTTP status, or null when nothing answered. Off the main thread by itself. */
    private val ask: suspend (Target) -> Int?,
) {
    data class Target(val url: String, val userAgent: String?, val headers: Map<String, String>)

    /** What is remembered of servers: true while the mark holds. */
    interface Marks {
        fun has(host: String): Boolean
        fun add(host: String)
    }

    /** Kept for this run only. */
    private class NoMarks : Marks {
        private val hosts = HashSet<String>()
        override fun has(host: String) = host in hosts
        override fun add(host: String) { hosts += host }
    }

    private class Server(var fast: Int = 0, var quietUntil: Long = 0L)

    private var waiting: Job? = null
    private var running: Pair<String, Job>? = null
    private var lastAt: Long? = null
    private var lastUrl: String? = null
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

    /** [url] showed its first picture after [tookMs]: is its server one worth waking? */
    fun opened(url: String, tookMs: Long) {
        if (tookMs < SLOW_MS || !canWarm(url)) return
        val host = hostOf(url)
        if (!slow.has(host)) slow.add(host)
    }

    /** The picture of [playing] froze or broke: was it the channel woken a moment before? */
    fun blame(playing: String) {
        val woken = lastUrl ?: return
        val host = hostOf(playing)
        if (woken == playing || hostOf(woken) != host || now() - (lastAt ?: return) > BLAME_MS) return
        waiting?.cancel()
        servers.getOrPut(host) { Server() }.quietUntil = now() + BLAMED_MS
        blamed.add(host)
    }

    private fun wants(url: String): Boolean {
        if (running?.takeIf { it.second.isActive }?.first == url) return false
        if (warmed[url]?.let { now() - it < FRESH_MS } == true) return false
        val host = hostOf(url)
        return slow.has(host) && (servers[host]?.quietUntil ?: 0L) <= now() && !blamed.has(host)
    }

    private fun go(target: Target) {
        if (!wants(target.url)) return
        running?.second?.cancel()
        val from = now()
        lastAt = from
        lastUrl = target.url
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
        /** A picture broken this soon after another channel was woken: the server took the one for the other. */
        const val BLAME_MS = 8_000L
        const val BLAMED_MS = 24 * 3_600_000L
        /** A channel that took this long to show a picture: its server is slow, and is taken for such for [SLOW_FOR_MS]. */
        const val SLOW_MS = 2_500L
        const val SLOW_FOR_MS = 7 * 24 * 3_600_000L
        private const val TIMEOUT_MS = 12_000L
        private const val MAX_WARMED = 60
        private val REFUSED = setOf(401, 403, 429, 458, 503)

        private val ADDRESS = Regex("^https?://([^/?#]+)(/[^?#]*)(\\?[^#]*)?", RegexOption.IGNORE_CASE)
        private val XTREAM_KIND = Regex("^/(live|movie|series|timeshift)/", RegexOption.IGNORE_CASE)
        private val XTREAM_SHORT = Regex("^/[^/]+/[^/]+/\\d+\\.m3u8$", RegexOption.IGNORE_CASE)
        private val LOGIN = Regex("[?&](username|password|mac|token|key|auth|hash|sid|uid|user|u|t)=", RegexOption.IGNORE_CASE)
        /**
         * A part of an address that is the viewer's own key: long with digits in it, or in capitals. A provider counts
         * what is opened with one key: a channel only woken was one more viewing to it, and it stopped the picture.
         */
        private val KEY = Regex("(?=.*\\d)[\\w-]{8,}|[A-Z][A-Z0-9]{5,}|.{24,}")

        private fun hostOf(url: String): String = ADDRESS.find(url)?.groupValues?.get(1)?.lowercase().orEmpty()

        /** The provider can tell whose viewing [url] is: a login or a key stands in it. */
        fun isPersonal(url: String): Boolean {
            val (host, path, query) = ADDRESS.find(url)?.destructured ?: return true
            return '@' in host || XTREAM_KIND.containsMatchIn(path) || XTREAM_SHORT.matches(path) || LOGIN.containsMatchIn(query) ||
                path.split('/').dropLast(1).any(KEY::matches) || query.drop(1).split('&').any { KEY.matches(it.substringAfter('=')) }
        }

        /** A playlist (`.m3u8`) whose address is the same for everybody. */
        fun canWarm(url: String): Boolean =
            url.substringBefore('?').substringBefore('#').endsWith(".m3u8", ignoreCase = true) && !isPersonal(url)
    }
}

/** [ChannelWarmer.Marks] in the app's preferences file [name], each for [forMs]; read once, off the first frame's way. */
internal class SavedMarks(context: android.content.Context, name: String, private val forMs: Long) : ChannelWarmer.Marks {
    private val prefs by lazy { context.applicationContext.getSharedPreferences(name, android.content.Context.MODE_PRIVATE) }

    override fun has(host: String): Boolean =
        prefs.getLong(host, 0L).let { it > System.currentTimeMillis() && it - System.currentTimeMillis() <= forMs }

    override fun add(host: String) {
        prefs.edit().putLong(host, System.currentTimeMillis() + forMs).apply()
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
