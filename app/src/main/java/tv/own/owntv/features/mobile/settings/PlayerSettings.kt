@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.settings.SeekSteps
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SettingsRepository.ExternalPlayerSection
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.engineLabel
import tv.own.owntv.features.settings.videoQualityLabel
import tv.own.owntv.player.ZoomMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.HomePrefs

@Composable
internal fun PlayerSettings(vm: SettingsViewModel, onGestures: () -> Unit) {
    MobileCard(stringResource(R.string.settings_playback_group)) {
        MobileRow(stringResource(R.string.mobile_gestures), onGestures, line = stringResource(R.string.mobile_gestures_line), icon = OwnTVIcon.MOVE) { MobileChevron() }
        SwitchRow(OwnTVIcon.PIP, stringResource(R.string.settings_pip), HomePrefs.corner, stringResource(R.string.settings_line_pip_mobile)) { HomePrefs.toggle() }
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
        SwitchRow(
            OwnTVIcon.AUTOPLAY_NEXT, stringResource(R.string.settings_autoplay_next), vm.autoPlayNext, stringResource(R.string.settings_line_autoplay), vm::setAutoPlayNext,
        )
        ChoiceRow(
            OwnTVIcon.VIDEO, stringResource(R.string.settings_max_video_quality), vm.maxVideoHeight,
            vm.maxVideoHeightChoices, { videoQualityLabel(it) }, onPick = vm::setMaxVideoHeight,
        )
        SwitchRow(OwnTVIcon.EQ, stringResource(R.string.settings_volume_leveling), vm.volumeLevelling, onChange = vm::setVolumeLevelling)
        SwitchRow(
            OwnTVIcon.BEDTIME, stringResource(R.string.settings_night_mode), vm.nightMode, stringResource(R.string.settings_line_night_mode), vm::setNightMode,
        )
        EngineRows(vm)
        ExternalRows(vm)
    }
}

@Composable
private fun zoomLabel(name: String): String = stringResource((ZoomMode.entries.firstOrNull { it.name == name } ?: ZoomMode.FIT).labelRes)

private fun SettingsRepository.ResumeMode.label(): Int = when (this) {
    SettingsRepository.ResumeMode.AUTO -> R.string.settings_resume_always
    SettingsRepository.ResumeMode.ASK -> R.string.settings_resume_ask
    SettingsRepository.ResumeMode.NEVER -> R.string.settings_resume_never
}

@Composable
private fun EngineRows(vm: SettingsViewModel) {
    ChoiceRow(
        OwnTVIcon.LIVE_TV, stringResource(R.string.settings_live_tv_player), vm.liveEnginePreference,
        EnginePreference.entries, { engineLabel(it) }, onPick = vm::setLiveEnginePreference,
    )
    ChoiceRow(
        OwnTVIcon.MOVIES, stringResource(R.string.settings_movies_series_player), vm.vodEnginePreference,
        EnginePreference.entries, { engineLabel(it) },
        onPick = vm::setVodEnginePreference,
    )
    SwitchRow(OwnTVIcon.GEAR, stringResource(R.string.settings_hardware_decoding), vm.hwDecoding, onChange = vm::setHwDecoding)
}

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
