@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository.ReminderMode
import tv.own.owntv.core.settings.StartupMode
import tv.own.owntv.features.mobile.GallerySwitch
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon

private val RollMinutes = listOf(0, 1, 2, 3, 5, 10, 15, 30)
private val LeadMinutes = listOf(0, 1, 2, 5, 10, 15, 30)

/** What opens at the start, reminders and recording. */
@Composable
internal fun WatchingSettings(vm: SettingsViewModel) {
    MobileCard(stringResource(R.string.settings_group_watching_recording)) {
        StartupRow(vm)
        ChoiceRow(
            OwnTVIcon.BELL, stringResource(R.string.settings_reminders), vm.reminderMode, ReminderMode.entries, { stringResource(it.label()) }, onPick = vm::setReminderMode,
        )
        ChoiceRow(
            OwnTVIcon.CLOCK, stringResource(R.string.settings_reminder_lead), vm.reminderLeadMinutes, LeadMinutes,
            { if (it == 0) stringResource(R.string.settings_reminder_at_start) else stringResource(R.string.player_duration_minutes, it) },
            onPick = vm::setReminderLeadMinutes,
        )
        ChoiceRow(
            OwnTVIcon.REC, stringResource(R.string.settings_recording_pre_roll), vm.recordingPreRollMinutes, RollMinutes,
            { stringResource(R.string.player_duration_minutes, it) }, onPick = vm::setRecordingPreRollMinutes,
        )
        ChoiceRow(
            OwnTVIcon.REC, stringResource(R.string.settings_recording_post_roll), vm.recordingPostRollMinutes, RollMinutes,
            { stringResource(R.string.player_duration_minutes, it) }, onPick = vm::setRecordingPostRollMinutes,
        )
        SwitchRow(
            OwnTVIcon.NETWORK, stringResource(R.string.settings_recording_reserve), vm.recordingReserveConnection, onChange = vm::setRecordingReserveConnection,
        )
        GallerySwitch()
    }
}

/** One chosen channel is picked on the TV; where it is the choice already, it stays in the list. */
@Composable
private fun StartupRow(vm: SettingsViewModel) {
    val now by vm.startupMode.collectAsStateWithLifecycle()
    val options = StartupMode.entries.filter { it != StartupMode.SPECIFIC_CHANNEL || it == now }
    PickRow(OwnTVIcon.HOME, stringResource(R.string.settings_app_startup), now, options, { stringResource(it.label()) }, onPick = vm::setStartupMode)
}

private fun StartupMode.label(): Int = when (this) {
    StartupMode.HOME -> R.string.mobile_startup_last_section
    StartupMode.LAST_CHANNEL -> R.string.settings_startup_last_channel
    StartupMode.FAVORITES -> R.string.settings_startup_favorites
    StartupMode.SPECIFIC_CHANNEL -> R.string.settings_startup_specific_channel
}

private fun ReminderMode.label(): Int = when (this) {
    ReminderMode.ASK -> R.string.settings_reminder_ask
    ReminderMode.SWITCH -> R.string.settings_reminder_switch
    ReminderMode.NOTIFY -> R.string.settings_reminder_notify
}
