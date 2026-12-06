package tv.own.owntv.core.mcp

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.profile.ProfileAvatarStore
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.SyncResult
import tv.own.owntv.core.sync.work.EpgSyncScheduler
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Playlists, guide (EPG) sources, profiles and the background picture. A playlist that is deleted is kept (without its
 * channels) so [restorePlaylist] can bring it back; deleting anything needs `confirm: true`.
 */
@Suppress("LongParameterList", "TooManyFunctions")
internal class McpLibraryTools(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    private val sources: SourceRepository,
    private val sourceDao: SourceDao,
    private val channelDao: ChannelDao,
    private val profileDao: ProfileDao,
    private val epgStore: EpgSourceStore,
    private val epgRepository: EpgRepository,
    private val epgScheduler: EpgSyncScheduler,
    private val avatars: ProfileAvatarStore,
    private val applier: ThemeApplier,
) {
    private val trash = context.applicationContext.getSharedPreferences(TRASH, Context.MODE_PRIVATE)
    private val syncState = ConcurrentHashMap<Long, String>()

    private fun err(message: String) = JSONObject().put("error", message)

    // ---- playlists ----

    suspend fun listPlaylists(): JSONObject {
        val list = JSONArray()
        sourceDao.getAllOnce().forEach { s ->
            val o = JSONObject().put("id", s.id).put("name", s.name).put("type", s.type.name).put("url", mask(s.url))
            s.username?.takeIf { it.isNotBlank() }?.let { o.put("username", it) }
            s.mac?.let { o.put("mac", it) }
            s.epgUrl?.takeIf { it.isNotBlank() }?.let { o.put("epgUrl", mask(it)) }
            o.put("channels", channelDao.countForSourceOnce(s.id))
            if (s.lastSyncAt != null) o.put("lastSyncAt", s.lastSyncAt)
            syncState[s.id]?.let { o.put("sync", it) }
            list.put(o)
        }
        return JSONObject().put("playlists", list).put("deleted", deletedList())
    }

    /** `type` m3u | xtream | stalker; see the tool description for the other fields. */
    suspend fun addPlaylist(args: JSONObject): JSONObject {
        val profile = settings.activeProfileId.first().takeIf { it >= 0 } ?: return err("no active profile: finish the setup on the TV")
        val name = args.optString("name").trim()
        val url = args.optString("url").trim()
        if (name.isEmpty() || name.length > MAX_NAME) return err("name must be 1..$MAX_NAME characters")
        if (!McpFetch.validUrl(url)) return err("url must be an http(s) link")
        val epg = args.optString("epg_url").trim().takeIf { it.isNotEmpty() }
        if (epg != null && !McpFetch.validUrl(epg)) return err("epg_url must be an http(s) link")
        val agent = args.optString("user_agent").trim().takeIf { it.isNotEmpty() }
        val source = when (args.optString("type").lowercase()) {
            "m3u" -> sources.addM3uSource(profile, name, url, agent, epg)
            "xtream" -> {
                val user = args.optString("username")
                val pass = args.optString("password")
                if (user.isBlank() || pass.isBlank()) return err("xtream needs username and password")
                sources.addXtreamSource(profile, name, url, user, pass, agent, epg)
            }
            "stalker" -> {
                val mac = args.optString("mac").trim().uppercase()
                if (!MAC.matches(mac)) return err("stalker needs mac like AA:BB:CC:DD:EE:FF")
                sources.addStalkerSource(profile, name, url, mac, userAgent = agent)
            }
            else -> return err("type must be m3u, xtream or stalker")
        }
        startSync(source)
        return JSONObject().put("id", source.id).put("sync", "started: check list_playlists in a minute")
    }

    /** Changes the fields that are present; the playlist is refreshed when its address or login changed. */
    suspend fun editPlaylist(args: JSONObject): JSONObject {
        val source = sourceDao.getById(args.optLong("id", -1)) ?: return err("no such playlist")
        var next = source
        var reload = false
        if (args.has("name")) next = next.copy(name = args.optString("name").trim().take(MAX_NAME).ifEmpty { source.name })
        if (args.has("url")) {
            val url = args.optString("url").trim()
            if (!McpFetch.validUrl(url)) return err("url must be an http(s) link")
            if (!sameOrigin(url, source.url) && holdsLogin(source) && !(args.has("password") && source.mac == null)) {
                return err("a new server address needs the login entered again (password in the same call); a portal with a MAC cannot move")
            }
            next = next.copy(url = url)
            reload = true
        }
        if (args.has("epg_url")) {
            val epg = args.optString("epg_url").trim()
            if (epg.isNotEmpty() && !McpFetch.validUrl(epg)) return err("epg_url must be an http(s) link or empty")
            next = next.copy(epgUrl = epg.ifEmpty { null })
        }
        if (args.has("user_agent")) next = next.copy(userAgent = args.optString("user_agent").trim().ifEmpty { null })
        if (args.has("username")) { next = next.copy(username = args.optString("username").trim().ifEmpty { null }); reload = true }
        if (args.has("password")) { next = next.copy(password = args.optString("password").ifEmpty { null }); reload = true }
        if (next == source) return err("nothing to change: pass name, url, epg_url, user_agent, username or password")
        sources.updateSource(next)
        if (reload) startSync(next)
        return JSONObject().put("id", next.id).put("name", next.name).put("sync", if (reload) "started" else "not needed")
    }

    suspend fun refreshPlaylist(args: JSONObject): JSONObject {
        val source = sourceDao.getById(args.optLong("id", -1)) ?: return err("no such playlist")
        if (syncState[source.id] == SYNCING) return err("already refreshing")
        startSync(source)
        return JSONObject().put("id", source.id).put("sync", "started")
    }

    suspend fun deletePlaylist(args: JSONObject): JSONObject {
        if (!args.optBoolean("confirm", false)) return err("this removes the playlist and its channels: call again with confirm: true")
        val source = sourceDao.getById(args.optLong("id", -1)) ?: return err("no such playlist")
        keep(source)
        sources.deleteSource(source)
        syncState.remove(source.id)
        return JSONObject().put("deleted", source.name).put("canRestore", true)
    }

    /** Adds a deleted playlist again from what was kept (its channels are loaded afresh from the provider). */
    suspend fun restorePlaylist(args: JSONObject): JSONObject {
        val profile = settings.activeProfileId.first().takeIf { it >= 0 } ?: return err("no active profile")
        val id = args.optLong("id", -1).toString()
        val raw = trash.getString(id, null) ?: return err("nothing kept for this id: see list_playlists › deleted")
        val o = JSONObject(raw)
        val name = o.optString("name")
        val url = o.optString("url")
        val agent = o.optString("userAgent").ifEmpty { null }
        val epg = o.optString("epgUrl").ifEmpty { null }
        val source = when (SourceType.valueOf(o.optString("type"))) {
            SourceType.XTREAM -> sources.addXtreamSource(profile, name, url, o.optString("username"), o.optString("password"), agent, epg)
            SourceType.STALKER -> sources.addStalkerSource(profile, name, url, o.optString("mac"), userAgent = agent)
            else -> sources.addM3uSource(profile, name, url, agent, epg)
        }
        trash.edit().remove(id).apply()
        startSync(source)
        return JSONObject().put("id", source.id).put("sync", "started")
    }

    private fun keep(source: SourceEntity) {
        val o = JSONObject().put("name", source.name).put("type", source.type.name).put("url", source.url)
            .put("username", source.username ?: "").put("password", source.password ?: "").put("mac", source.mac ?: "")
            .put("userAgent", source.userAgent ?: "").put("epgUrl", source.epgUrl ?: "")
        val edit = trash.edit().putString(source.id.toString(), o.toString())
        val all = trash.all.keys.toList()
        if (all.size >= MAX_TRASH) all.firstOrNull()?.let { edit.remove(it) }
        edit.apply()
    }

    private fun deletedList(): JSONArray = JSONArray().also { list ->
        trash.all.forEach { (id, raw) ->
            runCatching { list.put(JSONObject().put("id", id.toLong()).put("name", JSONObject(raw as String).optString("name"))) }
        }
    }

    private fun startSync(source: SourceEntity) {
        syncState[source.id] = SYNCING
        scope.launch {
            val result = runCatching { sources.sync(source, onProgress = {}) }.getOrElse { SyncResult.Failed("error") }
            syncState[source.id] = when (result) {
                is SyncResult.Success -> "ok"
                is SyncResult.Cancelled -> "cancelled"
                is SyncResult.Failed -> "failed: ${result.message.take(MAX_ERROR)}"
            }
        }
    }

    // ---- guide (EPG) sources ----

    suspend fun listEpgSources(): JSONObject {
        val list = JSONArray()
        epgStore.getAll().forEach { e ->
            val o = JSONObject().put("id", e.id).put("name", e.name).put("url", mask(e.url))
            e.lastSyncAt?.let { o.put("lastSyncAt", it) }
            e.lastError?.let { o.put("error", it.take(MAX_ERROR)) }
            list.put(o)
        }
        return JSONObject().put("epgSources", list)
    }

    suspend fun addEpgSource(args: JSONObject): JSONObject {
        val url = args.optString("url").trim()
        if (!McpFetch.validUrl(url)) return err("url must be an http(s) link to an XMLTV file")
        val source = epgStore.add(args.optString("name").trim().take(MAX_NAME).ifEmpty { "EPG" }, url, args.optString("user_agent").ifBlank { null })
        epgScheduler.enqueueSync(source.id, "mcp_add")
        return JSONObject().put("id", source.id).put("sync", "started")
    }

    suspend fun editEpgSource(args: JSONObject): JSONObject {
        val source = epgStore.getAll().firstOrNull { it.id == args.optLong("id", 0L) } ?: return err("no such EPG source")
        var next = source
        if (args.has("name")) next = next.copy(name = args.optString("name").trim().take(MAX_NAME).ifEmpty { source.name })
        if (args.has("url")) {
            val url = args.optString("url").trim()
            if (!McpFetch.validUrl(url)) return err("url must be an http(s) link")
            next = next.copy(url = url)
        }
        if (args.has("user_agent")) next = next.copy(userAgent = args.optString("user_agent").trim().ifEmpty { null })
        if (next == source) return err("nothing to change: pass name, url or user_agent")
        epgStore.update(next)
        if (next.url != source.url) epgScheduler.enqueueSync(next.id, "mcp_update")
        return JSONObject().put("id", next.id).put("name", next.name)
    }

    suspend fun refreshEpgSource(args: JSONObject): JSONObject {
        val source = epgStore.getAll().firstOrNull { it.id == args.optLong("id", 0L) } ?: return err("no such EPG source")
        epgScheduler.enqueueSync(source.id, "mcp_refresh")
        return JSONObject().put("id", source.id).put("sync", "started")
    }

    suspend fun removeEpgSource(args: JSONObject): JSONObject {
        if (!args.optBoolean("confirm", false)) return err("this removes the guide feed and its programmes: call again with confirm: true")
        val source = epgStore.getAll().firstOrNull { it.id == args.optLong("id", 0L) } ?: return err("no such EPG source")
        epgScheduler.cancelSync(source.id)
        epgRepository.clear(source.id)
        epgStore.remove(source.id)
        return JSONObject().put("removed", source.name).put("canRestore", "add_epg_source with the same url: ${mask(source.url)}")
    }

    // ---- profiles ----

    suspend fun listProfiles(): JSONObject {
        val active = settings.activeProfileId.first()
        val list = JSONArray()
        profileDao.getAllOnce().forEach { p ->
            val o = JSONObject().put("id", p.id).put("name", p.name).put("kids", p.isKids).put("pinProtected", p.pinHash != null)
            if (p.id == active) o.put("active", true)
            list.put(o)
        }
        return JSONObject().put("profiles", list)
    }

    suspend fun switchProfile(args: JSONObject): JSONObject {
        val profile = profileDao.getById(args.optLong("id", -1)) ?: return err("no such profile")
        locked()?.let { return err(it) }
        if (profile.pinHash != null) return err("this profile is protected by a PIN: switch to it on the TV")
        settings.setActiveProfile(profile.id)
        return JSONObject().put("active", profile.name)
    }

    /** A new profile without a PIN; a PIN can only be set on the TV. */
    suspend fun createProfile(args: JSONObject): JSONObject {
        locked()?.let { return err(it) }
        val name = args.optString("name").trim()
        if (name.isEmpty() || name.length > MAX_NAME) return err("name must be 1..$MAX_NAME characters")
        val avatar = args.optInt("avatar_id", 0).coerceIn(0, MAX_AVATAR)
        val id = profileDao.insert(ProfileEntity(name = name, avatarColor = 0, avatarId = avatar, isKids = args.optBoolean("kids", false)))
        return JSONObject().put("id", id).put("name", name)
    }

    suspend fun setProfilePicture(args: JSONObject): JSONObject {
        val profile = profileDao.getById(args.optLong("id", -1)) ?: return err("no such profile")
        val bytes = McpFetch.image(args.optString("url").trim()) ?: return err("the link is not a picture up to 8 MB")
        val path = avatars.save(profile.id, bytes.inputStream()) ?: return err("the picture could not be read")
        profileDao.setAvatarPath(profile.id, path)
        return JSONObject().put("id", profile.id).put("picture", "set")
    }

    // ---- background ----

    /** Downloads a picture and makes it the background (style PICTURE). `revert_theme` brings the old look back. */
    suspend fun setBackgroundImage(args: JSONObject): JSONObject {
        val bytes = McpFetch.image(args.optString("url").trim()) ?: return err("the link is not a picture up to 8 MB")
        applier.apply(ThemeSpec())
        val path = withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "backgrounds")
            dir.mkdirs()
            dir.listFiles()?.forEach { runCatching { it.delete() } }
            File(dir, "background_${System.currentTimeMillis()}.img").also { it.writeBytes(bytes) }.absolutePath
        }
        settings.setNewBackgroundPicture(path)
        return JSONObject().put("background", "picture").put("theme", applier.current().toJson()).put("canRevert", true)
    }

    suspend fun clearBackgroundImage(): JSONObject {
        applier.apply(ThemeSpec())
        settings.setBgImagePath("")
        settings.setBackgroundStyle(tv.own.owntv.core.theme.BackgroundStyle.STAGE)
        withContext(Dispatchers.IO) { File(context.filesDir, "backgrounds").listFiles()?.forEach { runCatching { it.delete() } } }
        return JSONObject().put("theme", applier.current().toJson())
    }

    // ---- status ----

    suspend fun status(): JSONObject {
        val active = settings.activeProfileId.first()
        return JSONObject()
            .put("app", "SkMate IPTV ${tv.own.owntv.core.CoreBuildInfo.versionName}")
            .put("activeProfile", profileDao.getById(active)?.name ?: JSONObject.NULL)
            .put("playlists", sourceDao.getAllOnce().size)
            .put("epgSources", epgStore.getAll().size)
    }

    /** Profiles stay with the user while the parental lock is on or a kids profile is in use. */
    private suspend fun locked(): String? {
        val active = profileDao.getById(settings.activeProfileId.first())
        return if (active?.isKids == true || settings.adultLockEnabled.first()) "profiles can only be changed on the TV while a kids profile or the parental lock is on" else null
    }

    /** Same scheme, host and port, both readable; anything unclear counts as a different server (fails closed). */
    private fun sameOrigin(a: String, b: String): Boolean {
        val x = originOf(a) ?: return false
        return x == originOf(b)
    }

    private fun originOf(url: String): Triple<String, String, Int>? = runCatching {
        val u = java.net.URI(url)
        val host = u.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return@runCatching null
        val scheme = u.scheme.lowercase()
        Triple(scheme, host, if (u.port >= 0) u.port else if (scheme == "https") HTTPS_PORT else HTTP_PORT)
    }.getOrNull()

    /** A stored password or MAC would be sent to whatever address the playlist is moved to. */
    private fun holdsLogin(s: SourceEntity): Boolean = !s.password.isNullOrEmpty() || s.mac != null

    private fun mask(url: String): String = url.replace(USERINFO, "://***@").replace(SECRET_PARAM, "$1=***")

    private companion object {
        const val TRASH = "mcp_deleted_playlists"
        const val SYNCING = "syncing"
        const val MAX_NAME = 80
        const val MAX_ERROR = 120
        const val MAX_TRASH = 5
        const val MAX_AVATAR = 40
        const val HTTPS_PORT = 443
        const val HTTP_PORT = 80
        val MAC = Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$")
        val USERINFO = Regex("://[^/@?#]+@")
        val SECRET_PARAM = Regex("(?i)(password|pass|pwd|token|key|secret)=[^&]*")
    }
}
