package tv.own.owntv.core.picks

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONException
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.CinemaLookup
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

/** A film or a show of the library, with TMDB's poster where the playlist has none. */
sealed interface LibraryTitle {
    val id: Long
    val name: String
    val poster: String?

    data class Film(val film: MovieEntity, override val poster: String?) : LibraryTitle {
        override val id get() = film.id
        override val name get() = film.name
    }

    data class Show(val show: SeriesEntity, override val poster: String?) : LibraryTitle {
        override val id get() = show.id
        override val name get() = show.name
    }
}

/** Whose page it is; [tmdbId] is null for a title TMDB does not know. */
data class PageOf(val film: MovieEntity?, val show: SeriesEntity?, val tmdbId: Int?) {
    val isSeries: Boolean get() = show != null
    internal val title: String
        get() = film?.let { it.canonicalTitle.ifBlank { it.name } } ?: show?.let { it.canonicalTitle.ifBlank { it.name } }.orEmpty()
    internal val year: Int? get() = film?.parsedYear ?: show?.parsedYear
    internal val id: Long? get() = film?.id ?: show?.id
    internal val group: Long? get() = film?.categoryId ?: show?.categoryId
}

enum class MoreKind { PARTS, LIKE, CATEGORY }

/** A row under a page; [name] is that of the playlist's group. */
data class MoreRow(val kind: MoreKind, val name: String?, val titles: List<LibraryTitle>)

/** What the viewer has: the films and the shows, without what is hidden. */
data class MoreScope(val films: PickScope, val shows: PickScope)

/**
 * What stands under a film's page: the other parts of its story, films like it, those of an actor. TMDB says which they
 * are, and only the ones the viewer's own library has are shown. Asked for once the page has stood a moment.
 */
