package tv.own.owntv.core.kino

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln

private const val IMAGES = "https://image.tmdb.org/t/p/"
private const val MARKS = "https://nutrokstore.xyz/skmate/tv/logo/kn-"
private const val CLIP = "yt:"
private const val SITE = "web:"
private const val SPARE = "web:https://"
private const val CARD_POSTER = "w342"
private const val TUBE_PICTURES = "https://i.ytimg.com/"
private const val CLIP_STILLS = "${TUBE_PICTURES}vi/"
private const val YEAR = 4
private const val OWN_GENRES = 4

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
    /** Of a channel's clip: how long it is, and when it came out, "2026-12" or the year alone. */
    val seconds: Int = 0,
    val cameOut: String = "",
    /** The whole title of a channel's clip, when [name] is a short one. */
    private val raw: String = "",
    /** Beside each of [links] the same film on Rutube, or nothing: for those YouTube is closed to. */
    private val spares: List<String> = emptyList(),
    /** The pictures of [spares], in step with them. */
    private val sparePics: List<String> = emptyList(),
) {
    /** The same where YouTube is closed: with pictures that load there; null when nothing of it plays. */
    internal val whereClosed: KinoItem? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val plays = links.isEmpty() || links.indices.any { !links[it].startsWith(CLIP) || spareOf(it) != null }
        val isOnTube = poster.isOnTube || stillPath.isOnTube
        if (!plays) null else if (isOnTube) redrawn(sparePics.firstOrNull { it.startsWith("https://") }) else this
    }

    /** What is loved: the mark weighs as much as those who gave it. */
    val worth: Double = (mark ?: 0.0) * ln(2.0 + votes)
    val hasStill: Boolean get() = stillPath != null
    val isToon: Boolean get() = TOON in genres
    val isParted: Boolean get() = links.size > 1

    /** A clip of a channel ([KinoTube]): no film, and nothing is looked for about it. */
    val isClip: Boolean get() = key.startsWith(CLIP_KEY)

    /** As its channel calls it: the number of an episode is looked for here. */
    val title: String get() = raw.ifEmpty { name }

    /** What a wide card shows; the still of a clip is far larger than its card. */
    val wide: String? get() = if (isClip) poster else still() ?: poster

    /** Where else the [part] plays, by the address of its player. */
    fun spareOf(part: Int): String? = spares.getOrNull(part)?.takeIf { it.startsWith(SPARE) }?.let(::clipOf)

    fun still(size: String = "w780"): String? = stillPath?.let { picture(size, it) }

    /** One film in several qualities, or in two libraries, stands in a row once. */
    val twin: String get() = "${name.lowercase()}|$year"

    private val String?.isOnTube: Boolean get() = this?.startsWith(TUBE_PICTURES) == true

    /** With [pic] in place of the pictures of YouTube. */
    private fun redrawn(pic: String?) = KinoItem(
        key, isSeries, name, year, genres, countries, minutes, mark, votes, heat,
        poster = if (poster.isOnTube) pic else poster,
        stillPath = if (stillPath.isOnTube) pic else stillPath,
        plot, from, studios, sets, links, own, sourceId, folder, isAdult, channelId, isMine, seconds, cameOut, raw, spares, sparePics,
    )

    companion object {
        const val TOON = "мультфильм"
        internal const val CLIP_KEY = "tube-"
    }
}

class KinoStudio(val id: String, val name: String, val pic: String?, val group: String = "")
class KinoSet(val id: String, val name: String, val look: String)

/** The rows as the author set them: their [order], the [hidden] ones and the [names] given to them, by the row's name. */
class KinoPlan(val order: List<String>, val hidden: Set<String>, val names: Map<String, String>)

