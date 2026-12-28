package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.settings.SettingsRepository

/** The way to the docked picture from a channel's menu: before it, the only one was a tile deep in the player. */
@Stable
internal class MiniPlayerDoor {
    /** Plays the channel in the corner; the shell sets it. */
    var onOpen: (ChannelEntity) -> Unit = {}

    fun open(channel: ChannelEntity) = onOpen(channel)
}

/** Null where there is no shell to dock a picture in. */
internal val LocalMiniPlayerDoor = staticCompositionLocalOf<MiniPlayerDoor?> { null }

/**
 * The door for [LocalMiniPlayerDoor]. Asked for by name, the picture is docked even where the mini player was
 * switched [off]: that switch goes on first, or the shell would close the picture the moment it is docked.
 */
@Composable
internal fun rememberMiniPlayerDoor(
    settings: SettingsRepository,
    off: Boolean,
    dock: (ChannelEntity) -> Unit,
): MiniPlayerDoor {
    val door = remember { MiniPlayerDoor() }
    val scope = rememberCoroutineScope()
    val isOff = rememberUpdatedState(off)
    val docks = rememberUpdatedState(dock)
    SideEffect {
        door.onOpen = { channel ->
            scope.launch {
                if (isOff.value) {
                    settings.setMiniPlayerStyle(SettingsRepository.MiniPlayerStyle.FLOATING)
                    snapshotFlow { isOff.value }.first { !it }
                }
                docks.value(channel)
            }
        }
    }
    return door
}
