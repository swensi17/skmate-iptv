@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.vod

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.live.shownCategories
import tv.own.owntv.features.movies.movieMetaForPage
import tv.own.owntv.features.movies.rememberMovieActions
import tv.own.owntv.features.movies.rememberMovieUi

@Composable
internal fun MobileMovies(playback: MobilePlayback, wide: Boolean, onManage: () -> Unit, onOpen: (MovieEntity) -> Unit) {
    val vm = playback.models.movies
    val rail by vm.railItems.collectAsStateWithLifecycle()
    val counts by vm.railCounts.collectAsStateWithLifecycle()
    val selected by vm.selectedKey.collectAsStateWithLifecycle()
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val progress by vm.movieProgress.collectAsStateWithLifecycle()
    val cached by vm.cachedPosters.collectAsStateWithLifecycle()
    val picks by vm.picks.collectAsStateWithLifecycle()
    val movies = vm.movies.collectAsLazyPagingItems()
    val categories = shownCategories(MediaType.MOVIE, rail, counts, selected, R.string.content_category_all_movies, onManage, vm::select)
    MobilePosterSection(
        movies, categories, vm::select, wide,
        empty = if (query.isBlank()) stringResource(R.string.content_no_movies_here) else stringResource(R.string.content_no_movies_found, query),
        art = if (query.isBlank()) MobileArt.FILMS else MobileArt.SEARCH, listKey = selected to query, id = { it.id },
        card = { movie ->
            PosterCard(
                if ((movie.year ?: movie.parsedYear) == null) movie.name else nameWithoutYear(movie.name), movie.posterUrl?.takeIf { it.isNotBlank() } ?: cached[movie.id] ?: picks.posters[movie.id], (movie.year ?: movie.parsedYear)?.toString(),
                movie.rating, progress[movie.id].share(), movie.id in favourites,
            )
        },
        onOpen = onOpen,
        onVisible = { shown -> vm.onPosterlessVisible(shown.filter { it.posterUrl.isNullOrBlank() }) },
        rows = if (selected == LiveKey.All && query.isBlank()) picks.rows else emptyList(),
    )
}

/** How much of a film has been watched, 0 when it was not started. */
internal fun PlaybackProgressEntity?.share(): Float =
    if (this == null || durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

/** [watching]: open over the film in the player, and the button goes back to it, as [onBack] does. */
@Composable
internal fun MobileMoviePage(movie: MovieEntity, playback: MobilePlayback, onBack: () -> Unit, watching: Boolean = false) {
    val vm = playback.models.movies
    val meta = movieMetaForPage(movie, vm)
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val ui = rememberMovieUi(movie, meta, vm, BACKDROP)
    val actions = rememberMovieActions(movie, vm, stringResource(R.string.search_continue).takeIf { watching }) { at ->
        if (watching) onBack() else scope.launch { playback.movie(movie, at) }
    }
    VodPage(
        ui.copy(plot = meta?.overview?.takeIf { it.isNotBlank() } ?: ui.plot),
        picture = ui.backdrop != null || mode.enrich, actions = actions,
        favourite = actions.favourite, onFavourite = actions.onFavourite, onBack = onBack,
        clip = phoneTrailer(ui.takeIf { mode.enrich }, meta, watching),
    )
}

/** As many pixels as a phone shows. */
internal const val BACKDROP = "w780"
