package tv.own.owntv.player

import android.content.Context

/**
 * Which player draws live channels. [AUTO]: libVLC, and the system player (ExoPlayer on the box's own decoders) for
 * a channel libVLC keeps dropping frames on; [VLC] and [SYSTEM] pin one of them. Either way a channel the system
 * player cannot show goes back to libVLC. Read on every channel open, so a change needs no restart.
 */
enum class LivePlayerChoice {
    AUTO, VLC, SYSTEM;

    companion object {
        fun of(context: Context): LivePlayerChoice =
            prefs(context).getString(KEY, null)?.let { saved -> entries.firstOrNull { it.name == saved } } ?: AUTO

        fun set(context: Context, choice: LivePlayerChoice) {
            prefs(context).edit().putString(KEY, choice.name).apply()
        }

        private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private const val PREFS = "live_player"
        private const val KEY = "choice"
    }
}
