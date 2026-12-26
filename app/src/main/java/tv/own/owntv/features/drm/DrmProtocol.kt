package tv.own.owntv.features.drm

import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.DEFAULT_CATCHUP_DAYS

/*
 * What crosses the port between the app and the DRM design's page: JSON texts, nothing else. The page's side is
 * web/packages/drm/src/android/protocol.ts in the TV branch; a change here is a change there.
 */

/** Days of archive the design offers; 0 when the channel keeps none. */
internal val ChannelEntity.archiveDays: Int
    get() = if (!catchup) 0 else catchupDays.takeIf { it > 0 } ?: DEFAULT_CATCHUP_DAYS

/** A programme on the wire. */
internal data class DrmProgramme(val start: Long, val stop: Long, val title: String, val archive: Boolean) {
    fun json(): JSONArray = JSONArray().put(start).put(stop).put(title).put(if (archive) 1 else 0)
}

/** A category: [items] are places in the channel list, null for every channel. */
internal data class DrmCategory(val key: String, val label: String, val items: List<Int>?)

internal data class DrmPlaylist(val id: Long, val name: String, val active: Boolean)

/** The picture as the design shows it. */
internal data class DrmPlay(
    val phase: String,
    val channel: Long?,
    val category: String,
    val paused: Boolean = false,
    val archive: DrmProgramme? = null,
    val size: String? = null,
    val error: String? = null,
)

/** The app's messages to the page. */
internal object DrmSay {
    /** Channels in one message: a longer text would stop the page for a while on a weak box. */
    private const val PART = 500

    fun hello(language: String, prefs: String?, last: Long?, category: String, again: Boolean = false): String {
        val seen = last?.let { JSONObject().put("id", it.toString()).put("category", category) }
        return message("hello").put("language", language).put("prefs", prefs.orNull()).put("last", seen.orNull())
            .put("again", again).toString()
    }

    /** The whole list in parts; the page shows it once [lists] follows. */
    fun channels(list: List<ChannelEntity>, logo: (ChannelEntity) -> String?): List<String> {
        val parts = list.chunked(PART).ifEmpty { listOf(emptyList()) }
        return parts.mapIndexed { n, some ->
            val rows = some.array {
                JSONArray().put(it.id.toString()).put(it.name).put(logo(it).orEmpty()).put(it.archiveDays)
            }
            message("channels").put("from", n * PART).put("total", list.size).put("list", rows).toString()
        }
    }

    fun lists(categories: List<DrmCategory>, playlists: List<DrmPlaylist>, loading: Boolean): String {
        val rail = categories.array { c ->
            JSONObject().put("key", c.key).put("label", c.label).put("items", c.items?.array { it }.orNull())
        }
        val own = playlists.array {
            JSONObject().put("id", it.id.toString()).put("name", it.name).put("active", it.active)
        }
        return message("lists").put("categories", rail).put("playlists", own).put("loading", loading).toString()
    }

    /** [moment]: the time on the screen; [at]: when it was so. */
    fun play(p: DrmPlay, moment: Long, at: Long): String {
        // A null value takes its key out: size and error are there only when known.
        val play = JSONObject().put("phase", p.phase).put("id", p.channel?.toString().orNull())
            .put("category", p.category).put("paused", p.paused).put("archive", p.archive?.json().orNull())
            .put("size", p.size).put("error", p.error)
        return message("play").put("play", play).put("moment", moment).put("at", at).toString()
    }

    fun now(list: Map<Long, Pair<DrmProgramme?, DrmProgramme?>>): String {
        val rows = JSONObject()
        list.forEach { (id, n) ->
            rows.put(id.toString(), JSONArray().put(n.first?.json().orNull()).put(n.second?.json().orNull()))
        }
        return message("now").put("list", rows).toString()
    }

    fun day(channel: Long, list: List<DrmProgramme>): String =
        message("day").put("id", channel.toString()).put("list", list.array { it.json() }).toString()

    /** [next]: what follows the programme, ten at most. */
    fun details(n: Int, text: String?, next: List<DrmProgramme>): String =
        message("details").put("n", n).put("text", text?.ifBlank { null })
            .put("next", next.array { it.json() }).toString()

    /** The programmes of one of the channels asked for by [DrmAsk.Grid]. */
    fun grid(n: Int, channel: Long, list: List<DrmProgramme>): String =
        message("grid").put("n", n).put("id", channel.toString()).put("list", list.array { it.json() }).toString()

