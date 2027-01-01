@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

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
import tv.own.owntv.R
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.live.ListPrefs
import tv.own.owntv.features.mobile.live.RowSize
import tv.own.owntv.features.mobile.live.phoneLooks
import tv.own.owntv.features.mobile.live.rememberLogoFolderPicker
import tv.own.owntv.features.mobile.live.shown
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.logoFolderName
import tv.own.owntv.ui.components.OwnTVIcon

/** How the lists of channels look and what two taps do there. */
@Composable
internal fun MobileRowsSettings(vm: SettingsViewModel, onBack: () -> Unit) = MobileFullPage(stringResource(R.string.tel_rows), onBack) {
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MobileCard {
            val looks = phoneLooks
            PickRow(
                OwnTVIcon.GRID, stringResource(R.string.content_live_guide_view), looks.shown(ListPrefs.look), looks, { stringResource(it.label) },
                onPick = ListPrefs::lookAt,
            )
            PickRow(OwnTVIcon.TEXT_SIZE, stringResource(R.string.settings_size), ListPrefs.size, RowSize.entries, { stringResource(it.label()) }, onPick = ListPrefs::resize)
            SwitchRow(OwnTVIcon.EPG, stringResource(R.string.tel_row_programme), ListPrefs.programme, onChange = ListPrefs::showProgramme)
            SwitchRow(OwnTVIcon.LIST, stringResource(R.string.settings_quick_channel_numbers), vm.directTune, onChange = vm::setDirectTune)
        }
        MobileCard(modifier = Modifier.padding(top = 12.dp)) {
            LogoFolderRow(vm)
            SwitchRow(
                OwnTVIcon.FAVORITE, stringResource(R.string.mobile_gesture_double), ListPrefs.doubleTap, stringResource(R.string.content_add_favourite),
                onChange = ListPrefs::useDoubleTap,
            )
        }
    }
}

/** The folder whose pictures become the logos of the channels called the same. */
@Composable
private fun LogoFolderRow(vm: SettingsViewModel) {
    val place by vm.logoFolder.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val title = stringResource(R.string.logo_folder)
    val pick = rememberLogoFolderPicker(vm::setLogoFolder)
    MobileRow(title, { if (place.isBlank()) pick() else open = true }, line = logoFolderName(place), icon = OwnTVIcon.FOLDER) { MobileChevron() }
    if (open) {
        MobileListSheet(title, { open = false }) { close ->
            item { MobileRow(stringResource(R.string.logo_folder_pick), { close(pick) }, icon = OwnTVIcon.FOLDER) }
            item { MobileRow(stringResource(R.string.logo_folder_clear), { close { vm.setLogoFolder("") } }, icon = OwnTVIcon.CLOSE) }
        }
    }
}

private fun RowSize.label(): Int = when (this) {
    RowSize.SMALL -> R.string.settings_subtitle_small
    RowSize.NORMAL -> R.string.settings_subtitle_normal
    RowSize.LARGE -> R.string.settings_subtitle_large
}
