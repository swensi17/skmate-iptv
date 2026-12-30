package tv.own.owntv.core.picks

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** What TMDB says stands beside a film: its [collection], its [genres], and films [like] it. */
internal class Links(val collection: Int?, val genres: List<Int>, val like: List<KnownFilm>)

/** TMDB's answers about one film or one person, read into the films they name. */
internal object MoreRules {

    /** What an actor played in, the best known first: TMDB gives films and shows in one list. */
    fun creditsOf(series: Boolean, body: String): List<KnownFilm> {
        val cast = JSONObject(body).optJSONArray("cast") ?: return emptyList()
        val type = if (series) "tv" else "movie"
        val mine = (0 until cast.length()).mapNotNull(cast::optJSONObject)
            .filter { it.optString("media_type") == type }
            .sortedByDescending { it.optInt("vote_count") }
        return FilmCatalog.filmsIn(series, JSONArray(mine))
    }

    /** The number of the person called [name] among those who play in a film. */
    fun personIn(body: String, name: String): Int? {
        val cast = JSONObject(body).optJSONArray("cast") ?: return null
        return (0 until cast.length()).mapNotNull(cast::optJSONObject)
            .firstOrNull { it.optString("name") == name }?.optInt("id")?.takeIf { it > 0 }
    }

    fun linksOf(series: Boolean, body: String): Links {
        val root = JSONObject(body)
        fun films(name: String) = FilmCatalog.filmsIn(series, root.optJSONObject(name)?.optJSONArray("results"))
        val genres = root.optJSONArray("genres")
        return Links(
            root.optJSONObject("belongs_to_collection")?.optInt("id")?.takeIf { it > 0 },
            if (genres == null) emptyList() else List(genres.length()) { genres.getJSONObject(it).getInt("id") },
            films("recommendations") + films("similar"),
        )
    }

    /** The parts of one story by their years. */
    fun partsOf(body: String): List<KnownFilm> =
        FilmCatalog.filmsIn(series = false, JSONObject(body).optJSONArray("parts")).sortedBy { it.year ?: Int.MAX_VALUE }

    /** [films] without the one whose page it is, by its name and year. */
    fun without(films: List<KnownFilm>, title: String, year: Int?): List<KnownFilm> {
        val own = halves(title).map(::plainName)
        return films.filterNot { film ->
            film.names.any { it in own } && (year == null || film.year == null || abs(film.year - year) <= 1)
        }
    }
}

/** Which titles of the library are the [wanted] films. The library goes by once and none of it is kept. */
internal class LibraryMatch(wanted: List<KnownFilm>) {
    // One film may be named by several of TMDB's lists.
    private val films = FilmCatalog.merge(listOf(wanted), weekly = 0)
    private val catalog = FilmCatalog(0, emptyMap(), films)
    private val held = HashMap<KnownFilm, Long>()

    /** A film kept in several qualities stands once, by the first of them. */
    fun offer(title: PickSource) {
        val film = catalog.find(title.canonicalTitle.ifBlank { title.name }, title.parsedYear) ?: return
        if (film !in held) held[film] = title.id
    }

    /** The library's titles in the order of the films wanted. */
    fun found(): List<Pair<KnownFilm, Long>> = films.mapNotNull { film -> held[film]?.let { film to it } }
}

/** One film under its first name and year, whichever list it came from. */
internal val KnownFilm.one: String get() = "${names.firstOrNull()}|$year"
