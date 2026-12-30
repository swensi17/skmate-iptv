package tv.own.owntv.core.picks

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.yield
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.CinemaLookup
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import java.util.Calendar

/** Whose rows they are: the playlists on screen and what the viewer has hidden in them. */
data class PickScope(val sourceIds: List<Long>, val hiddenCategories: Set<Long>, val hides: PickHides) {
    companion object {
        /** Before the playlists are known. */
        val None = PickScope(emptyList(), emptySet(), PickHides(emptySet(), emptyMap()))
    }
}

/** What the viewer hid or renamed; its own class so an unchanged one is compared, not walked. */
data class PickHides(val items: Set<String>, val names: Map<String, String>)

/** One row on screen; the name comes with it only for a genre. */
data class PickRow<T>(val kind: PickKind, val genre: String?, val items: List<T>)

/** [posters]: TMDB's, by the title's id; [folders]: one for a folder, by the category's id. */
data class Picks<T>(
    val rows: List<PickRow<T>> = emptyList(),
    val posters: Map<Long, String> = emptyMap(),
    val folders: Map<Long, String> = emptyMap(),
)

/**
 * The rows of picks for Films or for Series. Everything is read and compared off the main thread, after the list
 * itself is on screen; the last answer is kept, so the next opening of the page shows it at once.
 */
open class FilmPicks<T : Any>(
    private val type: MediaType,
    private val table: PickTable<T>,
    private val categories: CategoryDao,
    private val catalogs: FilmCatalogStore,
    private val settings: SettingsRepository,
    /** The app's own language, when none is set for TMDB. */
    private val uiLanguage: () -> String,
) {
    private class Kept<T>(val scope: PickScope, val size: Int, val catalogAt: Long, val picks: Picks<T>)

    @Volatile
    private var kept: Kept<T>? = null

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun rows(scope: Flow<PickScope>): Flow<Picks<T>> = combine(settings.filmPicks, scope, ::Pair)
        .distinctUntilChanged()
        .flatMapLatest { (on, s) -> if (on && s.sourceIds.isNotEmpty()) rowsOf(s) else flowOf(Picks()) }
        // The rows are an extra: without them the page is what it was.
        .catch { e ->
            Log.w(TAG, "picks of $type: ${e.message}")
            emit(Picks())
        }
        .flowOn(Dispatchers.Default)

    @OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun rowsOf(scope: PickScope): Flow<Picks<T>> = table.count(scope.sourceIds)
        .distinctUntilChanged()
        // A playlist being read grows by the second: its rows are made once it rests.
        .debounce { size -> if (kept?.let { it.scope == scope && it.size == size } == true) 0L else REST_MS }
        .flatMapLatest { size ->
            flow {
                if (size == 0) {
                    emit(Picks())
                    return@flow
                }
                kept?.takeIf { it.scope == scope }?.let { emit(it.picks) }
                val config = settings.metadataConfig()
                val tmdb = config.enabled
                val language = config.resolvedLanguage.ifBlank(uiLanguage)
                val series = type == MediaType.SERIES
                val had = if (tmdb) catalogs.kept(series, language) else null
                emit(made(scope, size, had))
                if (!tmdb) return@flow
                val fresh = catalogs.fresh(series, language)
                if (fresh !== had) emit(made(scope, size, fresh))
            }.distinctUntilChanged()
        }

    private suspend fun made(scope: PickScope, size: Int, catalog: FilmCatalog?): Picks<T> {
        val at = catalog?.at ?: 0L
        kept?.takeIf { it.scope == scope && it.size == size && it.catalogAt == at }?.let { return it.picks }
        // Films for adults stay in their own groups, whatever their mark.
        val away = categories.away(scope, type)
        val now = System.currentTimeMillis()
        val sorter = PickSorter(catalog, now, Calendar.getInstance().get(Calendar.YEAR))
        table.each(scope.sourceIds, away, sorter::offer)
        return picksOf(scope, sorter).also { kept = Kept(scope, size, at, it) }
    }

    private suspend fun picksOf(scope: PickScope, sorter: PickSorter): Picks<T> {
        val picked = sorter.rows()
        val byId = picked.flatMap { it.ids }.distinct().chunked(PART_OF_IDS)
            .flatMap { table.byIds(it) }
            .filter { table.key(it) !in scope.hides.items }
            .associateBy(table::id) { item -> scope.hides.names[table.key(item)]?.let { table.named(item, it) } ?: item }
        val rows = picked.map { PickRow(it.kind, it.genre, it.ids.mapNotNull(byId::get).take(PickSorter.MOST)) }
            .filter { it.items.size >= PickSorter.LEAST }
        return Picks(
            rows = rows,
            posters = sorter.posters.mapValues { CinemaLookup.IMAGE_BASE + it.value },
            folders = sorter.folders.mapValues { CinemaLookup.IMAGE_BASE + it.value },
        )
    }

    private companion object {
        const val TAG = "FilmPicks"
        const val REST_MS = 1_500L
    }
}

