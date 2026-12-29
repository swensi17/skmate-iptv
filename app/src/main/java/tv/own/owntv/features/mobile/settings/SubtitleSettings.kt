@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.settings.SUB_COLOR_PRESETS
import tv.own.owntv.features.settings.SUB_SIZES
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.audioLangName
import tv.own.owntv.features.settings.langName
import tv.own.owntv.features.settings.languageOptions
import tv.own.owntv.features.settings.nearestSubSize
import tv.own.owntv.features.settings.subOpacityLabel
import tv.own.owntv.features.settings.subtitlePositionName
import tv.own.owntv.ui.components.OwnTVIcon

@Suppress("MagicNumber")
private val Grounds = listOf(SubtitleStyle.OPACITY_DEFAULT, 0, 25, 50, 75, 100)

/** The languages asked for first, and how subtitles look. The same settings the TV has. */
@Composable
internal fun MobileSubtitleSettings(vm: SettingsViewModel, onBack: () -> Unit) = MobileFullPage(stringResource(R.string.settings_group_sound_subtitles), onBack) {
    val own by vm.subtitleStyleEnabled.collectAsStateWithLifecycle()
    MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MobileCard {
            ChoiceRow(
                OwnTVIcon.AUDIO, stringResource(R.string.settings_preferred_audio_language), vm.preferredAudioLang, languageOptions(withOriginal = true).map { it.first },
                { audioLangName(it) }, onPick = vm::setPreferredAudioLang,
            )
            ChoiceRow(
                OwnTVIcon.LANGUAGE, stringResource(R.string.settings_preferred_subtitle_language), vm.preferredSubLang, languageOptions(withOriginal = false).map { it.first },
                { langName(it) }, onPick = vm::setPreferredSubLang,
            )
        }
        MobileCard(stringResource(R.string.settings_subtitle_appearance)) {
            SwitchRow(OwnTVIcon.SUBTITLE, stringResource(R.string.settings_subtitle_customize), own, onChange = vm::setSubtitleStyleEnabled)
            if (own) LookRows(vm)
        }
    }
}

@Composable
private fun LookRows(vm: SettingsViewModel) {
    val size by vm.subtitleScaleExo.collectAsStateWithLifecycle()
    PickRow(
        OwnTVIcon.TEXT_SIZE, stringResource(R.string.settings_subtitle_size), nearestSubSize(size).first, SUB_SIZES.map { it.first },
        { scale -> stringResource(nearestSubSize(scale).second) },
    ) {
        // Which player shows the picture is not the viewer's concern on a phone: both get the same.
        vm.setSubtitleScaleExo(it)
        vm.setSubtitleScaleMpv(it)
    }
    ChoiceRow(
        OwnTVIcon.PALETTE, stringResource(R.string.settings_subtitle_color_short), vm.subtitleColor, listOf(SubtitleStyle.COLOR_DEFAULT) + SUB_COLOR_PRESETS.map { it.second },
        { hex -> SUB_COLOR_PRESETS.firstOrNull { it.second == hex }?.let { stringResource(it.first) } ?: if (SubtitleStyle.hasColor(hex)) hex.uppercase() else stringResource(R.string.settings_subtitle_default) },
        { hex -> if (SubtitleStyle.hasColor(hex)) Box(Modifier.padding(end = 14.dp).size(20.dp).background(Color(SubtitleStyle.colorArgb(hex)), CircleShape)) },
        onPick = vm::setSubtitleColor,
    )
    ChoiceRow(
        OwnTVIcon.ASPECT, stringResource(R.string.settings_subtitle_position_short), vm.subtitlePosition, listOf(SubtitleStyle.Position.DEFAULT) + SubtitleStyle.Position.ANCHORS,
        { subtitlePositionName(it) }, onPick = vm::setSubtitlePosition,
    )
    ChoiceRow(
        OwnTVIcon.LAYERS, stringResource(R.string.settings_subtitle_background_transparency), vm.subtitleBgOpacity, Grounds, { subOpacityLabel(it) }, onPick = vm::setSubtitleBgOpacity,
    )
}
