@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.device.Device
import tv.own.owntv.device.DeviceMode
import tv.own.owntv.device.label
import tv.own.owntv.features.mobile.kit.MobileGroup
import tv.own.owntv.features.settings.LanguageSettingsViewModel
import tv.own.owntv.features.settings.SettingsViewModel

@Composable
internal fun AppearanceSettings(vm: SettingsViewModel) {
    MobileGroup(stringResource(R.string.settings_group_appearance))
    ChoiceRow(stringResource(R.string.settings_theme), vm.themeMode, ThemeMode.entries, { stringResource(it.label()) }, vm::setThemeMode)
    ChoiceRow(stringResource(R.string.settings_accent), vm.accent, AccentColor.entries, { stringResource(it.label()) }) {
        // A colour of the viewer's own stands over the presets until it is cleared.
        vm.setCustomAccent("")
        vm.setAccent(it)
    }
    LanguageRow()
    val context = LocalContext.current
    ChoiceRow(stringResource(R.string.settings_device_mode), Device.mode, DeviceMode.entries, { stringResource(it.label()) }) {
        Device.choose(context, it)
    }
}

@Composable
private fun LanguageRow() {
    val language: LanguageSettingsViewModel = koinViewModel()
    val tag by language.currentTag.collectAsStateWithLifecycle()
    ChoiceRow(
        stringResource(R.string.settings_language), tag, listOf(SupportedLocales.SYSTEM_DEFAULT_TAG) + language.pickerRows.map { it.languageTag },
        { code -> language.pickerRows.firstOrNull { it.languageTag == code }?.endonym ?: stringResource(R.string.settings_language_system_default) },
        language::setLocale,
    )
}

private fun ThemeMode.label(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.settings_theme_system
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.OLED -> R.string.settings_theme_oled
}

private fun AccentColor.label(): Int = when (this) {
    AccentColor.TEAL -> R.string.settings_accent_teal
    AccentColor.BLUE -> R.string.settings_accent_blue
    AccentColor.VIOLET -> R.string.settings_accent_violet
    AccentColor.GREEN -> R.string.settings_accent_green
    AccentColor.AMBER -> R.string.settings_accent_amber
    AccentColor.INK -> R.string.settings_accent_ink
}
