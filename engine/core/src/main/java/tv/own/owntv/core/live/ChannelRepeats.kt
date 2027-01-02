package tv.own.owntv.core.live

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.RepeatedChannel

/** Ids asked for at once: SQLite takes 999 arguments. */
private const val IDS_AT_ONCE = 300

/**
 * The channels shown once though two playlists have them: one file added under two addresses used to double the whole
 * list. They are left out on screen only. With the earlier playlist off or removed there is nothing to repeat, and they
 * are back. What the viewer gathered (Favorites, recent, groups of one's own) keeps them.
 */
data class ChannelRepeats(
    val rows: List<RepeatedChannel> = emptyList(),
    /** Playlists and groups with nothing but repeats: their rows need not be read at all. */
    val playlists: Set<Long> = emptySet(),
    val groups: Set<Long> = emptySet(),
    /** See [VisibleRepeats.adult] and [VisibleRepeats.gone]. */
    val adult: Set<Long> = emptySet(),
    val gone: Set<Long> = emptySet(),
) {
    /** [cust] that leaves these out. */
    fun appliedTo(cust: SectionCustomizations): SectionCustomizations =
        if (rows.isEmpty() && adult.isEmpty()) cust else cust.copy(repeats = ids, adultCopies = adult)

    val ids: Set<Long> by lazy { rows.mapTo(HashSet(rows.size)) { it.id } }

    /** How many of them the plain count of the list [key] still holds; [folders] are the groups it stands for. */
    fun countIn(key: LiveKey, hiddenCats: Set<Long>, folders: Set<Long>): Int = when (key) {
        LiveKey.All -> rows.count { it.categoryId == null || it.categoryId !in hiddenCats }
        LiveKey.Catchup -> rows.count { it.catchup }
        is LiveKey.Folder -> rows.count { it.categoryId in folders }
        else -> 0
    }

    companion object {
        /** [inPlaylist] and [inGroup] are how many channels each of them has in all. */
        fun of(rows: List<RepeatedChannel>, inPlaylist: Map<Long, Int>, inGroup: Map<Long, Int>) = ChannelRepeats(
            rows,
            playlists = rows.groupingBy { it.sourceId }.eachCount().filter { (id, n) -> inPlaylist[id] == n }.keys,
            groups = rows.mapNotNull { it.categoryId }.groupingBy { it }.eachCount()
                .filter { (id, n) -> inGroup[id] == n }.keys,
        )
    }
}

/**
 * The repeats among [sourceIds] for a viewer with the rules [cust], as either changes; playlists with no channel in
 * common ask nothing. What the viewer hid is looked at only where something is hidden.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun ChannelDao.observeChannelRepeats(
    sourceIds: List<Long>,
    cust: Flow<SectionCustomizations> = flowOf(SectionCustomizations()),
): Flow<ChannelRepeats> = PlaylistTwins.observe(sourceIds).flatMapLatest { twins ->
    if (twins.isEmpty()) return@flatMapLatest flowOf(ChannelRepeats())
    cust.distinctUntilChangedBy { it.hiding() }.flatMapLatest { rules ->
        if (VisibleRepeats.matters(rules)) {
            observePairs(twins).mapLatest { pairs ->
                val seen = VisibleRepeats.of(pairs, rules)
                repeatsOf(seen.rows, twins).copy(adult = seen.adult, gone = seen.gone)
            }
        } else {
            observeRepeats(twins).mapLatest { repeatsOf(it, twins) }
        }
    }
}.distinctUntilChanged().onEach { PlaylistTwins.hidden(it.gone) }

/** What [VisibleRepeats] looks at: renaming a channel reads nothing anew. */
private fun SectionCustomizations.hiding(): List<Any> =
    listOf(hiddenItems, hiddenCategories, hideAdult, adultMarks, adultGroups)

private suspend fun ChannelDao.repeatsOf(rows: List<RepeatedChannel>, sourceIds: List<Long>): ChannelRepeats =
    if (rows.isEmpty()) {
        ChannelRepeats()
    } else {
        ChannelRepeats.of(
            rows,
            inPlaylist = rows.map { it.sourceId }.distinct().associateWith { countForSourceOnce(it) },
            inGroup = countsByCategory(sourceIds).associate { it.categoryId to it.itemCount },
        )
    }

/** [cust] that knows which of [found] are repeats, for the lists read once: search, the phone, the system's search. */
suspend fun ChannelDao.withRepeats(
    cust: SectionCustomizations,
    sourceIds: List<Long>,
    found: List<ChannelEntity>,
): SectionCustomizations {
    val twins = PlaylistTwins.among(sourceIds)
    if (twins.isEmpty() || found.isEmpty()) return cust
    val ids = found.map { it.id }.distinct().chunked(IDS_AT_ONCE)
    if (!VisibleRepeats.matters(cust)) {
        return cust.copy(repeats = ids.flatMap { repeatsAmong(twins, it) }.mapTo(HashSet()) { it.id })
    }
    val seen = VisibleRepeats.of(ids.flatMap { pairsAmong(twins, it) }.distinct(), cust)
    return cust.copy(repeats = seen.rows.mapTo(HashSet()) { it.id }, adultCopies = seen.adult)
}

/** [channel] and the same one in the other playlists: hidden, marked or shown again, they go together. */
suspend fun ChannelDao.allCopiesOf(channel: ChannelEntity): List<ChannelEntity> =
    (listOf(channel) + twinsOf(channel.id)).distinctBy { it.id }
