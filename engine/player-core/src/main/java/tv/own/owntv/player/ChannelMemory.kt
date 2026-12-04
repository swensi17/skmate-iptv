package tv.own.owntv.player

import android.content.Context

/**
 * Channels this box needed something else for, kept across launches, so the next open starts on it straight
 * away: [software] — the hardware decoder froze the picture; [systemPlayer] — libVLC dropped frames on the box's
 * decoder and the system player plays the channel smoothly.
 *
 * Only a hash of each address is stored (addresses carry the subscriber's login), newest last, at most
 * [MAX_ENTRIES].
 */
internal class ChannelMemory private constructor(context: Context, name: String) {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val keys: LinkedHashSet<String> =
        LinkedHashSet(prefs.getString(KEY, "").orEmpty().split(SEP).filter { it.isNotEmpty() })

    @Synchronized
    operator fun contains(url: String): Boolean = hash(url) in keys

    @Synchronized
    fun remember(url: String) {
        val h = hash(url)
        keys.remove(h)
        keys += h
        while (keys.size > MAX_ENTRIES) keys.remove(keys.first())
        prefs.edit().putString(KEY, keys.joinToString(SEP)).apply()
    }

    @Synchronized
    fun forget(url: String) {
        if (keys.remove(hash(url))) prefs.edit().putString(KEY, keys.joinToString(SEP)).apply()
    }

    @Synchronized
    private fun forgetHashes(hashes: Set<String>) {
        if (keys.removeAll(hashes)) prefs.edit().putString(KEY, keys.joinToString(SEP)).apply()
    }

    private fun hash(url: String): String {
        val digest = java.security.MessageDigest.getInstance(ALGORITHM).digest(url.toByteArray())
        return digest.take(HASH_BYTES).joinToString("") { "%02x".format(it) }
    }

    companion object {
        fun software(context: Context) = ChannelMemory(context, SOFTWARE_PREFS)
        fun systemPlayer(context: Context) = ChannelMemory(context, SYSTEM_PLAYER_PREFS)

        /**
         * 2.8.4 sent every channel it read as coded as fields to the system player, which plays them as a slideshow
         * on some boxes. Those channels go back to libVLC once; the list of read channels goes with them.
         */
        fun dropFieldChecks(context: Context, system: ChannelMemory) {
            val checked = context.applicationContext.getSharedPreferences(FIELDS_CHECKED_PREFS, Context.MODE_PRIVATE)
            val hashes = checked.getString(KEY, null) ?: return
            system.forgetHashes(hashes.split(SEP).toSet())
            checked.edit().clear().apply()
        }

        private const val SOFTWARE_PREFS = "live_software_decode"
        private const val SYSTEM_PLAYER_PREFS = "live_system_player"
        private const val FIELDS_CHECKED_PREFS = "live_fields_checked"
        private const val KEY = "hashes"
        private const val SEP = ","
        private const val ALGORITHM = "SHA-256"
        private const val HASH_BYTES = 12
        private const val MAX_ENTRIES = 300
    }
}
