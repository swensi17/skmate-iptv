package tv.own.owntv.core.kino

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln

private const val IMAGES = "https://image.tmdb.org/t/p/"
private const val MARKS = "https://nutrokstore.xyz/skmate/tv/logo/kn-"
private const val CLIP = "yt:"
private const val SITE = "web:"
private const val CARD_POSTER = "w342"

/** The places the hall's own films come from; a viewer's playlist goes by its number. */
const val KINO_STUDIOS = "studios"
const val KINO_WORLD = "world"
val KinoPlaces = listOf(KINO_STUDIOS, KINO_WORLD)

/**
 * A film of the hall, ours or of a viewer's playlist. Genres and countries are named as the catalogue names them,
 * in Russian and by code; [heat] is how much it is looked for now, 1000 and more for the films of this week.
 */
class KinoItem(
    /** One of its own for every film: "m19", "t1399", or "own:m:7" for a film of a library. */
    val key: String,
    val isSeries: Boolean,
    val name: String,
    val year: Int,
    val genres: List<String>,
    val countries: List<String>,
    val minutes: Int?,
    val mark: Double?,
    val votes: Int,
    val heat: Int,
    val poster: String?,
    private val stillPath: String?,
    val plot: String,
    val from: String,
    val studios: List<String>,
    val sets: List<String>,
    /** What it plays, a part each; empty for a film of a library. */
    val links: List<String>,
    /** The row of a viewer's film in the library, and the playlist it is in. */
    val own: Long? = null,
    val sourceId: Long? = null,
    /** The provider's category by its name, or a genre of cinema channels ([folderOf]). */
    val folder: String? = null,
    /** Of a category for adults: shown only when that category is asked for. */
    val isAdult: Boolean = false,
    /** The channel that shows it: a playlist without films has cinema channels instead. */
    val channelId: Long? = null,
    /** Put into the catalogue by its author by hand. */
    val isMine: Boolean = false,
) {
    /** What is loved: the mark weighs as much as those who gave it. */
    val worth: Double = (mark ?: 0.0) * ln(2.0 + votes)
    val hasStill: Boolean get() = stillPath != null
    val isToon: Boolean get() = TOON in genres
    val isParted: Boolean get() = links.size > 1

    fun still(size: String = "w780"): String? = stillPath?.let { picture(size, it) }

    /** One film in several qualities, or in two libraries, stands in a row once. */
    val twin: String get() = "${name.lowercase()}|$year"

    companion object {
        const val TOON = "мультфильм"
    }
}

class KinoStudio(val id: String, val name: String, val pic: String?, val group: String = "")
class KinoSet(val id: String, val name: String, val look: String)
class KinoHall(val films: List<KinoItem>, val studios: List<KinoStudio>, val sets: List<KinoSet>) {
    companion object {
        val None = KinoHall(emptyList(), emptyList(), emptyList())
    }
}

/** What plays in a site's own player: a clip of YouTube by its key, another site's by the address; null for a file. */
fun clipOf(url: String): String? = when {
    url.startsWith(CLIP) -> url.substring(CLIP.length)
    url.startsWith(SITE) -> url.substring(SITE.length)
    else -> null
}

/** A programme TMDB does not know has a picture of its own site. */
private fun picture(size: String, path: String): String = if (path.startsWith("/")) "$IMAGES$size$path" else path

object KinoReader {
    /** The catalogue as the server keeps it. A film with nothing to play or to show is left out. */
    fun hallOf(text: String): KinoHall {
        val root = JSONObject(text)
        return KinoHall(
            films = root.getJSONArray("films").objects().mapNotNull(::filmOf),
            studios = root.optJSONArray("studios").rows().map { row ->
                val id = row.getString(0)
                KinoStudio(id, row.getString(1), "$MARKS$id.png".takeIf { row.optString(2).isNotEmpty() }, row.optString(3))
            },
            sets = root.optJSONArray("sets").rows().map { KinoSet(it.getString(0), it.getString(1), it.optString(2)) },
        )
    }

    private fun filmOf(o: JSONObject): KinoItem? {
        val links = linksOf(o)
        val id = o.optString("id")
        val name = o.optString("n")
        val poster = o.path("p")
        if (id.isEmpty() || name.isEmpty() || poster == null || links.isEmpty()) return null
        return KinoItem(
            key = id,
            isSeries = o.optString("k") == "s",
            name = name,
            year = o.optInt("y"),
            genres = o.optJSONArray("g").strings(),
            countries = o.optJSONArray("c").strings(),
            minutes = o.optInt("m").takeIf { it > 0 },
            mark = o.optDouble("r", 0.0).takeIf { it > 0 },
            votes = o.optInt("v"),
            heat = o.optInt("h"),
            poster = picture(CARD_POSTER, poster),
            stillPath = o.path("b"),
            plot = if (o.isNull("d")) "" else o.optString("d"),
            from = o.optString("s"),
            studios = o.optJSONArray("o").strings(),
            sets = o.optJSONArray("x").strings(),
            links = links,
            isMine = o.optString("w") == "mine",
        )
    }

    /** Links of several kinds stand together, as [clipOf] tells them apart; else clips, else files. */
    private fun linksOf(o: JSONObject): List<String> = o.optJSONArray("l").strings()
        .ifEmpty { o.optJSONArray("yt").strings().map { CLIP + it } }
        .ifEmpty { o.optJSONArray("u").strings() }

    /** The list of well-known films: what tells a viewer's own film its genres, country and studio. */
    fun knownOf(text: String): KnownTitles = KnownTitles(
        JSONObject(text).getJSONArray("films").rows().map { row ->
            KnownTitle(
                isSeries = row.getString(0) == "s",
                name = row.getString(1),
                original = row.opt(2) as? String,
                year = row.optInt(3),
                genres = row.optJSONArray(4).strings(),
                countries = row.optJSONArray(5).strings(),
                mark = row.optDouble(6, 0.0).takeIf { it > 0 },
                votes = row.optInt(7),
                poster = row.opt(8) as? String,
                still = row.opt(9) as? String,
                studios = row.optJSONArray(10).strings(),
                sets = row.optJSONArray(11).strings(),
                heat = row.optInt(12),
            )
        },
    )

    private fun JSONObject.path(name: String): String? = (opt(name) as? String)?.takeIf { it.startsWith("/") || it.startsWith("https://") }
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length(), ::getString)
    private fun JSONArray?.rows(): List<JSONArray> = if (this == null) emptyList() else List(length(), ::getJSONArray)
    private fun JSONArray.objects(): List<JSONObject> = List(length(), ::getJSONObject)
}

/** A well-known film by TMDB: [poster] and [still] are its paths there. */
class KnownTitle(
    val isSeries: Boolean,
    val name: String,
    val original: String?,
    val year: Int,
    val genres: List<String>,
    val countries: List<String>,
    val mark: Double?,
    val votes: Int,
    val poster: String?,
    val still: String?,
    val studios: List<String>,
    val sets: List<String>,
    val heat: Int = 0,
) {
    internal val posterUrl: String? get() = poster?.let { "$IMAGES$CARD_POSTER$it" }
}
