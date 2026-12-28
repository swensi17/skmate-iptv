@file:OptIn(ExperimentalCoroutinesApi::class)
@file:Suppress("LongParameterList", "MaxLineLength", "TooManyFunctions")

package tv.own.owntv.features.mobile.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.AdultLock
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.CustomizedCategory
import tv.own.owntv.core.customize.NaturalOrder
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.customize.railCategories
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository

/** One group with its switch. [key] is the one the TV hides it by, so it lasts through a refresh of the playlist. */
internal data class GroupRow(val key: String, val name: String, val playlist: String?, val shown: Boolean, val color: String? = null)

/**
 * Every group in the viewer's own order, the hidden ones in their places. [names] are the playlists', where there
 * are several; [alpha] sorts by name whatever was not moved by hand, as the lists do.
 */
internal fun groupRows(
    groups: List<CategoryEntity>,
    own: SectionCustomizations,
    withOwn: Boolean,
    kids: Boolean,
    names: Map<Long, String>,
    alpha: Boolean = false,
): List<GroupRow> {
    val customs = own.customCategories.filter { withOwn }.map { Triple(it.id, it.name, null) }
    val rows = (customs + groups.map { Triple(CustomizeKeys.category(it), it.name, names[it.sourceId]) })
        .filterNot { (key, name) -> kids && own.isAdultGroup(key, name) }.distinctBy { it.first }
        .map { (key, name, playlist) -> GroupRow(key, own.categoryNames[key] ?: name, playlist, key !in own.hiddenCategories, own.categoryColors[key]) }
    val places = own.categoryOrder.withIndex().associate { (at, key) -> key to at }
    val (moved, rest) = rows.partition { it.key in places }
    return moved.sortedBy { places[it.key] } + if (alpha) rest.sortedWith(compareBy(NaturalOrder) { it.name }) else rest
}

/** What the viewer hides can only be asked about once the lock of the same page on the TV is known. */
internal data class GroupsLock(val loaded: Boolean = false, val pin: String? = null)

/** A group a menu was opened on: one of a section's list, or a row of the page of [playlist]'s groups. */
internal sealed interface GroupRef {
    val type: MediaType

    data class InList(override val type: MediaType, val key: LiveKey) : GroupRef
    data class OnPage(override val type: MediaType, val key: String, val playlist: Long?) : GroupRef
}

/** What the menu of a group needs to know. [name] is the playlist's, [ownName] the viewer's. */
internal data class GroupState(
    val name: String,
    val ownName: String?,
    val color: String?,
    val shown: Boolean,
    val adult: Boolean,
    val kids: Boolean,
    val up: Boolean,
    val down: Boolean,
    val changed: Boolean,
)

