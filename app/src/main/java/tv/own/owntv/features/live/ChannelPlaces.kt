package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import tv.own.owntv.core.database.entity.ChannelEntity

/**
 * Where the channels of one list stand. A step goes to a neighbour of the channel asked about last, and a row that takes
 * the focus tells its own place ([at]), so the list is looked through only for a channel nobody has named a place for: once
 * as a list opens, not on every press. For the interface thread.
 */
internal class ChannelPlaces(val channels: List<ChannelEntity>) {
    private var near = 0
    private var absent: Long? = null

    /** The place of the channel [id], or -1: it is not in this list. */
    fun of(id: Long?): Int {
        if (id == null || id == absent) return NONE
        val at = (near - 1..near + 1).firstOrNull { channels.getOrNull(it)?.id == id }
            ?: channels.indexOfFirst { it.id == id }
        if (at == NONE) absent = id else near = at
        return at
    }

    operator fun contains(id: Long?): Boolean = of(id) != NONE

    /** The channel at [place] is about to be asked about. */
    fun at(place: Int) {
        near = place
    }

    private companion object {
        const val NONE = -1
    }
}

/** Two lists are the same only when they are one: comparing the channels of two long ones costs more than a walk. */
private class ItsOwn(val list: List<ChannelEntity>) {
    override fun equals(other: Any?) = other is ItsOwn && other.list === list
    override fun hashCode() = System.identityHashCode(list)
}

/** The places in [channels], kept while the list is the same one. */
@Composable
internal fun rememberPlaces(channels: List<ChannelEntity>): ChannelPlaces =
    remember(ItsOwn(channels)) { ChannelPlaces(channels) }
