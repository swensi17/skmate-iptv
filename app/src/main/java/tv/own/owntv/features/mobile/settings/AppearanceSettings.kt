@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.theme.colours
import tv.own.owntv.device.Device
import tv.own.owntv.device.DeviceMode
import tv.own.owntv.device.label
import tv.own.owntv.features.mobile.MobileNav
import tv.own.owntv.features.mobile.MobileRoute
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.player.Dock
import tv.own.owntv.features.mobile.player.DockPrefs
import tv.own.owntv.features.mobile.player.dockFor
import tv.own.owntv.features.settings.LanguageSettingsViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.label
import tv.own.owntv.features.title.rememberTrailerAble
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.isGrey
import tv.own.owntv.ui.theme.primary

@Composable
internal fun AppearanceSettings(vm: SettingsViewModel, nav: MobileNav) {
    val theme by vm.themeMode.collectAsStateWithLifecycle()
    MobileCard(stringResource(R.string.settings_group_appearance)) {
        ChoiceRow(
            OwnTVIcon.THEME, stringResource(R.string.settings_theme), vm.themeMode, ThemeMode.entries, { it.colours?.title ?: stringResource(it.label()) }, onPick = vm::setThemeMode,
        )
        ChoiceRow(OwnTVIcon.PALETTE, stringResource(R.string.settings_accent), vm.accent, AccentColor.entries, { it.title(theme) }, { AccentMark(it, theme) }) {
            // A colour of the viewer's own stands over the presets until it is cleared.
            vm.setCustomAccent("")
            vm.setAccent(it)
        }
        MobileRow(stringResource(R.string.tel_tags), { nav.open(MobileRoute.Tags) }, icon = OwnTVIcon.LAYERS) { MobileChevron() }
        MobileRow(stringResource(R.string.tel_rows), { nav.open(MobileRoute.Rows) }, icon = OwnTVIcon.LIST) { MobileChevron() }
        LanguageRow()
        MobileRow(stringResource(R.string.mobile_bar), { nav.open(MobileRoute.Bar) }, icon = OwnTVIcon.TILES) { MobileChevron() }
        PickRow(
            OwnTVIcon.LAYERS, stringResource(R.string.look_title), DevicePerf.look, DevicePerf.Look.entries,
            { stringResource(it.label) }, onPick = DevicePerf::pick,
        )
        MobileRow(stringResource(R.string.mobile_motion), { nav.open(MobileRoute.Motion) }, icon = OwnTVIcon.MOTION) { MobileChevron() }
        val window = LocalConfiguration.current
        if (dockFor(window.screenWidthDp.toFloat(), window.screenHeightDp.toFloat()) != Dock.NONE) {
            SwitchRow(OwnTVIcon.LIVE_TV, stringResource(R.string.mobile_dock), DockPrefs.on, stringResource(R.string.mobile_dock_line), DockPrefs::set)
        }
        FilmRows(vm)
        val context = LocalContext.current
        PickRow(OwnTVIcon.PHONE, stringResource(R.string.settings_device_mode), Device.mode, DeviceMode.entries, { stringResource(it.label()) }) {
            Device.choose(context, it)
        }
    }
}

/** What Films and Series show besides the playlist itself. */
@Composable
private fun FilmRows(vm: SettingsViewModel) {
    val trailer by vm.filmTrailer.collectAsStateWithLifecycle()
    SwitchRow(OwnTVIcon.LIST_GRID, stringResource(R.string.settings_film_picks), vm.filmPicks, onChange = vm::setFilmPicks)
    if (rememberTrailerAble()) {
        SwitchRow(OwnTVIcon.MOVIES, stringResource(R.string.settings_film_trailer), trailer != false, onChange = vm::setFilmTrailer)
    }
}

/** The colour itself says more than its name. The neutral one is white or black by the theme, as everywhere on a phone. */
@Composable
private fun AccentMark(accent: AccentColor, theme: ThemeMode) {
    val own = theme.colours?.takeIf { accent == AccentColor.INK }?.let { Color(it.accent) }
    val color = own ?: accent.primary(isDark = !LocalStagePalette.current.isLight).let { if (it.isGrey()) StageColors.Text else it }
    Box(Modifier.padding(end = 14.dp).size(22.dp).background(color, CircleShape))
}

@Composable
private fun LanguageRow() {
    val language: LanguageSettingsViewModel = koinViewModel()
    val tag by language.currentTag.collectAsStateWithLifecycle()
    PickRow(
        OwnTVIcon.LANGUAGE, stringResource(R.string.settings_language), tag,
        listOf(SupportedLocales.SYSTEM_DEFAULT_TAG) + language.pickerRows.map { it.languageTag },
        { code -> language.pickerRows.firstOrNull { it.languageTag == code }?.endonym ?: stringResource(R.string.settings_language_system_default) },
        onPick = language::setLocale,
    )
}

private fun ThemeMode.label(): Int = when (this) {
    ThemeMode.DARK -> R.string.settings_theme_dark
    ThemeMode.LIGHT -> R.string.settings_theme_light
    ThemeMode.OLED -> R.string.settings_theme_oled
    else -> R.string.settings_theme_system
}

/** A colour theme comes with an accent of its own, in place of the neutral one. */
@Composable
private fun AccentColor.title(theme: ThemeMode): String =
    theme.colours?.title?.takeIf { this == AccentColor.INK } ?: stringResource(label())

private fun AccentColor.label(): Int = when (this) {
    AccentColor.TEAL -> R.string.settings_accent_teal
    AccentColor.BLUE -> R.string.settings_accent_blue
    AccentColor.VIOLET -> R.string.settings_accent_violet
    AccentColor.GREEN -> R.string.settings_accent_green
    AccentColor.AMBER -> R.string.settings_accent_amber
    AccentColor.INK -> R.string.settings_accent_ink
}
