package tv.own.owntv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

/**
 * Shared per-item focus-target selection for the paged Movies/Series/Live lists and grids:
 * bind the FocusRequester to the item the context menu was opened on, else the last-selected
 * item, else the first item — so "restore focus to id X, else first item" is expressed once
 * instead of copy-pasted per screen/branch.
 */
fun Modifier.gridFocusTarget(
    itemId: Long,
    index: Int,
    contextId: Long?,
    contextFocus: FocusRequester,
    selectedId: Long?,
    selectedFocus: FocusRequester,
    firstItemFocus: FocusRequester,
): Modifier = when {
    itemId == contextId -> focusRequester(contextFocus)
    itemId == selectedId -> focusRequester(selectedFocus)
    index == 0 -> focusRequester(firstItemFocus)
    else -> this
}

/**
 * [id] when it is the one [target] holds, else null, for a grid or list item. Read this way a step of the cursor
 * redraws the two items it concerns; the bare id captured by the list redrew every item on screen.
 */
@Composable
fun rememberTargetId(target: State<Long?>, id: Long): Long? {
    val isTarget by remember(target, id) { derivedStateOf { target.value == id } }
    return if (isTarget) id else null
}
