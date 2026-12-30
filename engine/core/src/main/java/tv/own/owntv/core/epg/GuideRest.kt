package tv.own.owntv.core.epg

import android.content.Context

/**
 * Remembers a guide that turned out to have none of the playlists' channels. It never counts as downloaded, so every
 * launch took it for overdue: the whole file again, and a core busy reading it while the first screen came up.
 *
 * The automatic refresh leaves it alone for [REST_MS], unless the channels asked for have changed since. Anything the
 * user presses goes through.
 */
internal class GuideRest(context: Context) {
    private val notes = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun hasNone(storeId: Long, url: String, needed: Set<String>, now: Long) {
        notes.edit().putString(storeId.toString(), note(url, needed, now)).apply()
    }

    fun isResting(storeId: Long, url: String, needed: Set<String>, now: Long): Boolean =
        isResting(notes.getString(storeId.toString(), null), url, needed, now)

    companion object {
        private const val FILE = "guide_rest"
        private const val REST_MS = 24 * 3_600_000L

        fun note(url: String, needed: Set<String>, now: Long): String = "$now|${asked(url, needed)}"

        fun isResting(note: String?, url: String, needed: Set<String>, now: Long): Boolean {
            val at = note?.substringBefore('|')?.toLongOrNull() ?: return false
            // A note from the future means the clock was moved.
            return now - at in 0 until REST_MS && note.substringAfter('|') == asked(url, needed)
        }

        private fun asked(url: String, needed: Set<String>) = "${url.hashCode()}|${needed.size}|${needed.hashCode()}"
    }
}
