@file:Suppress("LongParameterList", "MaxLineLength")

package tv.own.owntv.features.kino

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.backup.UserDataWriter
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.dao.FavoriteDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SeriesProgressRow
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.kino.ClipFacts
import tv.own.owntv.core.kino.ClipSides
import tv.own.owntv.core.kino.KinoFilms
import tv.own.owntv.core.kino.KinoGoing
import tv.own.owntv.core.kino.KinoHall
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLibrary
import tv.own.owntv.core.kino.KinoLists
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoPlaces
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.KinoRowId
import tv.own.owntv.core.kino.KinoShowPlace
import tv.own.owntv.core.kino.KinoStore
import tv.own.owntv.core.kino.KinoTube
import tv.own.owntv.core.kino.KinoTubePages
import tv.own.owntv.core.kino.KnownTitles
import tv.own.owntv.core.kino.areMostlyClips
import tv.own.owntv.core.kino.asMovie
import tv.own.owntv.core.kino.cinemaItem
import tv.own.owntv.core.kino.clipOf
import tv.own.owntv.core.kino.clipsAround
import tv.own.owntv.core.kino.clipsOf
import tv.own.owntv.core.kino.goingOn
import tv.own.owntv.core.kino.isSeen
import tv.own.owntv.core.kino.isWhole
import tv.own.owntv.core.kino.kinoRows
import tv.own.owntv.core.kino.named
import tv.own.owntv.core.kino.of
import tv.own.owntv.core.kino.picked
import tv.own.owntv.core.kino.playId
import tv.own.owntv.core.kino.shelfOf
import tv.own.owntv.core.kino.tmdbId
import tv.own.owntv.core.kino.tubeOf
import tv.own.owntv.core.kino.withClips
import tv.own.owntv.core.metadata.AheadOfPage
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.movies.CinemaCatalog
import tv.own.owntv.features.title.MorePlace
import tv.own.owntv.features.title.titleBackdropSize
import tv.own.owntv.ui.theme.DevicePerf

/** A playlist or a library of the viewer that is on. */
internal data class KinoList(val id: Long, val name: String, val isLibrary: Boolean)

/** What the hall has to show. */
internal sealed interface KinoShow {
    data object Loading : KinoShow

    /** The catalogue never came, and the viewer has no films of their own. */
    data object Offline : KinoShow

    /** Every source is switched off. */
    data object Empty : KinoShow

    class Ready(val films: List<KinoItem>, val hall: KinoHall, val rows: List<KinoRow>) : KinoShow {
        val sources: Set<String> = films.mapTo(HashSet()) { it.from }
        val hasFolders: Boolean = films.any { it.folder != null }

        /** All that may have been begun: the most watched may be too old for the [films]. */
        fun watchable(clips: Map<String, KinoTubePages.Had>): List<KinoItem> =
            films + hall.top + hall.tubes.flatMap(clips::shelfOf)
    }
}

/** The page as it stands: the rows, or with a filter or a search the [grid]. */
internal class KinoView(
    val show: KinoShow,
    val pick: KinoPick,
    val grid: List<KinoItem>?,
    /** The rows of the first page, the favourites among them. */
    val rows: List<KinoRow> = emptyList(),
    val hasFavourites: Boolean = false,
    /** The channel it is inside of. */
    val clips: KinoClips? = null,
    /** The words the [grid] was looked for by. */
    val query: String = "",
) {
    /** Mostly clips are in the [grid]: the cards lie. */
    val isWide: Boolean = clips?.let { it.tube.count > 0 } ?: (grid?.let(::areMostlyClips) == true)

    /** Whether the clips of channels are among what a filter offers. */
    val hasClips: Boolean
        get() = !pick.isInside && (show as? KinoShow.Ready)?.hall?.tubes?.isNotEmpty() == true

    /** Whether there are categories to choose from; a studio is not divided into them. */
    val hasFolders: Boolean
        get() = !pick.isInside && (hasFavourites || pick.folder != null || (show as? KinoShow.Ready)?.hasFolders == true)

    /** The studio, the collection or the channel it is inside of. */
    val inside: String?
        get() = clips?.name ?: (show as? KinoShow.Ready)?.hall?.let { hall ->
            pick.studio?.let { id -> hall.studios.firstOrNull { it.id == id }?.name }
                ?: pick.set?.let { id -> hall.sets.firstOrNull { it.id == id }?.name }
        }
}

