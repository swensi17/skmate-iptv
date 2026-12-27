package tv.own.owntv.features.drm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.LiveViewModel

private const val REST_MS = 250L

/** The channels and the categories for the page. The channels, the heavy part, go again only when they changed. */
internal class DrmLists(
    private val vm: LiveViewModel,
    private val shell: StateFlow<DrmShell>,
    private val words: DrmWords,
    /** The page has the lists. */
    private val told: () -> Unit,
) {
    class Rail(val key: LiveKey, val list: List<ChannelEntity>)

    private data class Row(val id: Long, val name: String, val logo: String?, val days: Int)
    private class Built(val byId: Map<Long, ChannelEntity>, val parts: List<String>, val categories: List<DrmCategory>)

    private var byId: Map<Long, ChannelEntity> = emptyMap()
    private var rails: Map<String, Rail> = emptyMap()
    private var sent: List<Row>? = null

    /** An order inside a category changed: nothing the app watches tells of it. */
    private val again = MutableStateFlow(0)

    fun reread() { again.value++ }

    /** A new page knows nothing: all of it goes again, at once. */
    fun whole() {
        sent = null
        fresh = true
        again.value++
    }

    private var fresh = false

    operator fun get(id: Long): ChannelEntity? = byId[id]

    fun rail(category: String): Rail? = rails[category] ?: rails[DRM_ALL]

    /** The category itself, never "all" in its place: it is about to be changed. */
    fun keyOf(category: String): LiveKey? = rails[category]?.key

    /** The playlist's and the viewer's own categories, in their order. */
    fun own(): List<String> =
        rails.filterValues { it.key is LiveKey.Folder || it.key is LiveKey.Custom }.keys.toList()

    @OptIn(FlowPreview::class)
    suspend fun run(say: (String) -> Unit) {
        val outside = shell.map { it.playlists to it.loading }.distinctUntilChanged()
        val recent = vm.recentlyWatched.map { list -> list.map { it.id } }
        combine(vm.listsChanged, vm.favoriteIds, recent, outside, again) { all, favourites, last, state, n ->
            listOf(all, favourites, last, state, n)
        }.debounce { if (fresh) 0L else REST_MS }.collectLatest { tell(say) }
    }

    private suspend fun tell(say: (String) -> Unit) {
        fresh = false
        val read = vm.wholeLists()
        val built = withContext(Dispatchers.Default) { build(read) }
        byId = built.byId
        rails = read.associate { (item, list) -> item.key.drmCode() to Rail(item.key, list) }
        built.parts.forEach(say)
        val state = shell.value
        say(DrmSay.lists(built.categories, state.playlists, loading = state.loading && byId.isEmpty()))
        told()
    }

    private fun build(read: List<Pair<LiveRailItem, List<ChannelEntity>>>): Built {
        val all = read.firstOrNull { it.first.key == LiveKey.All }?.second.orEmpty()
        // A favourite of a hidden group is in no list but its own: it joins the end, and "all" stays as it was.
        val places = HashMap<Long, Int>(all.size * 2)
        all.forEachIndexed { i, c -> places[c.id] = i }
        val channels = all.toMutableList()
        for (c in read.flatMap { it.second }) if (places.putIfAbsent(c.id, channels.size) == null) channels += c
        val categories = read.map { (item, list) ->
            val whole = item.key == LiveKey.All && channels.size == all.size
            val items = if (whole) null else list.mapNotNull { places[it.id] }
            DrmCategory(item.key.drmCode(), item.title ?: words.category(item.key), items)
        }
        val rows = channels.map { Row(it.id, it.name, it.displayLogoUrl, it.archiveDays) }
        val parts = if (rows == sent) emptyList() else DrmSay.channels(channels) { it.displayLogoUrl }
        sent = rows
        return Built(channels.associateBy { it.id }, parts, categories)
    }
}
