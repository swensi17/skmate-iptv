package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import tv.own.owntv.core.kino.KinoStore
import tv.own.owntv.core.kino.WatchMoment
import tv.own.owntv.core.kino.hallKey
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.ui.components.TrailerReel

/** Counts the films of the hall that the app's own player shows, for the ten most watched. */
@Composable
internal fun filmWatch(player: PlaybackEngine, source: MainSection?, movies: MovieViewModel) {
    val store = koinInject<KinoStore>()
    LaunchedEffect(player, source, movies) {
        if (source != MainSection.MOVIES) return@LaunchedEffect
        movies.playingMovie.map { it?.hallKey }.distinctUntilChanged().collectLatest { key ->
            if (key == null) return@collectLatest
            store.watches.follow(key) {
                WatchMoment(player.position.value, player.duration.value, player.isPlaying.value)
            }
        }
    }
}

/** The same of a film in a site's player; a null [key] is not counted. */
@Composable
internal fun reelWatch(reel: TrailerReel, key: String?) {
    val store = koinInject<KinoStore>()
    LaunchedEffect(reel, key) {
        if (key == null) return@LaunchedEffect
        store.watches.follow(key) {
            val isPlaying = reel.started && reel.playing && !reel.isAd
            WatchMoment((reel.second * MS).toLong(), (reel.length * MS).toLong(), isPlaying)
        }
    }
}

private const val MS = 1_000f
