package tv.own.owntv.player

import android.content.Context
import tv.own.owntv.player.engine.VlcEngine

/**
 * Which player draws live channels. [AUTO]: libVLC, and the system player (ExoPlayer on the box's own decoders) for
 * a channel libVLC keeps dropping frames on or that is coded as fields ([FieldCoding]); [VLC] and [SYSTEM] pin one of them. Either way a channel the system
 * player cannot show goes back to libVLC. Read on every channel open, so a change needs no restart. A channel can have its own ([forChannel]).
 */
enum class LivePlayerChoice {
    AUTO, VLC, SYSTEM;

    companion object {
        fun of(context: Context): LivePlayerChoice =
            prefs(context).getString(KEY, null)?.let { saved -> entries.firstOrNull { it.name == saved } } ?: AUTO

        fun set(context: Context, choice: LivePlayerChoice) {
            prefs(context).edit().putString(KEY, choice.name).apply()
            if (choice == VLC) VlcEngine.want()
        }

        /** The viewer's own pick for one channel, over the one for all of them; null when it follows that one. */
        fun forChannel(context: Context, url: String): LivePlayerChoice? =
            channelPrefs(context).getString(hash(url), null)?.let { saved -> entries.firstOrNull { it.name == saved } }

        /** Pins the player for one channel; [AUTO] gives it back to the choice for all channels. */
        fun setForChannel(context: Context, url: String, choice: LivePlayerChoice) {
            val edit = channelPrefs(context).edit()
            if (choice == AUTO) edit.remove(hash(url)) else edit.putString(hash(url), choice.name)
            edit.apply()
            if (choice == VLC) VlcEngine.want()
        }

        /** Whether channels of this viewer play on libVLC at all: a start need not build it otherwise. */
        fun usesVlc(context: Context): Boolean = of(context) != SYSTEM || channelPrefs(context).all.values.any { it == VLC.name }

        /** What draws [url]: its own pick, else the one for all channels. */
        fun effective(context: Context, url: String): LivePlayerChoice = forChannel(context, url) ?: of(context)

        private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private fun channelPrefs(context: Context) =
            context.applicationContext.getSharedPreferences(CHANNEL_PREFS, Context.MODE_PRIVATE)

        // Addresses carry the subscriber's login: only a hash of each is kept.
        private fun hash(url: String): String = java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .take(HASH_BYTES).joinToString("") { "%02x".format(it) }

        private const val PREFS = "live_player"
        private const val CHANNEL_PREFS = "live_player_channel"
        private const val KEY = "choice"
        private const val HASH_BYTES = 12
    }
}
