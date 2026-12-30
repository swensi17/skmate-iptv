@file:Suppress("MaxLineLength", "TooManyFunctions")

package tv.own.owntv.features.kino

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.kino.KINO_FAVOURITES
import tv.own.owntv.core.kino.KINO_STUDIOS
import tv.own.owntv.core.kino.KinoFilms
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoOrder
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoPlaces
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.KinoRowId
import tv.own.owntv.core.kino.KinoTile
import tv.own.owntv.core.kino.KinoType
import tv.own.owntv.core.kino.choices
import tv.own.owntv.core.kino.cinemaOf
import tv.own.owntv.core.kino.decadeOf
import tv.own.owntv.features.movies.title
import tv.own.owntv.features.title.countryOf

private const val GENRE_LEAST = 5

internal val KinoRowId.title: Int
    get() = when (this) {
        KinoRowId.TOP -> R.string.kino_row_top
        KinoRowId.ADDED -> R.string.kino_row_added
        KinoRowId.STUDIOS -> R.string.kino_row_studios
        KinoRowId.HOLIDAY -> R.string.kino_row_holiday
        KinoRowId.NOW -> R.string.kino_row_now
        KinoRowId.LATEST -> R.string.kino_row_latest
        KinoRowId.COMEDY -> R.string.kino_row_comedy
        KinoRowId.KIDS -> R.string.kino_row_kids
        KinoRowId.KIDSETS -> R.string.kino_row_kidsets
        KinoRowId.SETS -> R.string.kino_row_sets
        KinoRowId.HOME -> R.string.kino_row_home
        KinoRowId.LOVE -> R.string.kino_row_love
        KinoRowId.CRIME -> R.string.kino_row_crime
        KinoRowId.SHOWS -> R.string.kino_row_shows
        KinoRowId.SAGAS -> R.string.kino_row_sagas
        KinoRowId.WAR -> R.string.kino_row_war
        KinoRowId.MAGIC -> R.string.kino_row_magic
        KinoRowId.LANDS -> R.string.kino_row_lands
        KinoRowId.ADVENTURE -> R.string.kino_row_adventure
        KinoRowId.FANTASY -> R.string.kino_row_fantasy
        KinoRowId.ABROAD -> R.string.kino_row_abroad
        KinoRowId.PEOPLE -> R.string.kino_row_people
        KinoRowId.PARTS -> R.string.kino_row_parts
        KinoRowId.DRAMA -> R.string.kino_row_drama
        KinoRowId.FRESH -> R.string.kino_row_fresh
        KinoRowId.REST -> R.string.kino_row_rest
        KinoRowId.FILED -> R.string.kino_category
        KinoRowId.FAVOURITES -> R.string.content_category_favorites
        KinoRowId.SERIES -> R.string.kino_series
        KinoRowId.WORLD -> R.string.kino_from_world
        KinoRowId.TOONS -> R.string.kino_toons
        KinoRowId.TUBE -> R.string.kino_clips
    }

/** A row of a playlist's category is called as the category is, a channel's as the channel. */
@Composable
internal fun KinoRow.named(): String = title ?: (this as? KinoFilms)?.let { row ->
    row.tube?.name?.takeIf { id == KinoRowId.TUBE } ?: row.folder?.let { folderName(it) }
} ?: stringResource(id.title)

@Composable
private fun folderName(folder: String): String = when {
    folder == KINO_FAVOURITES -> stringResource(R.string.content_category_favorites)
    else -> cinemaOf(folder)?.let { stringResource(it.title) } ?: folder
}

internal val KinoType.title: Int
    get() = when (this) {
        KinoType.ALL -> R.string.kino_all
        KinoType.MOVIES -> R.string.kino_movies
        KinoType.SERIES -> R.string.kino_series
        KinoType.TOONS -> R.string.kino_toons
        KinoType.CLIPS -> R.string.kino_type_clips
    }

internal val KinoOrder.title: Int
    get() = when (this) {
        KinoOrder.KNOWN -> R.string.kino_order_known
        KinoOrder.NEW -> R.string.kino_order_new
        KinoOrder.OLD -> R.string.kino_order_old
        KinoOrder.BEST -> R.string.kino_order_best
        KinoOrder.AZ -> R.string.kino_order_az
    }

internal fun placeTitle(place: String): Int =
    if (place == KINO_STUDIOS) R.string.kino_from_studios else R.string.kino_from_world

/** "Films: 12" under a collection, or what else is in it. */
@Composable
internal fun KinoTile.said(): String {
    val word = when (shows) {
        0 -> R.string.kino_count
        count -> R.string.kino_count_shows
        else -> R.string.kino_count_all
    }
    return stringResource(word, count)
}

@Composable
internal fun kinoCountry(code: String): String = LocalResources.current.countryOf(code, LocalConfiguration.current.locales[0])

/** The filters over the hall, as they stand in their row. */
internal enum class KinoAsk(val title: Int) {
    FROM(R.string.kino_from),
    CATEGORY(R.string.kino_category),
    TYPE(R.string.kino_title),
    GENRE(R.string.kino_genre),
    DECADE(R.string.kino_years),
    COUNTRY(R.string.kino_country),
    ORDER(R.string.kino_order),
}

/** A filter's button: what it says, and whether it holds anything back. */
internal class KinoChip(val ask: KinoAsk, val text: String, val isOn: Boolean)

