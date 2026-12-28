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

/** ▲ on the buttons over the list: the last channel of a looping list, else none; none too while the key is held. */
internal fun overTools(count: Int, cyclic: Boolean, held: Boolean): Int? =
    (count - 1).takeIf { cyclic && !held && count > 1 }