    /** Id, name and whether it is the one playing. */
    fun tracks(n: Int, list: List<Triple<String, String, Boolean>>): String {
        val rows = list.array { (id, label, on) -> JSONObject().put("id", id).put("label", label).put("on", on) }
        return message("tracks").put("n", n).put("list", rows).toString()
    }

    fun zoom(n: Int, name: String): String = message("zoom").put("n", n).put("name", name).toString()
}

/** What the remote says to the page. */
internal object DrmRemote {
    fun key(name: String, down: Boolean, repeat: Boolean): String =
        message("key").put("key", name).put("down", down).put("repeat", repeat).toString()

    /**
     * [on]: a screen of the app stands over the page. [text]: the app's text size, 1 is the usual one; [popup]: that
     * of its windows over the picture.
     */
    fun suspend(on: Boolean, text: Float, popup: Float): String =
        message("suspend").put("on", on).put("text", text.toDouble()).put("popup", popup.toDouble()).toString()
}

private fun message(type: String) = JSONObject().put("t", type)

private fun Any?.orNull(): Any = this ?: JSONObject.NULL

private fun <T> List<T>.array(of: (T) -> Any): JSONArray = JSONArray().also { out -> forEach { out.put(of(it)) } }

/** The page's messages to the app. Anything it does not know is null: the page asks for nothing beyond this list. */
internal sealed interface DrmAsk {
    data object Ready : DrmAsk
    data class Failed(val message: String) : DrmAsk
    data class Open(val channel: Long, val category: String) : DrmAsk
    data class OpenAt(val channel: Long, val at: Long, val exact: Boolean) : DrmAsk
    data object Live : DrmAsk
    data class Pause(val on: Boolean) : DrmAsk
    data object Restart : DrmAsk
    data class Zoom(val n: Int) : DrmAsk
    data class Tracks(val n: Int, val audio: Boolean) : DrmAsk
    data class PickTrack(val audio: Boolean, val id: Int?) : DrmAsk

    /** Where the picture goes, as shares of the page; null for the whole screen. */

    /** [open]: a page of the design stands over the picture. */
    data class Picture(val box: DrmBox?, val open: Boolean = true) : DrmAsk
    data class Want(val channels: List<Long>) : DrmAsk
    data class Day(val channel: Long) : DrmAsk
    data class Details(val n: Int, val channel: Long, val start: Long) : DrmAsk
    data class Favorite(val channel: Long) : DrmAsk

    /** The channel goes before [before] in its category, null for the end. */
    data class Move(val category: String, val channel: Long, val before: Long?) : DrmAsk
    data class MoveCategory(val category: String, val before: String?) : DrmAsk
    data class Hide(val channel: Long) : DrmAsk
    data class HideCategory(val category: String) : DrmAsk
    data class Grid(val n: Int, val channels: List<Long>, val from: Long, val to: Long) : DrmAsk
    data object Search : DrmAsk
    data class Playlist(val id: Long) : DrmAsk
    data object Reload : DrmAsk
    data class Prefs(val text: String) : DrmAsk
    data class Settings(val playlists: Boolean) : DrmAsk
    data object Leave : DrmAsk
    data object Exit : DrmAsk

