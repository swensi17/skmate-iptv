@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.kino

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.asMovie
import tv.own.owntv.core.kino.clipOf
import tv.own.owntv.core.kino.isSeen
import tv.own.owntv.core.kino.nextOf
import tv.own.owntv.core.kino.playId
import tv.own.owntv.core.kino.share
import tv.own.owntv.core.kino.siteKey
import tv.own.owntv.core.kino.tmdbId
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.picks.LibraryTitle
import tv.own.owntv.core.picks.PageOf
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.movies.MoviePage
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.movies.movieTitleInfo
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.features.title.TitleActions
import tv.own.owntv.features.title.TitlePage
import tv.own.owntv.features.title.TitleUi
import tv.own.owntv.features.title.comeBackMs
import tv.own.owntv.features.title.rememberMore
import tv.own.owntv.features.title.rememberTitleUi
import tv.own.owntv.features.title.titleBackdropSize
import tv.own.owntv.ui.components.FilmFace
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.ReelFilm
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** The pages opened over the hall on the TV, each under the next: Back shows the one before as it was left. */
@Composable
internal fun KinoPages(
    vm: KinoViewModel,
    movies: MovieViewModel,
    onPlay: (MovieEntity, Long) -> Unit,
    onShow: (SeriesEntity) -> Unit,
) = vm.pages.forEach { page ->
    key(page) {
        val isCovered = page !== vm.pages.last()
        val exit = { vm.pages.remove(page); Unit }
        val open = { title: LibraryTitle ->
            when (title) {
                is LibraryTitle.Film -> vm.openOwn(title.film)
                is LibraryTitle.Show -> onShow(title.show)
            }
        }
        val own = page.own
        if (own != null) {
            MoviePage(own, movies, { onPlay(own, it) }, exit, place = page.place, isCovered = isCovered, onOpen = open)
        } else if (page.item != null) {
            HallPage(page.item, page, vm, movies, isCovered, onPlay, exit, open) { vm.open(it, onShow, onChannel = {}) }
        }
    }
}

/** A film of the hall on the page every film has. */
@Composable
private fun HallPage(
    film: KinoItem,
    page: KinoPage,
    vm: KinoViewModel,
    movies: MovieViewModel,
    isCovered: Boolean,
    onPlay: (MovieEntity, Long) -> Unit,
    onExit: () -> Unit,
    onOpen: (LibraryTitle) -> Unit,
    onClip: (KinoItem) -> Unit,
) {
    SideEffect { page.place.isCovered = isCovered }
    val told = rememberKinoMeta(film, vm)
    val meta = told.meta
    val said = rememberKinoSaid(film, vm)
    val mode by movies.metadataMode.collectAsStateWithLifecycle()
    TitlePage(
        ui = rememberKinoUi(film, told, said, titleBackdropSize),
        actions = rememberKinoActions(film, vm, onPlay),
        trailerKey = openTrailer(meta?.trailerKey)?.takeIf { mode.enrich && !isCovered },
        onExit = onExit,
        more = if (film.isClip) rememberPlaceOnly(page.place) else rememberMore(rememberPageOf(film), mode.enrich, page.place, onOpen),
        parts = if (film.isParted || said.near.isNotEmpty()) {
            { edge, modifier ->
                Column(modifier, Arrangement.spacedBy(44.mpx)) {
                    if (film.isParted) PartsStrip(film, vm, edge, onPlay)
                    if (said.near.isNotEmpty()) NearStrip(said, page.place, edge, onClip)
                }
            }
        } else {
            null
        },
    )
}

@Composable
internal fun rememberPageOf(film: KinoItem): PageOf = remember(film) { PageOf(film.asMovie(), null, film.tmdbId) }

/** What TMDB said of a film of the hall; [waits]: it has not answered yet. */
@Immutable
internal class KinoTold(val meta: MetadataCacheEntity? = null, val waits: Boolean = false)

@Composable
internal fun rememberKinoMeta(film: KinoItem, vm: KinoViewModel): KinoTold =
    produceState(KinoTold(waits = film.tmdbId != null), film.key) { value = KinoTold(vm.details(film)) }.value

