package tv.own.owntv.features.live

import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.parseLiveKey
import tv.own.owntv.core.live.serialize

/** "channel id|list", the form the last played channel and its list are stored in. */
internal fun watchedRecord(channelId: Long, key: LiveKey): String = "$channelId|${key.serialize()}"

/** The list in [record], or null when it is empty or belongs to another channel. */
internal fun watchedKey(record: String, channelId: Long): LiveKey? {
    if (record.substringBefore('|') != channelId.toString()) return null
    return recordedKey(record)
}

/** The list in [record], whichever channel it was written for. */
internal fun recordedKey(record: String): LiveKey? = parseLiveKey(record.substringAfter('|', ""))

/**
 * The list the last played channel was watched from, written at every tune and read at the next start.
 *
 * While a start brings that channel back ([begin] to [end]) the record stays as it is: the channel plays before
 * its list is read, and a box switched off in between came back to all channels, that time and every time after.
 */
internal class WatchedList(
    private val read: suspend () -> String,
    private val write: suspend (String) -> Unit,
) {
    private var returning: Long? = null

    fun begin(channelId: Long) { returning = channelId }

    fun end() { returning = null }

    /** [channelId] is still on its way back to its list: nothing else was tuned since. */
    fun brings(channelId: Long): Boolean = returning == channelId

    suspend fun record(): String = read()

    /** [channelId] is tuned from the list [key]; null when it is not in the player's list. */
    suspend fun tuned(channelId: Long, key: LiveKey?) {
        if (brings(channelId)) return
        end()
        write(key?.let { watchedRecord(channelId, it) }.orEmpty())
    }
}
