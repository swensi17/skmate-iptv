package tv.own.owntv.core.metadata

import android.content.Context
import androidx.core.content.edit
import tv.own.owntv.core.network.HttpClient
import java.io.IOException

/**
 * Which way to TMDB is asked first. The straight one, as long as it answers; once it failed while SkMate's server
 * answered, the server for a day ([keepMs]). Kept over a restart: where TMDB is closed, every start waited for it anew.
 */
class TmdbWay(
    private val now: () -> Long = System::currentTimeMillis,
    saved: () -> Long = { 0L },
    private val save: (Long) -> Unit = {},
    private val keepMs: Long = KEEP_MS,
) {
    private val kept by lazy(saved)

    @Volatile
    private var chosen: Long? = null

    /** A clock set back does not keep the server for years. */
    val serverFirst: Boolean
        get() {
            val until = chosen ?: kept
            return now() in (until - keepMs)..<until
        }

    /** An answer came: from the [server], or straight from TMDB. */
    fun came(server: Boolean) {
        if (server == serverFirst) return
        val until = if (server) now() + keepMs else 0L
        chosen = until
        save(until)
    }

    companion object {
        internal const val SERVER = "https://nutrokstore.xyz/skmate/tmdb/"
        internal const val SPARE = "https://skmate.uz/zal/"
        private const val HOUR_MS = 3_600_000L
        internal const val KEEP_MS = 24 * HOUR_MS

        /** The copy of the posters has one small size of each: after a moment without a network it is not kept long. */
        internal const val SPARE_MS = HOUR_MS
    }
}

/** The pictures and the search are closed apart from each other, so each remembers its own way. */
class TmdbWays(context: Context) {
    private val prefs = context.getSharedPreferences("tmdb_way", Context.MODE_PRIVATE)

    val pictures = way("pictures")
    val api = way("api")

    /** The copy of the posters on skmate.uz, and the one of the studios' marks: where SkMate's server is closed too. */
    val spare = way("spare", TmdbWay.SPARE_MS)
    val marks = way("marks")

    private fun way(name: String, keepMs: Long = TmdbWay.KEEP_MS) =
        TmdbWay(saved = { prefs.getLong(name, 0L) }, save = { until -> prefs.edit { putLong(name, until) } }, keepMs = keepMs)
}

/**
 * TMDB's own answers (search, details) where TMDB is closed: the same question goes to SkMate's server, which passes it
 * on. Only for the app's own key: a viewer's key and a viewer's server are never sent to anyone else.
 */
internal class TmdbApi(private val way: TmdbWay, private val get: suspend (String) -> String) {
    suspend fun text(url: String): String {
        val tail = url.removePrefix("${TmdbProvider.TMDB_DIRECT_BASE}/")
        val ways = listOf(false, true).let { if (way.serverFirst) it.reversed() else it }
        var failure = IOException("TMDB: no answer")
        for (server in ways) {
            val answer = try {
                get(if (server) TmdbWay.SERVER + tail else url)
            } catch (e: IOException) {
                // Any other status is TMDB's own word (a wrong key, nothing under this number, the limit).
                if (e is HttpClient.HttpStatusException && !closes(e.code)) throw e
                failure = e
                ""
            }
            // A closed country may be answered with a page.
            if (answer.trimStart().startsWith("{")) {
                way.came(server)
                return answer
            }
        }
        throw failure
    }

    private fun closes(code: Int) = code == HTTP_FORBIDDEN || code == HTTP_LEGAL || code >= HTTP_SERVER

    private companion object {
        const val HTTP_FORBIDDEN = 403
        const val HTTP_LEGAL = 451
        const val HTTP_SERVER = 500
    }
}
