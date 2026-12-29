package tv.own.owntv.features.live

import androidx.compose.foundation.lazy.LazyListState

/** Where ▲ or ▼ takes the cursor of the channel list. */
internal sealed interface ListStep {
    /** Onto the channel at [index]. */
    data class Row(val index: Int) : ListStep

    /** Off the first channel, to the buttons over the list: the search, the order, the guide view. */
    data object Tools : ListStep

    /** Nowhere: the last channel of a list that does not loop. */
    data object Stay : ListStep
}

/**
 * ▲ ([up]) or ▼ from the channel at [from] of [count]. ▲ on the first one always leads to the buttons over the list,
 * in a looping list ([cyclic]) too: it went to the last channel there, and the buttons could not be reached. From them
 * one more ▲ closes the circle, see [overTools].
 */
internal fun listStep(from: Int, count: Int, up: Boolean, cyclic: Boolean, held: Boolean): ListStep = when {
    up && from > 0 -> ListStep.Row(from - 1)
    up -> ListStep.Tools
    from + 1 < count -> ListStep.Row(from + 1)
    cyclic && !held && count > 1 -> ListStep.Row(0)
    else -> ListStep.Stay
}

/**
 * How far a list scrolls for the row the cursor goes to: just enough to show it with one more row of room past it.
 * The row takes [offset] to [offset] + [size] of a list seen from [start] to [end]; [step] is a row with its gap.
 */
internal fun stepScroll(offset: Int, size: Int, step: Float, start: Int, end: Int): Float = when {
    offset - step < start -> offset - step - start
    offset + size + step > end -> offset + size + step - end
    else -> 0f
}

/** [stepScroll] for the row at [index] as the list stands now; a row not laid out yet is one step away. */
internal fun LazyListState.scrollFor(index: Int): Float {
    val info = layoutInfo
    val step = ((info.visibleItemsInfo.firstOrNull()?.size ?: 0) + info.mainAxisItemSpacing).toFloat()
    val row = info.visibleItemsInfo.firstOrNull { it.index == index }
        ?: return if (index > (info.visibleItemsInfo.lastOrNull()?.index ?: 0)) step else -step
    return stepScroll(row.offset, row.size, step, info.viewportStartOffset, info.viewportEndOffset)
}

/** ▲ on the buttons over the list: the last channel of a looping list, else none; none too while the key is held. */
internal fun overTools(count: Int, cyclic: Boolean, held: Boolean): Int? =
    (count - 1).takeIf { cyclic && !held && count > 1 }
