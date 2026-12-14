package tv.own.owntv.features.live

import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.parseLiveKey
import tv.own.owntv.core.live.serialize

/** "channel id|list", the form the last played channel and its list are stored in. */
internal fun watchedRecord(channelId: Long, key: LiveKey): String = "$channelId|${key.serialize()}"

/** The list in [record], or null when it is empty or belongs to another channel. */
internal fun watchedKey(record: String, channelId: Long): LiveKey? {
    if (record.substringBefore('|') != channelId.toString()) return null
    return parseLiveKey(record.substringAfter('|', ""))
}
