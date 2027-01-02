package tv.own.owntv.core.mcp

import android.content.Context
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.FavoriteDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.FavoriteEntity
import tv.own.owntv.core.epg.OwnLogo
import tv.own.owntv.core.live.allCopiesOf
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Categories and live channels as the active profile sees them: names, logos, hidden and favourite. Changes go
 * through [CustomizationStore] (the same store the Customize screens use), so a re-sync of the playlist does not
 * undo them. The last batch of channel changes is kept so [revertChannels] can put it back.
 */
internal class McpChannelTools(
    context: Context,
    private val settings: SettingsRepository,
    private val store: CustomizationStore,
    private val channelDao: ChannelDao,
    private val categoryDao: CategoryDao,
    private val favoriteDao: FavoriteDao,
    private val sourceDao: SourceDao,
) {
    private val undo = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private suspend fun profile(): Long = settings.activeProfileId.first()

    private fun err(message: String) = JSONObject().put("error", message)

    private fun typeOf(args: JSONObject): MediaType? {
        val raw = args.optString("type", "LIVE").uppercase()
        return listOf(MediaType.LIVE, MediaType.MOVIE, MediaType.SERIES).firstOrNull { it.name == raw }
    }

    suspend fun listCategories(args: JSONObject): JSONObject {
        val type = typeOf(args) ?: return err("type is LIVE, MOVIE or SERIES")
        val profile = profile().takeIf { it >= 0 } ?: return err("no active profile")
        val custom = store.observe(profile, type).first()
        val sourceId = args.optLong("playlist_id", 0L)
        val list = JSONArray()
        categoryDao.mcpList(sourceId, type).filter { it.sourceId in linked(profile) }.forEach { c ->
            val key = CustomizeKeys.category(c)
            val o = JSONObject().put("id", c.id).put("playlist", c.sourceId).put("name", c.name)
            custom.categoryNames[key]?.let { o.put("shownAs", it) }
            if (key in custom.hiddenCategories) o.put("hidden", true)
            if (type == MediaType.LIVE) o.put("channels", channelDao.countInCategory(c.id))
            list.put(o)
        }
        val order = custom.categoryOrder
        return JSONObject().put("categories", list).put("customOrder", order.isNotEmpty())
    }

    /** `items: [{id, name?, hidden?}]`: a null name puts the provider's name back. */
    suspend fun updateCategories(args: JSONObject): JSONObject {
        val type = typeOf(args) ?: return err("type is LIVE, MOVIE or SERIES")
        val profile = profile().takeIf { it >= 0 } ?: return err("no active profile")
        val items = args.optJSONArray("items") ?: return err("pass items: [{id, name?, hidden?}]")
        if (items.length() == 0 || items.length() > MAX_ITEMS) return err("items must hold 1..$MAX_ITEMS entries")
        var done = 0
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val cat = categoryDao.getById(item.optLong("id", -1)) ?: continue
            if (cat.mediaType != type || cat.sourceId !in linked(profile)) continue
            val key = CustomizeKeys.category(cat)
            if (item.has("name")) store.renameCategory(profile, type, key, item.optString("name").trim().takeIf { !item.isNull("name") && it.isNotEmpty() && it.length <= MAX_NAME })
            if (item.has("hidden")) store.setCategoryHidden(profile, type, key, item.optBoolean("hidden"))
            done++
        }
        return JSONObject().put("changed", done)
    }

    /** `ids`: category ids, first = top; the ones not listed follow in their usual order. */
    suspend fun setCategoryOrder(args: JSONObject): JSONObject {
        val type = typeOf(args) ?: return err("type is LIVE, MOVIE or SERIES")
        val profile = profile().takeIf { it >= 0 } ?: return err("no active profile")
        val ids = args.optJSONArray("ids") ?: return err("pass ids: [category id, ...]")
        if (ids.length() > MAX_ITEMS) return err("at most $MAX_ITEMS ids")
        val keys = ArrayList<String>()
        for (i in 0 until ids.length()) {
            val cat = categoryDao.getById(ids.optLong(i, -1)) ?: continue
            if (cat.mediaType == type && cat.sourceId in linked(profile)) keys.add(CustomizeKeys.category(cat))
        }
        store.setCategoryOrder(profile, type, keys)
        return JSONObject().put("ordered", keys.size)
    }

    suspend fun searchChannels(args: JSONObject): JSONObject {
        val profile = profile().takeIf { it >= 0 } ?: return err("no active profile")
        val offset = args.optInt("offset", 0).coerceAtLeast(0)
        val limit = args.optInt("limit", DEFAULT_PAGE).coerceIn(1, MAX_PAGE)
        val playlist = args.optLong("playlist_id", 0L)
        val sources = linked(profile).filter { playlist == 0L || it == playlist }
        val ids = args.optJSONArray("ids")
        val rows = if (ids != null) {
            (0 until minOf(ids.length(), MAX_PAGE)).mapNotNull { channelDao.getById(ids.optLong(it, -1)) }
                .filter { it.sourceId in sources }
        } else {
            channelDao.mcpPage(sources, args.optLong("category_id", 0L), args.optString("query").trim(), limit + 1, offset)
        }
        val more = ids == null && rows.size > limit
        val custom = store.observe(profile, MediaType.LIVE).first()
        val names = HashMap<Long, String>()
        val out = JSONArray()
        rows.take(limit).forEach { ch ->
            val key = CustomizeKeys.channel(ch)
            val o = JSONObject().put("id", ch.id).put("name", custom.itemNames[key] ?: ch.name)
            if (custom.itemNames.containsKey(key)) o.put("providerName", ch.name)
            (custom.itemLogos[key]?.takeIf(OwnLogo::isLink) ?: ch.logoUrl)?.let { o.put("logo", it) }
            ch.categoryId?.let { id -> names.getOrPut(id) { categoryDao.getById(id)?.name.orEmpty() }; o.put("categoryId", id) }
            if (key in custom.hiddenItems) o.put("hidden", true)
            if (favoriteDao.exists(profile, MediaType.LIVE, ch.id)) o.put("favorite", true)
            o.put("playlist", ch.sourceId)
            out.put(o)
        }
        return JSONObject().put("channels", out).put("offset", offset).put("hasMore", more)
            .put("categories", JSONObject().also { m -> names.forEach { (id, n) -> m.put(id.toString(), n) } })
    }

    /**
     * `items: [{id, name?, logo?, hidden?, favorite?}]`. A null `name` or `logo` puts the provider's back.
     * The batch is kept so [revertChannels] can undo it.
     */
    suspend fun updateChannels(args: JSONObject): JSONObject {
        val profile = profile().takeIf { it >= 0 } ?: return err("no active profile")
        val items = args.optJSONArray("items") ?: return err("pass items: [{id, name?, logo?, hidden?, favorite?}]")
        if (items.length() == 0 || items.length() > MAX_ITEMS) return err("items must hold 1..$MAX_ITEMS entries")
        val custom = store.observe(profile, MediaType.LIVE).first()
        val batch = JSONArray()
        var changed = 0
        val skipped = JSONArray()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val ch = channelDao.getById(item.optLong("id", -1))
            val problem = if (ch == null || ch.sourceId !in linked(profile)) "no such channel" else checkItem(item)
            if (ch == null || problem != null) {
                skipped.put(JSONObject().put("id", item.optLong("id", -1)).put("why", problem ?: "no such channel"))
                continue
            }
            batch.put(snapshot(ch, custom, profile))
            apply(profile, ch, item)
            changed++
        }
        if (batch.length() > 0) push(batch)
        return JSONObject().put("changed", changed).put("skipped", skipped).put("canRevert", batch.length() > 0 || canRevert())
    }

    private fun checkItem(item: JSONObject): String? {
        val name = item.opt("name")
        if (item.has("name") && !item.isNull("name") && (name !is String || name.isBlank() || name.length > MAX_NAME)) return "name must be 1..$MAX_NAME characters or null"
        val logo = item.opt("logo")
        if (item.has("logo") && !item.isNull("logo") && (logo !is String || !McpFetch.validUrl(logo))) return "logo must be an http(s) link or null"
        return null
    }

    private suspend fun apply(profile: Long, ch: ChannelEntity, item: JSONObject) {
        val key = CustomizeKeys.channel(ch)
        if (item.has("name")) store.renameItem(profile, MediaType.LIVE, key, item.takeUnless { it.isNull("name") }?.optString("name")?.trim())
        if (item.has("logo")) store.setItemLogo(profile, MediaType.LIVE, key, item.takeUnless { it.isNull("logo") }?.optString("logo"))
        if (item.has("hidden")) {
            val copies = channelDao.allCopiesOf(ch).associate { CustomizeKeys.channel(it) to ch.name }
            store.setItemsHidden(profile, MediaType.LIVE, copies, item.optBoolean("hidden"))
        }
        if (item.has("favorite")) setFavorite(profile, ch.id, item.optBoolean("favorite"))
    }

    private suspend fun setFavorite(profile: Long, id: Long, on: Boolean) {
        // The same channel of another playlist has the same star.
        val copies = channelDao.favoriteTwins(profile, id)
        if (!on) {
            (copies + id).forEach { favoriteDao.remove(profile, MediaType.LIVE, it) }
        } else if (copies.isEmpty()) {
            favoriteDao.add(FavoriteEntity(profileId = profile, mediaType = MediaType.LIVE, itemId = id))
        }
    }

    private suspend fun isFavorite(profile: Long, id: Long): Boolean =
        favoriteDao.exists(profile, MediaType.LIVE, id) || channelDao.favoriteTwins(profile, id).isNotEmpty()

    private suspend fun snapshot(ch: ChannelEntity, custom: tv.own.owntv.core.customize.SectionCustomizations, profile: Long): JSONObject {
        val key = CustomizeKeys.channel(ch)
        return JSONObject().put("id", ch.id).put("profile", profile)
            .put("name", custom.itemNames[key] ?: JSONObject.NULL)
            .put("logo", custom.itemLogos[key] ?: JSONObject.NULL)
            .put("hidden", key in custom.hiddenItems)
            .put("favorite", isFavorite(profile, ch.id))
    }

    /** Puts back the last batch of channel changes. */
    suspend fun revertChannels(): JSONObject {
        val stack = stack()
        if (stack.length() == 0) return err("nothing to revert")
        val batch = stack.getJSONArray(stack.length() - 1)
        stack.remove(stack.length() - 1)
        undo.edit().putString(KEY_STACK, stack.toString()).apply()
        var restored = 0
        for (i in 0 until batch.length()) {
            val o = batch.getJSONObject(i)
            val ch = channelDao.getById(o.optLong("id")) ?: continue
            val item = JSONObject().put("name", o.opt("name")).put("logo", o.opt("logo"))
                .put("hidden", o.optBoolean("hidden")).put("favorite", o.optBoolean("favorite"))
            apply(o.optLong("profile"), ch, item)
            restored++
        }
        return JSONObject().put("restored", restored).put("canRevert", stack.length() > 0)
    }

    fun canRevert(): Boolean = stack().length() > 0

    private fun push(batch: JSONArray) {
        val stack = stack()
        stack.put(batch)
        val kept = JSONArray()
        for (i in maxOf(0, stack.length() - MAX_BATCHES) until stack.length()) kept.put(stack.get(i))
        undo.edit().putString(KEY_STACK, kept.toString()).apply()
    }

    private fun stack(): JSONArray = runCatching { JSONArray(undo.getString(KEY_STACK, "[]")) }.getOrDefault(JSONArray())

    private suspend fun linked(profile: Long): List<Long> = sourceDao.sourceIdsForProfile(profile)

    private companion object {
        const val PREFS = "mcp_channels_undo"
        const val KEY_STACK = "stack"
        const val MAX_ITEMS = 100
        const val MAX_NAME = 100
        const val DEFAULT_PAGE = 25
        const val MAX_PAGE = 40
        const val MAX_BATCHES = 10
    }
}
