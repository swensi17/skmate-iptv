@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import android.os.Build
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.kino.SkipMode
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.settings.SeekSteps
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SettingsRepository.ExternalPlayerSection
import tv.own.owntv.features.live.channelPlayerLabel
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileChoiceSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileSlider
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.player.ScreenPrefs
import tv.own.owntv.features.mobile.player.ScreenTurn
import tv.own.owntv.features.mobile.player.canTurn
import tv.own.owntv.features.mobile.player.label
import tv.own.owntv.features.mobile.player.rememberScreenControl
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.engineLabel
import tv.own.owntv.features.settings.videoQualityLabel
import tv.own.owntv.player.LivePlayerChoice
import tv.own.owntv.player.ZoomMode
import tv.own.owntv.player.engine.VlcEngine
import tv.own.owntv.player.label
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

@Composable
internal fun PlayerSettings(vm: SettingsViewModel, onGestures: () -> Unit, onSubtitles: () -> Unit) {
    MobileCard(stringResource(R.string.settings_playback_group)) {
        MobileRow(stringResource(R.string.mobile_gestures), onGestures, icon = OwnTVIcon.MOVE) { MobileChevron() }
        MobileRow(stringResource(R.string.settings_group_sound_subtitles), onSubtitles, icon = OwnTVIcon.SUBTITLE) { MobileChevron() }
        BrightnessRows()
        PickRow(
            OwnTVIcon.CLOCK, stringResource(R.string.tel_hide_buttons), ScreenPrefs.hideSecs, ScreenPrefs.HideChoices,
            { stringResource(R.string.settings_live_buffer_seconds, it) }, onPick = ScreenPrefs::hideAfter,
        )
        TurnRow()
        LeavingRow()
        ChoiceRow(
            OwnTVIcon.SEEK_FORWARD, stringResource(R.string.settings_seek_step), vm.seekStepSec, SeekSteps.SEEK_CHOICES,
            { stringResource(R.string.settings_live_buffer_seconds, it) }, onPick = vm::setSeekStepSec,
        )
        ChoiceRow(
            OwnTVIcon.ASPECT, stringResource(R.string.settings_default_zoom), vm.defaultZoom, ZoomMode.entries.map { it.name }, { zoomLabel(it) }, onPick = vm::setDefaultZoom,
        )
        ChoiceRow(
            OwnTVIcon.HISTORY, stringResource(R.string.settings_resume_playback), vm.resumeMode,
            SettingsRepository.ResumeMode.entries, { stringResource(it.label()) },
        ) { vm.setResumeMode(it.name) }
        ChoiceRow(
            OwnTVIcon.SKIP_NEXT, stringResource(R.string.skip_title), vm.skipParts, SkipMode.entries, { stringResource(it.label) },
            onPick = vm::setSkipParts,
        )
        // Whose marks these are: their licence asks for it.
        Text(
            stringResource(R.string.skip_marks), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MobileType.Line, color = StageColors.Dim, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        SwitchRow(OwnTVIcon.AUTOPLAY_NEXT, stringResource(R.string.settings_autoplay_next), vm.autoPlayNext, onChange = vm::setAutoPlayNext)
        ChoiceRow(
            OwnTVIcon.VIDEO, stringResource(R.string.settings_max_video_quality), vm.maxVideoHeight,
            vm.maxVideoHeightChoices, { videoQualityLabel(it) }, onPick = vm::setMaxVideoHeight,
        )
        SwitchRow(OwnTVIcon.EQ, stringResource(R.string.settings_volume_leveling), vm.volumeLevelling, onChange = vm::setVolumeLevelling)
        SwitchRow(OwnTVIcon.BEDTIME, stringResource(R.string.settings_night_mode), vm.nightMode, onChange = vm::setNightMode)
        EngineRows(vm)
        ExternalRows(vm)
    }
}

/** Left out where the system turns a large screen as it likes. */
@Composable
private fun TurnRow() {
    val window = LocalConfiguration.current
    if (!canTurn(window.screenWidthDp.toFloat(), window.screenHeightDp.toFloat(), Build.VERSION.SDK_INT)) return
    PickRow(
        OwnTVIcon.ROTATE, stringResource(R.string.tel_turn), ScreenPrefs.turn, ScreenTurn.entries,
        { stringResource(it.label) }, onPick = ScreenPrefs::turnTo,
    )
}

/** The full screen's own brightness. While its line is under a finger the phone shows what it would be. */
@Composable
private fun BrightnessRows() {
    val screen = rememberScreenControl()
    val scope = rememberCoroutineScope()
    var back by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(screen) { onDispose { screen.releaseBrightness() } }
    SwitchRow(OwnTVIcon.SUN, stringResource(R.string.tel_own_brightness), ScreenPrefs.ownBrightness, stringResource(R.string.tel_own_brightness_line)) {
        ScreenPrefs.useOwnBrightness(it)
        if (!it) screen.releaseBrightness()
    }
    if (!ScreenPrefs.ownBrightness) return
    var level by remember { mutableFloatStateOf(ScreenPrefs.brightness) }
    MobileSlider(
        OwnTVIcon.SUN, stringResource(R.string.player_tool_brightness), level,
        onMove = {
            back?.cancel()
            level = it
            screen.brightness = it
        },
        onDone = {
            ScreenPrefs.keepBrightness(level)
            back = scope.launch {
                delay(SEEN_MS)
                screen.releaseBrightness()
            }
        },
    )
}

/** The brightness tried stays this long after the finger is gone. */
private const val SEEN_MS = 1_200L

@Composable
private fun zoomLabel(name: String): String = (ZoomMode.entries.firstOrNull { it.name == name } ?: ZoomMode.FIT).label()

private fun SettingsRepository.ResumeMode.label(): Int = when (this) {
    SettingsRepository.ResumeMode.AUTO -> R.string.settings_resume_always
    SettingsRepository.ResumeMode.ASK -> R.string.settings_resume_ask
    SettingsRepository.ResumeMode.NEVER -> R.string.settings_resume_never
}

@Composable
private fun EngineRows(vm: SettingsViewModel) {
    LivePlayerRow()
    ChoiceRow(
        OwnTVIcon.LIVE_TV, stringResource(R.string.settings_live_tv_player) + MPV_MARK, vm.liveEnginePreference,
        EnginePreference.entries, { engineLabel(it) }, onPick = vm::setLiveEnginePreference,
    )
    ChoiceRow(
        OwnTVIcon.MOVIES, stringResource(R.string.settings_movies_series_player), vm.vodEnginePreference,
        EnginePreference.entries, { engineLabel(it) },
        onPick = vm::setVodEnginePreference,
    )
    SwitchRow(OwnTVIcon.GEAR, stringResource(R.string.settings_hardware_decoding), vm.hwDecoding, onChange = vm::setHwDecoding)
}

/** VLC, the system player, or the app's own choice; the line says what stands in while VLC is not here yet. */
@Composable
private fun LivePlayerRow() {
    val context = LocalContext.current
    var choice by remember { mutableStateOf(LivePlayerChoice.of(context)) }
    var open by remember { mutableStateOf(false) }
    val state = vlcState()
    val title = stringResource(R.string.settings_live_player_choice)
    val name = @Composable { of: LivePlayerChoice, more: String? -> listOfNotNull(stringResource(channelPlayerLabel(of)), more).joinToString("\n") }
    MobileRow(title, { open = true }, line = name(choice, state.takeIf { choice != LivePlayerChoice.SYSTEM }), icon = OwnTVIcon.LIVE_TV) { MobileChevron() }
    if (open) {
        val options = LivePlayerChoice.entries.map { it to name(it, state.takeIf { _ -> it == LivePlayerChoice.VLC }) }
        MobileChoiceSheet(title, options, choice, { LivePlayerChoice.set(context, it); choice = it }, { open = false })
    }
}

/** Null when VLC is in its place and there is nothing to say. */
@Composable
private fun vlcState(): String? {
    val here by VlcEngine.here.collectAsStateWithLifecycle()
    val percent by VlcEngine.percent.collectAsStateWithLifecycle()
    val come = percent
    return when {
        here -> null
        come != null -> stringResource(R.string.mobile_vlc_loading, come)
        else -> stringResource(R.string.mobile_vlc_absent)
    }
}

/** Two rows are about live channels, and most languages call both the same. */
private const val MPV_MARK = " \u00b7 mpv"

@Composable
private fun ExternalRows(vm: SettingsViewModel) {
    val title = stringResource(R.string.settings_external_player)
    val live by vm.externalPlayerLive.collectAsStateWithLifecycle()
    val movies by vm.externalPlayerMovies.collectAsStateWithLifecycle()
    val series by vm.externalPlayerSeries.collectAsStateWithLifecycle()
    SwitchRow(OwnTVIcon.EXTERNAL, title, live, stringResource(R.string.settings_history_live)) { vm.setExternalPlayer(ExternalPlayerSection.LIVE_TV, it) }
    SwitchRow(OwnTVIcon.EXTERNAL, title, movies, stringResource(R.string.settings_history_movies)) { vm.setExternalPlayer(ExternalPlayerSection.MOVIES, it) }
    SwitchRow(OwnTVIcon.EXTERNAL, title, series, stringResource(R.string.settings_history_series)) { vm.setExternalPlayer(ExternalPlayerSection.SERIES, it) }
}
