package tv.own.owntv.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import tv.own.owntv.core.settings.ChNavLimits
import tv.own.owntv.core.settings.RemoteShortcutAction

/** What a list shows now: its first whole row, how many whole rows there are and how many entries stand in one. */
internal data class PageView(val first: Int, val rows: Int, val perRow: Int = 1) {
    /** The entries on screen: how far one page goes. */
    val entries: Int get() = maxOf(rows, 1) * maxOf(perRow, 1)
}

/** What a list tells the keys that page it. */
internal data class PagedList(
    val isFocused: () -> Boolean,
    val lastIndex: () -> Int,
    /** The entry under the cursor. */
    val current: () -> Int,
    val onJump: (Int) -> Unit,
    /** What the list shows now: a press goes one screen on, unless the viewer set a number of their own. */
    val view: () -> PageView? = { null },
    /**
     * False: a held key does not go to the list's ends. On the huge "All" list a jump to the last of 170 thousand
     * entries is pointless and janks; paging stays.
     */
    val jumps: () -> Boolean = { true },
    /** A job for the entry under the cursor (favourite, its programme); false leaves it to the app. */
    val onRowAction: (RemoteShortcutAction, Int) -> Boolean = { _, _ -> false },
)

/** [perRow]: entries drawn in one row of the list (the channels as tiles). */
internal fun LazyListState.pageView(perRow: Int = 1): PageView {
    val info = layoutInfo
    val whole = info.visibleItemsInfo.filter {
        it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset
    }
    return PageView(whole.firstOrNull()?.index ?: firstVisibleItemIndex, whole.size, perRow)
}

internal fun LazyGridState.pageView(): PageView {
    val info = layoutInfo
    val whole = info.visibleItemsInfo.filter {
        it.offset.y >= info.viewportStartOffset && it.offset.y + it.size.height <= info.viewportEndOffset
    }
    val columns = info.visibleItemsInfo.maxOfOrNull { it.column + 1 } ?: 1
    return PageView((whole.firstOrNull()?.index ?: 0) / columns, whole.distinctBy { it.row }.size, columns)
}

/** How far one press goes: the viewer's own number, else what the list shows at once. */
internal fun pageStep(skip: Int, view: PageView?): Int = when {
    skip > ChNavLimits.PAGE -> skip
    view != null -> view.entries
    else -> ChNavLimits.DEFAULT_SKIP
}

/**
 * The entry a paging [action] lands on, never past either end; [current] itself where there is nowhere to go or the
 * list is too long to jump to its end ([jumps] false).
 */
internal fun pageTarget(action: RemoteShortcutAction, current: Int, last: Int, step: Int, jumps: Boolean): Int {
    val to = when (action) {
        RemoteShortcutAction.PAGE_TOWARD_FIRST -> current - step
        RemoteShortcutAction.PAGE_TOWARD_LAST -> current + step
        RemoteShortcutAction.JUMP_TO_FIRST -> if (jumps) 0 else current
        RemoteShortcutAction.JUMP_TO_LAST -> if (jumps) last else current
        else -> current
    }
    return to.coerceIn(0, maxOf(last, 0))
}

/**
 * The row to put at the top so that the cursor, going from row [from] to row [to], stays at the same height: the next
 * page then starts where this one ended and no row is passed unseen. A cursor out of sight lands on the first row.
 */
internal fun PageView.firstAfter(from: Int, to: Int): Int {
    val seen = from in first until first + rows
    return if (seen) (first + to - from).coerceAtLeast(0) else to
}

/** The entry nearest to [index] that [fits], looked for in the direction of the step first; null when none does. */
internal fun nearestFit(index: Int, last: Int, forward: Boolean, fits: (Int) -> Boolean): Int? {
    val after = (index..last).firstOrNull(fits)
    val before = (index downTo 0).firstOrNull(fits)
    return if (forward) after ?: before else before ?: after
}

/** Pages the list so that the cursor's row [from] becomes [to] at the same height. */
internal suspend fun LazyListState.pageTo(from: Int, to: Int) {
    runCatching { scrollToItem(pageView().firstAfter(from, to)) }
}

/** The same in a grid, by entries: whole rows move, the cursor keeps its column as far as the step allows. */
internal suspend fun LazyGridState.pageTo(from: Int, to: Int) {
    val view = pageView()
    runCatching { scrollToItem(view.firstAfter(from / view.perRow, to / view.perRow) * view.perRow) }
}
