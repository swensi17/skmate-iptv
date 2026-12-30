package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.player.PlayerControl
import tv.own.owntv.ui.components.OwnTVIcon

/** A tile that is on or off: what it is now and what a press does. */
internal class FilmSwitch(val on: Boolean, val flip: () -> Unit)

/** What a film's tiles open and switch; a null or missing one has no tile. */
internal class FilmDoors(
    val openDialog: (HudDialog) -> Unit,
    val favorite: FilmSwitch?,
    val record: FilmSwitch?,
    val info: FilmSwitch,
    val onReport: () -> Unit,
    /** Plain steps, null where one cannot be made now: to the start, the mini player, sound only, the settings. */
    val go: Map<PlayerControl, (() -> Unit)?>,
)

/** Every tool a film can have, null where it has none now; the row puts them in order. */
@Composable
internal fun filmTools(player: PlaybackEngine, doors: FilmDoors): Map<PlayerControl, TvBoxAction?> =
    soundAndPicture(player, doors.openDialog) + aboutTheFilm(doors) + mapOf(
        PlayerControl.FAVOURITE to doors.favorite?.let {
            TvBoxAction(
                stringResource(if (it.on) R.string.content_favorited else R.string.player_tool_favorite),
                OwnTVIcon.FAVORITE, it.flip, active = it.on,
            )
        },
        PlayerControl.MINI_PLAYER to doors.go[PlayerControl.MINI_PLAYER]?.let {
            TvBoxAction(stringResource(R.string.player_tool_mini), OwnTVIcon.PIP, it)
        },
        PlayerControl.AUDIO_ONLY to doors.go[PlayerControl.AUDIO_ONLY]?.let {
            TvBoxAction(stringResource(R.string.player_tool_audio_only), OwnTVIcon.HEADPHONES, it)
        },
        PlayerControl.MULTIVIEW to doors.go[PlayerControl.MULTIVIEW]?.let {
            TvBoxAction(stringResource(R.string.multiview_button), OwnTVIcon.LIST_GRID, it)
        },
        PlayerControl.RECORD to doors.record?.let {
            TvBoxAction(
                stringResource(if (it.on) R.string.recording_stop else R.string.recording_record),
                OwnTVIcon.REC, it.flip, active = it.on,
            )
        },
        PlayerControl.SETTINGS to doors.go[PlayerControl.SETTINGS]?.let {
            TvBoxAction(stringResource(R.string.settings_title), OwnTVIcon.GEAR, it)
        },
        PlayerControl.INFO to TvBoxAction(
            stringResource(R.string.player_tool_info), OwnTVIcon.INFO, doors.info.flip, active = doors.info.on,
        ),
        // Only while the readout it saves is on screen.
        PlayerControl.REPORT to
            TvBoxAction(stringResource(R.string.player_tool_report), OwnTVIcon.SHARE, doors.onReport)
                .takeIf { doors.info.on },
        PlayerControl.EXIT to
            TvBoxAction(stringResource(R.string.common_exit), OwnTVIcon.POWER, { doors.openDialog(HudDialog.EXIT) }),
    ) - (player as? SiteEngine)?.absent.orEmpty()

/** What only a film or an episode has: its beginning, the show's episodes, what it is about, what is skipped. */
@Composable
private fun aboutTheFilm(doors: FilmDoors): Map<PlayerControl, TvBoxAction?> {
    val extras = LocalFilmExtras.current
    val episodes = extras?.episodes?.all?.collectAsStateWithLifecycle()?.value.orEmpty()
    return mapOf(
        PlayerControl.FROM_START to doors.go[PlayerControl.FROM_START]?.let {
            TvBoxAction(stringResource(R.string.player_from_start), OwnTVIcon.REFRESH, it)
        },
        // A show of one episode has no other to pick.
        PlayerControl.EPISODES to TvBoxAction(
            stringResource(R.string.content_episodes), OwnTVIcon.SERIES, { doors.openDialog(HudDialog.EPISODES) },
        ).takeIf { episodes.size > 1 },
        PlayerControl.DESCRIPTION to TvBoxAction(
            stringResource(R.string.content_media_overview), OwnTVIcon.LIST, { doors.openDialog(HudDialog.ABOUT) },
        ).takeIf { extras != null },
        // Only where somebody marked something.
        PlayerControl.SKIPS to TvBoxAction(
            stringResource(R.string.skip_tile), OwnTVIcon.SKIP_NEXT, { doors.openDialog(HudDialog.SKIPS) },
        ).takeIf { LocalFilmSkips.current?.marks != null },
    )
}

/** The tiles that open a sheet: volume, speed, subtitles, sound, picture, quality and the sleep timer. */
@Composable
private fun soundAndPicture(player: PlaybackEngine, open: (HudDialog) -> Unit): Map<PlayerControl, TvBoxAction?> {
    val volume by player.volume.collectAsStateWithLifecycle()
    val speed by player.speed.collectAsStateWithLifecycle()
    val zoom by player.zoomMode.collectAsStateWithLifecycle()
    val qualities by player.videoQualities.collectAsStateWithLifecycle()
    val pick by player.videoQualityPick.collectAsStateWithLifecycle()
    // Only whether the timer runs: the countdown ticks every second, and the row must not.
    val sleep = org.koin.compose.koinInject<SleepTimer>().remainingMs.collectAsStateWithLifecycle()
    val asleepSoon by remember { derivedStateOf { sleep.value != null } }
    val normalSpeed = speed == 1.0
    return mapOf(
        PlayerControl.VOLUME to
            TvBoxAction(stringResource(R.string.player_tool_volume), volumeIcon(volume), { open(HudDialog.VOLUME) }),
        // Its glyph stays, the caption says the speed once it is not the normal one.
        PlayerControl.SPEED to TvBoxAction(
            if (normalSpeed) stringResource(R.string.player_tool_speed) else formatSpeed(speed),
            OwnTVIcon.CLOCK, { open(HudDialog.SPEED) }, active = !normalSpeed,
        ),
        PlayerControl.SUBTITLES to TvBoxAction(
            stringResource(R.string.player_tool_subtitles), OwnTVIcon.SUBTITLE, { open(HudDialog.SUBS) },
        ),
        PlayerControl.AUDIO to
            TvBoxAction(stringResource(R.string.player_tool_audio), OwnTVIcon.AUDIO, { open(HudDialog.AUDIO) }),
        PlayerControl.ASPECT to TvBoxAction(
            stringResource(R.string.player_tool_aspect), OwnTVIcon.ASPECT, { open(HudDialog.ZOOM) },
            active = zoom != ZoomMode.FIT,
        ),
        PlayerControl.QUALITY to TvBoxAction(
            stringResource(R.string.player_tool_quality), OwnTVIcon.VIDEO, { open(HudDialog.QUALITY) },
            active = pick != null,
        ).takeIf { qualities.isNotEmpty() },
        PlayerControl.SLEEP_TIMER to TvBoxAction(
            stringResource(R.string.player_sleep_timer), OwnTVIcon.BEDTIME, { open(HudDialog.SLEEP_TIMER) },
            active = asleepSoon,
        ),
    )
}

private const val HALF_VOLUME = 50

private fun volumeIcon(volume: Int): OwnTVIcon = when {
    volume == 0 -> OwnTVIcon.VOLUME_MUTE
    volume < HALF_VOLUME -> OwnTVIcon.VOLUME_LOW
    else -> OwnTVIcon.VOLUME_HIGH
}