/** A channel opened whole: which [pages] of it are here, and whether the last one asked for did not come. */
internal class KinoClips(val tube: KinoTube, val name: String, val pages: Int, val isWhole: Boolean, val hasFailed: Boolean) {
    /** More clips are on their way. */
    val isWaiting: Boolean get() = !isWhole && !hasFailed
}

/** A film's page over the hall: ours, or [own] of a playlist. */
internal class KinoPage(val item: KinoItem?, val own: MovieEntity?) {
    val place = MorePlace()
}

/** A clip being played: a part of [item] from [startMs]. */
internal class KinoReel(
    val item: KinoItem,
    val part: Int,
    val startMs: Long,
    /** Plays a part that is a file. */
    val onFile: (MovieEntity, Long) -> Unit,
) {
    /** The clips beside it in its category; none until they are found. */
    var sides by mutableStateOf(ClipSides.None)
}

/**
 * The film hall on the TV and on the phone: the catalogue, the viewer's playlists beside it, the filters, and where the
 * viewer stands. All of it outlives the player, which takes the section off the screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("ReturnCount", "TooManyFunctions")
internal class KinoViewModel(
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val progressDao: ProgressDao,
    private val userData: UserDataWriter,
    private val store: KinoStore,
    private val library: KinoLibrary,
    private val metadata: MetadataRepository,
    private val favorites: FavoriteDao,
    private val catalog: CinemaCatalog,
) : ViewModel() {
    private sealed interface Hall {
        data object Loading : Hall
        data object Failed : Hall
        data class Came(val hall: KinoHall) : Hall
    }

    /** Whose films they are and of which playlists; [lists] are those playlists by name. */
    private data class Shelf(val profile: Long, val ids: KinoLists, val lists: List<KinoList>)
    private class Own(val of: Pair<Long, KinoLists>, val films: List<KinoItem>)

    private val isMissed = MutableStateFlow(false)
    private val hall: Flow<Hall> = combine(store.hall, isMissed) { came, isMissed ->
        came?.let(Hall::Came) ?: if (isMissed) Hall.Failed else Hall.Loading
    }
    private val profile: Flow<Long> = settings.activeProfileId.distinctUntilChanged()

    private val shelf: StateFlow<Shelf?> = activeProfileSources(settings, sourceDao).map { on ->
        val lists = on.sources.map { KinoList(it.id, it.name, it.id in on.libraries) }.sortedBy { it.isLibrary }
        Shelf(on.profileId, KinoLists(on.movieSourceIds, on.seriesSourceIds), lists)
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), null)

    /** The list read before stays till the new one is. */
    private val own: StateFlow<Own?> = shelf.filterNotNull().map { it.profile to it.ids }
        .distinctUntilChanged()
        .flatMapLatest { of -> if (of.first < 0 || of.second.isEmpty) flowOf(Own(of, emptyList())) else readOwn(of) }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private fun readOwn(of: Pair<Long, KinoLists>): Flow<Own> {
        var isFirst = true
        return library.changes(of.first, of.second).mapLatest {
            // A playlist being loaded counts anew all the time.
            if (!isFirst) delay(SETTLE_MS)
            isFirst = false
            Own(of, library.films(of.first, of.second, store.known()))
        }
    }

    private val lastCinema = LastMade<List<KinoItem>>()
    private val lastShow = LastMade<KinoShow>()
    private val lastMarked = LastMade<Marked>()
    private val lastView = LastMade<KinoView>()

    /** A playlist without films has cinema channels: what they show stands in the hall, OK opens the channel. */
    private val cinema: StateFlow<List<KinoItem>> = catalog.cards.mapLatest { cards ->
        val known = if (cards.isEmpty()) KnownTitles.None else store.known()
        lastCinema.of(cards, known) { cards.map { cinemaItem(it, known) } }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), emptyList())

    /** Which of the hall's own sources are switched off. */
    val off: StateFlow<Set<String>?> = profile.flatMapLatest { settings.kinoOff(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), null)

    /** The viewer's own films, or null once they have been waited for long enough: the page is drawn whole, not row by row. */
    private val ownRead: Flow<Own?> = flow {
        withTimeoutOrNull(OWN_WAIT_MS) { own.filterNotNull().first() }
        emitAll(own)
    }

    private val show: StateFlow<KinoShow> = combine(hall, ownRead, shelf, off, cinema) { hall, own, shelf, off, cinema ->
        if (shelf == null || off == null) {
            KinoShow.Loading
        } else {
            // The day as well: some rows are for a season.
            lastShow.of(hall, own, shelf, off, cinema, LocalDate.now()) { shown(hall, own, shelf, off, cinema) }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), KinoShow.Loading)

    private fun shown(hall: Hall, own: Own?, shelf: Shelf, off: Set<String>, cinema: List<KinoItem>): KinoShow {
        val read = own?.takeIf { it.of == shelf.profile to shelf.ids }
        val isWaiting = read == null
        val mine = read?.films.orEmpty() + cinema
        val known = (hall as? Hall.Came)?.hall
        val ours = if (KinoPlaces.all { it in off }) emptyList() else known?.films?.filter { it.from !in off }
        val films = when {
            ours != null -> ours + mine
            // The hall did not come, the viewer's own films did.
            hall == Hall.Failed && mine.isNotEmpty() -> mine
            else -> return if (hall == Hall.Failed && !isWaiting) KinoShow.Offline else KinoShow.Loading
        }
        if (films.isEmpty()) return if (isWaiting) KinoShow.Loading else KinoShow.Empty
        val names = (known ?: KinoHall.None).without(off)
        return KinoShow.Ready(films, names, kinoRows(films, names))
    }

    /** What the films come from: every library, and the playlists that have any. */
    val lists: StateFlow<List<KinoList>> = combine(shelf, show) { shelf, show ->
        val from = (show as? KinoShow.Ready)?.sources.orEmpty()
        shelf?.lists.orEmpty().filter { it.isLibrary || it.id.toString() in from }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), emptyList())

    private data class Marks(private val films: Set<Long>, private val shows: Set<Long>) {
        fun has(item: KinoItem): Boolean = item.own != null && item.own in (if (item.isSeries) shows else films)
    }

    private val marks: Flow<Marks> = profile.flatMapLatest { pid ->
        if (pid < 0) {
            flowOf(Marks(emptySet(), emptySet()))
        } else {
            combine(favorites.observeFavoriteIds(pid, MediaType.MOVIE), favorites.observeFavoriteIds(pid, MediaType.SERIES)) { films, shows ->
                Marks(films.toSet(), shows.toSet())
            }
        }
    }

    /** The hall with the viewer's favourites found in it. */
    private class Marked(val show: KinoShow, val marks: Marks, val found: List<KinoItem>) {
        val rows: List<KinoRow> = run {
            val made = (show as? KinoShow.Ready)?.rows.orEmpty()
            val first = found.filter { !it.isAdult }.take(FAVOURITES)
            if (first.isEmpty()) made else listOf(KinoFilms(KinoRowId.FAVOURITES, KinoLook.POSTER, first)) + made
        }
    }

    private val marked: Flow<Marked> = combine(show, marks) { show, marks ->
        lastMarked.of(show, marks) { Marked(show, marks, (show as? KinoShow.Ready)?.films.orEmpty().filter(marks::has)) }
    }.flowOn(Dispatchers.Default)

    private val _pick = MutableStateFlow(KinoPick.None)
    val pick: StateFlow<KinoPick> = _pick.asStateFlow()
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** What was read of the channels, and whether the last page asked for did not come. */
    private val hasFailed = MutableStateFlow(false)
    private val read = combine(store.clips, hasFailed, ::Pair)

    val view: StateFlow<KinoView> = combine(marked, combine(_pick, _query, ::Pair), read, ::Triple).mapLatest { (marked, asked, read) ->
        lastView.of(marked, asked, read) { viewOf(marked, asked, read) }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), KinoView(KinoShow.Loading, KinoPick.None, null))

    private fun viewOf(
        marked: Marked,
        asked: Pair<KinoPick, String>,
        read: Pair<Map<String, KinoTubePages.Had>, Boolean>,
    ): KinoView {
        val (pick, query) = asked
        val show = marked.show
        val tube = pick.tube?.let { id -> (show as? KinoShow.Ready)?.hall?.tubes?.firstOrNull { it.id == id } }
        val isAsked = pick.isPicked || query.isNotBlank()
        val grid = when {
            show !is KinoShow.Ready || !isAsked -> null
            pick.tube != null -> named(tube?.let(read.first::shelfOf).orEmpty(), query)
            else -> picked(withClips(show.films, show.hall.tubes, read.first), pick, query, marked.marks::has)
        }
        val clips = tube?.let {
            val name = (show as KinoShow.Ready).hall.plan?.names?.get(it.id) ?: it.name
            KinoClips(it, name, read.first.of(it)?.pages ?: 0, read.first.isWhole(it), read.second)
        }
        return KinoView(show, pick, grid, marked.rows, marked.found.isNotEmpty(), clips, query)
    }

    /** The kept places in films, ours and the viewer's, by the number they are kept under. */
    val places: StateFlow<Map<Long, PlaybackProgressEntity>> = profile
        .flatMapLatest { if (it < 0) flowOf(emptyList()) else progressDao.observeMovieProgress(it) }
        .map { all -> all.associateBy { it.itemId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), emptyMap())

    /** The shows being watched: an episode left, or the one after the last. */
    private val shows: Flow<List<KinoShowPlace>> = profile.flatMapLatest { pid ->
        if (pid < 0) {
            flowOf(emptyList())
        } else {
            progressDao.observeLatestEpisodeProgressPerSeries(pid).mapLatest { all ->
                all.sortedByDescending { it.updatedAt }.take(SHOWS).mapNotNull { showPlace(pid, it) }
            }
        }
    }.flowOn(Dispatchers.Default)

    private suspend fun showPlace(pid: Long, last: SeriesProgressRow): KinoShowPlace? {
        val share = if (last.durationMs > 0) last.positionMs.toFloat() / last.durationMs else 0f
        if (share < SEEN) return KinoShowPlace(last.seriesId, share, last.updatedAt).takeIf { share > 0 }
        val episode = progressDao.lastWatchedEpisodeId(pid, last.seriesId) ?: return null
        return EpisodeOrder.after(seriesDao.episodesBySeriesOnce(last.seriesId), episode)
            ?.let { KinoShowPlace(last.seriesId, 0f, last.updatedAt) }
    }

    val going: StateFlow<List<KinoGoing>> = combine(show, places, shows, store.clips) { show, places, shows, clips ->
        if (show is KinoShow.Ready) goingOn(show.watchable(clips), places.values, shows) else emptyList()
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), emptyList())

    val place = KinoPlace()

    /** The pages opened one from another over the hall. */
    val pages = mutableStateListOf<KinoPage>()

    /** The clip on screen; null: none. */
    var reel by mutableStateOf<KinoReel?>(null)
        private set
    private var reelProfile = -1L

    init {
        load()
        // The playlist the films were asked from is closed: they are asked from everywhere again.
        viewModelScope.launch {
            shelf.filterNotNull().collect { now ->
                val from = _pick.value.from
                if (from != null && from !in KinoPlaces && now.lists.none { it.id.toString() == from }) choose(KinoPick.None)
            }
        }
    }

    /** While the hall is on screen the cards of cinema channels stay as they are. */
    fun hold(isOnScreen: Boolean) = catalog.hold(isOnScreen)

    /** The kept catalogue at once; without one, the server's. */
    fun load() {
        viewModelScope.launch {
            isMissed.value = false
            isMissed.value = !store.load()
        }
    }

    /** Asks whether the author changed the catalogue, for as long as it is looked at. */
    suspend fun watch(): Unit = coroutineScope {
        launch { store.gate.recheck() }
        while (true) {
            store.look()
            delay(ASK_MS)
        }
    }

    fun choose(pick: KinoPick) {
        place.turned()
        hasFailed.value = false
        // What was looked for inside is not looked for in the hall: Back leads to the row it was opened from.
        if (_pick.value.isInside && !pick.isInside) _query.value = ""
        _pick.value = pick
    }

    fun search(text: String) {
        if (text == _query.value) return
        if (text.isBlank() != _query.value.isBlank()) place.turned() else place.at = null
        _query.value = text
    }

    /** The next page of the channel on screen. */
    suspend fun moreClips(tube: KinoTube) {
        hasFailed.value = !store.moreOf(tube)
    }

    /** All the clips of the channel on screen; false: they did not come. */
    suspend fun allClips(tube: KinoTube): Boolean = store.allOf(tube).also { hasFailed.value = !it }

    /** What the grid holds, a channel read to its end when [isWhole] is asked for; null: that did not come. */
    suspend fun grid(isWhole: Boolean): List<KinoItem>? {
        val now = view.value
        val clips = now.clips
        if (!isWhole || clips == null || clips.isWhole) return now.grid
        if (!allClips(clips.tube)) return null
        return view.first { it.pick != now.pick || it.clips?.isWhole != false }.takeIf { it.pick == now.pick }?.grid
    }

    /** Asks anew for the page that did not come. */
    fun askAgain() {
        hasFailed.value = false
    }

    /** What a filter offers now; inside a studio or a collection, of its own films. */
    suspend fun <T> offered(make: (List<KinoItem>) -> T): T = withContext(Dispatchers.Default) {
        val view = view.value
        val ready = view.show as? KinoShow.Ready
        val films = ready?.films.orEmpty()
        make(
            if (view.pick.isInside) {
                picked(films, KinoPick(studio = view.pick.studio, set = view.pick.set))
            } else {
                withClips(films, ready?.hall?.tubes.orEmpty(), store.clips.value)
            },
        )
    }

    /** Opens a film's page; a show of a playlist goes to [onShow], a cinema channel to [onChannel]. */
    fun open(item: KinoItem, onShow: (SeriesEntity) -> Unit, onChannel: (Long) -> Unit) {
        val channel = item.channelId
        when {
            channel != null -> onChannel(channel)
            item.own == null -> put(KinoPage(item, null))
            else -> find(item, { put(KinoPage(null, it)) }, onShow)
        }
    }

    /** The viewer's own film or show behind [item]. */
    fun find(item: KinoItem, onFilm: (MovieEntity) -> Unit, onShow: (SeriesEntity) -> Unit) {
        val id = item.own ?: return
        viewModelScope.launch {
            if (item.isSeries) seriesDao.getSeriesById(id)?.let(onShow) else movieDao.getById(id)?.let(onFilm)
        }
    }

    fun openOwn(film: MovieEntity) = put(KinoPage(null, film))

    private fun put(page: KinoPage) {
        if (pages.size >= DEEPEST) pages.removeAt(1)
        pages.add(page)
    }

    /** What TMDB knows of a film of the hall; its number is known, so nothing is looked for by name. */
    suspend fun details(item: KinoItem): MetadataCacheEntity? {
        val id = item.tmdbId ?: return null
        if (!settings.metadataConfig().enabled) return null
        return runCatching {
            metadata.cachedDetails(id, if (item.isSeries) MetadataType.TV else MetadataType.MOVIE, allowNetwork = true)
        }.getOrNull()
    }

    /** What the site of a clip says of it. */
    suspend fun facts(film: KinoItem): ClipFacts? = store.about(film)

    /** Around [film] the clips of its channel, which [facts] may name. */
    fun near(film: KinoItem, facts: ClipFacts?): KinoSaid {
        val tubes = (show.value as? KinoShow.Ready)?.hall?.tubes.orEmpty()
        val tube = store.clips.value.tubeOf(tubes, film, facts?.channel.orEmpty()) ?: return KinoSaid(facts)
        return KinoSaid(facts, tube.name, clipsAround(store.clips.value.clipsOf(tube), film.key))
    }

    private var looking: Job? = null

    /**
     * The cursor stands on [film]: rested on, it is likely to be opened. Its still, given to [onStill], and TMDB's word
     * come meanwhile. What has been asked for is not stopped by the next film.
     */
    fun lookAt(film: KinoItem, onStill: (String) -> Unit) {
        looking?.cancel()
        if (DevicePerf.weak || film.tmdbId == null) return
        looking = viewModelScope.launch {
            delay(MetadataRepository.LOOK_MS)
            film.still(titleBackdropSize)?.let(onStill)
            viewModelScope.launch(AheadOfPage) { details(film) }
        }
    }

    /** A part of a film from [atMs]: a clip here, a file in the app's own player by [onFile]. */
    fun start(item: KinoItem, part: Int, atMs: Long, onFile: (MovieEntity, Long) -> Unit) {
        val link = item.links.getOrNull(part) ?: return
        if (clipOf(link) != null) play(item, part, atMs, onFile) else onFile(item.asMovie(part), atMs)
    }

    /** Straight on from the place it was left at; a show opens on its next episode. */
    fun goOn(going: KinoGoing, onFile: (MovieEntity, Long) -> Unit, onShow: (SeriesEntity) -> Unit) {
        if (going.item.own == null) {
            start(going.item, going.part, places.value[going.item.playId(going.part)]?.positionMs ?: 0, onFile)
        } else {
            find(going.item, { onFile(it, places.value[it.id]?.positionMs ?: 0) }, onShow)
        }
    }

    private fun play(item: KinoItem, part: Int, startMs: Long, onFile: (MovieEntity, Long) -> Unit) {
        viewModelScope.launch {
            reelProfile = settings.activeProfileId.first()
            val now = KinoReel(item, part, startMs, onFile)
            reel = now
            if (item.isClip) now.sides = store.sides(item, (show.value as? KinoShow.Ready)?.hall?.tubes.orEmpty())
        }
    }

    /** Whether the next clip begins by itself, as an episode does. */
    val playsNext: Flow<Boolean> = settings.autoPlayNext

    /** From the clip [now] to one beside it, from its beginning. */
    fun turn(now: KinoReel, to: KinoItem) {
        if (reel === now) play(to, 0, 0, now.onFile)
    }

    fun stop() {
        reel = null
    }

    /** The part is over: the next one, or back to the page. */
    fun over(now: KinoReel) {
        if (reel !== now) return
        val part = now.part + 1
        val link = now.item.links.getOrNull(part)
        reel = if (link != null && clipOf(link) != null) KinoReel(now.item, part, 0, now.onFile) else null
        if (link != null && reel == null) now.onFile(now.item.asMovie(part), 0)
    }

    fun keep(now: KinoReel, atMs: Long, lengthMs: Long) {
        val pid = reelProfile
        if (pid < 0 || atMs <= 0 || lengthMs <= 0) return
        viewModelScope.launch { progressDao.save(place(pid, now.item.playId(now.part), atMs, lengthMs)) }
    }

    fun isSeen(item: KinoItem, places: Map<Long, PlaybackProgressEntity>): Boolean =
        item.links.indices.all { places[item.playId(it)]?.isSeen == true }

    fun mark(item: KinoItem, isSeen: Boolean) {
        viewModelScope.launch {
            val pid = settings.activeProfileId.first()
            if (pid < 0) return@launch
            for (part in item.links.indices) {
                val id = item.playId(part)
                if (isSeen) progressDao.save(place(pid, id, 1, 1)) else userData.clearProgress(pid, MediaType.MOVIE, id)
            }
        }
    }

    private fun place(profile: Long, id: Long, atMs: Long, lengthMs: Long) = PlaybackProgressEntity(
        profileId = profile, mediaType = MediaType.MOVIE, itemId = id, positionMs = atMs, durationMs = lengthMs,
    )

    private companion object {
        const val ASK_MS = 30_000L
        const val STAYS_MS = 5_000L
        const val SETTLE_MS = 1_500L
        const val OWN_WAIT_MS = 3_000L
        const val DEEPEST = 5
        const val FAVOURITES = 20
        const val SHOWS = 20
        const val SEEN = 0.95f
    }
}