/** The groups of a section with everything the viewer has done to them. */
private class Shelf(
    val profile: Long,
    val kids: Boolean,
    val groups: List<CategoryEntity>,
    val own: SectionCustomizations,
    val alpha: Boolean,
    val names: Map<Long, String>,
) {
    private val hidesAdult get() = AdultCategoryClassifier.hidesAdult(kids)

    fun rows(playlist: Long?): List<GroupRow> = groupRows(groups, own, withOwn = playlist == null, hidesAdult, names, alpha)

    /** The groups as [ref]'s list shows them, each with every key it is made of. */
    fun blocks(ref: GroupRef): List<List<String>> = when (ref) {
        is GroupRef.InList -> listed(ref.type).map { block -> block.map { it.key } }
        is GroupRef.OnPage -> rows(ref.playlist).map { listOf(it.key) }
    }

    fun keys(ref: GroupRef): Set<String> = when (ref) {
        is GroupRef.InList -> listed(ref.type).firstOrNull { block -> block.any { it.isAt(ref.key) } }?.mapTo(LinkedHashSet()) { it.key }.orEmpty()
        is GroupRef.OnPage -> setOf(ref.key)
    }

    // Only the channels of several playlists share a group by its name.
    private fun listed(type: MediaType) = groupBlocks(groups.railCategories(own, hidesAdult, alpha), merged = type == MediaType.LIVE)

    private fun CustomizedCategory.isAt(key: LiveKey) = when (key) {
        is LiveKey.Folder -> categoryId == key.id
        is LiveKey.Custom -> customId == key.id
        else -> false
    }

    private val given by lazy { own.customCategories.associate { it.id to it.name } + groups.associate { CustomizeKeys.category(it) to it.name } }

    fun nameOf(key: String): String? = given[key]

    /** The order without anything the viewer has moved. */
    val natural: List<String> by lazy {
        val keys = groups.map(CustomizeKeys::category).distinct()
        val customs = own.customCategories.map { it.id }
        if (alpha) (customs + keys).sortedWith(compareBy(NaturalOrder) { nameOf(it).orEmpty() }) else customs + keys
    }

    fun state(ref: GroupRef): GroupState? {
        val keys = keys(ref)
        val name = keys.firstNotNullOfOrNull { nameOf(it) } ?: return null
        val blocks = blocks(ref)
        val at = blocks.indexOfFirst { block -> block.any { it in keys } }
        val ownName = keys.firstNotNullOfOrNull { own.categoryNames[it] }
        val color = keys.firstNotNullOfOrNull { own.categoryColors[it] }
        val marked = keys.any { it in own.adultGroups }
        return GroupState(
            name, ownName, color, shown = keys.none { it in own.hiddenCategories },
            adult = keys.any { own.isAdultGroup(it, nameOf(it).orEmpty()) }, kids = kids,
            up = at > 0, down = at >= 0 && at < blocks.lastIndex,
            changed = ownName != null || color != null || marked || keys.any { it in own.hiddenCategories } || isMoved(own.categoryOrder, natural, keys),
        )
    }
}

/**
 * The groups of one playlist, or of those on screen: to show and to hide, to name, to colour and to move. The TV
 * keeps the same list of what was done to them.
 */
