@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.features.mobile.kit.FavouriteRow
import tv.own.owntv.features.mobile.kit.MobileCheckRow
import tv.own.owntv.features.mobile.kit.MobileChoiceSheet
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.recordLine
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.SleepTimer
import tv.own.owntv.player.SoundTrackText
import tv.own.owntv.player.TrackOption
import tv.own.owntv.player.ZoomMode
import tv.own.owntv.player.label
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.displayLabel

private val Speeds = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)
private const val SAME_SPEED = 0.01
private const val MINUTE_MS = 60_000L

/** The sheets behind the player's three dots. */
@Composable
internal fun PlayerSheets(playback: MobilePlayback, state: PlayerState) {
    val engine = playback.engine()
    val close = { state.sheet = null }
    when (state.sheet) {
        null -> Unit
        PlayerSheet.MORE -> MoreSheet(playback, state)
        PlayerSheet.AUDIO -> TrackSheet(
            stringResource(R.string.player_tool_audio), remember { engine.audioTracks() }, null, { it?.let { t -> engine.selectAudio(t.mpvId) } }, close,
        )
        PlayerSheet.SUBTITLES -> TrackSheet(
            stringResource(R.string.player_tool_subtitles), remember { engine.textTracks() }, stringResource(R.string.common_off),
            { if (it == null) engine.disableSubtitles() else engine.selectSubtitle(it.mpvId) }, close,
        )
        PlayerSheet.ZOOM -> ZoomSheet(engine, close)
        PlayerSheet.SPEED -> SpeedSheet(engine, close)
        PlayerSheet.QUALITY -> QualitySheet(engine, close)
        PlayerSheet.SLEEP -> SleepSheet(close)
        PlayerSheet.EPISODES -> EpisodesSheet(playback.models.series, close)
        PlayerSheet.SKIPS -> SkipSheet(close)
        PlayerSheet.TURN -> TurnSheet(close)
    }
}

@Composable
private fun MoreSheet(playback: MobilePlayback, state: PlayerState) {
    val engine = playback.engine()
    val audio by engine.audioCount.collectAsStateWithLifecycle()
    val subtitles by engine.subCount.collectAsStateWithLifecycle()
    val qualities by engine.videoQualities.collectAsStateWithLifecycle()
    val zoom by engine.zoomMode.collectAsStateWithLifecycle()
    val speed by engine.speed.collectAsStateWithLifecycle()
    val live by playback.models.live.catchupActive.collectAsStateWithLifecycle()
    val zoomLabel = zoom.label()
    if (!playback.live) {
        FilmSheet(playback, state, FilmTracks(audio, subtitles, qualities.size, zoomLabel, "${speed}x"))
        return
    }
    MobileListSheet(playback.titles().title, { if (state.sheet == PlayerSheet.MORE) state.sheet = null }) { close ->
        fun open(label: Int, icon: OwnTVIcon, sheet: PlayerSheet, line: String? = null) = item {
            MobileRow(stringResource(label), { close { state.sheet = sheet } }, line = line, icon = icon)
        }
        channelRows(playback, close)
        if (audio > 0) open(R.string.player_tool_audio, OwnTVIcon.AUDIO, PlayerSheet.AUDIO)
        if (subtitles > 0) open(R.string.player_tool_subtitles, OwnTVIcon.SUBTITLE, PlayerSheet.SUBTITLES)
        if (qualities.size > 1) open(R.string.player_tool_quality, OwnTVIcon.VIDEO, PlayerSheet.QUALITY)
        open(R.string.player_tool_aspect, OwnTVIcon.ASPECT, PlayerSheet.ZOOM, zoomLabel)
        if (live) open(R.string.player_tool_speed, OwnTVIcon.MOTION, PlayerSheet.SPEED, "${speed}x")
        open(R.string.player_sleep_timer, OwnTVIcon.BEDTIME, PlayerSheet.SLEEP)
    }
}

/** What concerns the channel on screen: the favourite, the recording. */
private fun LazyListScope.channelRows(playback: MobilePlayback, close: (() -> Unit) -> Unit) = item {
    val live = playback.models.live
    val channel by live.previewChannel.collectAsStateWithLifecycle()
    val favourites by live.favoriteIds.collectAsStateWithLifecycle()
    val recording by live.recordingChannelIds.collectAsStateWithLifecycle()
    val playing = channel ?: return@item
    androidx.compose.foundation.layout.Column {
        FavouriteRow(playing.id in favourites, { live.toggleFavorite(playing) }, close)
        val isRecording = playing.id in recording
        MobileRow(
            stringResource(if (isRecording) R.string.recording_stop else R.string.recording_record),
            { close { if (isRecording) live.stopRecordingOn(playing) else live.recordNow(playing) } },
            line = recordLine(playback, playing), icon = OwnTVIcon.REC,
        )
    }
}

