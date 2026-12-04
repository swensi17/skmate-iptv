package tv.own.owntv.core.metadata

import android.content.Context
import org.json.JSONObject
import tv.own.owntv.core.content.CinemaAnswer
import tv.own.owntv.core.settings.SettingsRepository

/**
 * TMDB's word on the titles of cinema channels ([tv.own.owntv.core.content.Cinema]): is "Друзья" a series, what
 * is its poster. One search per title, no details call. Every answer, a miss too, is kept on the box for a month,
 * so a title is asked once, not at every start; a failed call (offline, the allowance spent) keeps nothing.
 */
class CinemaLookup(
    context: Context,
    private val provider: MetadataProvider,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)

    /** The answers kept from before, by [tv.own.owntv.core.content.Cinema.answerKey]; those older than a month left out. */
    fun load(): MutableMap<String, CinemaAnswer> {
        val out = HashMap<String, CinemaAnswer>()
        val raw = runCatching { JSONObject(prefs.getString(KEY, null) ?: return out) }.getOrNull() ?: return out
        val t = now()
        for (k in raw.keys()) {
            val o = raw.optJSONObject(k) ?: continue
            val at = o.optLong("at", 0L)
            if (t - at >= KEEP_MS) continue
            out[k] = CinemaAnswer(
                at = at,
                series = o.optBoolean("tv", false),
                poster = o.optString("poster").takeIf { it.isNotBlank() },
                year = o.optInt("year", 0).takeIf { it > 0 },
                plot = o.optString("plot").takeIf { it.isNotBlank() },
                name = o.optString("name").takeIf { it.isNotBlank() },
                animation = o.optBoolean("anim", false),
            )
        }
        return out
    }

    /** Keeps the newest [MAX_KEPT] answers. */
    fun save(answers: Map<String, CinemaAnswer>) {
        val obj = JSONObject()
        answers.entries.sortedByDescending { it.value.at }.take(MAX_KEPT).forEach { (k, a) ->
            obj.put(
                k,
                JSONObject().put("at", a.at).put("tv", a.series).put("anim", a.animation).apply {
                    a.poster?.let { put("poster", it) }
                    a.year?.let { put("year", it) }
                    a.plot?.let { put("plot", it) }
                    a.name?.let { put("name", it) }
                },
            )
        }
        prefs.edit().putString(KEY, obj.toString()).apply()
    }

    /**
     * Asks TMDB about [title]: a film when it has a [year] ("Блиндаж (2024)"), else a series. Null when it could
     * not be asked (metadata off, offline, the allowance spent): asked again later. A miss is an answer without
     * a poster.
     */
    suspend fun ask(title: String, year: Int?): CinemaAnswer? {
        if (!settings.metadataConfig().enabled) return null
        val series = year == null
        val results = (if (series) provider.searchTv(title) else provider.searchMovie(title, year)) ?: return null
        val q = fold(title)
        val oneWord = title.trim().none { it.isWhitespace() }
        val best = results
            .filter { !it.posterPath.isNullOrBlank() }
            .filter { TitleMatchScorer.score(q, null, fold(it.title), it.originalTitle?.let(::fold), it.year) >= EXACT_SCORE }
            // One word is easily some other show's name: only a known one is taken.
            .filter { !(oneWord && series && it.popularity < ONE_WORD_POPULARITY) }
            .maxByOrNull { it.popularity }
        return CinemaAnswer(
            at = now(),
            series = series,
            poster = best?.posterPath,
            year = best?.year,
            plot = best?.overview?.takeIf { it.isNotBlank() },
            name = best?.title,
            animation = best?.animation == true,
        )
    }

    companion object {
        private const val STORE = "cinema_shows"
        private const val KEY = "answers"

        /** A month: a show's poster does not change, and a miss is asked again only after that. */
        const val KEEP_MS = 30L * 86_400_000L
        private const val MAX_KEPT = 3000
        private const val EXACT_SCORE = 0.99
        private const val ONE_WORD_POPULARITY = 4.0

        /** Where a card's poster comes from: TMDB's path is put after it. */
        const val IMAGE_BASE = "${TmdbProvider.IMAGE_BASE}/w342"

        /** Spellings that differ only on paper: ё as е, and Latin look-alikes in a Cyrillic title as Cyrillic. */
        private val LOOK_ALIKES = mapOf('a' to 'а', 'e' to 'е', 'o' to 'о', 'p' to 'р', 'c' to 'с', 'x' to 'х', 'y' to 'у')

        private fun fold(text: String): String {
            val lower = text.lowercase().replace('ё', 'е')
            val cyrillic = lower.any { it in 'а'..'я' }
            return if (cyrillic) lower.map { LOOK_ALIKES[it] ?: it }.joinToString("") else lower
        }
    }
}
