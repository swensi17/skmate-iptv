package tv.own.owntv.features.live

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.LookMark
import tv.own.owntv.ui.stage.LightFocusFill
import tv.own.owntv.ui.stage.SheetFocusFill
import tv.own.owntv.ui.stage.focusFrameLook
import tv.own.owntv.ui.stage.roomFor
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.ChannelViewPrefs
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp

/** The ways to see the channels and what is on them, in the order of the switch. The names are stored on a phone. */
enum class ChannelsLook(@param:StringRes val label: Int, internal val mark: LookMark) {
    TILES(R.string.guide_view_tiles, LookMark.TILES),
    LIST(R.string.settings_view_list, LookMark.LIST),

    /** The channels and, beside them, the programme of the one under the cursor. */
    COLUMNS(R.string.guide_view_columns, LookMark.COLUMNS),

    /** The channels by the hours. */
    GRID(R.string.settings_view_grid, LookMark.HOURS),
}

/** On a TV the looks are kept by three settings older than this switch: they still can be set one by one. */
internal fun channelsLook(view: SettingsRepository.LiveView, columns: Boolean, mode: Int): ChannelsLook = when {
    view == SettingsRepository.LiveView.GUIDE -> ChannelsLook.GRID
    columns -> ChannelsLook.COLUMNS
    mode == ChannelViewPrefs.TILES -> ChannelsLook.TILES
    else -> ChannelsLook.LIST
}

internal suspend fun SettingsRepository.lookAtChannels(look: ChannelsLook) {
    if (look == ChannelsLook.GRID) return setChannelsLook(SettingsRepository.LiveView.GUIDE, columns = null)
    ChannelViewPrefs.useTiles(look == ChannelsLook.TILES)
    setChannelsLook(SettingsRepository.LiveView.LIST, columns = look == ChannelsLook.COLUMNS)
}

/** The switch over the channels and over the grid. */
@Suppress("FunctionNaming")
@Composable
internal fun LookTools(
    now: ChannelsLook,
    looks: List<ChannelsLook>,
    onPick: (ChannelsLook) -> Unit,
    modifier: Modifier = Modifier,
    keys: LookKeys? = null,
) {
    val palette = LocalStagePalette.current
    val mark = textIcon(MARK.mpx)
    LookSwitch(
        now, looks,
        LookSizes(
            DpSize((mark + (CELL - MARK).mpx) * looks.size + (2 * PAD).mpx, roomFor(HEIGHT.mpx, TYPE.mpxSp)),
            PAD.mpx, mark, TRAY_RADIUS.mpx, RADIUS.mpx,
        ),
        LookPaint(
            tray = palette.controlFill, rest = palette.segmentOn,
            lit = if (palette.isLight) LightFocusFill else SheetFocusFill,
            inks = LookInks(palette.text, palette.muted),
            onLit = LookInks(StagePalette.Light.text, StagePalette.Light.muted),
            frame = focusFrameLook(),
        ),
        onPick, modifier, keys,
    )
}

/** In design pixels. The radii are the bubble's own, not the theme's: it is meant to look like one. */
private const val HEIGHT = 52
private const val CELL = 56
private const val MARK = 24
private const val PAD = 4
private const val TRAY_RADIUS = 14
private const val RADIUS = 10
private const val TYPE = 18
