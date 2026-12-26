package tv.own.owntv.player

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.stage.StagePopupCheck
import tv.own.owntv.ui.stage.StagePopupOption
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** A/V-sync nudge step, kept identical to the Settings stepper so a value found in the player can be
 *  reproduced there exactly. */
private const val AV_SYNC_STEP_MS = 25
private const val AV_SYNC_MAX_MS = 5_000

private const val NOTE_SIZE = 17
private const val NOTE_WEIGHT = 400

private const val VOLUME_STEP = 5
private const val VOLUME_MAX = 150

/** libVLC's own volume, which channels play at, has nothing above 100%. */
private const val LIVE_VOLUME_MAX = 100

/** 20 × 300 ms = 6 s, comfortably past the slowest observed HDR/DTS track report. */
private const val TRACK_POLL_MS = 300L
private const val TRACK_POLL_TRIES = 20

/** The rows the Sound sheet shows under its list of tracks. */
internal enum class SoundRow { VOLUME, SYNC, REMEMBER_SYNC, NO_SYNC_NOTE, DIRECT }

/**
 * [live]: a channel's row of buttons has no Volume of its own, as a film's has, so the sheet carries it.
 * [syncAvailable]: the engine playing now can shift the sound; where it cannot, a line says so instead of a dead row.
 * [amplifier]: something that takes Dolby or DTS undecoded is connected, so sending them so can be chosen here.
 */
internal fun soundRows(live: Boolean, syncAvailable: Boolean, amplifier: Boolean): List<SoundRow> = buildList {
    if (live) add(SoundRow.VOLUME)
    if (syncAvailable) {
        add(SoundRow.SYNC)
        add(SoundRow.REMEMBER_SYNC)
    } else {
        add(SoundRow.NO_SYNC_NOTE)
    }
    if (amplifier) add(SoundRow.DIRECT)
}

/** The sound of what is playing: its track, the volume of a channel and the shift against the picture. */
@Suppress("FunctionNaming")
@Composable
internal fun SoundSheet(player: PlaybackEngine, live: Boolean, onDismiss: () -> Unit) {
    val tracks = rememberTrackList(player::audioTracks)
    val volume by player.volume.collectAsStateWithLifecycle()
    val sync by player.audioDelayMs.collectAsStateWithLifecycle()
    val remembered by player.audioDelayRemembered.collectAsStateWithLifecycle()
    val settings = koinInject<SettingsRepository>()
    val direct by settings.audioDirect.collectAsStateWithLifecycle(false)
    val context = LocalContext.current
    val amplifier by produceState(false) { value = withContext(Dispatchers.IO) { amplifierConnected(context) } }
    val scope = rememberCoroutineScope()
    TrackDialog(
        stringResource(R.string.player_audio_track), tracks,
        onSelect = { player.selectAudio(it.mpvId); onDismiss() }, onOff = null,
        onDismiss = onDismiss,
        extras = {
            soundRows(live, player.audioDelayAvailable(), amplifier || direct).forEach { row ->
                when (row) {
                    SoundRow.VOLUME -> volumeRow(player, volume)
                    SoundRow.SYNC -> syncRow(player, sync)
                    SoundRow.REMEMBER_SYNC -> rememberSyncRow(player, remembered)
                    SoundRow.NO_SYNC_NOTE -> noSyncNote()
                    SoundRow.DIRECT -> directRow(direct) { scope.launch { settings.setAudioDirect(!direct) } }
                }
            }
        },
    )
}

/**
 * The tracks as the menu opens. They can arrive a moment after the picture, so an empty list is asked for again, for a
 * few seconds only: an item that has none would otherwise wake the CPU for as long as the menu stays open.
 */
@Composable
internal fun rememberTrackList(read: () -> List<TrackOption>): List<TrackOption> {
    var tracks by remember { mutableStateOf(read()) }
    LaunchedEffect(Unit) {
        repeat(TRACK_POLL_TRIES) {
            if (tracks.isNotEmpty()) return@LaunchedEffect
            delay(TRACK_POLL_MS)
            tracks = read()
        }
    }
    return tracks
}

private fun LazyListScope.volumeRow(player: PlaybackEngine, volume: Int) = item {
    val top = if (player is LivePreviewEngine) LIVE_VOLUME_MAX else VOLUME_MAX
    StepperRow(
        title = stringResource(R.string.player_volume),
        value = stringResource(R.string.player_percent, volume),
        step = VOLUME_STEP,
        canStep = { it in 0..top },
        current = volume,
        onStep = player::adjustVolumeByUser,
    )
}

/** 25 ms steps, matching Settings: what this corrects is the display's own picture-processing delay, tens of ms. */
private fun LazyListScope.syncRow(player: PlaybackEngine, ms: Int) = item {
    StepperRow(
        title = stringResource(R.string.player_av_sync),
        value = formatDelay(ms),
        step = AV_SYNC_STEP_MS,
        canStep = { it in -AV_SYNC_MAX_MS..AV_SYNC_MAX_MS },
        current = ms,
        onStep = player::adjustAudioDelay,
    )
}

/** Lip-sync error belongs to the stream: this keeps the offset for THIS film or channel and no other. */
private fun LazyListScope.rememberSyncRow(player: PlaybackEngine, on: Boolean) = item {
    StagePopupOption(
        title = stringResource(R.string.player_av_sync_remember),
        onClick = player::toggleRememberAudioDelay,
        leading = { f -> StagePopupCheck(on, f) },
    )
}

private fun LazyListScope.directRow(on: Boolean, onClick: () -> Unit) = item {
    StagePopupOption(
        title = stringResource(R.string.settings_audio_passthrough),
        onClick = onClick,
        leading = { f -> StagePopupCheck(on, f) },
    )
}

private fun LazyListScope.noSyncNote() = item {
    Text(
        stringResource(R.string.player_av_sync_unavailable),
        style = stageText(NOTE_SIZE, NOTE_WEIGHT), color = StageColors.Muted,
        modifier = Modifier.padding(vertical = 10.mpx),
    )
}

@Composable
private fun formatDelay(ms: Int): String = when {
    ms == 0 -> stringResource(R.string.player_delay_zero)
    ms > 0 -> stringResource(R.string.player_delay_positive, ms)
    else -> stringResource(R.string.player_delay_negative, ms)
}
