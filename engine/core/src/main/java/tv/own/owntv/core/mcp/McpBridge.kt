package tv.own.owntv.core.mcp

import org.json.JSONObject

/**
 * What the app registers so an assistant can run it like a remote and see it: the screen part (the shell: sections,
 * playing something, the search) and the device part (key presses, what is on the screen, a picture of it).
 */
object McpBridge {
    interface Shell {
        /** Opens a section; null when done, else why not. */
        fun navigate(section: String): String?

        /** Plays a channel, a movie or an episode the app lists; null when started, else why not. */
        fun play(kind: String, id: Long, seriesId: Long, positionMs: Long): String?

        /** Leaves the player the way Back does (stops playback, returns to the screen under it). */
        fun closePlayer()

        /** Types [query] into the channel search. */
        fun search(query: String): String?

        fun state(): JSONObject
    }

    interface Device {
        /** Presses [name] [count] times as the remote would; null when done, else why not. */
        suspend fun key(name: String, count: Int): String?

        /** What the screen shows: the focused element and the visible texts. */
        suspend fun screen(): JSONObject

        /** A small JPEG of the screen, base64: {mime, data, width, height}; null when it cannot be taken. */
        suspend fun screenshot(): JSONObject?

        fun volume(action: String): String?
    }

    @Volatile var shell: Shell? = null

    @Volatile var device: Device? = null
}
