@file:Suppress("LongParameterList", "MaxLineLength")

package tv.own.owntv.features.title

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import tv.own.owntv.R
import tv.own.owntv.core.content.AirDate
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.HeadlineTitle
import tv.own.owntv.core.metadata.MetadataExtras
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.shell.components.VodTitleInfo
import tv.own.owntv.features.shell.components.vodRating
import tv.own.owntv.ui.components.FilmFace
import tv.own.owntv.ui.format.rememberAirDateFormatter

/** All that the page of a film or a show says, ready to draw. What nobody knows is null or empty, and has no place there. */
@Immutable
internal data class TitleUi(
    val title: String,
    val poster: String? = null,
    val backdrop: String? = null,
    /** The name as the film draws it. */
    val logo: String? = null,
    val year: Int? = null,
    val countries: List<String> = emptyList(),
    val tagline: String? = null,
    val rating: Rating? = null,
    val age: String? = null,
    @param:StringRes val status: Int? = null,
    val runtimeSecs: Int? = null,
    val genres: List<String> = emptyList(),
    /** What the playlist says of the picture and sound: "4K", "HDR". */
    val quality: List<String> = emptyList(),
    val plot: String? = null,
    val date: String? = null,
    val budget: String? = null,
    val companies: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    /** More is being asked for: what is still empty keeps its place. */
    val waits: Boolean = false,
    /** A channel's clip: no poster. */
    val isClip: Boolean = false,
    /** Its own site tells of it, not TMDB: [cameOut] is whose it is and when it came out, [views] how many saw it. */
    val isTold: Boolean = false,
    val cameOut: String? = null,
    val views: String? = null,
) {
    /** [tmdb]: whose it is; a playlist's own one is shown without a name. */
    data class Rating(val value: String, val tmdb: Boolean)

    /** For the wait before its clip. */
    val face: FilmFace get() = FilmFace(title, logo, backdrop, isAsked = waits)

    /** "2010, США": the line over the name. */
    val origin: String get() = cameOut ?: listOfNotNull(year?.toString(), countries.firstOrNull()).joinToString(", ")

    /** The words of its site over the buttons, and in full under them when there are many. */
    val brief: String? get() = plot?.takeIf { isTold && it.isNotBlank() }
    val fullPlot: String? get() = plot?.takeIf { it.isNotBlank() && (!isTold || it.length > BRIEF) }

    /** The buttons that unfold a list. */
    val lists: List<Pair<Int, List<String>>>
        get() = listOf(R.string.title_genre to genres, R.string.title_production to companies, R.string.title_tags to tags)
            .filter { it.second.isNotEmpty() }

    val facts: List<Pair<Int, String>>
        get() = listOfNotNull(
            date?.let { R.string.title_release_date to it },
            budget?.let { R.string.title_budget to it },
            countries.takeIf { it.isNotEmpty() && !isTold }?.let { R.string.title_countries to it.joinToString(", ") },
        )

    val hasDetails: Boolean get() = fullPlot != null || facts.isNotEmpty() || lists.isNotEmpty() || cast.isNotEmpty()
}

/**
 * [info] is what the lists show already, with the source mode's precedence; [meta] adds the page's own lines when it
 * comes. [backdrop] is the playlist's: it stays when TMDB has one too, for a picture on screen is not swapped.
 */
