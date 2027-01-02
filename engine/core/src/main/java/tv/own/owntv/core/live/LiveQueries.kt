package tv.own.owntv.core.live

import androidx.paging.PagingSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.CustomCategoryDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Which query backs a Live TV rail selection, and which channels survive the profile's customizations.
 *
 * Split out of the view models: these are pure functions of their arguments — every piece of state they
 * once read off the view model (the profile's folder context keys, the contexts that carry a manual
 * order) is now passed in, so there is nothing here to get out of step with a tune.
 */

/** SQLite's own word for a LIMIT that limits nothing. */
private const val NO_LIMIT = -1

/** The paging query for one rail selection. [contextKey] is the folder's stable customization key and
 *  [hasManualOrder] says whether that folder actually carries manual-order rows — see the fast path. */
fun livePagingSource(
    key: LiveKey,
    profileId: Long,
    sourceIds: List<Long>,
    query: String,
    sort: SettingsRepository.SortMode,
    channelDao: ChannelDao,
    customCategoryDao: CustomCategoryDao,
    contextKey: (Long) -> String?,
    hasManualOrder: (String) -> Boolean,
    /** Every category id a folder stands for (same-named folders of several playlists); one by default. */
    folderIds: (Long) -> List<Long> = { listOf(it) },
    /** The most recently watched channels to list, [HistoryLimit.ALL] for every one. */
    historyLimit: Int = HistoryLimit.ALL,
): PagingSource<Int, ChannelEntity> {
    val ids = sourceIds.ifEmpty { listOf(-1L) }
    val playlist = sort.forLive() == SettingsRepository.SortMode.PLAYLIST
    val fts = tv.own.owntv.core.content.SearchReader.ftsQuery(query).orEmpty()
    val group = (key as? LiveKey.Folder)?.let { folderIds(it.id) }?.takeIf { it.size > 1 }
    if (query.isBlank()) {
        liveSortQuery(key, sort, profileId, sourceIds, null, group)?.let {
            val sql = androidx.sqlite.db.SimpleSQLiteQuery(it.sql, it.args.toTypedArray())
            return if (it.readsHistory) channelDao.pagingSortedByHistory(sql) else channelDao.pagingSorted(sql)
        }
    }
    return if (query.isBlank()) {
        when (key) {
            LiveKey.All -> if (playlist) channelDao.pagingAllOriginal(ids) else channelDao.pagingAll(ids)
            LiveKey.Favorites -> channelDao.pagingFavoritesManual(profileId, ContentOrderEntity.FAV_CONTEXT, ids)
            LiveKey.History -> channelDao.pagingHistory(profileId, ids, HistoryLimit.rows(historyLimit, NO_LIMIT))
            LiveKey.Catchup -> if (playlist) channelDao.pagingCatchupOriginal(ids) else channelDao.pagingCatchup(ids)
            is LiveKey.Custom -> if (playlist) customCategoryDao.pagingChannels(profileId, key.id, ids) else customCategoryDao.pagingChannelsAlpha(profileId, key.id, ids)
            is LiveKey.Folder -> if (group != null) {
                if (playlist) channelDao.pagingByCategories(group) else channelDao.pagingByCategoriesAlpha(group)
            } else {
                val ctxKey = contextKey(key.id) ?: ""
                // Fast path: no manual order in this folder → the plain indexed query has
                // the identical (sortOrder, name) order without the join-sort.
                if (!hasManualOrder(ctxKey)) {
                    if (playlist) channelDao.pagingByCategory(key.id) else channelDao.pagingByCategoryAlpha(key.id)
                } else {
                    if (playlist) channelDao.pagingByCategoryManual(key.id, profileId, ctxKey) else channelDao.pagingByCategoryManualAlpha(key.id, profileId, ctxKey)
                }
            }
        }
    } else {
        when (key) {
            // Across the whole playlist the name index answers: a substring LIKE read every channel, twice
            // with the paging count, on each key. Symbols-only text still falls back to it.
            LiveKey.All -> tv.own.owntv.core.content.SearchReader.ftsQuery(query)?.let { channelDao.search(it, ids) } ?: channelDao.searchAll(query, ids)
            LiveKey.Favorites -> channelDao.searchFavorites(query, fts, profileId, ids)
            LiveKey.History -> channelDao.searchHistory(query, fts, profileId, ids, HistoryLimit.rows(historyLimit, NO_LIMIT))
            LiveKey.Catchup -> tv.own.owntv.core.content.SearchReader.ftsQuery(query)?.let { channelDao.searchCatchupFts(it, ids) } ?: channelDao.searchCatchup(query, ids)
            is LiveKey.Custom -> customCategoryDao.searchChannels(query, fts, profileId, key.id, ids)
            is LiveKey.Folder -> group?.let { channelDao.searchInCategories(query, fts, it) } ?: channelDao.searchInCategory(query, fts, key.id)
        }
    }
}

/** The live row count for one rail selection. */
@OptIn(ExperimentalCoroutinesApi::class)
fun liveCountFlow(
    key: LiveKey,
    profileId: Long,
    sourceIds: List<Long>,
    hiddenCats: Set<Long>,
    channelDao: ChannelDao,
    customCategoryDao: CustomCategoryDao,
    folderIds: (Long) -> List<Long> = { listOf(it) },
): Flow<Int> {
    val ids = sourceIds.ifEmpty { listOf(-1L) }
    return when (key) {
        LiveKey.All -> if (hiddenCats.isEmpty()) channelDao.countAll(ids) else channelDao.countAllExcluding(ids, hiddenCats.toList())
        LiveKey.Favorites -> PlaylistTwins.observeLook(ids)
            .flatMapLatest { channelDao.countFavorites(profileId, ids, it.twins, it.gone) }
        LiveKey.History -> PlaylistTwins.observeLook(ids)
            .flatMapLatest { channelDao.countHistory(profileId, ids, it.twins, it.gone) }
        LiveKey.Catchup -> channelDao.observeCatchupCount(ids)
        is LiveKey.Custom -> customCategoryDao.countMembers(profileId, MediaType.LIVE, key.id, ids)
        is LiveKey.Folder -> folderIds(key.id).takeIf { it.size > 1 }?.let { channelDao.countByCategories(it) }
            ?: channelDao.countByCategory(key.id)
    }
}

/**
 * A channel the user has not hidden, in a category they have not hidden.
 *
 * A hidden provider category hides its channels only where they appear *because of* that category.
 * In a list the user built — a custom category, Favorites, History — the channel is there on its own
 * merit, so hiding its provider folder must not empty it (the Guide already worked this way).
 */
fun isChannelVisible(ch: ChannelEntity, cust: SectionCustomizations, hiddenCats: Set<Long>, key: LiveKey? = null): Boolean =
    !cust.hidesChannel(ch) &&
        (!hiddenCategoryApplies(key) || !cust.isRepeat(ch)) &&
        (!hiddenCategoryApplies(key) || ch.categoryId == null || ch.categoryId !in hiddenCats)

/** Whether a hidden provider category filters the list shown for [key] (see [isChannelVisible]). */
fun hiddenCategoryApplies(key: LiveKey?): Boolean =
    key !is LiveKey.Custom && key != LiveKey.Favorites && key != LiveKey.History
