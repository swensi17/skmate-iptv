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
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.model.MediaType

/**
 * The films and series of the viewer's libraries as the hall shows them. Read in pieces and only what a card needs, off
 * the main thread: sixty thousand titles are nothing to wait for. Hidden groups and those for adults are left out.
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
    fun changes(profileId: Long, libraries: List<Long>): Flow<Any> = combine(
        movieDao.countAll(libraries), seriesDao.countAll(libraries),
        customize.observe(profileId, MediaType.MOVIE), customize.observe(profileId, MediaType.SERIES),
    ) { films, shows, a, b -> listOf(films, shows, a.hiddenCategories, b.hiddenCategories) }.distinctUntilChanged()

    suspend fun films(profileId: Long, libraries: List<Long>, known: KnownTitles): List<KinoItem> = withContext(work) {
        if (libraries.isEmpty()) return@withContext emptyList()
        val isKid = profileDao.getById(profileId)?.isKids == true
        val out = ArrayList<KinoItem>()
        for (type in listOf(MediaType.MOVIE, MediaType.SERIES)) {
            val isSeries = type == MediaType.SERIES
            val away = away(libraries, type, isKid, customize.observe(profileId, type).first())
            var after = 0L
            while (true) {
                val part = if (isSeries) seriesDao.ownTitles(libraries, after, PART) else movieDao.ownTitles(libraries, after, PART)
                for (title in part) {
                    if (title.categoryId == null || title.categoryId !in away) out += ownItem(title, isSeries, known)
                }
                after = part.lastOrNull()?.id ?: break
                if (part.size < PART) break
                yield()
            }
        }
        out
    }

    private suspend fun away(libraries: List<Long>, type: MediaType, isKid: Boolean, mine: SectionCustomizations): Set<Long> {
        val groups = categoryDao.observe(libraries, type).first()
        return AdultCategoryClassifier.hiddenCategoryIds(groups, mine.hiddenCategories, isKid) +
            groups.filter { AdultCategoryClassifier.isAdult(it, isKidsProfile = false) }.map { it.id }
    }

    private companion object {
        const val PART = 1_000
    }
}
