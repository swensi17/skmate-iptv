@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.live.ListPrefs
import tv.own.owntv.features.mobile.live.RowSize
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon

/** How the lists of channels look and what two taps do there. */
@Composable
internal fun MobileRowsSettings(vm: SettingsViewModel, onBack: () -> Unit) = MobileFullPage(stringResource(R.string.tel_rows), onBack) {
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MobileCard {
            PickRow(OwnTVIcon.TEXT_SIZE, stringResource(R.string.settings_size), ListPrefs.size, RowSize.entries, { stringResource(it.label()) }, onPick = ListPrefs::resize)
            SwitchRow(OwnTVIcon.EPG, stringResource(R.string.tel_row_programme), ListPrefs.programme, onChange = ListPrefs::showProgramme)
            SwitchRow(OwnTVIcon.LIST, stringResource(R.string.settings_quick_channel_numbers), vm.directTune, onChange = vm::setDirectTune)
        }
        MobileCard(modifier = Modifier.padding(top = 12.dp)) {
            SwitchRow(
                OwnTVIcon.STAR, stringResource(R.string.mobile_gesture_double), ListPrefs.doubleTap, stringResource(R.string.content_add_favourite),
                onChange = ListPrefs::useDoubleTap,
            )
        }
    }
}

private fun RowSize.label(): Int = when (this) {
    RowSize.SMALL -> R.string.settings_subtitle_small
    RowSize.NORMAL -> R.string.settings_subtitle_normal
    RowSize.LARGE -> R.string.settings_subtitle_large
}
