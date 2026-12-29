@file:Suppress("MaxLineLength")

package tv.own.owntv.features.kino

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.backup.UserDataWriter
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.kino.KinoGoing
import tv.own.owntv.core.kino.KinoHall
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLibrary
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoPlaces
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.KinoStore
import tv.own.owntv.core.kino.asMovie
import tv.own.owntv.core.kino.clipOf
import tv.own.owntv.core.kino.goingOn
import tv.own.owntv.core.kino.isSeen
import tv.own.owntv.core.kino.kinoRows
import tv.own.owntv.core.kino.picked
import tv.own.owntv.core.kino.playId
import tv.own.owntv.core.kino.tmdbId
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.switchedOnSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.title.MorePlace

/** A library of the viewer that is on. */
internal data class KinoList(val id: Long, val name: String)

/** What the hall has to show. */
internal sealed interface KinoShow {
    data object Loading : KinoShow

    /** The catalogue never came, and the viewer has no films of their own. */
    data object Offline : KinoShow

    /** Every source is switched off. */
    data object Empty : KinoShow

    class Ready(val films: List<KinoItem>, val hall: KinoHall, val rows: List<KinoRow>) : KinoShow
}

/** The page as it stands: the rows, or with a filter or a search the [grid]. */
internal class KinoView(val show: KinoShow, val pick: KinoPick, val grid: List<KinoItem>?) {
    /** The studio or the collection it is inside of. */
    val inside: String?
        get() = (show as? KinoShow.Ready)?.hall?.let { hall ->
            pick.studio?.let { id -> hall.studios.firstOrNull { it.id == id }?.name }
                ?: pick.set?.let { id -> hall.sets.firstOrNull { it.id == id }?.name }
        }
}

/** A film's page over the hall: ours, or [own] of a library. */
internal class KinoPage(val item: KinoItem?, val own: MovieEntity?) {
    val place = MorePlace()
}

/** A clip being played: a part of [item] from [startMs]. */
internal class KinoReel(val item: KinoItem, val part: Int, val startMs: Long)

