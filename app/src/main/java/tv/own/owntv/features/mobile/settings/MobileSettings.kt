@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.content.AdultLock
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.MobileNav
import tv.own.owntv.features.mobile.MobileRoute
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileConfirm
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.start.PinSheet
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon

/** The settings a phone needs, on one page under headings. The rest of the TV's stay with the TV. */
@Composable
internal fun MobileSettings(vm: SettingsViewModel, live: LiveViewModel, nav: MobileNav, onSwitchProfile: () -> Unit) {
    var updating by remember { mutableStateOf(false) }
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MobileCard {
            MobileRow(stringResource(R.string.settings_playlists), { nav.open(MobileRoute.Playlists) }, icon = OwnTVIcon.PLAYLIST) { MobileChevron() }
            MobileRow(stringResource(R.string.mobile_guide), { nav.open(MobileRoute.Guides) }, icon = OwnTVIcon.EPG) { MobileChevron() }
            MobileRow(stringResource(R.string.recording_title), { nav.open(MobileRoute.Recordings) }, icon = OwnTVIcon.REC) { MobileChevron() }
            MobileRow(stringResource(R.string.more_profile_switch), onSwitchProfile, icon = OwnTVIcon.PERSON) { MobileChevron() }
            AdultRow(live)
        }
        AppearanceSettings(vm)
        PlayerSettings(vm) { nav.open(MobileRoute.Gestures) }
        WatchingSettings(vm)
        MobileCard(stringResource(R.string.settings_group_app)) {
            MobileRow(stringResource(R.string.settings_check_updates), { updating = true }, icon = OwnTVIcon.REFRESH) { MobileChevron() }
            SwitchRow(
                OwnTVIcon.DOWNLOADS, stringResource(R.string.settings_update_startup), vm.updateCheckOnStart, onChange = vm::setUpdateCheckOnStart,
            )
            HistoryRow(vm)
            MobileRow(
                stringResource(R.string.settings_about), null,
                line = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME) + " \u00b7 " + stringResource(R.string.mobile_alpha),
                icon = OwnTVIcon.INFO,
            )
        }
    }
    if (updating) MobileUpdateSheet(checkOnOpen = true) { updating = false }
}

/** Adult groups are out of every list until the PIN opens them, as on the TV. */
@Composable
private fun AdultRow(live: LiveViewModel) {
    val locked by AdultLock.locked.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    if (!AdultLock.isEnabled) return
    MobileRow(
        stringResource(if (locked) R.string.live_adult_open else R.string.live_adult_close),
        { if (locked) asking = true else live.lockAdult() },
        icon = OwnTVIcon.EYE_OFF,
    )
    if (asking) {
        PinSheet(
            stringResource(R.string.live_adult_pin_title), problem = if (wrong) stringResource(R.string.live_adult_pin_wrong) else null,
            onSubmit = { pin -> live.unlockAdult(pin) { ok -> wrong = !ok; if (ok) asking = false } },
        ) { asking = false; wrong = false }
    }
}

@Composable
private fun HistoryRow(vm: SettingsViewModel) {
    var choosing by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf<HistoryKind?>(null) }
    val title = stringResource(R.string.settings_clear_history)
    MobileRow(title, { choosing = true }, icon = OwnTVIcon.TRASH) { MobileChevron() }
    if (choosing) {
        MobileListSheet(title, { choosing = false }) { close ->
            HistoryKind.entries.forEach { kind -> item { MobileRow(stringResource(kind.label), { close { clearing = kind } }) } }
        }
    }
    clearing?.let { kind ->
        MobileConfirm(
            stringResource(R.string.settings_clear_history_confirm, stringResource(kind.label)), null, stringResource(R.string.common_delete),
            onConfirm = { vm.clearWatchHistory(kind.type) }, onDismiss = { clearing = null },
        )
    }
}

private enum class HistoryKind(val type: MediaType?, val label: Int) {
    LIVE(MediaType.LIVE, R.string.settings_history_live),
    MOVIES(MediaType.MOVIE, R.string.settings_history_movies),
    SERIES(MediaType.SERIES, R.string.settings_history_series),
    ALL(null, R.string.settings_history_all),
}
