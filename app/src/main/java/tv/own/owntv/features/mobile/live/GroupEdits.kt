@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.live

import tv.own.owntv.core.customize.CustomizedCategory
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem

/** This group in [rail]: by its key, or by its name after a refresh of the playlist numbered the groups anew. */
private fun LiveRailItem.nowIn(rail: List<LiveRailItem>): LiveKey? =
    (rail.firstOrNull { it.key == key } ?: rail.firstOrNull { title != null && it.title == title && it.providerName == providerName })?.key

/**
 * Where to go from [selected], which has left the list: to the one that followed it in [before], or with nothing
 * after it to the one that stood over it. Null while it is still there, or when it never was.
 */
internal fun instead(before: List<LiveRailItem>, rail: List<LiveRailItem>, selected: LiveKey): LiveKey? {
    val at = before.indexOfFirst { it.key == selected }
    if (at < 0 || rail.any { it.key == selected }) return null
    return before.drop(at).firstNotNullOfOrNull { it.nowIn(rail) }
        ?: before.take(at).asReversed().firstNotNullOfOrNull { it.nowIn(rail) }
        ?: rail.firstOrNull()?.key
}

/**
 * The groups as they stand in the list, each with the keys it is made of: [merged], the same name in several
 * playlists is one group there, and whatever is done to it is done to all of them.
 */
internal fun groupBlocks(rows: List<CustomizedCategory>, merged: Boolean): List<List<CustomizedCategory>> =
    rows.groupBy { row -> if (merged && row.categoryId != null) row.displayName.trim().lowercase() to true else row.key to false }.values.toList()

/** The keys of [blocks] with the one holding [key] moved one place up or down, or null at the end of the way. */
internal fun <T> List<List<T>>.stepped(up: Boolean, isMoved: (T) -> Boolean): List<T>? {
    val at = indexOfFirst { it.any(isMoved) }
    val to = if (up) at - 1 else at + 1
    if (at < 0 || to !in indices) return null
    return toMutableList().apply { add(to, removeAt(at)) }.flatten()
}

/** The order the list shows: the groups moved by hand first, the others as in the playlist. */
private fun List<String>.shownFrom(natural: List<String>): List<String> = filter { it in natural } + natural.filterNot { it in this }

/** Whether [keys] stand somewhere else than the playlist has them. */
internal fun isMoved(order: List<String>, natural: List<String>, keys: Set<String>): Boolean =
    order.any { it in keys } && order.shownFrom(natural) != placeBack(order, natural, keys).shownFrom(natural)

/**
 * [order] with [keys] where the playlist has them: after the nearest group before them. Taking them out of it would
 * not do: whatever is not in the order comes after everything that is.
 */
internal fun placeBack(order: List<String>, natural: List<String>, keys: Set<String>): List<String> {
    if (order.none { it in keys }) return order
    val result = order.filterNot { it in keys }.toMutableList()
    natural.forEachIndexed { at, key ->
        if (key !in keys) return@forEachIndexed
        val before = natural.take(at).lastOrNull { it in result }
        val first = result.indexOfFirst { it in natural }.coerceAtLeast(0)
        result.add(if (before == null) first else result.indexOf(before) + 1, key)
    }
    val ours = result.filter { it in natural }
    // Nothing is moved any more: no order is kept, and a new group of the playlist comes in its own place.
    return if (ours == natural.take(ours.size)) result.filterNot { it in natural } else result
}
