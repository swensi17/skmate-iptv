package tv.own.owntv.features.live

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.shell.TvBoxNav
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageTool
import tv.own.owntv.ui.theme.ChannelViewPrefs

/** The ways to see the channels and what is on them, in the order of the switch. The names are stored on a phone. */
enum class ChannelsLook(@param:StringRes val label: Int, val icon: OwnTVIcon) {
    TILES(R.string.guide_view_tiles, OwnTVIcon.GRID),
    LIST(R.string.settings_view_list, OwnTVIcon.LIST),

    /** The channels and, beside them, the programme of the one under the cursor. */
    COLUMNS(R.string.guide_view_columns, OwnTVIcon.COLUMNS),

    /** The channels by the hours. */
    GRID(R.string.settings_view_grid, OwnTVIcon.EPG),
}

/** On a TV the looks are kept by three settings older than this switch: they still can be set one by one. */
internal fun channelsLook(view: SettingsRepository.LiveView, columns: Boolean, mode: Int): ChannelsLook = when {
    view == SettingsRepository.LiveView.GUIDE -> ChannelsLook.GRID
    columns -> ChannelsLook.COLUMNS
    mode == ChannelViewPrefs.TILES -> ChannelsLook.TILES
    else -> ChannelsLook.LIST
}

internal suspend fun SettingsRepository.lookAtChannels(look: ChannelsLook) {
    if (look != ChannelsLook.GRID) {
        ChannelViewPrefs.useTiles(look == ChannelsLook.TILES)
        setPlayerPanelColumns(look == ChannelsLook.COLUMNS)
    }
    setLiveView(if (look == ChannelsLook.GRID) SettingsRepository.LiveView.GUIDE else SettingsRepository.LiveView.LIST)
}

/** The switch over the channels and over the grid: a mark for each look, the one in use with its name if [isNamed]. */
@Suppress("FunctionNaming")
@Composable
internal fun LookTools(now: ChannelsLook, looks: List<ChannelsLook>, isNamed: Boolean, onPick: (ChannelsLook) -> Unit) {
    looks.forEach { look ->
        val isOn = look == now
        val name = stringResource(look.label)
        StageTool(
            text = null, value = name.takeIf { isOn && isNamed }, icon = look.icon,
            onClick = { if (!isOn) onPick(look) }, boxed = TvBoxNav && isOn, valueAccent = isOn,
            modifier = Modifier.semantics {
                contentDescription = name
                selected = isOn
            },
        )
    }
}
