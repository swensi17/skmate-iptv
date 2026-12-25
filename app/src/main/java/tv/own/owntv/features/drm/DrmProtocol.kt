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
    const val PART = 500

    fun hello(language: String, prefs: String?, last: Long?, category: String): String = JSONObject()
        .put("t", "hello").put("language", language).put("prefs", prefs ?: JSONObject.NULL)
        .put("last", last?.let { JSONObject().put("id", it.toString()).put("category", category) } ?: JSONObject.NULL)
        .toString()

    /** The whole list in parts; the page shows it once [lists] follows. */
    fun channels(list: List<ChannelEntity>, logo: (ChannelEntity) -> String?): List<String> {
        if (list.isEmpty()) return listOf(part(0, 0, JSONArray()))
        return list.chunked(PART).mapIndexed { n, some ->
            val rows = JSONArray()
            some.forEach { rows.put(JSONArray().put(it.id.toString()).put(it.name).put(logo(it).orEmpty()).put(it.archiveDays)) }
            part(n * PART, list.size, rows)
        }
    }

    private fun part(from: Int, total: Int, rows: JSONArray) =
        JSONObject().put("t", "channels").put("from", from).put("total", total).put("list", rows).toString()

    fun lists(categories: List<DrmCategory>, playlists: List<DrmPlaylist>, loading: Boolean): String {
        val cats = JSONArray()
        categories.forEach { c ->
            val items = c.items?.let { all -> JSONArray().also { out -> all.forEach(out::put) } }
            cats.put(JSONObject().put("key", c.key).put("label", c.label).put("items", items ?: JSONObject.NULL))
        }
        val lists = JSONArray()
        playlists.forEach { lists.put(JSONObject().put("id", it.id.toString()).put("name", it.name).put("active", it.active)) }
        return JSONObject().put("t", "lists").put("categories", cats).put("playlists", lists).put("loading", loading).toString()
    }

    fun play(p: DrmPlay, moment: Long, at: Long): String {
        val play = JSONObject().put("phase", p.phase).put("id", p.channel?.toString() ?: JSONObject.NULL)
            .put("category", p.category).put("paused", p.paused).put("archive", p.archive?.json() ?: JSONObject.NULL)
        p.size?.let { play.put("size", it) }
        p.error?.let { play.put("error", it) }
        return JSONObject().put("t", "play").put("play", play).put("moment", moment).put("at", at).toString()
    }

    fun now(list: Map<Long, Pair<DrmProgramme?, DrmProgramme?>>): String {
        val out = JSONObject()
        list.forEach { (id, n) ->
            out.put(id.toString(), JSONArray().put(n.first?.json() ?: JSONObject.NULL).put(n.second?.json() ?: JSONObject.NULL))
        }
        return JSONObject().put("t", "now").put("list", out).toString()
    }

    fun day(channel: Long, list: List<DrmProgramme>): String {
        val rows = JSONArray()
        list.forEach { rows.put(it.json()) }
        return JSONObject().put("t", "day").put("id", channel.toString()).put("list", rows).toString()
    }

    fun details(n: Int, text: String?): String =
        JSONObject().put("t", "details").put("n", n).also { o -> text?.takeIf(String::isNotBlank)?.let { o.put("text", it) } }.toString()

    fun tracks(n: Int, list: List<Triple<String, String, Boolean>>): String {
        val rows = JSONArray()
        list.forEach { (id, label, on) -> rows.put(JSONObject().put("id", id).put("label", label).put("on", on)) }
        return JSONObject().put("t", "tracks").put("n", n).put("list", rows).toString()
    }

    fun zoom(n: Int, name: String): String = JSONObject().put("t", "zoom").put("n", n).put("name", name).toString()

    fun key(name: String, down: Boolean, repeat: Boolean): String =
        JSONObject().put("t", "key").put("key", name).put("down", down).put("repeat", repeat).toString()

    fun suspend(on: Boolean): String = JSONObject().put("t", "suspend").put("on", on).toString()
}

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
    data class Picture(val box: DrmBox?) : DrmAsk
    data class Want(val channels: List<Long>) : DrmAsk
    data class Day(val channel: Long) : DrmAsk
    data class Details(val n: Int, val channel: Long, val start: Long) : DrmAsk
    data class Favorite(val channel: Long) : DrmAsk
    data class Playlist(val id: Long) : DrmAsk
    data object Reload : DrmAsk
    data class Prefs(val text: String) : DrmAsk
    data class Settings(val playlists: Boolean) : DrmAsk
    data object Leave : DrmAsk
    data object Exit : DrmAsk

    companion object {
        private const val PREFS_MAX = 20_000
        private const val WANT_MAX = 60

        fun of(text: String): DrmAsk? = runCatching { read(JSONObject(text)) }.getOrNull()

        private fun read(o: JSONObject): DrmAsk? = when (o.getString("t")) {
            "ready" -> Ready
            "failed" -> Failed(o.optString("message"))
            "open" -> Open(id(o), o.getString("category"))
            "openAt" -> OpenAt(id(o), o.getLong("at"), o.getBoolean("exact"))
            "live" -> Live
            "pause" -> Pause(o.getBoolean("on"))
            "restart" -> Restart
            "zoom" -> Zoom(o.getInt("n"))
            "tracks" -> Tracks(o.getInt("n"), o.getString("kind") == "audio")
            "pickTrack" -> PickTrack(o.getString("kind") == "audio", if (o.isNull("id")) null else o.getString("id").toInt())
            "picture" -> Picture(if (o.isNull("box")) null else box(o))
            "want" -> o.getJSONArray("ids").let { ids -> Want((0 until minOf(ids.length(), WANT_MAX)).map { ids.getString(it).toLong() }) }
            "day" -> Day(id(o))
            "details" -> Details(o.getInt("n"), id(o), o.getLong("start"))
            "favorite" -> Favorite(id(o))
            "playlist" -> Playlist(id(o))
            "reload" -> Reload
            "prefs" -> o.getString("text").takeIf { it.length <= PREFS_MAX }?.let(::Prefs)
            "settings" -> Settings(o.getString("page") == "playlists")
            "leave" -> Leave
            "exit" -> Exit
            else -> null
        }

        private fun id(o: JSONObject): Long = o.getString("id").toLong()

        private fun box(o: JSONObject): DrmBox? {
            val b = o.getJSONObject("box")
            val w = o.getDouble("width").toFloat()
            val h = o.getDouble("height").toFloat()
            if (w <= 0f || h <= 0f) return null
            fun share(name: String, of: Float) = (b.getDouble(name).toFloat() / of).coerceIn(0f, 1f)
            return DrmBox(share("x", w), share("y", h), share("w", w), share("h", h)).takeIf { it.width > 0f && it.height > 0f }
        }
    }
}

