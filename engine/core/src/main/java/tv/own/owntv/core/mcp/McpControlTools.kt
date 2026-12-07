package tv.own.owntv.core.mcp

import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.uispec.SduiCatalog

/**
 * The remote control for an assistant: open a section, play something, press keys, type a search, read what is on the
 * screen and look at it. Everything goes through the app's own paths, so the app's rules (hidden channels, locks) hold.
 */
internal class McpControlTools(
    private val settings: SettingsRepository,
    private val channelDao: ChannelDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val sourceDao: SourceDao,
) {
    private fun err(message: String) = JSONObject().put("error", message)

    private fun ok(extra: JSONObject = JSONObject()) = extra.put("done", true)

    private val offline = "the screen is not ready: open SkMate on the TV and try again"

    fun navigate(args: JSONObject): JSONObject {
        val shell = McpBridge.shell ?: return err(offline)
        val section = args.optString("screen").trim().uppercase()
        if (section !in SduiCatalog.SECTIONS) return err("screen is one of ${SduiCatalog.SECTIONS.joinToString()}")
        return shell.navigate(section)?.let(::err) ?: ok(JSONObject().put("screen", section))
    }

    suspend fun play(args: JSONObject): JSONObject {
        val shell = McpBridge.shell ?: return err(offline)
        val kind = args.optString("kind").trim().lowercase()
        val id = args.optLong("id", 0L)
        if (id <= 0L) return err("id is needed: from search_channels (channels) or find_titles (movies, series, episodes)")
        val profile = settings.activeProfileId.first().takeIf { it >= 0 } ?: return err("no active profile")
        val sources = sourceDao.sourceIdsForProfile(profile)
        val seconds = args.optLong("position_seconds", 0L).coerceAtLeast(0L)
        val problem = when (kind) {
            "channel" -> if (channelDao.getById(id)?.sourceId in sources) shell.play(kind, id, 0L, 0L) else "no such channel"
            "movie" -> if (movieDao.getById(id)?.sourceId in sources) shell.play(kind, id, 0L, seconds * MS) else "no such movie"
            "episode" -> {
                val series = args.optLong("series_id", 0L)
                when {
                    series <= 0L -> "series_id is needed for an episode"
                    seriesDao.getSeriesById(series)?.sourceId !in sources -> "no such series"
                    seriesDao.getEpisodeById(id)?.seriesId != series -> "no such episode"
                    else -> shell.play(kind, id, series, seconds * MS)
                }
            }
            else -> "kind is channel, movie or episode"
        }
        return problem?.let(::err) ?: ok(JSONObject().put("playing", "$kind $id"))
    }

    suspend fun findTitles(args: JSONObject): JSONObject {
        val query = args.optString("query").trim()
        if (query.length < 2) return err("query: at least 2 characters")
        val profile = settings.activeProfileId.first().takeIf { it >= 0 } ?: return err("no active profile")
        val sources = sourceDao.sourceIdsForProfile(profile)
        val limit = args.optInt("limit", DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)
        val out = JSONArray()
        return when (args.optString("kind", "movie").lowercase()) {
            "movie" -> {
                movieDao.searchList(query, sources, limit).forEach { m ->
                    out.put(JSONObject().put("id", m.id).put("name", m.name).put("year", m.year ?: JSONObject.NULL))
                }
                JSONObject().put("movies", out)
            }
            "series" -> {
                seriesDao.searchList(query, sources, limit).forEach { s -> out.put(JSONObject().put("id", s.id).put("name", s.name)) }
                JSONObject().put("series", out)
            }
            else -> err("kind is movie or series")
        }
    }

    suspend fun listEpisodes(args: JSONObject): JSONObject {
        val id = args.optLong("series_id", 0L)
        if (id <= 0L) return err("series_id is needed: from find_titles")
        val profile = settings.activeProfileId.first().takeIf { it >= 0 } ?: return err("no active profile")
        if (seriesDao.getSeriesById(id)?.sourceId !in sourceDao.sourceIdsForProfile(profile)) return err("no such series")
        val out = JSONArray()
        seriesDao.episodesBySeriesOnce(id).take(MAX_EPISODES).forEach { e ->
            out.put(JSONObject().put("id", e.id).put("season", e.seasonNumber).put("episode", e.episodeNumber).put("name", e.name))
        }
        return JSONObject().put("episodes", out)
    }

    suspend fun playerControl(args: JSONObject): JSONObject {
        val action = args.optString("action").trim().lowercase()
        val device = McpBridge.device ?: return err(offline)
        return when (action) {
            "close" -> {
                val shell = McpBridge.shell ?: return err(offline)
                shell.closePlayer()
                ok()
            }
            "volume_up", "volume_down", "mute" -> device.volume(action)?.let(::err) ?: ok()
            else -> {
                val key = PLAYER_KEYS[action] ?: return err("action is one of close, ${PLAYER_KEYS.keys.joinToString()}, volume_up, volume_down, mute")
                device.key(key, args.optInt("count", 1).coerceIn(1, MAX_PRESSES))?.let(::err) ?: ok()
            }
        }
    }

    suspend fun pressKey(args: JSONObject): JSONObject {
        val device = McpBridge.device ?: return err(offline)
        val key = args.optString("key").trim().lowercase()
        if (key !in KEYS) return err("key is one of ${KEYS.joinToString()}")
        return device.key(key, args.optInt("count", 1).coerceIn(1, MAX_PRESSES))?.let(::err) ?: ok()
    }

    fun search(args: JSONObject): JSONObject {
        val shell = McpBridge.shell ?: return err(offline)
        return shell.search(args.optString("query").take(MAX_QUERY))?.let(::err) ?: ok()
    }

    suspend fun screenState(): JSONObject {
        val shell = McpBridge.shell ?: return err(offline)
        val out = shell.state()
        McpBridge.device?.let { out.put("screen", it.screen()) }
        return out
    }

    suspend fun screenshot(): JSONObject {
        val device = McpBridge.device ?: return err(offline)
        val shot = device.screenshot() ?: return err("the screenshot could not be taken (the picture may be protected or the app is not in front)")
        return JSONObject().put("image", shot)
    }

    private companion object {
        const val MS = 1000L
        const val DEFAULT_LIMIT = 10
        const val MAX_LIMIT = 25
        const val MAX_EPISODES = 150
        const val MAX_PRESSES = 20
        const val MAX_QUERY = 100

        val KEYS = listOf(
            "up", "down", "left", "right", "ok", "back", "menu", "play_pause", "play", "pause", "stop", "fast_forward", "rewind",
            "next", "previous", "channel_up", "channel_down", "info", "red", "green", "yellow", "blue",
        )
        val PLAYER_KEYS = mapOf(
            "pause" to "pause", "resume" to "play", "toggle" to "play_pause", "seek_forward" to "fast_forward",
            "seek_back" to "rewind", "next_channel" to "channel_up", "previous_channel" to "channel_down", "stop" to "stop",
            "show_info" to "info",
        )
    }
}
