@file:Suppress("FunctionNaming")

package tv.own.owntv.features.mobile.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import tv.own.owntv.features.live.ChannelsLook
import tv.own.owntv.features.live.LookInks
import tv.own.owntv.features.live.LookPaint
import tv.own.owntv.features.live.LookSizes
import tv.own.owntv.features.live.LookSwitch
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.features.mobile.player.Dock
import tv.own.owntv.features.mobile.player.DockPrefs
import tv.own.owntv.features.mobile.player.dockFor
import tv.own.owntv.ui.stage.LightFocusFill
import tv.own.owntv.ui.stage.SheetFocusFill
import tv.own.owntv.ui.stage.focusFrameLook
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette

private const val COLUMNS_FROM = 600f
private const val WIDEST_TYPE = 1.3f
private const val CHOSEN_GROUND = 0.14f

/** What a window has room for. Beside its docked channel a tablet has the programme already. */
internal fun looksFor(widthDp: Float, heightDp: Float, fontScale: Float, docks: Boolean): List<ChannelsLook> {
    val isDocked = docks && dockFor(widthDp, heightDp) != Dock.NONE
    val isWide = widthDp >= COLUMNS_FROM * fontScale.coerceIn(1f, WIDEST_TYPE)
    return ChannelsLook.entries.filter { it != ChannelsLook.COLUMNS || (isWide && !isDocked) }
}

internal val phoneLooks: List<ChannelsLook>
    @Composable
    @ReadOnlyComposable
    get() {
        val window = LocalWindowInfo.current.containerDpSize
        return looksFor(window.width.value, window.height.value, LocalDensity.current.fontScale, DockPrefs.on)
    }

/** The look in use: a phone stood upright shows the list where its columns have no room. */
internal fun List<ChannelsLook>.shown(chosen: ChannelsLook): ChannelsLook =
    if (chosen in this) chosen else ChannelsLook.LIST

/** The switch over the channels: a mark for each look. */
@Composable
internal fun MobileLooks(
    looks: List<ChannelsLook>,
    now: ChannelsLook,
    onPick: (ChannelsLook) -> Unit,
    modifier: Modifier = Modifier,
) {
    val feel = rememberTouch()
    val palette = LocalStagePalette.current
    LookSwitch(
        now, looks,
        LookSizes(
            DpSize(if (looks.size < ChannelsLook.entries.size) 148.dp else 200.dp, 44.dp),
            pad = 2.dp, mark = 22.dp, trayRadius = 12.dp, radius = 10.dp, touch = 48.dp,
        ),
        LookPaint(
            tray = palette.controlFill, rest = mobileAccent.copy(alpha = CHOSEN_GROUND),
            lit = if (palette.isLight) LightFocusFill else SheetFocusFill,
            inks = LookInks(mobileAccent, palette.muted),
            onLit = LookInks(StagePalette.Light.text, StagePalette.Light.muted),
            frame = focusFrameLook(),
        ),
        onPick = {
            feel(MobileHaptics.TICK)
            onPick(it)
        },
        modifier,
    )
}
