@file:Suppress("MaxLineLength")

package tv.own.owntv.features.kino

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.kino.KINO_STUDIOS
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoOrder
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoPlaces
import tv.own.owntv.core.kino.KinoRowId
import tv.own.owntv.core.kino.KinoTile
import tv.own.owntv.core.kino.KinoType
import tv.own.owntv.core.kino.choices
import tv.own.owntv.core.kino.decadeOf
import tv.own.owntv.features.title.countryName

private const val USSR = "SU"
private const val GENRE_LEAST = 5

internal val KinoRowId.title: Int
    get() = when (this) {
        KinoRowId.TOP -> R.string.kino_row_top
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
        KinoRowId.SERIES -> R.string.kino_series
        KinoRowId.WORLD -> R.string.kino_from_world
        KinoRowId.TOONS -> R.string.kino_toons
    }

internal val KinoType.title: Int
    get() = when (this) {
        KinoType.ALL -> R.string.kino_all
        KinoType.MOVIES -> R.string.kino_movies
        KinoType.SERIES -> R.string.kino_series
        KinoType.TOONS -> R.string.kino_toons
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
internal fun kinoCountry(code: String): String =
    if (code == USSR) stringResource(R.string.kino_ussr) else countryName(code, LocalConfiguration.current.locales[0])

/** The filters over the hall, as they stand in their row. */
internal enum class KinoAsk(val title: Int) {
    FROM(R.string.kino_from),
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

/** Inside a studio or a collection the films are of it, whichever source they come from. */
@Composable
internal fun kinoChips(pick: KinoPick, lists: List<KinoList>): List<KinoChip> =
    KinoAsk.entries.filter { it != KinoAsk.FROM || !pick.isInside }.map { ask ->
        when (ask) {
            KinoAsk.FROM -> KinoChip(ask, fromName(pick.from, lists), pick.from != null)
            KinoAsk.TYPE -> KinoChip(ask, stringResource(pick.type.title), pick.type != KinoType.ALL)
            KinoAsk.ORDER -> KinoChip(ask, stringResource(pick.order.title), pick.order != KinoOrder.KNOWN)
            KinoAsk.GENRE -> KinoChip(ask, pick.genre?.let(::capital) ?: stringResource(ask.title), pick.genre != null)
            KinoAsk.DECADE ->
                KinoChip(ask, pick.decade?.let { decade(it) } ?: stringResource(ask.title), pick.decade != null)
            KinoAsk.COUNTRY ->
                KinoChip(ask, pick.country?.let { kinoCountry(it) } ?: stringResource(ask.title), pick.country != null)
        }
    }

@Composable
private fun fromName(from: String?, lists: List<KinoList>): String = when (from) {
    null -> stringResource(R.string.kino_from)
    in KinoPlaces -> stringResource(placeTitle(from))
    else -> lists.firstOrNull { it.id.toString() == from }?.name ?: stringResource(R.string.kino_from)
}

@Composable
private fun decade(year: Int): String = stringResource(R.string.kino_decade, year)
private fun capital(genre: String): String = genre.replaceFirstChar { it.uppercase() }

/** What a filter lets choose from among [films]; heavy, so not on the main thread. */
internal fun kinoValues(ask: KinoAsk, films: List<KinoItem>): List<Any> = when (ask) {
    KinoAsk.GENRE -> choices(films, GENRE_LEAST) { it.genres }.filter { it != KinoItem.TOON }
    KinoAsk.DECADE ->
        choices(films, least = 1) { if (it.year > 0) listOf(decadeOf(it.year)) else emptyList() }.sortedDescending()
    KinoAsk.COUNTRY -> choices(films) { it.countries }
    else -> emptyList()
}

@Composable
internal fun kinoOptions(
    ask: KinoAsk,
    pick: KinoPick,
    values: List<Any>,
    lists: List<KinoList>,
    off: Set<String>,
): List<KinoOption> {
    val any = stringResource(R.string.kino_any)
    return when (ask) {
        KinoAsk.FROM -> {
            val ours = KinoPlaces.filter { it !in off }.map { it to stringResource(placeTitle(it)) }
            val all = listOf(null to stringResource(R.string.kino_everywhere)) + ours + lists.map { it.id.toString() to it.name }
            all.map { (from, name) -> KinoOption(name, from == pick.from, pick.copy(from = from)) } +
                KinoOption(stringResource(R.string.kino_set_up), false, null)
        }
        KinoAsk.TYPE -> KinoType.entries.map { KinoOption(stringResource(it.title), it == pick.type, pick.copy(type = it)) }
        KinoAsk.ORDER -> KinoOrder.entries.map { KinoOption(stringResource(it.title), it == pick.order, pick.copy(order = it)) }
        KinoAsk.GENRE -> listOf(KinoOption(any, pick.genre == null, pick.copy(genre = null))) +
            values.filterIsInstance<String>().map { KinoOption(capital(it), it == pick.genre, pick.copy(genre = it)) }
        KinoAsk.DECADE -> listOf(KinoOption(any, pick.decade == null, pick.copy(decade = null))) +
            values.filterIsInstance<Int>().map { KinoOption(decade(it), it == pick.decade, pick.copy(decade = it)) }
        KinoAsk.COUNTRY -> listOf(KinoOption(any, pick.country == null, pick.copy(country = null))) +
            values.filterIsInstance<String>().map { KinoOption(kinoCountry(it), it == pick.country, pick.copy(country = it)) }
    }
}
