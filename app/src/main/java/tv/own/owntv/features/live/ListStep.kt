package tv.own.owntv.features.live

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
 * ▲ ([up]) or ▼ from the channel at [from] of [count]. A looping list ([cyclic]) is the viewer's own choice: a press
 * goes round both ways, and the [held] ▲ leads to the buttons over the list, as a press does without it.
 */
internal fun listStep(from: Int, count: Int, up: Boolean, cyclic: Boolean, held: Boolean): ListStep = when {
    up && from > 0 -> ListStep.Row(from - 1)
    up && cyclic && !held && count > 1 -> ListStep.Row(count - 1)
    up -> ListStep.Tools
    from + 1 < count -> ListStep.Row(from + 1)
    cyclic && !held && count > 1 -> ListStep.Row(0)
    else -> ListStep.Stay
}

/** ▲ on the buttons over the list: the last channel of a looping list, else none; none too while the key is held. */
internal fun overTools(count: Int, cyclic: Boolean, held: Boolean): Int? =
    (count - 1).takeIf { cyclic && !held && count > 1 }
