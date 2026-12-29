@file:Suppress("FunctionNaming", "MatchingDeclarationName", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.features.mobile.kit.FavouriteRow
import tv.own.owntv.features.mobile.kit.MobileCheckRow
import tv.own.owntv.features.mobile.kit.MobileChipStrip
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSheet
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.player.episodeLine
import tv.own.owntv.player.seasonsOf
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.programmePoster
import tv.own.owntv.ui.theme.StageColors

internal class FilmTracks(val audio: Int, val subtitles: Int, val qualities: Int, val zoom: String, val speed: String)

/** A film's, an episode's or a recording's rows, in the order of the television's tiles. */
@Composable
internal fun FilmSheet(playback: MobilePlayback, state: PlayerState, has: FilmTracks) {
    val engine = playback.engine()
    val duration by engine.duration.collectAsStateWithLifecycle()
    val series = playback.models.series.takeIf { playback.source == MainSection.SERIES }
    val episodes = series?.playingEpisodes?.collectAsStateWithLifecycle()?.value.orEmpty()
    val about = filmAbout(playback)
    MobileListSheet(playback.titles().title, { if (state.sheet == PlayerSheet.MORE) state.sheet = null }) { close ->
        fun open(label: Int, icon: OwnTVIcon, sheet: PlayerSheet, line: String? = null) = item {
            MobileRow(stringResource(label), { close { state.sheet = sheet } }, line = line, icon = icon)
        }
        if (duration > 0) {
            item {
                MobileRow(
                    stringResource(R.string.player_from_start), { close { engine.seekBy(-engine.position.value) } },
                    icon = OwnTVIcon.REFRESH,
                )
            }
        }
        if (episodes.size > 1) open(R.string.content_episodes, OwnTVIcon.SERIES, PlayerSheet.EPISODES)
        item { FilmFavourite(playback, close) }
        if (has.subtitles > 0) open(R.string.player_tool_subtitles, OwnTVIcon.SUBTITLE, PlayerSheet.SUBTITLES)
        if (has.audio > 0) open(R.string.player_tool_audio, OwnTVIcon.AUDIO, PlayerSheet.AUDIO)
        open(R.string.player_tool_speed, OwnTVIcon.MOTION, PlayerSheet.SPEED, has.speed)
        open(R.string.player_tool_aspect, OwnTVIcon.ASPECT, PlayerSheet.ZOOM, has.zoom)
        if (has.qualities > 1) open(R.string.player_tool_quality, OwnTVIcon.VIDEO, PlayerSheet.QUALITY)
        if (!about.isNullOrBlank()) open(R.string.content_media_overview, OwnTVIcon.LIST, PlayerSheet.ABOUT)
        open(R.string.player_sleep_timer, OwnTVIcon.BEDTIME, PlayerSheet.SLEEP)
        item {
            MobileRow(stringResource(R.string.settings_title), { close(playback.toSettings) }, icon = OwnTVIcon.SETTINGS)
        }
    }
}

/** The film, or the show the episode is from; a recording has no favourite. */
@Composable
private fun FilmFavourite(playback: MobilePlayback, close: (() -> Unit) -> Unit) {
    val movies = playback.models.movies
    val series = playback.models.series
    val movie by movies.playingMovie.collectAsStateWithLifecycle()
    val show by series.playingSeries.collectAsStateWithLifecycle()
    val films by movies.favoriteIds.collectAsStateWithLifecycle()
    val shows by series.favoriteIds.collectAsStateWithLifecycle()
    when (playback.source) {
        MainSection.MOVIES -> movie?.let { FavouriteRow(it.id in films, { movies.toggleFavorite(it) }, close) }
        MainSection.SERIES -> show?.let { FavouriteRow(it.id in shows, { series.toggleFavorite(it) }, close) }
        else -> Unit
    }
}

@Composable
private fun filmAbout(playback: MobilePlayback): String? = when (playback.source) {
    MainSection.MOVIES -> playback.models.movies.playingAbout.collectAsStateWithLifecycle().value
    MainSection.SERIES -> playback.models.series.playingAbout.collectAsStateWithLifecycle().value
    else -> null
}

@Composable
private fun filmPoster(playback: MobilePlayback): String? = when (playback.source) {
    MainSection.MOVIES -> playback.models.movies.playingPoster.collectAsStateWithLifecycle().value
    MainSection.SERIES -> playback.models.series.playingPoster.collectAsStateWithLifecycle().value
    else -> null
}

/** The episodes of the show on screen, opened on the one that plays. */
@Composable
internal fun EpisodesSheet(series: SeriesViewModel, onDismiss: () -> Unit) {
    val show by series.playingSeries.collectAsStateWithLifecycle()
    val all by series.playingEpisodes.collectAsStateWithLifecycle()
    val playing by series.playingEpisode.collectAsStateWithLifecycle()
    val seasons = remember(all) { seasonsOf(all) }
    var turned by remember { mutableStateOf<Int?>(null) }
    val season = turned ?: playing?.seasonNumber?.takeIf { it in seasons } ?: seasons.firstOrNull()
    val shown = remember(all, season) { all.filter { it.seasonNumber == season }.sortedBy { it.episodeNumber } }
    MobileSheet(show?.name, onDismiss) { close ->
        if (seasons.size > 1) {
            MobileChipStrip(
                seasons, seasons.indexOf(season),
                { if (it == 0) stringResource(R.string.content_season_specials) else stringResource(R.string.content_season, it) },
                { turned = it }, Modifier.fillMaxWidth(), PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) { it }
        }
        // Another season is another list: it starts from its top, the one that plays from its episode.
        key(season, shown.isEmpty()) {
            val at = shown.indexOfFirst { it.id == playing?.id }
            MobileList(Modifier.fillMaxWidth().weight(1f, fill = false), rememberLazyListState((at - 1).coerceAtLeast(0))) {
                items(shown.size, key = { shown[it].id }) { i ->
                    val episode = shown[i]
                    val unnamed = stringResource(R.string.player_episode_number, episode.episodeNumber)
                    MobileCheckRow(episodeLine(episode, show?.name.orEmpty(), unnamed), i == at) {
                        close { if (i != at) series.playAnother(episode) }
                    }
                }
            }
        }
    }
}

/** With a poster: it, the name and the text from one line at the top, the text going on under them. */
@Composable
internal fun AboutSheet(playback: MobilePlayback, onDismiss: () -> Unit) {
    val about = filmAbout(playback).orEmpty()
    val poster = filmPoster(playback)
    val overview = stringResource(R.string.content_media_overview)
    val pad = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    MobileSheet(overview.takeIf { poster == null }, onDismiss) {
        MobileScroll(Modifier.weight(1f, fill = false)) {
            if (poster == null) {
                MobileText(about, MobileType.Body, StageColors.Body, pad)
            } else {
                val titles = playback.titles()
                AboutByPoster(poster, titles.line?.takeIf { it.isNotBlank() } ?: overview, titles.title, about, pad)
            }
        }
    }
}

/** The text beside the poster down to its foot, by whole lines, and the rest under both the full width. */
@Composable
private fun AboutByPoster(poster: String, line: String, title: String, about: String, modifier: Modifier) =
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val besideWidth = maxWidth - POSTER_WIDTH - POSTER_GAP
        val lineStyle = MobileType.Line
        val titleStyle = MobileType.Heading
        val body = MobileType.Body
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val split = remember(line, title, about, besideWidth, density, body) {
            with(density) {
                val wide = Constraints(maxWidth = besideWidth.roundToPx().coerceAtLeast(1))
                val head = measurer.measure(line, lineStyle, constraints = wide).size.height +
                    measurer.measure(title, titleStyle, constraints = wide).size.height + (HEAD_GAP * 2).roundToPx()
                val room = (POSTER_WIDTH * POSTER_RATIO).roundToPx() - head
                val laid = measurer.measure(about, body, constraints = wide)
                val last = (0 until laid.lineCount).lastOrNull { laid.getLineBottom(it) <= room }
                if (last == null) 0 else laid.getLineEnd(last)
            }
        }
        val beside = about.substring(0, split).trimEnd()
        val below = about.substring(split).trimStart()
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(POSTER_GAP)) {
                programmePoster(poster, POSTER_WIDTH)
                Column(Modifier.width(besideWidth), verticalArrangement = Arrangement.spacedBy(HEAD_GAP)) {
                    MobileText(line, lineStyle, StageColors.Muted)
                    MobileText(title, titleStyle, StageColors.Text)
                    if (beside.isNotEmpty()) MobileText(beside, body, StageColors.Body)
                }
            }
            if (below.isNotEmpty()) MobileText(below, body, StageColors.Body)
        }
    }

private val POSTER_WIDTH = 112.dp
private val POSTER_GAP = 16.dp
private val HEAD_GAP = 4.dp
private const val POSTER_RATIO = 1.5f