class FilmMore(
    movieDao: MovieDao,
    seriesDao: SeriesDao,
    private val categories: CategoryDao,
    private val provider: MetadataProvider,
    private val settings: SettingsRepository,
) {
    private val films = MoviePickTable(movieDao)
    private val shows = SeriesPickTable(seriesDao)

    /** The films and shows of the library [who] plays in, those of the page's own kind first. */
    suspend fun ofActor(who: CastMember, page: PageOf, scope: MoreScope): List<LibraryTitle> = withContext(Dispatchers.Default) {
        if (!settings.metadataConfig().enabled) return@withContext emptyList()
        val body = (who.id ?: numberOf(who.name, page))?.let { ask("person/$it/combined_credits") }
            ?: return@withContext emptyList()
        listOf(page.isSeries, !page.isSeries).flatMap { series ->
            val credits = read { MoreRules.creditsOf(series, body) }.orEmpty()
            inLibrary(series, credits, page, scope).values
        }.take(PickSorter.MOST)
    }

    /** The rows that have something in them. */
    suspend fun under(page: PageOf, scope: MoreScope): List<MoreRow> = withContext(Dispatchers.Default) {
        val rows = ArrayList<MoreRow>()
        val used = HashSet<Long>()
        fun add(kind: MoreKind, name: String?, titles: Collection<LibraryTitle>, least: Int = 1) {
            val fresh = titles.filter { it.id !in used }.distinctBy { it.id }.take(PickSorter.MOST)
            if (fresh.size < least) return
            fresh.mapTo(used) { it.id }
            rows += MoreRow(kind, name, fresh)
        }
        page.id?.let(used::add)
        if (page.tmdbId != null && settings.metadataConfig().enabled) {
            val type = if (page.isSeries) "tv" else "movie"
            val links = ask("$type/${page.tmdbId}", "append_to_response" to "recommendations,similar")
                ?.let { read { MoreRules.linksOf(page.isSeries, it) } }
            if (links != null) {
                val parts = links.collection?.let { ask("collection/$it") }?.let { read { MoreRules.partsOf(it) } }.orEmpty()
                val found = inLibrary(page.isSeries, parts + links.like, page, scope)
                add(MoreKind.PARTS, null, parts.mapNotNull { found[it.one] })
                val like = links.like.mapNotNull { found[it.one] }
                add(MoreKind.LIKE, null, if (like.size < FEW) like + known(type, links.genres, page, scope) else like)
            }
        }
        page.group?.let { categories.getById(it) }?.let { add(MoreKind.CATEGORY, it.name, group(page, scope), LEAST_OF_GROUP) }
        rows
    }

    /** The best known films of the same genres, for a library with few of those TMDB names. */
    private suspend fun known(type: String, genres: List<Int>, page: PageOf, scope: MoreScope): Collection<LibraryTitle> {
        if (genres.isEmpty()) return emptyList()
        val with = genres.take(GENRES).joinToString(",")
        val films = coroutineScope {
            (1..PAGES).map { n ->
                async {
                    ask("discover/$type", "with_genres" to with, "sort_by" to "vote_count.desc", "include_adult" to "false", "page" to "$n")
                        ?.let { read { FilmCatalog.filmsOf(page.isSeries, it) } }.orEmpty()
                }
            }.awaitAll().flatten()
        }
        return inLibrary(page.isSeries, films, page, scope).values
    }

    /** Those after this one in the playlist's own order: every film of a group shows others. */
    private suspend fun group(page: PageOf, scope: MoreScope): List<LibraryTitle> {
        val most = PickSorter.MOST * 2
        return page.film?.let { shown(films, films.after(it, most), scope.films.hides) }
            ?: page.show?.let { shown(shows, shows.after(it, most), scope.shows.hides) }.orEmpty()
    }

    /** The titles of the library that are the films [wanted], by [KnownFilm.one] and in their order. */
    private suspend fun inLibrary(series: Boolean, wanted: List<KnownFilm>, page: PageOf, scope: MoreScope): Map<String, LibraryTitle> {
        val others = if (series == page.isSeries) MoreRules.without(wanted, page.title, page.year) else wanted
        return if (series) match(shows, MediaType.SERIES, others, scope.shows) else match(films, MediaType.MOVIE, others, scope.films)
    }

    private suspend fun <T : Any> match(
        table: PickTable<T>, type: MediaType, wanted: List<KnownFilm>, scope: PickScope,
    ): Map<String, LibraryTitle> {
        if (wanted.isEmpty() || scope.sourceIds.isEmpty()) return emptyMap()
        val match = LibraryMatch(wanted)
        table.each(scope.sourceIds, categories.away(scope, type), match::offer)
        val found = match.found()
        val byId = found.map { it.second }.chunked(PART_OF_IDS).flatMap { table.byIds(it) }.associateBy(table::id)
        val out = LinkedHashMap<String, LibraryTitle>()
        for ((film, id) in found) {
            val item = byId[id] ?: continue
            shown(table, listOf(item), scope.hides, film.poster).firstOrNull()?.let { out[film.one] = it }
        }
        return out
    }

    /** As the viewer sees them: the hidden left out, the renamed under their new names. */
    private fun <T : Any> shown(table: PickTable<T>, items: List<T>, hides: PickHides, poster: String? = null): List<LibraryTitle> =
        items.filter { table.key(it) !in hides.items }.mapNotNull { item ->
            val art = poster?.let { CinemaLookup.IMAGE_BASE + it }
            when (val named = hides.names[table.key(item)]?.let { table.named(item, it) } ?: item) {
                is MovieEntity -> LibraryTitle.Film(named, named.posterUrl?.ifBlank { null } ?: art)
                is SeriesEntity -> LibraryTitle.Show(named, named.posterUrl?.ifBlank { null } ?: art)
                else -> null
            }
        }

    /** A cast kept by an older version has no numbers in it. */
    private suspend fun numberOf(name: String, page: PageOf): Int? {
        val id = page.tmdbId ?: return null
        return ask("${if (page.isSeries) "tv" else "movie"}/$id/credits")?.let { read { MoreRules.personIn(it, name) } }
    }

    private suspend fun ask(path: String, vararg query: Pair<String, String>): String? = provider.listing(path, mapOf(*query))

    private inline fun <T> read(what: () -> T): T? = try {
        what()
    } catch (_: JSONException) {
        null
    }

    private companion object {
        /** Fewer films like it than this: the best known of its genres are looked for as well. */
        const val FEW = 8
        const val LEAST_OF_GROUP = 4
        const val GENRES = 2
        const val PAGES = 3
    }
}
