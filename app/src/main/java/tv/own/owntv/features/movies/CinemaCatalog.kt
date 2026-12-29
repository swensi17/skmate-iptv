package tv.own.owntv.features.movies

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tv.own.owntv.core.content.Cinema
import tv.own.owntv.core.content.CinemaAnswer
import tv.own.owntv.core.content.CinemaCard
import tv.own.owntv.core.content.CinemaChannel
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.metadata.CinemaLookup
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Films and Series of a playlist that has none of its own, only cinema channels ([Cinema]): the cards both screens
 * show. The channels come from the channels screen ([feed]), hidden ones already left out. TMDB is asked in the
 * background, one title at a time; what it says is kept for a month ([CinemaLookup]). While [hold] (the viewer is on
 * Films or Series) the cards stay as they are, the new answers waiting, so a grid never changes under the remote.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CinemaCatalog(
    private val lookup: CinemaLookup,
    settings: SettingsRepository,
    sourceDao: SourceDao,
    movieDao: MovieDao,
    seriesDao: SeriesDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val channels = MutableStateFlow<List<CinemaChannel>>(emptyList())
    private val answers: MutableMap<String, CinemaAnswer> by lazy { ConcurrentHashMap(lookup.load()) }
    private val version = MutableStateFlow(0)
    private val held = MutableStateFlow(false)

    /** On while the active playlists have no films and no series of their own. */
    val on: StateFlow<Boolean> = activeProfileSources(settings, sourceDao)
        .flatMapLatest { aps ->
            // The films of a library are no reason to put away the cinema channels of a playlist.
            val playlists = aps.sources.filter { it.id !in aps.libraries }
            if (playlists.isEmpty()) {
                flowOf(false)
            } else {
                val films = playlists.filter { it.syncMovies }.map { it.id }
                val shows = playlists.filter { it.syncSeries }.map { it.id }
                combine(movieDao.countAll(films), seriesDao.countAll(shows)) { m, s ->
                    m == 0 && s == 0
                }
            }
        }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val _cards = MutableStateFlow<List<CinemaCard>>(emptyList())

    /** The cards of both sections, in the playlist's order; empty while [on] is false. */
    val cards: StateFlow<List<CinemaCard>> = _cards.asStateFlow()

    private fun known(title: String): CinemaAnswer? = answers[Cinema.answerKey(title)]

    private fun cardsOf(list: List<CinemaChannel>) =
        Cinema.cards(Cinema.items(list, ::known), ::known, CinemaLookup.IMAGE_BASE)

    init {
        scope.launch {
            val inputs = combine(channels, on, version, held) { ch, isOn, _, hold -> Triple(ch, isOn, hold) }
            inputs.collectLatest { (ch, isOn, hold) ->
                val next = if (isOn) cardsOf(ch) else emptyList()
                // Held: a grid on screen stays as it is; an empty one takes the first cards at once.
                if (!hold || _cards.value.isEmpty() || !isOn) _cards.value = next
            }
        }
        scope.launch {
            combine(channels, on) { ch, isOn -> if (isOn) ch else emptyList() }.collectLatest { ch -> askAll(ch) }
        }
    }

    /** The visible channels of the playlist's cinema groups, from the channels screen. */
    fun feed(list: List<CinemaChannel>) { channels.value = list }

    /** Films or Series is on screen: the cards wait for the viewer to leave before they change. */
    fun hold(on: Boolean) { held.value = on }

    /** The titles TMDB has not answered yet, asked one after another, a few seconds apart. */
    private suspend fun askAll(list: List<CinemaChannel>) {
        if (list.isEmpty()) return
        val asking = LinkedHashMap<String, Pair<String, Int?>>()
        for (i in Cinema.items(list) { null }) {
            val t = Cinema.lookupTitle(i) ?: continue
            asking.putIfAbsent(Cinema.answerKey(t), t to i.year)
        }
        delay(START_MS)
        var fresh = 0
        fun finish() {
            if (fresh == 0) return
            lookup.save(answers)
            version.value++
            fresh = 0
        }
        try {
            for ((key, q) in asking) {
                if (answers.containsKey(key)) continue
                var answer = lookup.ask(q.first, q.second)
                // Offline or the allowance spent: what is known so far is shown, the rest asked again later.
                while (answer == null) {
                    finish()
                    delay(RETRY_MS)
                    answer = lookup.ask(q.first, q.second)
                }
                answers[key] = answer
                if (++fresh >= BATCH) finish()
                delay(GAP_MS)
            }
        } finally {
            finish()
        }
    }

    private companion object {
        /** The first question waits for the start to settle; then one every few seconds, never a burst. */
        const val START_MS = 8_000L

        /** 40 a minute at most: within the shared allowance. */
        const val GAP_MS = 1_500L

        /** The allowance spent or the network down: tried again this much later. */
        const val RETRY_MS = 10 * 60_000L

        /** The cards are made anew after this many answers (and at the end), not after each. */
        const val BATCH = 12
    }
}
