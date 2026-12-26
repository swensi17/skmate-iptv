@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.LocalSwipeEdges
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.Neighbour
import tv.own.owntv.features.mobile.kit.SwipeEdges
import tv.own.owntv.features.mobile.kit.SwipePages
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.live.MobileProgramme
import tv.own.owntv.features.mobile.vod.MobileEpisodes
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

/** What stands under (or beside) a picture that is not on the whole screen. */
@Composable
internal fun PlayerDetails(playback: MobilePlayback, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        TitleRow(playback)
        when (playback.source) {
            MainSection.LIVE_TV -> LiveDetails(playback)
            MainSection.SERIES -> SeriesDetails(playback)
            MainSection.MOVIES -> MovieDetails(playback)
            else -> Unit
        }
    }
}

@Composable
private fun TitleRow(playback: MobilePlayback) {
    val titles = playback.titles()
    val channel by playback.models.live.previewChannel.collectAsStateWithLifecycle()
    val favourites by playback.models.live.favoriteIds.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(titles.title, style = MobileType.Heading, color = StageColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            titles.line?.let {
                Text(
                    it, style = MobileType.Body, color = StageColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        channel?.takeIf { playback.live }?.let { playing ->
            val set = playing.id in favourites
            MobileIconButton(
                OwnTVIcon.STAR, stringResource(if (set) R.string.content_remove_favourite else R.string.content_add_favourite),
                { playback.models.live.toggleFavorite(playing) }, tint = if (set) mobileAccent else StageColors.Muted, filled = set,
            )
        }
    }
}

@Composable
private fun LiveDetails(playback: MobilePlayback) {
    val channel by playback.models.live.previewChannel.collectAsStateWithLifecycle()
    var guide by rememberSaveable { mutableStateOf(false) }
    val list = stringResource(R.string.content_channel_overlay_title)
    val programme = stringResource(R.string.common_nav_guide_short)
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MobileChip(list, !guide, { guide = false })
        MobileChip(programme, guide, { guide = true })
    }
    val playing = channel
    if (guide && playing != null) {
        CompositionLocalProvider(LocalSwipeEdges provides SwipeEdges(before = Neighbour(list) { guide = false })) {
            MobileProgramme(playing, playback)
        }
    } else {
        SwipePages(before = null, after = Neighbour(programme) { guide = true }) {
            PlayerChannelList(playback, onProgramme = { playback.programmeOf(it) })
        }
    }
}

@Composable
private fun SeriesDetails(playback: MobilePlayback) {
    val opened by playback.models.series.openedSeries.collectAsStateWithLifecycle()
    val playing by playback.models.series.playingSeries.collectAsStateWithLifecycle()
    // The episodes are those of the show open in the list: another one's would be a trap.
    if (opened != null && opened?.id == playing?.id) MobileEpisodes(playback)
}

@Composable
private fun MovieDetails(playback: MobilePlayback) {
    val movie by playback.models.movies.playingMovie.collectAsStateWithLifecycle()
    val meta by playback.models.movies.selectedMovieMeta.collectAsStateWithLifecycle()
    val selected by playback.models.movies.selectedMovie.collectAsStateWithLifecycle()
    val about = meta?.cache?.overview?.takeIf { selected?.id == movie?.id } ?: movie?.plot
    if (!about.isNullOrBlank()) {
        MobileScroll { MobileText(about, MobileType.Body, StageColors.Body, Modifier.padding(16.dp)) }
    }
}