/** One line of a filter's list; [pick] null leads to the settings of the libraries. */
internal class KinoOption(val text: String, val isChosen: Boolean, val pick: KinoPick?)

/** Inside a studio or a collection the films are of it, whichever source they come from; clips have no filters. */
@Composable
internal fun kinoChips(view: KinoView, lists: List<KinoList>): List<KinoChip> {
    val pick = view.pick
    if (pick.tube != null) return emptyList()
    val asks = KinoAsk.entries.filter {
        when (it) {
            KinoAsk.FROM -> !pick.isInside
            KinoAsk.CATEGORY -> view.hasFolders
            else -> true
        }
    }
    return asks.map { ask ->
        val said = chosen(ask, pick, lists)
        KinoChip(ask, said ?: stringResource(usual(ask)), said != null)
    }
}

/** The type and the order say what they are even untouched. */
private fun usual(ask: KinoAsk): Int = when (ask) {
    KinoAsk.TYPE -> KinoType.ALL.title
    KinoAsk.ORDER -> KinoOrder.KNOWN.title
    else -> ask.title
}

/** What a filter is set to; null while it holds nothing back. */
@Composable
private fun chosen(ask: KinoAsk, pick: KinoPick, lists: List<KinoList>): String? = when (ask) {
    KinoAsk.FROM -> pick.from?.let { fromName(it, lists) }
    KinoAsk.CATEGORY -> pick.folder?.let { folderName(it) }
    KinoAsk.TYPE -> pick.type.takeIf { it != KinoType.ALL }?.let { stringResource(it.title) }
    KinoAsk.GENRE -> pick.genre?.let(::capital)
    KinoAsk.DECADE -> pick.decade?.let { decade(it) }
    KinoAsk.COUNTRY -> pick.country?.let { kinoCountry(it) }
    KinoAsk.ORDER -> pick.order.takeIf { it != KinoOrder.KNOWN }?.let { stringResource(it.title) }
}

@Composable
private fun fromName(from: String, lists: List<KinoList>): String = when (from) {
    in KinoPlaces -> stringResource(placeTitle(from))
    else -> lists.firstOrNull { it.id.toString() == from }?.name ?: stringResource(R.string.kino_from)
}

@Composable
private fun decade(year: Int): String = stringResource(R.string.kino_decade, year)
private fun capital(genre: String): String = genre.replaceFirstChar { it.uppercase() }

/** What a filter lets choose from among [films]; heavy, so not on the main thread. */
internal fun kinoValues(ask: KinoAsk, films: List<KinoItem>, from: String?): List<Any> = when (ask) {
    KinoAsk.CATEGORY -> choices(films, least = 1) { if (from == null || it.from == from) listOfNotNull(it.folder) else emptyList() }
    KinoAsk.GENRE -> choices(films, GENRE_LEAST) { it.genres }.filter { it != KinoItem.TOON }
    KinoAsk.DECADE ->
        choices(films, least = 1) { if (it.year > 0) listOf(decadeOf(it.year)) else emptyList() }.sortedDescending()
    KinoAsk.COUNTRY -> choices(films) { it.countries }
    else -> emptyList()
}

@Composable
internal fun kinoOptions(
    ask: KinoAsk,
    view: KinoView,
    values: List<Any>,
    lists: List<KinoList>,
    off: Set<String>,
): List<KinoOption> {
    val pick = view.pick
    return when (ask) {
        KinoAsk.FROM -> {
            val ours = KinoPlaces.filter { it !in off }.map { it to stringResource(placeTitle(it)) }
            val all = listOf(null to stringResource(R.string.kino_everywhere)) + ours + lists.map { it.id.toString() to it.name }
            all.map { (from, name) -> KinoOption(name, from == pick.from, pick.copy(from = from)) } +
                KinoOption(stringResource(R.string.kino_set_up), false, null)
        }
        KinoAsk.CATEGORY -> {
            val marked = if (view.hasFavourites) listOf(KINO_FAVOURITES) else emptyList()
            listOf(KinoOption(stringResource(R.string.kino_every), pick.folder == null, pick.copy(folder = null))) +
                (marked + values.filterIsInstance<String>()).map { KinoOption(folderName(it), it == pick.folder, pick.copy(folder = it)) }
        }
        KinoAsk.TYPE -> KinoType.entries.filter { it != KinoType.CLIPS || view.hasClips }.map { KinoOption(stringResource(it.title), it == pick.type, pick.copy(type = it)) }
        KinoAsk.ORDER -> KinoOrder.entries.map { KinoOption(stringResource(it.title), it == pick.order, pick.copy(order = it)) }
        KinoAsk.GENRE -> listOf(KinoOption(stringResource(R.string.kino_any), pick.genre == null, pick.copy(genre = null))) +
            values.filterIsInstance<String>().map { KinoOption(capital(it), it == pick.genre, pick.copy(genre = it)) }
        KinoAsk.DECADE -> listOf(KinoOption(stringResource(R.string.kino_any_years), pick.decade == null, pick.copy(decade = null))) +
            values.filterIsInstance<Int>().map { KinoOption(decade(it), it == pick.decade, pick.copy(decade = it)) }
        KinoAsk.COUNTRY -> listOf(KinoOption(stringResource(R.string.kino_any_country), pick.country == null, pick.copy(country = null))) +
            values.filterIsInstance<String>().map { KinoOption(kinoCountry(it), it == pick.country, pick.copy(country = it)) }
    }
}
