@file:OptIn(ExperimentalCoroutinesApi::class)
@file:Suppress("LongParameterList")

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.AdultLock
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.ActiveProfileSources
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveRailItem

/** One group with its switch. [key] is the one the TV hides it by, so it lasts through a refresh of the playlist. */
internal data class GroupRow(val key: String, val name: String, val playlist: String?, val shown: Boolean)

/**
 * Every group in the viewer's own order, the hidden ones in their places. [names] are the playlists', where there
 * are several.
 */
internal fun groupRows(
    groups: List<CategoryEntity>,
    own: SectionCustomizations,
    withOwn: Boolean,
    kids: Boolean,
    names: Map<Long, String>,
): List<GroupRow> {
    val rows = own.customCategories.filter { withOwn }.map { GroupRow(it.id, it.name, null, true) } +
        groups.map { GroupRow(CustomizeKeys.category(it), it.name, names[it.sourceId], true) }
    val places = own.categoryOrder.withIndex().associate { (at, key) -> key to at }
    return rows.filterNot { kids && AdultCategoryClassifier.isAdult(it.name) }.distinctBy { it.key }
        .map { it.copy(name = own.categoryNames[it.key] ?: it.name, shown = it.key !in own.hiddenCategories) }
        .sortedBy { places[it.key] ?: Int.MAX_VALUE }
}

/** Where to go from a group that has left the list, or null while [selected] is still in it. */
internal fun instead(rail: List<LiveRailItem>, selected: LiveKey): LiveKey? = when {
    selected !is LiveKey.Folder && selected !is LiveKey.Custom -> null
    rail.any { it.key == selected } -> null
    rail.any { it.key == LiveKey.All } -> LiveKey.All
    else -> rail.firstOrNull()?.key
}

/** What the viewer hides can only be asked about once the lock of the same page on the TV is known. */
internal data class GroupsLock(val loaded: Boolean = false, val pin: String? = null)

/**
 * The groups of one playlist, or of those on screen, to show and to hide. The TV keeps the same list of what is
 * hidden.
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
    val rows: StateFlow<List<GroupRow>?> = asked.flatMapLatest { ask -> if (ask == null) flowOf(null) else read(ask) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), null)

    private fun read(ask: Asked): Flow<List<GroupRow>?> =
        activeProfileSources(settings, sources).flatMapLatest { active -> rowsOf(ask, active) }

    private fun rowsOf(ask: Asked, active: ActiveProfileSources): Flow<List<GroupRow>?> {
        val ids = ask.playlist?.let(::listOf) ?: active.sourceIdsFor(ask.type)
        val names = active.sources.associate { it.id to it.name }.takeIf { ids.size > 1 }.orEmpty()
        if (active.profileId < 0) return flowOf(null)
        return combine(
            categories.observe(ids, ask.type),
            customize.observe(active.profileId, ask.type),
            profiles.observeById(active.profileId),
            AdultLock.locked,
        ) { groups, own, profile, _ ->
            val kids = AdultCategoryClassifier.hidesAdult(profile?.isKids == true)
            groupRows(groups, own, withOwn = ask.playlist == null, kids, names)
        }
    }

    fun set(rows: List<GroupRow>, shown: Boolean) {
        val type = asked.value?.type ?: return
        viewModelScope.launch {
            val profile = settings.activeProfileId.first()
            if (profile >= 0) customize.setCategoriesHidden(profile, type, rows.map { it.key }, !shown)
        }
    }

    private companion object {
        const val KEEP_MS = 5_000L
    }
}