@Composable
private fun TrackSheet(title: String, tracks: List<TrackOption>, none: String?, onPick: (TrackOption?) -> Unit, onDismiss: () -> Unit) {
    // Two tracks of one language are told apart by a number, and by what each of them is.
    val names = SoundTrackText.distinct(tracks.map { it.displayLabel() })
    MobileListSheet(title, onDismiss) { close ->
        if (none != null) item { MobileCheckRow(none, tracks.none { it.selected }) { close { onPick(null) } } }
        items(tracks.size) { i ->
            val track = tracks[i]
            MobileCheckRow(names[i], track.selected, line = track.detail) { close { onPick(track) } }
        }
    }
}

@Composable
internal fun SpeedSheet(engine: PlaybackEngine, onDismiss: () -> Unit) {
    val speed by engine.speed.collectAsStateWithLifecycle()
    MobileChoiceSheet(
        stringResource(R.string.player_tool_speed), Speeds.map { it to stringResource(R.string.player_speed, it.toString()) },
        Speeds.firstOrNull { abs(it - speed) < SAME_SPEED }, engine::setSpeed, onDismiss,
    )
}

@Composable
internal fun ZoomSheet(engine: PlaybackEngine, onDismiss: () -> Unit) {
    val mode by engine.zoomMode.collectAsStateWithLifecycle()
    MobileChoiceSheet(
        stringResource(R.string.player_tool_aspect), ZoomMode.entries.map { it to it.label() }, mode,
        engine::setZoomModeByUser, onDismiss,
    )
}

@Composable
private fun TurnSheet(onDismiss: () -> Unit) = MobileChoiceSheet(
    stringResource(R.string.tel_turn), ScreenTurn.entries.map { it to stringResource(it.label) }, ScreenPrefs.turn,
    ScreenPrefs::turnTo, onDismiss,
)

/** The same words in the player and in its settings. */
@get:StringRes
internal val ScreenTurn.label: Int
    get() = when (this) {
        ScreenTurn.AUTO -> R.string.settings_auto
        ScreenTurn.UPRIGHT -> R.string.tel_turn_upright
        ScreenTurn.SIDEWAYS -> R.string.tel_turn_sideways
    }

@Composable
private fun QualitySheet(engine: PlaybackEngine, onDismiss: () -> Unit) {
    val heights by engine.videoQualities.collectAsStateWithLifecycle()
    val pick by engine.videoQualityPick.collectAsStateWithLifecycle()
    val auto = stringResource(R.string.settings_auto)
    MobileListSheet(stringResource(R.string.player_tool_quality), onDismiss) { close ->
        item { MobileCheckRow(auto, pick == null) { close { engine.selectVideoQuality(null) } } }
        items(heights.size) { i ->
            MobileCheckRow("${heights[i]}p", heights[i] == pick) { close { engine.selectVideoQuality(heights[i]) } }
        }
    }
}

@Composable
internal fun SleepSheet(onDismiss: () -> Unit) {
    val timer = koinInject<SleepTimer>()
    val left by timer.remainingMs.collectAsStateWithLifecycle()
    val end = remember { timer.itemEndKind() }
    val title = left?.let {
        stringResource(R.string.player_sleep_timer_remaining, stringResource(R.string.player_duration_minutes, SleepTimer.minutesLeft(it)))
    } ?: stringResource(R.string.player_sleep_timer)
    MobileListSheet(title, onDismiss) { close ->
        if (left != null) item { MobileRow(stringResource(R.string.common_off), { close(timer::cancel) }) }
        items(SleepTimer.CHOICES_MINUTES.size) { i ->
            val minutes = SleepTimer.CHOICES_MINUTES[i]
            MobileRow(stringResource(R.string.player_duration_minutes, minutes), { close { timer.start(minutes * MINUTE_MS) } })
        }
        if (end != null) {
            item {
                val label = if (end == SleepTimer.EndKind.EPISODE) R.string.player_sleep_timer_end_of_episode else R.string.player_sleep_timer_end_of_movie
                MobileRow(stringResource(label), { close(timer::startUntilItemEnd) })
            }
        }
    }
}