class KinoHall(
    val films: List<KinoItem>,
    val studios: List<KinoStudio>,
    val sets: List<KinoSet>,
    /** The categories the author filled: a channel, one of his own, or one of ours ("comedy") with something added. */
    val tubes: List<KinoTube> = emptyList(),
    val plan: KinoPlan? = null,
    /** What viewers watch most, in its order: more than is shown, and among them may be films too old for [films]. */
    val top: List<KinoItem> = emptyList(),
    /** The [films] of any year: where YouTube is closed too few of the later ones play. */
    private val ofAnyYear: List<KinoItem> = films,
) {
    /** Without the places that are switched [off]; the channels go with the studios they stand beside. */
    fun without(off: Set<String>): KinoHall = if (off.isEmpty()) {
        this
    } else {
        KinoHall(
            films, studios, sets, if (KINO_STUDIOS in off) emptyList() else tubes, plan, top.filter { it.from !in off }, ofAnyYear,
        )
    }

    /** Where YouTube is closed: what plays there, of any year. The rows, the counts and the search are all made of this. */
    internal fun whereClosed(): KinoHall = closed
    private val closed: KinoHall by lazy {
        KinoHall(
            ofAnyYear.mapNotNull { it.whereClosed }, studios, sets, tubes.mapNotNull(KinoTube::whereClosed), plan,
            top.mapNotNull { it.whereClosed },
        )
    }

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
    /** The clips of a channel, their copies on Rutube and the pictures of those; and the same of its clips that have one. */
    private val Names = Triple("v", "rt", "rp")
    private val CopyNames = Triple("rv", "rvt", "rvp")

    /** The catalogue as the server keeps it. A film with nothing to play or to show is left out. */
    fun hallOf(text: String): KinoHall {
        val root = JSONObject(text)
        // The server says how old a film may be: the list itself is the same for every version of the app.
        val since = root.optInt("since")
        val films = root.getJSONArray("films").objects().mapNotNull(::filmOf)
        val byId = films.associateBy { it.key }
        return KinoHall(
            films = films.filter { it.year >= since },
            studios = root.optJSONArray("studios").rows().map { row ->
                val id = row.getString(0)
                KinoStudio(id, row.getString(1), "$MARKS$id.png".takeIf { row.optString(2).isNotEmpty() }, row.optString(3))
            },
            sets = root.optJSONArray("sets").rows().map { KinoSet(it.getString(0), it.getString(1), it.optString(2)) },
            tubes = root.optJSONArray("tubes").each(JSONArray::optJSONObject).mapNotNull { tubeOf(it, byId) },
            top = root.optJSONArray("top").strings().distinct().mapNotNull(byId::get),
            ofAnyYear = films,
            plan = root.optJSONArray("rows")?.let { rows ->
                KinoPlan(rows.strings(), root.optJSONArray("hid").strings().toSet(), root.optJSONObject("names").words())
            },
        )
    }

    /** A page of the clips of the channel named [channel] that is about [genres]. */
    fun clipsOf(text: String, genres: List<String> = emptyList(), channel: String = ""): List<KinoItem> =
        clipsOf(JSONObject(text), genres, channel)

    /** A film the author chose himself is shown whatever its year. */
    private fun tubeOf(o: JSONObject, films: Map<String, KinoItem>): KinoTube? {
        val genres = o.optJSONArray("g").strings()
        val name = o.optString("n")
        val clips = clipsOf(o, genres, name)
        val chosen = o.optJSONArray("f").strings().distinct().mapNotNull(films::get)
        val id = o.optString("id")
        if (id.isEmpty() || (clips.isEmpty() && chosen.isEmpty())) return null
        return KinoTube(id, name, if (clips.isEmpty()) 0 else o.optInt("c"), clips, genres, chosen, copiesOf(o, genres, name))
    }

    private fun copiesOf(o: JSONObject, genres: List<String>, channel: String): TubeCopies? {
        val clips = clipsOf(o, genres, channel, CopyNames)
        return if (clips.isEmpty()) null else TubeCopies(o.optInt("rn"), clips)
    }

    /** In a category of several channels each clip says by its fifth word what its channel is about. */
    private fun clipsOf(
        o: JSONObject, genres: List<String>, channel: String, names: Triple<String, String, String> = Names,
    ): List<KinoItem> {
        val rows = o.optJSONArray(names.first)
        val spares = besides(o, names.second, rows?.length() ?: 0)
        val pics = besides(o, names.third, rows?.length() ?: 0)
        // By the place in the list as it came: a row that is no clip still has its own copy beside it.
        return rows.each { at ->
            optJSONArray(at)?.let { Triple(it, listOfNotNull(spares.getOrNull(at)), listOfNotNull(pics.getOrNull(at))) }
        }.mapNotNull { (row, spare, pic) ->
            val key = row.optString(0)
            val name = row.optString(1)
            if (key.isEmpty() || name.isEmpty()) null else clipOf(row, channel to (genresOf(row) ?: genres), spare, pic)
        }
    }

    /** What stands under [name] beside [count] videos; a list of another length says nothing of which is which. */
    private fun besides(o: JSONObject, name: String, count: Int): List<String> =
        o.optJSONArray(name).each { opt(it) as? String ?: "" }.takeIf { it.size == count }.orEmpty()

    private fun genresOf(row: JSONArray): List<String>? = (row.opt(OWN_GENRES) as? String)?.split(',')?.filter { it.isNotEmpty() }

    private fun clipOf(row: JSONArray, of: Pair<String, List<String>>, spares: List<String>, pics: List<String>): KinoItem {
        val (channel, genres) = of
        val key = row.optString(0)
        val name = row.optString(1)
        val cameOut = row.opt(3) as? String ?: ""
        return KinoItem(
            key = KinoItem.CLIP_KEY + key,
            isSeries = false,
            name = ClipTitle.of(name, channel),
            year = cameOut.take(YEAR).toIntOrNull() ?: 0,
            genres = genres,
            countries = emptyList(),
            minutes = null,
            mark = null,
            votes = 0,
            heat = 0,
            poster = "$CLIP_STILLS$key/hqdefault.jpg",
            stillPath = "$CLIP_STILLS$key/maxresdefault.jpg",
            plot = "",
            from = KINO_STUDIOS,
            studios = emptyList(),
            sets = emptyList(),
            links = listOf(CLIP + key),
            seconds = row.optInt(2),
            cameOut = cameOut,
            raw = name,
            spares = spares,
            sparePics = pics,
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
            spares = besides(o, "rt", links.size),
            sparePics = besides(o, "rp", links.size),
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
    private fun JSONObject?.words(): Map<String, String> =
        this?.keys()?.asSequence()?.associateWith(::getString)?.filterValues { it.isNotBlank() }.orEmpty()

    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length(), ::getString)
    private fun JSONArray?.rows(): List<JSONArray> = if (this == null) emptyList() else List(length(), ::getJSONArray)
    private fun <T : Any> JSONArray?.each(at: JSONArray.(Int) -> T?): List<T> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { at(it) }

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
