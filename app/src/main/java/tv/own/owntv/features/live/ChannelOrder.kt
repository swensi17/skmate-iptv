package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.ui.components.MoveOrderOverlay

/** Whether a list's channels can be put in the viewer's own order: all channels, recent and archive have none. */
internal fun LiveKey?.keepsOwnOrder(): Boolean =
    this is LiveKey.Folder || this is LiveKey.Custom || this == LiveKey.Favorites

/** Whether a channel of this list can be put into a category: from all channels it is added, not taken away. */
internal fun LiveKey?.leadsToCategory(): Boolean = keepsOwnOrder() || this == LiveKey.All

/** A channel's place in its list, changed over the picture; the list is read again once the order is stored. */
@Suppress("FunctionNaming")
@Composable
internal fun PlayerChannelOrder(vm: LiveViewModel, channel: ChannelEntity, key: LiveKey?, onDone: () -> Unit) {
    val move by vm.moveState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (key != null) vm.enterMoveMode(channel, key, overPlayer = true).join()
        // Nothing to move within: the panel gets the remote back.
        if (vm.moveState.value == null) onDone()
    }
    val open = move?.takeIf { it.overPlayer } ?: return
    MoveOrderOverlay(
        title = stringResource(R.string.content_reorder_channel),
        itemNames = open.items.map { it.name },
        activeIndex = open.activeIndex,
        onMove = vm::move,
        onCommit = {
            val stored = vm.commitMove()
            scope.launch {
                stored?.join()
                key?.let { vm.loadChannelsForCategory(it, keepOpen = true) }
                onDone()
            }
        },
        onCancel = { vm.cancelMove(); onDone() },
    )
}
