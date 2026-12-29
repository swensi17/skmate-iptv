package tv.own.owntv.features.title

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.picks.PageOf
import tv.own.owntv.features.movies.MoviePage
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.series.seriesTitleInfo
import tv.own.owntv.player.PlaybackEngine

/** The film on screen waits under its own page, one that has only begun to open too. */
@Composable
internal fun rememberWaitingFilm(player: PlaybackEngine): WaitingFilm {
    val film = remember(player) {
        WaitingFilm(player.isPlaying.value || player.buffering.value, player.isPlaying, player::togglePlayPause)
    }
    LaunchedEffect(film) { film.hold() }
    return film
}

/** The page of the library, opened from the player over the film that waits there. */
@Composable
internal fun playingMoviePage(vm: MovieViewModel, player: PlaybackEngine, onDismiss: () -> Unit) {
    val movie by vm.playingMovie.collectAsStateWithLifecycle()
    val film = rememberWaitingFilm(player)
    val on = movie
    if (on == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val label = stringResource(R.string.search_continue)
    MoviePage(on, vm, { film.goOn(onDismiss) }, { film.leave(onDismiss) }, goOn = label)
}

/** The same for an episode: the page of its show, whose button goes back to the episode. */
@Composable
internal fun playingShowPage(vm: SeriesViewModel, player: PlaybackEngine, onDismiss: () -> Unit) {
    val playing by vm.playingSeries.collectAsStateWithLifecycle()
    val found by vm.playingShowMeta.collectAsStateWithLifecycle()
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    val favourites by vm.favoriteIds.collectAsStateWithLifecycle()
    val film = rememberWaitingFilm(player)
    val door = LocalTitleDoor.current
    val show = playing
    if (show == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val meta = found?.takeIf { it.seriesId == show.id }?.cache
    val place = remember(show.id) { MorePlace() }
    val info = remember(show, meta, mode.tmdbWins) {
        seriesTitleInfo(show, meta, mode.tmdbWins).let { it.copy(year = it.year ?: show.parsedYear) }
    }
    TitlePage(
        ui = rememberTitleUi(info, show.backdropUrl, meta, series = true, titleBackdropSize),
        actions = TitleActions(
            resumeMs = null, onPlay = { film.goOn(onDismiss) }, favourite = show.id in favourites,
            onFavourite = { vm.toggleFavorite(show) }, goOn = goOnLabel(vm),
        ),
        trailerKey = null,
        onExit = { film.leave(onDismiss) },
        more = rememberMore(PageOf(null, show, meta?.tmdbId), mode.enrich, place) { door?.open?.invoke(it) },
    )
}

/** "Continue S1, E2": the episode that waits. */
@Composable
internal fun goOnLabel(vm: SeriesViewModel): String {
    val episode by vm.playingEpisode.collectAsStateWithLifecycle()
    val on = episode ?: return stringResource(R.string.search_continue)
    return stringResource(
        R.string.content_resume_episode,
        stringResource(R.string.content_season_episode, on.seasonNumber, on.episodeNumber),
    )
}
