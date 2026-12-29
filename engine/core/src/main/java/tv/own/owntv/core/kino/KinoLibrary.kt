package tv.own.owntv.core.kino

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.content.AdultLock
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.model.MediaType

/** The playlists whose films and whose series the hall shows. */
data class KinoLists(val films: List<Long>, val shows: List<Long>) {
    val isEmpty: Boolean get() = films.isEmpty() && shows.isEmpty()
}

/**
 * The films and series of the viewer's playlists as the hall shows them. Read in pieces and only what a card needs, off
 * the main thread: sixty thousand titles are nothing to wait for. What the viewer or the lock hides is left out, what is
 * for adults is said to be.
 */
class KinoLibrary(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val customize: CustomizationStore,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) {
    /** Says something new when what [films] gives may have changed. */
    fun changes(profileId: Long, lists: KinoLists): Flow<Any> = combine(
        movieDao.countAll(lists.films), seriesDao.countAll(lists.shows),
        customize.observe(profileId, MediaType.MOVIE), customize.observe(profileId, MediaType.SERIES), AdultLock.locked,
    ) { films, shows, a, b, isLocked -> listOf(films, shows, a, b, isLocked) }.distinctUntilChanged()

    suspend fun films(profileId: Long, lists: KinoLists, known: KnownTitles): List<KinoItem> = withContext(work) {
        val isKid = profileDao.getById(profileId)?.isKids == true
        val out = ArrayList<KinoItem>()
        read(lists.films, isSeries = false, shelves(profileId, lists.films, MediaType.MOVIE, isKid), known, out)
        read(lists.shows, isSeries = true, shelves(profileId, lists.shows, MediaType.SERIES, isKid), known, out)
        out
    }

    private suspend fun read(from: List<Long>, isSeries: Boolean, shelves: Shelves, known: KnownTitles, out: MutableList<KinoItem>) {
        if (from.isEmpty()) return
        var after = 0L
        while (true) {
            val part = if (isSeries) seriesDao.ownTitles(from, after, PART) else movieDao.ownTitles(from, after, PART)
            for (title in part) shelves.stand(title, isSeries, known)?.let { out += it }
            after = part.lastOrNull()?.id ?: return
            if (part.size < PART) return
            yield()
        }
    }

    private suspend fun shelves(profileId: Long, from: List<Long>, type: MediaType, isKid: Boolean): Shelves {
        val mine = customize.observe(profileId, type).first()
        val groups = categoryDao.observe(from, type).first()
        return Shelves(
            mine = mine,
            away = AdultCategoryClassifier.hiddenCategoryIds(groups, mine.hiddenCategories, isKid),
            adult = groups.filter { AdultCategoryClassifier.isAdult(it, isKid, profileId) }.mapTo(HashSet()) { it.id },
            names = groups.associate { it.id to (mine.categoryNames[CustomizeKeys.category(it)] ?: it.name) },
        )
    }

    /** How the viewer has the titles of a section arranged. */
    private class Shelves(
        private val mine: SectionCustomizations,
        private val away: Set<Long>,
        private val adult: Set<Long>,
        private val names: Map<Long, String>,
    ) {
        private val hasOwnWords = mine.hiddenItems.isNotEmpty() || mine.itemNames.isNotEmpty()

        /** Null for what is hidden. */
        fun stand(title: OwnTitle, isSeries: Boolean, known: KnownTitles): KinoItem? {
            if (title.categoryId in away) return null
            val key = if (hasOwnWords) CustomizeKeys.title(title.sourceId, title.remoteId, title.name) else null
            if (key != null && key in mine.hiddenItems) return null
            val named = key?.let { mine.itemNames[it] }?.let { title.copy(name = it) } ?: title
            return ownItem(named, isSeries, known, names[title.categoryId], title.categoryId in adult)
        }
    }

    private companion object {
        const val PART = 1_000
    }
}
