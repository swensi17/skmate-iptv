package tv.own.owntv.core.picks

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tv.own.owntv.core.metadata.MetadataProvider
import java.io.File

/**
 * Keeps [FilmCatalog] in a file for three days. It is some twenty questions to TMDB at once and none about a single
 * film; where TMDB does not answer, the first question tells, and it is not asked again for a while.
 */
class FilmCatalogStore(context: Context, private val provider: MetadataProvider) {
    private val folder = context.filesDir
    private val lock = Mutex()
    private val kept = HashMap<String, FilmCatalog>()
    private val askedAt = HashMap<String, Long>()

    /** What is on the box already, of whatever age. */
    suspend fun kept(series: Boolean, language: String): FilmCatalog? = withContext(Dispatchers.IO) {
        lock.withLock { read(key(series, language)) }
    }

    /** The catalogue of today; the old one when TMDB does not answer. */
    suspend fun fresh(series: Boolean, language: String): FilmCatalog? = withContext(Dispatchers.IO) {
        lock.withLock {
            val key = key(series, language)
            val had = read(key)
            val now = System.currentTimeMillis()
            val isFresh = had != null && now - had.at in 0 until KEEP_MS
            val isTried = now - (askedAt[key] ?: 0L) in 0 until AGAIN_MS
            if (isFresh || isTried) had else ask(series, key, now) ?: had
        }
    }

    private fun key(series: Boolean, language: String): String =
        (if (series) "tv" else "movie") + "_" + language.filter { it.isLetterOrDigit() }

    private fun file(key: String) = File(folder, "film_catalog_$key.json")

    private fun read(key: String): FilmCatalog? = kept[key]
        ?: runCatching { file(key).takeIf { it.exists() }?.readText()?.let(FilmCatalog::fromJson) }.getOrNull()
            ?.also { kept[key] = it }

    private suspend fun ask(series: Boolean, key: String, now: Long): FilmCatalog? {
        askedAt[key] = now
        val type = if (series) "tv" else "movie"
        // Closed here: twenty more questions would hang as well.
        val genres = provider.listing("genre/$type/list", emptyMap())?.let(FilmCatalog::genresOf) ?: return null
        val weekly = (1..WEEKLY).map { "trending/$type/week" to mapOf("page" to "$it") }
        val known = (1..PAGES).map {
            "discover/$type" to mapOf("sort_by" to "vote_count.desc", "include_adult" to "false", "page" to "$it")
        }
        val pages = (weekly + known).chunked(AT_ONCE).flatMap { part ->
            coroutineScope { part.map { (path, query) -> async { page(series, path, query) } }.awaitAll() }
        }
        val films = FilmCatalog.merge(pages.map { it.orEmpty() }, WEEKLY)
        if (films.isEmpty()) return null
        val made = FilmCatalog(now, genres, films)
        kept[key] = made
        // With a page missing it serves this run only, and is asked for again the next time.
        if (pages.none { it == null }) runCatching { file(key).writeText(made.toJson()) }
        return made
    }

    private suspend fun page(series: Boolean, path: String, query: Map<String, String>): List<KnownFilm>? = try {
        provider.listing(path, query)?.let { FilmCatalog.filmsOf(series, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: org.json.JSONException) {
        null
    }

    private companion object {
        const val DAY_MS = 86_400_000L
        const val KEEP_MS = 3 * DAY_MS
        const val AGAIN_MS = 10 * 60_000L
        const val WEEKLY = 3
        const val PAGES = 20
        const val AT_ONCE = 3
    }
}
