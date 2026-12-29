package tv.own.owntv.player

import android.content.Context
import java.security.MessageDigest

/**
 * The picture height chosen for a channel in the player's Quality menu, so the channel opens at it next time.
 * Nothing is kept for a channel left on Auto. A key may be an address with the subscriber's login in it: only a
 * hash of it is stored.
 */
internal class ChannelQuality(private val read: (String) -> Int, private val write: (String, Int?) -> Unit) {

    fun of(channel: String): Int? = read(hash(channel)).takeIf { it > 0 }

    /** [height] null: back to Auto. */
    fun remember(channel: String, height: Int?) {
        if (channel.isNotEmpty()) write(hash(channel), height?.takeIf { it > 0 })
    }

    private fun hash(channel: String): String = MessageDigest.getInstance("SHA-256").digest(channel.toByteArray())
        .take(HASH_BYTES).joinToString("") { "%02x".format(it) }

    companion object {
        private const val PREFS = "live_quality_channel"
        private const val HASH_BYTES = 12

        fun of(context: Context): ChannelQuality {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return ChannelQuality({ prefs.getInt(it, 0) }) { key, height ->
                prefs.edit().apply { if (height == null) remove(key) else putInt(key, height) }.apply()
            }
        }
    }
}