/** The catalogue's own words for what TMDB does not say, or is not asked. */
@Composable
internal fun rememberKinoUi(film: KinoItem, told: KinoTold, said: KinoSaid, backdropSize: String): TitleUi {
    val meta = told.meta
    val info = remember(film, meta) {
        movieTitleInfo(film.asMovie(), meta, tmdbWins = false).let {
            if (it.genres.isEmpty()) it.copy(genres = film.genres) else it
        }
    }
    val ui = rememberTitleUi(info, film.still(backdropSize), meta, film.isSeries, backdropSize)
    val countries = film.countries.map { kinoCountry(it) }
    val whole = ui.copy(countries = ui.countries.ifEmpty { countries }, waits = told.waits)
    return if (film.siteKey != null) whole.inWordsOf(film, said) else whole
}

/** Goes on where the film was left, whichever part that is. */
@Composable
internal fun rememberKinoActions(film: KinoItem, vm: KinoViewModel, onPlay: (MovieEntity, Long) -> Unit): TitleActions {
    val places by vm.places.collectAsStateWithLifecycle()
    val resume by rememberResumeMode()
    val next = nextOf(film, places)
    val seen = vm.isSeen(film, places)
    val left = comeBackMs(next.atMs, seen, resume)
    return TitleActions(
        resumeMs = left,
        onPlay = { at -> vm.start(film, if (left != null && at == 0L) 0 else next.part, at, onPlay) },
        favourite = false, onFavourite = null,
        watched = seen,
        onWatched = { vm.mark(film, !seen) },
    )
}

@Composable
private fun rememberResumeMode() = koinInject<SettingsRepository>().let { settings ->
    remember(settings) { settings.resumeMode }.collectAsStateWithLifecycle(SettingsRepository.ResumeMode.ASK)
}

/** Where a part pressed by itself begins: where it was left, or anew once it was seen. */
internal fun Map<Long, PlaybackProgressEntity>.placeIn(film: KinoItem, part: Int): Long =
    this[film.playId(part)]?.takeIf { !it.isSeen }?.positionMs ?: 0

@Composable
private fun PartsStrip(film: KinoItem, vm: KinoViewModel, edge: Dp, onPlay: (MovieEntity, Long) -> Unit) {
    val places by vm.places.collectAsStateWithLifecycle()
    Column(Modifier, Arrangement.spacedBy(16.mpx)) {
        Text(
            stringResource(R.string.kino_parts), Modifier.padding(horizontal = edge), style = stageText(HEADING, BOLD),
            color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        LazyRow(contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(PART_GAP.mpx)) {
            items(film.links.size) { part ->
                val at = places[film.playId(part)]
                StagePoster(
                    stringResource(R.string.kino_part, part + 1), { vm.start(film, part, places.placeIn(film, part), onPlay) },
                    PART_WIDE.mpx, PART_TALL.mpx, progress = at?.share, watched = at?.isSeen == true,
                    modifier = Modifier.onPreviewKeyEvent { e ->
                        e.type == KeyEventType.KeyDown && when (e.sideKey) {
                            Key.DirectionLeft -> part == 0
                            Key.DirectionRight -> part == film.links.lastIndex
                            else -> false
                        }
                    },
                ) { VodPosterArt(film.still() ?: film.poster, OwnTVIcon.MOVIES) }
            }
        }
    }
}

/** The clip of a film over everything, on the TV and on the phone; the next part follows by itself. */
@Composable
internal fun KinoReelScreen(vm: KinoViewModel) {
    val reel = vm.reel ?: return
    val name = reel.item.name
    val told = rememberKinoMeta(reel.item, vm)
    val missed = remember { HashSet<String>() }
    key(reel) {
        TrailerPlayerScreen(
            clipOf(reel.item.links[reel.part]).orEmpty(),
            FilmFace(
                name = name,
                logo = MetadataImages.logo(told.meta?.logoPath),
                still = reel.item.still("w1280"),
                line = if (reel.item.isParted) stringResource(R.string.kino_part, reel.part + 1) else null,
                isAsked = told.waits,
            ),
            film = remember(reel) {
                ReelFilm(
                    reel.startMs, reel.item.isClip, { at, length -> vm.keep(reel, at, length) },
                    missed, reel.item.spareOf(reel.part), reel.item.key.takeIf { !reel.item.isClip },
                ) { vm.over(reel) }
            },
            sides = rememberSides(reel, vm),
            onExit = vm::stop,
        )
    }
}

private const val HEADING = 28
private const val BOLD = 700
private const val PART_WIDE = 320
private const val PART_TALL = 180
private const val PART_GAP = 26
