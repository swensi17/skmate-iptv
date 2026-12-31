package tv.own.owntv.features.live

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import tv.own.owntv.features.shell.components.RAIL_SLIDE_MS
import tv.own.owntv.ui.theme.MotionPrefs

/** The categories slide in with the menu and leave with it. */
internal const val SHEET_SLIDE_MS = RAIL_SLIDE_MS
internal const val SHEET_HIDE_MS = SHEET_SLIDE_MS

/**
 * With the light look they are there in one frame. So large a panel on its way cost a weak box more frames than it had:
 * nine in ten were late, against eight without the way. The menu, a narrow strip, still slides.
 */
internal fun sheetComes(): EnterTransition {
    val time = MotionPrefs.dur(SHEET_SLIDE_MS)
    if (time == 0) return EnterTransition.None
    return slideInHorizontally(tween(time, easing = FastOutSlowInEasing)) { -it }
}

internal fun sheetGoes(): ExitTransition {
    val time = MotionPrefs.dur(SHEET_HIDE_MS)
    if (time == 0) return ExitTransition.None
    return slideOutHorizontally(tween(time, easing = FastOutSlowInEasing)) { -it }
}

/**
 * Whether the open category is drawn chosen though the focus is still on its way: a sheet opens a frame or two before
 * the focus is in it, and a bar that comes after is a jerk. From [landing] until the focus has been in the list for
 * long enough to draw the bar itself.
 */
@Composable
internal fun isLitAhead(landing: Boolean, hasFocus: Boolean): Boolean {
    var isLanded by remember(landing) { mutableStateOf(!landing) }
    LaunchedEffect(landing, hasFocus) {
        if (!hasFocus) return@LaunchedEffect
        repeat(FRAMES_TO_LIGHT) { withFrameNanos { } }
        isLanded = true
    }
    return !isLanded
}

/** Before the list is measured: item [index], of [key], in sight, or the focus would bring it there at a jump. */
internal fun LazyListState.standsWith(key: Any, index: Int) {
    val seen = layoutInfo
    val item = seen.visibleItemsInfo.firstOrNull { it.key == key }
    val isInSight = if (seen.totalItemsCount == 0) {
        index < FIRST_ROWS
    } else {
        item != null && item.offset >= seen.viewportStartOffset && item.offset + item.size <= seen.viewportEndOffset
    }
    if (!isInSight) requestScrollToItem((index - 1).coerceAtLeast(0))
}

private const val FRAMES_TO_LIGHT = 2

/** They fit under the heading of a list that has not been shown yet. */
private const val FIRST_ROWS = 10