private const val PART = 1_000
internal const val PART_OF_IDS = 400

/** The groups whose titles are not offered: those the viewer hid, and those for adults. */
internal suspend fun CategoryDao.away(scope: PickScope, type: MediaType): Set<Long> =
    observe(scope.sourceIds, type).first()
        .filter { AdultCategoryClassifier.isAdult(it, isKidsProfile = false) }
        .mapTo(HashSet(scope.hiddenCategories)) { it.id }

/** Every title of [sourceIds] but those of the groups [away], in pieces: a library of any size costs the same memory. */
internal suspend fun <T> PickTable<T>.each(sourceIds: List<Long>, away: Set<Long>, onTitle: (PickSource) -> Unit) {
    var after = 0L
    while (true) {
        val part = sources(sourceIds, after, PART)
        for (title in part) if (title.categoryId == null || title.categoryId !in away) onTitle(title)
        after = part.lastOrNull()?.id ?: break
        if (part.size < PART) break
        yield()
    }
}

/** The one thing films and series differ in here: the table they stand in. */
interface PickTable<T> {
    fun count(sourceIds: List<Long>): Flow<Int>
    suspend fun sources(sourceIds: List<Long>, after: Long, limit: Int): List<PickSource>
    suspend fun byIds(ids: List<Long>): List<T>
    fun id(item: T): Long
    fun key(item: T): String
    fun named(item: T, name: String): T

    /** Those after [item] in its own group, in the playlist's order, and from the start of the group. */
    suspend fun after(item: T, limit: Int): List<T>
}

class MoviePicks(
    dao: MovieDao, categories: CategoryDao, catalogs: FilmCatalogStore, settings: SettingsRepository, language: () -> String,
) : FilmPicks<MovieEntity>(MediaType.MOVIE, MoviePickTable(dao), categories, catalogs, settings, language)

class SeriesPicks(
    dao: SeriesDao, categories: CategoryDao, catalogs: FilmCatalogStore, settings: SettingsRepository, language: () -> String,
) : FilmPicks<SeriesEntity>(MediaType.SERIES, SeriesPickTable(dao), categories, catalogs, settings, language)

internal class MoviePickTable(private val dao: MovieDao) : PickTable<MovieEntity> {
    override fun count(sourceIds: List<Long>) = dao.countAll(sourceIds)
    override suspend fun sources(sourceIds: List<Long>, after: Long, limit: Int) = dao.pickSources(sourceIds, after, limit)
    override suspend fun byIds(ids: List<Long>) = dao.getByIds(ids)
    override fun id(item: MovieEntity) = item.id
    override fun key(item: MovieEntity) = CustomizeKeys.movie(item)
    override fun named(item: MovieEntity, name: String) = item.copy(name = name)
    override suspend fun after(item: MovieEntity, limit: Int): List<MovieEntity> {
        val group = item.categoryId ?: return emptyList()
        return dao.groupAfter(group, item.sortOrder, item.name, limit) + dao.groupStart(group, limit)
    }
}

internal class SeriesPickTable(private val dao: SeriesDao) : PickTable<SeriesEntity> {
    override fun count(sourceIds: List<Long>) = dao.countAll(sourceIds)
    override suspend fun sources(sourceIds: List<Long>, after: Long, limit: Int) = dao.pickSources(sourceIds, after, limit)
    override suspend fun byIds(ids: List<Long>) = dao.getSeriesByIds(ids)
    override fun id(item: SeriesEntity) = item.id
    override fun key(item: SeriesEntity) = CustomizeKeys.series(item)
    override fun named(item: SeriesEntity, name: String) = item.copy(name = name)
    override suspend fun after(item: SeriesEntity, limit: Int): List<SeriesEntity> {
        val group = item.categoryId ?: return emptyList()
        return dao.groupAfter(group, item.sortOrder, item.name, limit) + dao.groupStart(group, limit)
    }
}
