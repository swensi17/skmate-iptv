package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/** Where the cursor is, for the panel it opened. */
internal enum class PanelCursor {
    INSIDE,

    /** In the side menu, which opens beside the panel and leads back to it. */
    IN_MENU,

    /** In a window the panel opened, or on the way back from one. */
    IN_WINDOW,

    /** A finger or a mouse has none: a tap beside the panel or Back closes it. */
    NONE,

    /** In the list, the buttons, the programme, or nowhere at all. */
    AWAY,
    ;

    /** The whole rule: a panel is open only while the cursor is there. */
    val keepsOpen: Boolean get() = this != AWAY
}

internal fun panelCursor(
    isInside: Boolean,
    isInMenu: Boolean,
    isInWindow: Boolean,
    isByHand: Boolean,
): PanelCursor = when {
    isInside -> PanelCursor.INSIDE
    isInMenu -> PanelCursor.IN_MENU
    isInWindow -> PanelCursor.IN_WINDOW
    isByHand -> PanelCursor.NONE
    else -> PanelCursor.AWAY
}

/**
 * Brings the cursor into a panel that has just opened and closes the panel once the cursor is out of it. A slow box may
 * have nothing to put the cursor on in the first frame, so [onEnter] is asked again on every frame, [LAND_FRAMES] at
 * most. One that asked once left the panel open with the cursor under it, and no key could close it.
 */
@Suppress("FunctionNaming")
@Composable
internal fun PanelFollowsCursor(isOpen: Boolean, cursor: () -> PanelCursor, onEnter: () -> Unit, onLeft: () -> Unit) {
    val now by rememberUpdatedState(cursor)
    val enter by rememberUpdatedState(onEnter)
    val left by rememberUpdatedState(onLeft)
    LaunchedEffect(isOpen) {
        if (!isOpen) return@LaunchedEffect
        withFrameNanos { }
        if (now() != PanelCursor.INSIDE) enter()
        var isThere = awaitStay({ now() }) { enter() }
        while (isThere) {
            snapshotFlow { now() }.first { !it.keepsOpen }
            // Between two rows, or on its way from the menu, the cursor may be nowhere for a moment.
            isThere = awaitStay({ now() })
        }
        left()
    }
}

/** True once the cursor is where the panel may stay open, false when [LAND_FRAMES] have gone by without it. */
private suspend fun awaitStay(now: () -> PanelCursor, onFrame: () -> Unit = {}): Boolean {
    repeat(LAND_FRAMES) {
        if (now().keepsOpen) return true
        withFrameNanos { }
        if (!now().keepsOpen) onFrame()
    }
    return now().keepsOpen
}

/** The menu beside the panel goes the same way: open with the cursor already back in the list, it is told to leave. */
@Suppress("FunctionNaming")
@Composable
internal fun MenuFollowsCursor(isOpen: Boolean, isInList: () -> Boolean, onLeft: () -> Unit) {
    val now by rememberUpdatedState(isInList)
    val left by rememberUpdatedState(onLeft)
    LaunchedEffect(isOpen) {
        if (!isOpen) return@LaunchedEffect
        snapshotFlow { now() }.collectLatest { isAway ->
            if (!isAway) return@collectLatest
            repeat(LAND_FRAMES) { withFrameNanos { } }
            left()
        }
    }
}

internal const val LAND_FRAMES = 30