    companion object {
        private const val PREFS_MAX = 20_000
        private const val WANT_MAX = 60

        private val READERS: Map<String, (JSONObject) -> DrmAsk?> = mapOf(
            "ready" to { _ -> Ready },
            "failed" to { o -> Failed(o.optString("message")) },
            "open" to { o -> Open(id(o), o.getString("category")) },
            "openAt" to { o -> OpenAt(id(o), o.getLong("at"), o.getBoolean("exact")) },
            "live" to { _ -> Live },
            "pause" to { o -> Pause(o.getBoolean("on")) },
            "restart" to { _ -> Restart },
            "zoom" to { o -> Zoom(o.getInt("n")) },
            "tracks" to { o -> Tracks(o.getInt("n"), audio(o)) },
            "pickTrack" to { o -> PickTrack(audio(o), if (o.isNull("id")) null else o.getString("id").toInt()) },
            "picture" to { o -> Picture(if (o.isNull("box")) null else box(o), o.optBoolean("open", true)) },
            "want" to { o -> Want(ids(o.getJSONArray("ids"))) },
            "day" to { o -> Day(id(o)) },
            "details" to { o -> Details(o.getInt("n"), id(o), o.getLong("start")) },
            "favorite" to { o -> Favorite(id(o)) },
            "move" to { o -> Move(o.getString("key"), id(o), before(o)?.toLong()) },
            "moveCategory" to { o -> MoveCategory(o.getString("key"), before(o)) },
            "hide" to { o -> Hide(id(o)) },
            "hideCategory" to { o -> HideCategory(o.getString("key")) },
            "grid" to { o -> Grid(o.getInt("n"), ids(o.getJSONArray("ids")), o.getLong("from"), o.getLong("to")) },
            "search" to { _ -> Search },
            "playlist" to { o -> Playlist(id(o)) },
            "reload" to { _ -> Reload },
            "prefs" to { o -> o.getString("text").takeIf { it.length <= PREFS_MAX }?.let(::Prefs) },
            "settings" to { o -> Settings(o.getString("page") == "playlists") },
            "leave" to { _ -> Leave },
            "exit" to { _ -> Exit },
        )

        fun of(text: String): DrmAsk? = runCatching {
            JSONObject(text).let { READERS[it.getString("t")]?.invoke(it) }
        }.getOrNull()

        private fun id(o: JSONObject): Long = o.getString("id").toLong()

        private fun before(o: JSONObject): String? = if (o.isNull("before")) null else o.getString("before")

        private fun audio(o: JSONObject): Boolean = o.getString("kind") == "audio"

        private fun ids(list: JSONArray): List<Long> =
            (0 until minOf(list.length(), WANT_MAX)).map { list.getString(it).toLong() }

        private fun box(o: JSONObject): DrmBox? {
            val b = o.getJSONObject("box")
            val w = o.getDouble("width")
            val h = o.getDouble("height")
            fun share(name: String, of: Double) = (b.getDouble(name) / of).toFloat().coerceIn(0f, 1f)
            return DrmBox(share("x", w), share("y", h), share("w", w), share("h", h))
                .takeIf { it.width > 0f && it.height > 0f }
        }
    }
}

internal data class DrmBox(val left: Float, val top: Float, val width: Float, val height: Float)

private val KEYS: Map<Int, String> = mapOf(
    KeyEvent.KEYCODE_DPAD_UP to "up",
    KeyEvent.KEYCODE_DPAD_DOWN to "down",
    KeyEvent.KEYCODE_DPAD_LEFT to "left",
    KeyEvent.KEYCODE_DPAD_RIGHT to "right",
    KeyEvent.KEYCODE_DPAD_CENTER to "ok",
    KeyEvent.KEYCODE_ENTER to "ok",
    KeyEvent.KEYCODE_NUMPAD_ENTER to "ok",
    KeyEvent.KEYCODE_BUTTON_A to "ok",
    KeyEvent.KEYCODE_BACK to "back",
    KeyEvent.KEYCODE_ESCAPE to "back",
    KeyEvent.KEYCODE_BUTTON_B to "back",
    KeyEvent.KEYCODE_CHANNEL_UP to "chUp",
    KeyEvent.KEYCODE_PAGE_UP to "chUp",
    KeyEvent.KEYCODE_CHANNEL_DOWN to "chDown",
    KeyEvent.KEYCODE_PAGE_DOWN to "chDown",
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "playPause",
    KeyEvent.KEYCODE_MEDIA_PLAY to "play",
    KeyEvent.KEYCODE_MEDIA_PAUSE to "pause",
    KeyEvent.KEYCODE_MEDIA_STOP to "stop",
    KeyEvent.KEYCODE_MEDIA_REWIND to "rewind",
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to "forward",
    KeyEvent.KEYCODE_MEDIA_NEXT to "next",
    KeyEvent.KEYCODE_MEDIA_PREVIOUS to "prev",
    KeyEvent.KEYCODE_LAST_CHANNEL to "last",
    KeyEvent.KEYCODE_INFO to "info",
    KeyEvent.KEYCODE_MENU to "menu",
    KeyEvent.KEYCODE_GUIDE to "guide",
    KeyEvent.KEYCODE_PROG_RED to "red",
    KeyEvent.KEYCODE_PROG_GREEN to "green",
    KeyEvent.KEYCODE_PROG_YELLOW to "yellow",
    KeyEvent.KEYCODE_PROG_BLUE to "blue",
)

/** The remote's keys the design knows; the others stay the app's and the system's (volume, home). */
internal fun drmKeyOf(code: Int): String? = KEYS[code] ?: when (code) {
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> (code - KeyEvent.KEYCODE_0).toString()
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> (code - KeyEvent.KEYCODE_NUMPAD_0).toString()
    else -> null
}
