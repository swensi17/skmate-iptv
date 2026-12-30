@file:Suppress("FunctionNaming")

package tv.own.owntv.features.movies

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.picks.LibraryTitle
import tv.own.owntv.core.picks.PageOf
import tv.own.owntv.features.kino.openTrailer
import tv.own.owntv.features.title.LocalTitleDoor
import tv.own.owntv.features.title.MorePlace
import tv.own.owntv.features.title.TitleActions
import tv.own.owntv.features.title.TitlePage
import tv.own.owntv.features.title.TitleUi
import tv.own.owntv.features.title.comeBackMs
import tv.own.owntv.features.title.rememberMore
import tv.own.owntv.features.title.rememberTitleUi
import tv.own.owntv.features.title.rememberWaits
import tv.own.owntv.features.title.titleBackdropSize

/**
 * The film's own page on the TV. [onPlay] gets the place to start from. [goOn]: it is open over the film that plays,
 * and the main button says this and goes back to it.
 */
@Suppress("LongParameterList")
@Composable
internal fun MoviePage(
    movie: MovieEntity,
    vm: MovieViewModel,
    onPlay: (Long) -> Unit,
    onExit: () -> Unit,
    goOn: String? = null,
    place: MorePlace = remember(movie.id) { MorePlace() },
    /** Another film's page lies over this one. */
    isCovered: Boolean = false,
    /** Another title from the rows under the page; null: it opens in its own section. */
    onOpen: ((LibraryTitle) -> Unit)? = null,
) {
    val meta = movieMetaForPage(movie, vm, isCovered)
    val door = LocalTitleDoor.current
    SideEffect { place.isCovered = isCovered }
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    TitlePage(
        ui = rememberMovieUi(movie, meta, vm, titleBackdropSize),
        actions = rememberMovieActions(movie, vm, goOn, onPlay),
        trailerKey = openTrailer(meta?.trailerKey)?.takeIf { mode.enrich && goOn == null && !isCovered },
        onExit = onExit,
        more = rememberMore(PageOf(movie, null, meta?.tmdbId), mode.enrich, place) { title ->
            if (onOpen != null) onOpen(title) else door?.open?.invoke(title)
        },
    )
}

/** What TMDB knows of [movie], asked for while this page is on screen and kept while another lies over it. */
@Composable
internal fun movieMetaForPage(
    movie: MovieEntity,
    vm: MovieViewModel,
    isCovered: Boolean = false,
): MetadataCacheEntity? {
    DisposableEffect(movie.id, isCovered) {
        if (!isCovered) vm.pageOpened(movie)
        onDispose { if (!isCovered) vm.pageClosed() }
    }
    val found by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val kept = remember(movie.id) { arrayOfNulls<MetadataCacheEntity>(1) }
    found?.takeIf { it.movieId == movie.id }?.cache?.let { kept[0] = it }
    return kept[0]
}

@Composable
internal fun rememberMovieUi(
    movie: MovieEntity,
    meta: MetadataCacheEntity?,
    vm: MovieViewModel,
    backdropSize: String,
): TitleUi {
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    val cached by vm.cachedPosters.collectAsStateWithLifecycle()
    val info = remember(movie, meta, mode.tmdbWins, cached) {
        movieTitleInfo(movie, meta, mode.tmdbWins).let {
            it.copy(posterUrl = it.posterUrl ?: cached[movie.id])
        }
    }
    val answered by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val waits = rememberWaits(movie.id, answered?.movieId, asks = mode.enrich && meta == null)
    return rememberTitleUi(info, movie.backdropUrl, meta, series = false, backdropSize).copy(waits = waits)
}

@Composable
internal fun rememberMovieActions(
    movie: MovieEntity,
    vm: MovieViewModel,
    goOn: String?,
    onPlay: (Long) -> Unit,
): TitleActions {
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val progress by vm.movieProgress.collectAsStateWithLifecycle()
    val resume by vm.resumeMode.collectAsStateWithLifecycle()
    val saved = progress[movie.id]
    val watched = saved != null && vm.isMovieCompleted(saved)
    return TitleActions(
        resumeMs = comeBackMs(saved?.positionMs, goOn != null || watched, resume),
        onPlay = onPlay,
        favourite = movie.id in favourites, onFavourite = { vm.toggleFavorite(movie) }.takeIf { movie.id > 0 },
        watched = watched.takeIf { goOn == null },
        onWatched = { if (watched) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie) },
        goOn = goOn,
    )
}
