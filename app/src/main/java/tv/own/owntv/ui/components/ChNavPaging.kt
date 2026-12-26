package tv.own.owntv.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBinding
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.core.settings.RemoteShortcutPress

/**
 * Configurable remote paging for a browse panel (category rail OR item list/grid).
 * Factory bindings preserve the original CH+/CH− and rewind/fast-forward short/long-press behavior;
 * the Remote shortcuts screen can replace those buttons or assign paging to another delivered key.
 *
 * Everything only fires when [enabled] AND [PagedList.isFocused] (the pane this modifier is attached to must
 * currently hold focus). All jumps use the caller-supplied [PagedList.onJump] which is expected to call
 * `scrollToItem` (instant — never `animateScrollToItem`, which janks on low-end TVs over big skips)
 * and then request focus on the target row.
 *
 * A non-paging shortcut pressed while this pane has focus is forwarded to the shell dispatcher. This
 * lets a custom Guide/Search/etc. binding override a former paging key without two actions firing.
 */
internal fun Modifier.chNavPaging(enabled: Boolean, upSkip: Int, downSkip: Int, list: PagedList): Modifier = composed {
    val remote = LocalRemoteShortcuts.current
    if (!enabled || !remote.enabled) return@composed this

    // Handle the key directly here instead of nesting remoteShortcutHandler (another composed
    // modifier) around the category/content focus groups. The nested modifier invalidated focus on
    // the two-pane Live TV, Movies and Series screens.
    var activeKeyCode by remember { mutableIntStateOf(android.view.KeyEvent.KEYCODE_UNKNOWN) }
    var pressedAt by remember { mutableStateOf(0L) }

    onPreviewKeyEvent { event ->
        val keyCode = event.nativeKeyEvent.keyCode
        val keyBindings = RemoteShortcutBindings.inList(remote.bindings, keyCode)
        if (!list.isFocused() || keyBindings.isEmpty()) return@onPreviewKeyEvent false

        when (event.type) {
            KeyEventType.KeyDown -> {
                if (activeKeyCode != keyCode) {
                    activeKeyCode = keyCode
                    pressedAt = event.nativeKeyEvent.eventTime
                }
                true
            }
            KeyEventType.KeyUp -> {
                if (activeKeyCode != keyCode) return@onPreviewKeyEvent false
                activeKeyCode = android.view.KeyEvent.KEYCODE_UNKNOWN
                val heldLong = event.nativeKeyEvent.eventTime - pressedAt >= PAGING_LONG_PRESS_MS
                keyBindings.forPress(heldLong)?.let { action ->
                    if (!list.run(action, upSkip, downSkip)) remote.dispatch(action)
                }
                true
            }
            else -> activeKeyCode == keyCode
        }
    }
}

/** A held key with nothing of its own for holding does what a brief press does. */
private fun List<RemoteShortcutBinding>.forPress(heldLong: Boolean): RemoteShortcutAction? {
    val short = firstOrNull { it.press == RemoteShortcutPress.SHORT }
    val long = firstOrNull { it.press == RemoteShortcutPress.LONG }.takeIf { heldLong }
    return (long ?: short)?.action
}

/** False: not a list's job, the app does it. */
private fun PagedList.run(action: RemoteShortcutAction, upSkip: Int, downSkip: Int): Boolean {
    val from = current()
    if (!action.isPaging) return onRowAction(action, from)
    val skip = if (action == RemoteShortcutAction.PAGE_TOWARD_FIRST) upSkip else downSkip
    val target = pageTarget(action, from, lastIndex(), pageStep(skip, view()), jumps())
    if (lastIndex() >= 0 && target != from) onJump(target)
    return true
}

private const val PAGING_LONG_PRESS_MS = 600L

/**
 * Helper for screens that hold a [LazyListState]: scroll instantly to [index] and (optionally) request
 * focus after a one-frame wait so the target row is composed. Mirrors the restore pattern already used
 * for player-return focus (e.g. LiveScreen.restoreToContextRow).
 */
fun CoroutineScope.jumpLazyListTo(
    listState: LazyListState,
    index: Int,
    /** The row the cursor leaves: the new one then stands at the same height instead of at the top. */
    from: Int? = null,
    focus: (suspend () -> Unit)? = null,
) = launch {
    if (from == null) runCatching { listState.scrollToItem(index) } else listState.pageTo(from, index)
    if (focus != null) {
        withFrameNanos { } // wait one frame so the row is laid out
        runCatching { focus() }
    }
}