internal class GroupsViewModel(
    private val settings: SettingsRepository,
    private val sources: SourceDao,
    private val categories: CategoryDao,
    private val profiles: ProfileDao,
    private val customize: CustomizationStore,
) : ViewModel() {
    private data class Asked(val playlist: Long?, val type: MediaType)

    private val asked = MutableStateFlow<Asked?>(null)

    fun show(playlist: Long?, type: MediaType) {
        asked.value = Asked(playlist, type)
    }

    val lock: StateFlow<GroupsLock> = settings.activeProfileId
        .flatMapLatest { profile -> if (profile < 0) flowOf(null) else settings.customizePin(profile) }
        .map { GroupsLock(loaded = true, pin = it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), GroupsLock())

    /** Null until read. */
    val rows: StateFlow<List<GroupRow>?> = asked
        .flatMapLatest { ask -> if (ask == null) flowOf(null) else shelf(ask).map { it?.rows(ask.playlist) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), null)

    private fun shelf(ask: Asked): Flow<Shelf?> = activeProfileSources(settings, sources).flatMapLatest { active ->
        val ids = ask.playlist?.let(::listOf) ?: active.sourceIdsFor(ask.type)
        if (active.profileId < 0) return@flatMapLatest flowOf(null)
        val names = active.sources.associate { it.id to it.name }.takeIf { ids.size > 1 }.orEmpty()
        combine(
            categories.observe(ids, ask.type),
            customize.observe(active.profileId, ask.type),
            profiles.observeById(active.profileId),
            sortOf(ask.type),
            AdultLock.locked,
        ) { groups, own, profile, sort, _ ->
            Shelf(active.profileId, profile?.isKids == true, groups, own, sort == SettingsRepository.SortMode.ALPHA, names)
        }
    }

    private fun sortOf(type: MediaType) = when (type) {
        MediaType.LIVE -> settings.sortLive
        MediaType.MOVIE -> settings.sortMovies
        else -> settings.sortSeries
    }

    private fun shelfOf(ref: GroupRef) = shelf(Asked((ref as? GroupRef.OnPage)?.playlist, ref.type))

    /** Null when the group is not in its list, or not any more. */
    fun state(ref: GroupRef): Flow<GroupState?> = shelfOf(ref).map { it?.state(ref) }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** The colours the viewer gave to the groups of a section. */
    fun colors(type: MediaType): Flow<Map<LiveKey, String>> = shelf(Asked(null, type)).map { shelf ->
        val colors = shelf?.own?.categoryColors.orEmpty()
        if (shelf == null || colors.isEmpty()) return@map emptyMap<LiveKey, String>()
        val found: MutableMap<LiveKey, String> = HashMap()
        shelf.groups.forEach { group -> colors[CustomizeKeys.category(group)]?.let { found[LiveKey.Folder(group.id)] = it } }
        shelf.own.customCategories.forEach { group -> colors[group.id]?.let { found[LiveKey.Custom(group.id)] = it } }
        found
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun set(rows: List<GroupRow>, shown: Boolean) {
        val type = asked.value?.type ?: return
        viewModelScope.launch {
            val profile = settings.activeProfileId.first()
            if (profile >= 0) customize.setCategoriesHidden(profile, type, rows.map { it.key }, !shown)
        }
    }

    private fun edit(ref: GroupRef, change: suspend (Shelf, Set<String>) -> Unit) {
        viewModelScope.launch(Dispatchers.Default) {
            val shelf = shelfOf(ref).first() ?: return@launch
            val keys = shelf.keys(ref)
            if (keys.isNotEmpty()) change(shelf, keys)
        }
    }

    /** Out of the lists; [said] gets the way back, which outlives the menu it was chosen in. */
    fun hide(ref: GroupRef, said: (undo: () -> Unit) -> Unit) = edit(ref) { shelf, keys ->
        customize.setCategoriesHidden(shelf.profile, ref.type, keys, true)
        withContext(Dispatchers.Main) {
            said { viewModelScope.launch { customize.setCategoriesHidden(shelf.profile, ref.type, keys, false) } }
        }
    }

    fun setShown(ref: GroupRef, shown: Boolean) = edit(ref) { shelf, keys -> customize.setCategoriesHidden(shelf.profile, ref.type, keys, !shown) }

    /** A blank [name] gives the playlist's own back. */
    fun rename(ref: GroupRef, name: String) = edit(ref) { shelf, keys ->
        val clean = name.trim()
        customize.update(shelf.profile, ref.type) {
            it.copy(categoryNames = if (clean.isEmpty()) it.categoryNames - keys else it.categoryNames + keys.associateWith { clean })
        }
    }

    fun paint(ref: GroupRef, color: String?) = edit(ref) { shelf, keys -> customize.setCategoryColors(shelf.profile, ref.type, keys, color) }

    /** Saying what the name says anyway is no word of the viewer's own. */
    fun setAdult(ref: GroupRef, adult: Boolean) = edit(ref) { shelf, keys ->
        val byName = keys.any { AdultCategoryClassifier.isAdult(shelf.nameOf(it)) }
        customize.setAdultGroups(shelf.profile, ref.type, keys, adult.takeIf { it != byName })
    }

    fun move(ref: GroupRef, up: Boolean) = edit(ref) { shelf, keys ->
        val order = shelf.blocks(ref).stepped(up) { it in keys } ?: return@edit
        customize.setCategoryOrder(shelf.profile, ref.type, order)
    }

    /** The playlist's own name and place, no colour, no mark, and in sight. */
    fun reset(ref: GroupRef) = edit(ref) { shelf, keys ->
        customize.update(shelf.profile, ref.type) {
            it.copy(
                hiddenCategories = it.hiddenCategories - keys,
                categoryNames = it.categoryNames - keys,
                categoryColors = it.categoryColors - keys,
                adultGroups = it.adultGroups - keys,
                categoryOrder = placeBack(it.categoryOrder, shelf.natural, keys),
            )
        }
    }

    private companion object {
        const val KEEP_MS = 5_000L
    }
}
