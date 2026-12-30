package tv.own.owntv.core.picks

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * A film TMDB knows, as much of it as the rows need: [names] by [plainName], its genres, its mark, and [place]
 * among those watched this week.
 */
class KnownFilm(
    val names: List<String>,
    val year: Int?,
    val genres: List<Int>,
    val mark: Double,
    val poster: String?,
    val place: Int? = null,
)

/** TMDB's best known films (or series) and those watched this week, fetched whole once in a few days. */
class FilmCatalog(val at: Long, val genres: Map<Int, String>, val films: List<KnownFilm>) {

    private val byName: Map<String, List<KnownFilm>> by lazy {
        val out = HashMap<String, MutableList<KnownFilm>>(films.size * 2)
        for (film in films) for (name in film.names) out.getOrPut(name) { ArrayList(1) } += film
        out
    }

    /** The film meant by [title], as the playlist writes it: "Дюна Часть вторая", "Ёлки / Yolki". */
    fun find(title: String, year: Int?): KnownFilm? {
        for (half in halves(title)) {
            val same = byName[plainName(half)] ?: continue
            pick(same, year)?.let { return it }
        }
        return null
    }

    /** Without a year one name may be two films: only the sole one of the name is taken. */
    private fun pick(same: List<KnownFilm>, year: Int?): KnownFilm? {
        if (year == null) return same.singleOrNull()
        fun apart(film: KnownFilm) = film.year?.let { kotlin.math.abs(it - year) } ?: Int.MAX_VALUE
        return same.minByOrNull(::apart)?.takeIf { apart(it) <= 1 }
    }

    fun toJson(): String = JSONObject().put("at", at)
        .put("genres", JSONObject().also { o -> genres.forEach { (id, name) -> o.put(id.toString(), name) } })
        .put(
            "films",
            JSONArray().also { list ->
                for (f in films) list.put(
                    JSONObject().put("n", JSONArray(f.names)).put("g", JSONArray(f.genres)).put("m", f.mark)
                        .putOpt("y", f.year).putOpt("p", f.poster).putOpt("w", f.place),
                )
            },
        )
        .toString()

    companion object {
        fun fromJson(text: String): FilmCatalog? = runCatching {
            val root = JSONObject(text)
            val names = root.getJSONObject("genres")
            val films = root.getJSONArray("films")
            FilmCatalog(
                at = root.getLong("at"),
                genres = names.keys().asSequence().associate { it.toInt() to names.getString(it) },
                films = List(films.length()) { i ->
                    val o = films.getJSONObject(i)
                    KnownFilm(
                        names = o.getJSONArray("n").let { a -> List(a.length(), a::getString) },
                        year = if (o.has("y")) o.getInt("y") else null,
                        genres = o.getJSONArray("g").let { a -> List(a.length(), a::getInt) },
                        mark = o.getDouble("m"),
                        poster = if (o.has("p")) o.getString("p") else null,
                        place = if (o.has("w")) o.getInt("w") else null,
                    )
                },
            )
        }.getOrNull()

        /** One page of films as TMDB gives it. */
        fun filmsOf(series: Boolean, body: String): List<KnownFilm> = filmsIn(series, JSONObject(body).optJSONArray("results"))

        /** The films of any of TMDB's lists. */
        fun filmsIn(series: Boolean, list: JSONArray?): List<KnownFilm> {
            if (list == null) return emptyList()
            return (0 until list.length()).mapNotNull(list::optJSONObject)
                .filter { !it.optBoolean("adult") && it.optInt("id") > 0 }
                .map { filmOf(series, it) }
        }

        private fun filmOf(series: Boolean, o: JSONObject): KnownFilm {
            val titles = if (series) listOf("name", "original_name") else listOf("title", "original_title")
            val genres = o.optJSONArray("genre_ids")
            // A mark of a handful of viewers is none.
            val mark = if (o.optInt("vote_count") >= VOTES) o.optDouble("vote_average", 0.0) else 0.0
            return KnownFilm(
                names = titles.map { plainName(o.optString(it)) }.filter { it.isNotEmpty() }.distinct(),
                year = o.optString(if (series) "first_air_date" else "release_date").take(YEAR_DIGITS).toIntOrNull(),
                genres = if (genres == null) emptyList() else List(genres.length()) { genres.optInt(it) },
                mark = (mark * TENTHS).roundToInt() / TENTHS,
                poster = o.optString("poster_path").takeIf { it.startsWith("/") },
            )
        }

        /** TMDB's names of the genres; null when [body] is not that. */
        fun genresOf(body: String): Map<Int, String>? = runCatching {
            val list = JSONObject(body).getJSONArray("genres")
            (0 until list.length()).map(list::getJSONObject).associate { it.getInt("id") to it.getString("name") }
        }.getOrNull()

        /**
         * The pages put together: a film stands once, by its name and year. The first [weekly] pages are this week's,
         * in their order.
         */
        fun merge(pages: List<List<KnownFilm>>, weekly: Int): List<KnownFilm> {
            val out = LinkedHashMap<String, KnownFilm>()
            pages.forEachIndexed { i, films ->
                for (f in films) {
                    val name = f.names.firstOrNull() ?: continue
                    val place = if (i < weekly) out.size else null
                    out.getOrPut("$name|${f.year}") { KnownFilm(f.names, f.year, f.genres, f.mark, f.poster, place) }
                }
            }
            return out.values.toList()
        }

        private const val VOTES = 200
        private const val TENTHS = 10.0
        private const val YEAR_DIGITS = 4
    }
}

/**
 * A name by its letters and digits alone: a playlist leaves out the colon of "Дюна: Часть вторая", the dots of
 * "S.W.A.T." and the dots of "ё". By the characters, not by a pattern: thousands of names are gone through.
 */
fun plainName(name: String): String = buildString(name.length) {
    for (c in name) if (c.isLetterOrDigit()) append(if (c == 'ё' || c == 'Ё') 'е' else c.lowercaseChar())
}

/** "Русское имя / Original name": either may be the one TMDB knows. A stroke inside a word parts nothing. */
internal fun halves(title: String): List<String> {
    val cut = title.indices.firstOrNull { i ->
        (title[i] == '/' || title[i] == '|') && title.getOrNull(i - 1) == ' ' && title.getOrNull(i + 1) == ' '
    } ?: return listOf(title)
    val rest = title.substring(cut + 1)
    return listOf(title.substring(0, cut), rest.substringBefore(" / ").substringBefore(" | "))
}