/**
 * The film hall on the TV and on the phone: the catalogue, the viewer's libraries beside it, the filters, and where the
 * viewer stands. All of it outlives the player, which takes the section off the screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList", "ReturnCount", "TooManyFunctions")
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
) : ViewModel() {
    private sealed interface Hall {
        data object Loading : Hall
        data object Failed : Hall
        class Came(val hall: KinoHall) : Hall
    }

    private class Own(val of: List<Long>, val films: List<KinoItem>)

    private val hall = MutableStateFlow<Hall>(Hall.Loading)
    private val profile: Flow<Long> = settings.activeProfileId.distinctUntilChanged()

    val lists: StateFlow<List<KinoList>?> = profile.flatMapLatest { pid ->
        if (pid < 0) {
            flowOf(emptyList())
        } else {
            combine(switchedOnSources(settings, sourceDao, pid), settings.librarySourceIds) { on, libraries ->
                on.filter { it.id in libraries }.map { KinoList(it.id, it.name) }
            }
        }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), null)

    /** The list read before stays till the new one is. */
    private val own: StateFlow<Own?> = combine(profile, lists) { pid, lists -> pid to lists?.map { it.id } }
        .distinctUntilChanged()
        .flatMapLatest { (pid, ids) ->
            when {
                ids == null -> emptyFlow()
                ids.isEmpty() || pid < 0 -> flowOf(Own(emptyList(), emptyList()))
                else -> readOwn(pid, ids)
            }
        }.stateIn(viewModelScope, SharingStarted.Lazily, null)

    private fun readOwn(pid: Long, ids: List<Long>): Flow<Own> {
        var isFirst = true
        return library.changes(pid, ids).mapLatest {
            // A library being loaded counts anew all the time.
            if (!isFirst) delay(SETTLE_MS)
            isFirst = false
            Own(ids, library.films(pid, ids, store.known()))
        }
    }

    /** Which of the hall's own sources are switched off. */
    val off: StateFlow<Set<String>?> = profile.flatMapLatest { settings.kinoOff(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), null)

    private val show: StateFlow<KinoShow> = combine(hall, own, lists, off) { hall, own, lists, off ->
        if (lists == null || off == null) KinoShow.Loading else shown(hall, own, lists.map { it.id }, off)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), KinoShow.Loading)

    private fun shown(hall: Hall, own: Own?, lists: List<Long>, off: Set<String>): KinoShow {
        val isWaiting = lists.isNotEmpty() && own?.of != lists
        val mine = own?.takeIf { it.of == lists }?.films.orEmpty()
        val known = (hall as? Hall.Came)?.hall
        val ours = if (KinoPlaces.all { it in off }) emptyList() else known?.films?.filter { it.from !in off }
        val films = when {
            ours != null -> ours + mine
            // The hall did not come, the viewer's own films did.
            hall == Hall.Failed && mine.isNotEmpty() -> mine
            else -> return if (hall == Hall.Failed && !isWaiting) KinoShow.Offline else KinoShow.Loading
        }
        if (films.isEmpty()) return if (isWaiting) KinoShow.Loading else KinoShow.Empty
        val names = known ?: KinoHall.None
        return KinoShow.Ready(films, names, kinoRows(films, names))
    }

    private val _pick = MutableStateFlow(KinoPick.None)
    val pick: StateFlow<KinoPick> = _pick.asStateFlow()
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val view: StateFlow<KinoView> = combine(show, _pick, _query, ::Triple).mapLatest { (show, pick, query) ->
        val isAsked = pick.isPicked || query.isNotBlank()
        KinoView(show, pick, if (show is KinoShow.Ready && isAsked) picked(show.films, pick, query) else null)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), KinoView(KinoShow.Loading, KinoPick.None, null))

    /** The kept places in films, ours and the viewer's, by the number they are kept under. */
    val places: StateFlow<Map<Long, PlaybackProgressEntity>> = profile
        .flatMapLatest { if (it < 0) flowOf(emptyList()) else progressDao.observeMovieProgress(it) }
        .map { all -> all.associateBy { it.itemId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STAYS_MS), emptyMap())

    val going: StateFlow<List<KinoGoing>> = combine(show, places) { show, places ->
        if (show is KinoShow.Ready) goingOn(show.films, places.values) else emptyList()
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
    }

    /** Asked for again when the hall is opened: a day later the catalogue is a new one. */
    fun load() {
        viewModelScope.launch {
            if (hall.value == Hall.Failed) hall.value = Hall.Loading
            val came = store.hall()
            val had = (hall.value as? Hall.Came)?.hall
            if (came == null) {
                if (had == null) hall.value = Hall.Failed
            } else if (came !== had) {
                hall.value = Hall.Came(came)
            }
        }
    }

    fun choose(pick: KinoPick) {
        place.turned()
        _pick.value = pick
    }

    fun search(text: String) {
        if (text.isBlank() != _query.value.isBlank()) place.turned()
        _query.value = text
    }

    /** What a filter offers now; inside a studio or a collection, of its own films. */
    suspend fun <T> offered(make: (List<KinoItem>) -> T): T = withContext(Dispatchers.Default) {
        val view = view.value
        val films = (view.show as? KinoShow.Ready)?.films.orEmpty()
        make(if (view.pick.isInside) picked(films, KinoPick(studio = view.pick.studio, set = view.pick.set)) else films)
    }

    /** Opens a film's page; a show of a library goes to [onShow]. */
    fun open(item: KinoItem, onShow: (SeriesEntity) -> Unit) {
        if (item.own == null) {
            put(KinoPage(item, null))
            return
        }
        find(item, { put(KinoPage(null, it)) }, onShow)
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

    /** A part of a film from [atMs]: a clip here, a file in the app's own player by [onFile]. */
    fun start(item: KinoItem, part: Int, atMs: Long, onFile: (MovieEntity, Long) -> Unit) {
        val link = item.links.getOrNull(part) ?: return
        if (clipOf(link) != null) play(item, part, atMs) else onFile(item.asMovie(part), atMs)
    }

    /** Straight on from the place it was left at. */
    fun goOn(going: KinoGoing, onFile: (MovieEntity, Long) -> Unit) {
        val own = going.item.own
        if (own == null) {
            start(going.item, going.part, places.value[going.item.playId(going.part)]?.positionMs ?: 0, onFile)
        } else {
            viewModelScope.launch { movieDao.getById(own)?.let { onFile(it, places.value[own]?.positionMs ?: 0) } }
        }
    }

    private fun play(item: KinoItem, part: Int, startMs: Long) {
        viewModelScope.launch {
            reelProfile = settings.activeProfileId.first()
            reel = KinoReel(item, part, startMs)
        }
    }

    fun stop() {
        reel = null
    }

    /** The part is over: the next one, or back to the page. */
    fun over(now: KinoReel) {
        if (reel !== now) return
        reel = if (now.part < now.item.links.lastIndex) KinoReel(now.item, now.part + 1, 0) else null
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
        const val STAYS_MS = 5_000L
        const val SETTLE_MS = 1_500L
        const val DEEPEST = 5
    }
}