internal data class DrmBox(val left: Float, val top: Float, val width: Float, val height: Float)

/** The remote's keys the design knows; the others stay the app's and the system's (volume, home). */
internal fun drmKeyOf(code: Int): String? = when (code) {
    KeyEvent.KEYCODE_DPAD_UP -> "up"
    KeyEvent.KEYCODE_DPAD_DOWN -> "down"
    KeyEvent.KEYCODE_DPAD_LEFT -> "left"
    KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> "ok"
    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> "back"
    KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> "chUp"
    KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> "chDown"
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "playPause"
    KeyEvent.KEYCODE_MEDIA_PLAY -> "play"
    KeyEvent.KEYCODE_MEDIA_PAUSE -> "pause"
    KeyEvent.KEYCODE_MEDIA_STOP -> "stop"
    KeyEvent.KEYCODE_MEDIA_REWIND -> "rewind"
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "forward"
    KeyEvent.KEYCODE_MEDIA_NEXT -> "next"
    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "prev"
    KeyEvent.KEYCODE_LAST_CHANNEL -> "last"
    KeyEvent.KEYCODE_INFO -> "info"
    KeyEvent.KEYCODE_MENU -> "menu"
    KeyEvent.KEYCODE_GUIDE -> "guide"
    KeyEvent.KEYCODE_PROG_RED -> "red"
    KeyEvent.KEYCODE_PROG_GREEN -> "green"
    KeyEvent.KEYCODE_PROG_YELLOW -> "yellow"
    KeyEvent.KEYCODE_PROG_BLUE -> "blue"
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> (code - KeyEvent.KEYCODE_0).toString()
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> (code - KeyEvent.KEYCODE_NUMPAD_0).toString()
    else -> null
}