@Composable
internal fun rememberTitleUi(
    info: VodTitleInfo,
    backdrop: String?,
    meta: MetadataCacheEntity?,
    series: Boolean,
    backdropSize: String,
): TitleUi {
    val locale = LocalConfiguration.current.locales[0]
    val words = LocalResources.current
    val day = rememberAirDateFormatter()
    return remember(info, backdrop, meta, series, locale, day, backdropSize) {
        val extras = MetadataExtras.parse(meta?.extraJson) ?: MetadataExtras()
        val released = AirDate.of(null, extras.date)
        TitleUi(
            title = nameOver(HeadlineTitle.of(info.title), info.year),
            poster = info.posterUrl,
            backdrop = backdrop?.takeIf { it.isNotBlank() } ?: MetadataImages.backdrop(meta?.backdropPath, backdropSize),
            logo = info.logoUrl,
            year = info.year,
            countries = extras.countries.map { words.countryOf(it, locale) },
            tagline = extras.tagline?.let(::unquoted),
            rating = meta?.rating?.takeIf { it > 0 }?.let { TitleUi.Rating(vodRating(it), tmdb = true) }
                ?: info.rating?.let { TitleUi.Rating(vodRating(it), tmdb = false) },
            age = extras.age,
            status = titleStatus(extras.status, series, aired = released != null && released <= System.currentTimeMillis()),
            runtimeSecs = info.runtimeSecs ?: extras.runtimeMin?.let { it * SECONDS_IN_MINUTE },
            genres = info.genres.map(::inLine),
            quality = info.tags,
            plot = info.plot,
            date = released?.let(day),
            budget = extras.budget?.let { dollars(it, locale) },
            companies = extras.companies,
            tags = extras.tags,
            cast = info.cast,
        )
    }
}

/** TMDB's word for how far a film or a show has come, in ours; null for one that says nothing certain. */
@StringRes
internal fun titleStatus(status: String?, series: Boolean, aired: Boolean): Int? = when (status) {
    "Released" -> R.string.title_released
    "Canceled" -> R.string.title_canceled
    "Ended" -> R.string.title_ended
    "Returning Series" -> R.string.title_on_air
    "Planned", "In Production", "Post Production" -> if (series && aired) R.string.title_on_air else R.string.title_soon
    else -> null
}

/** "Боевик и Приключения" stands in the middle of a line: no capitals but in "НФ". Other languages keep theirs. */
internal fun inLine(genre: String): String = genre.replace(CapitalInWord) { it.value.lowercase() }

private val CapitalInWord = Regex("[А-ЯЁ](?=[а-яё])")

/** The rating and whose it is, the age, how far it has come, what the playlist says of the picture. */
@Composable
internal fun TitleUi.marks(): List<String> = listOfNotNull(
    rating?.let { if (it.tmdb) "${it.value} TMDB" else "★ ${it.value}" }, age, status?.let { stringResource(it) },
) + quality

/** TMDB puts some taglines in quotes of its own. */
internal fun unquoted(text: String): String = text.trim { it.isWhitespace() || it in "\"«»“”„" }

internal fun dollars(sum: Long, locale: Locale): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance("USD")
        maximumFractionDigits = 0
        minimumFractionDigits = 0
    }.format(sum)

/** What can be done with a title. A null [onTrailer] or [watched]: there is no such thing for it here. */
@Immutable
internal class TitleActions(
    /** Where it was left; null when it was not started, or was watched to the end. */
    val resumeMs: Long?,
    val onPlay: (startMs: Long) -> Unit,
    val favourite: Boolean,
    /** Null for a film of the hall: the favourites are of the playlists. */
    val onFavourite: (() -> Unit)?,
    val watched: Boolean? = null,
    val onWatched: () -> Unit = {},
    val onTrailer: (() -> Unit)? = null,
    /** Opened over the title while it plays: what the main button says, for it only goes back there. */
    val goOn: String? = null,
) {
    /** The same, only played by [play]. */
    fun withPlay(play: (Long) -> Unit) = TitleActions(resumeMs, play, favourite, onFavourite, watched, onWatched, onTrailer, goOn)
}

@Composable
internal fun favouriteLabel(on: Boolean): String =
    stringResource(if (on) R.string.content_remove_favourite else R.string.content_add_favourite)

@Composable
internal fun watchedLabel(on: Boolean): String =
    stringResource(if (on) R.string.content_mark_unwatched else R.string.content_mark_watched)

/** Where a title goes on from: null when it was barely begun, is [done], or the settings say to start anew. */
internal fun comeBackMs(leftMs: Long?, done: Boolean, mode: SettingsRepository.ResumeMode): Long? =
    leftMs?.takeIf { !done && it >= RESUME_FROM_MS && mode != SettingsRepository.ResumeMode.NEVER }

/** Less than this is not worth coming back to. */
internal const val RESUME_FROM_MS = 10_000L
private const val SECONDS_IN_MINUTE = 60

/** So many letters stand over the buttons whole. */
private const val BRIEF = 230
