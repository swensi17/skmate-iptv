@file:Suppress("FunctionNaming")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import tv.own.owntv.device.Device
import tv.own.owntv.device.DeviceKind
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.kit.swallowTouches
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StagePalette

/** The whole screen lies sideways on a phone; a tablet stays as it is held. */
internal fun MobilePlayback.turnsPhone(): Boolean = expanded && !docks && Device.kind == DeviceKind.PHONE

/** What the picture stands on: the app under it is not seen, and not touched while the player [takes] the touches. */
@Composable
internal fun Backdrop(layout: PlayerLayout, takes: Boolean, modifier: Modifier) {
    val fill = if (layout == PlayerLayout.FULL) Color.Black else LocalStagePalette.current.page
    Box(Modifier.fillMaxSize().then(modifier).background(fill).then(if (takes) Modifier.swallowTouches() else Modifier))
}

/** The channels over the whole screen. */
@Composable
internal fun ChannelsOver(playback: MobilePlayback, state: PlayerState, layout: PlayerLayout) {
    if (layout != PlayerLayout.FULL || !state.channels || !playback.live) return
    CompositionLocalProvider(LocalStagePalette provides StagePalette.Dark) {
        PlayerChannelPanel(playback, playback::programmeOf) { state.channels = false }
    }
}
