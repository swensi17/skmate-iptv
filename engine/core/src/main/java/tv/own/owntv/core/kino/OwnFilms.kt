package tv.own.owntv.core.kino

import tv.own.owntv.core.content.CinemaCard
import tv.own.owntv.core.content.CinemaGenre
import tv.own.owntv.core.content.CinemaKind
import tv.own.owntv.core.picks.plainName
import java.util.Calendar
import kotlin.math.abs

/** A name of a playlist as the titles to look for: "Дюна / Dune (2021) 4K" is "Дюна" and "Dune", 2021. */
internal class AskedTitles(val titles: List<String>, val year: Int?)

private const val MOST_TITLES = 2
private const val BEST_MARK = 10.0

private val YearAtEnd = Regex("""[\s.,|-]((?:19|20)\d\d)\s*$""")
private val YearInBrackets = Regex("""[(\[]\s*((?:19|20)\d\d)\b[^)\]]*[)\]]""")
private val Language = Regex("""^\s*[A-Z]{2,3}\s*[|:-]\s+""")
private val Brackets = Regex("""\s*[(\[][^)\]]*[)\]]""")
private val Quality = Regex(
    """\b(?:2160p|1080p|720p|480p|4k|8k|uhd|fhd|hdr10?|hd|sd|h\.?26[45]|hevc|x26[45]|web-?dl|webrip|bdrip|blu-?ray|dub|sub|multi|imax)\b""",
    RegexOption.IGNORE_CASE,
)
private val Halves = Regex("""\s+[/|]\s+""")
private val Spaces = Regex("""\s+""")
private const val EDGES = " .,:|-"

internal fun askedTitles(name: String, year: Int?, thisYear: Int = Calendar.getInstance().get(Calendar.YEAR)): AskedTitles {
    // "Blade Runner 2049" is a name, not a year.
    val ends = YearAtEnd.find(name)?.takeIf { it.groupValues[1].toInt() <= thisYear + 1 }
    val inName = YearInBrackets.find(name) ?: ends
    val bare = (if (ends != null) name.substring(0, ends.range.first) else name)
        .replace(Language, "").replace(Brackets, " ").replace(Quality, " ")
    val titles = bare.split(Halves).map { half -> half.replace(Spaces, " ").trim { it in EDGES } }.filter { it.isNotEmpty() }
    return AskedTitles(titles.take(MOST_TITLES).ifEmpty { listOf(name.trim()) }, year ?: inName?.groupValues?.get(1)?.toInt())
}

/** The well-known films by their names. */
class KnownTitles(films: List<KnownTitle>) {
    private val byName = HashMap<String, MutableList<KnownTitle>>(films.size * 2).also { map ->
        for (film in films) for (name in setOfNotNull(film.name, film.original)) map.getOrPut(keyOf(film.isSeries, name)) { ArrayList(1) } += film
    }

    fun find(isSeries: Boolean, title: String, year: Int): KnownTitle? =
        byName[keyOf(isSeries, title)]?.firstOrNull { year == 0 || abs(it.year - year) <= 1 }

    private fun keyOf(isSeries: Boolean, name: String) = (if (isSeries) "s" else "m") + plainName(name)

    companion object {
        val None = KnownTitles(emptyList())
    }
}

/** What the hall asks of a title of a playlist: enough for a card, for sixty thousand of them. */
data class OwnTitle(
    val id: Long,
    val sourceId: Long,
    val categoryId: Long?,
    val remoteId: String?,
    val name: String,
    val year: Int?,
    val parsedYear: Int?,
    val rating: Double?,
    val posterUrl: String?,
)

private const val CINEMA = "cinema:"

/** The genre of a cinema channel as a category of the hall; [cinemaOf] tells it back. */
fun folderOf(genre: CinemaGenre): String = CINEMA + genre.name

/** Null for a category of the provider's own. */
fun cinemaOf(folder: String): CinemaGenre? = CinemaGenre.entries.firstOrNull { folder == folderOf(it) }

internal fun ownKey(id: Long, isSeries: Boolean): String = "own:${if (isSeries) "s" else "m"}:$id"

/** A film of a viewer's playlist as the hall shows it; its number there stays its own. */
fun ownItem(
    it: OwnTitle,
    isSeries: Boolean,
    known: KnownTitles,
    folder: String? = null,
    isAdult: Boolean = false,
): KinoItem {
    val said = askedTitles(it.name, it.year?.takeIf { y -> y > 0 } ?: it.parsedYear)
    val year = said.year ?: 0
    val film = said.titles.firstNotNullOfOrNull { known.find(isSeries, it, year) }
    return KinoItem(
        key = ownKey(it.id, isSeries),
        isSeries = isSeries,
        name = film?.name ?: said.titles.first(),
        year = film?.year ?: year,
        genres = film?.genres.orEmpty(),
        countries = film?.countries.orEmpty(),
        minutes = null,
        mark = if (film != null) film.mark else it.rating?.takeIf { mark -> mark > 0 && mark <= BEST_MARK },
        votes = film?.votes ?: 0,
        heat = film?.heat ?: 0,
        poster = it.posterUrl?.ifBlank { null } ?: film?.posterUrl,
        stillPath = film?.still,
        plot = "",
        from = it.sourceId.toString(),
        studios = film?.studios.orEmpty(),
        sets = film?.sets.orEmpty(),
        links = emptyList(),
        own = it.id,
        sourceId = it.sourceId,
        folder = folder,
        isAdult = isAdult,
    )
}

/** What a cinema channel shows, as a film or a show of the hall: OK opens the channel. */
fun cinemaItem(card: CinemaCard, known: KnownTitles): KinoItem {
    val isSeries = card.kind == CinemaKind.SERIES
    val film = known.find(isSeries, card.name, card.year ?: 0)
    return KinoItem(
        key = "$CINEMA${card.id}",
        isSeries = isSeries,
        name = card.name,
        year = card.year ?: film?.year ?: 0,
        genres = film?.genres.orEmpty(),
        countries = film?.countries.orEmpty(),
        minutes = null,
        mark = film?.mark,
        votes = film?.votes ?: 0,
        heat = film?.heat ?: 0,
        poster = card.posterUrl ?: film?.posterUrl,
        stillPath = film?.still,
        plot = "",
        from = card.channel.sourceId.toString(),
        studios = film?.studios.orEmpty(),
        sets = film?.sets.orEmpty(),
        links = emptyList(),
        sourceId = card.channel.sourceId,
        folder = folderOf(card.genre),
        channelId = card.channel.id,
    )
}
