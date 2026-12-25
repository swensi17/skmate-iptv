package tv.own.owntv.features.drm

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.serialize
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.player.MpvPlaybackEngine
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.PlaybackFailure
import tv.own.owntv.player.ZoomMode
import kotlin.math.abs

/** What the shell does for the design. */
internal class DrmActions(
    /** The channel opens: the player takes the whole screen. */
    val watch: () -> Unit,
    val picture: (DrmBox?) -> Unit,
    val playlist: (Long) -> Unit,
    val reload: () -> Unit,
    val settings: (playlists: Boolean) -> Unit,
    /** The app's own look is back on the screen. */
    val left: () -> Unit,
    val exit: () -> Unit,
)

/** [actions] as they are at the moment of asking, and what the design's own screen does itself. */
internal class DrmHands(
    val actions: () -> DrmActions,
    val ready: () -> Unit,
    val failed: (String) -> Unit,
    val leave: () -> Unit,
)

/** What the shell knows and the design shows. */
internal data class DrmShell(val playlists: List<DrmPlaylist> = emptyList(), val loading: Boolean = false, val playing: Boolean = false)

/**
 * The DRM design's contract over the app's own live screen: the same channels, favourites, history, archive and
 * player, read from [vm] and never kept a second time. Only changes go to the page.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
internal class DrmFeed(
    private val context: Context,
    private val vm: LiveViewModel,
    private val settings: SettingsRepository,
    private val shell: StateFlow<DrmShell>,
    private val scope: CoroutineScope,
    private val failure: (PlaybackFailure) -> String,
    private val act: DrmHands,
) {
    private var say: (String) -> Unit = {}
    private val mpv = MpvPlaybackEngine(vm.player)
    private val engine: PlaybackEngine get() = if (vm.liveOnExo.value) vm.previewEngine else mpv

    private var rails: Map<String, Rail> = emptyMap()
    private var byId: Map<Long, ChannelEntity> = emptyMap()
    private var sent: List<Sent>? = null
    private val category = MutableStateFlow(ALL)
    private val held = MutableStateFlow(false)
    private val wanted = MutableStateFlow<List<Long>>(emptyList())
    private var day: Pair<Long, List<EpgProgrammeEntity>>? = null
    private var dayJob: Job? = null

    private class Rail(val key: LiveKey, val list: List<ChannelEntity>)
    private data class Sent(val id: Long, val name: String, val logo: String?, val days: Int)
    private data class Picture(val on: Boolean, val buffering: Boolean, val error: PlaybackFailure?, val size: String?)

    /** The page is up: it is told everything, then what changes. */
    fun start(to: (String) -> Unit) {
        say = to
        scope.launch {
            val last = vm.lastWatchedLiveChannel()?.takeIf { vm.isVisibleToActiveProfile(it) }
            say(DrmSay.hello(context.resources.configuration.locales[0].toLanguageTag(), settings.drmPrefs.first(), last?.id, vm.selectedKey.value.code()))
            launch { lists() }
            launch { picture() }
            launch { programmes() }
        }
    }

    // ---- Channels and categories.

    private suspend fun lists() {
        combine(vm.listsChanged, vm.favoriteIds, vm.recentlyWatched, shell.map { it.playlists to it.loading }.distinctUntilChanged()) { a, b, c, d ->
            listOf(a, b, c.map { it.id }, d)
        }.debounce(LISTS_REST_MS).collectLatest { tellLists() }
    }

    private suspend fun tellLists() {
        val read = vm.wholeLists()
        val all = read.firstOrNull { it.first.key == LiveKey.All }?.second.orEmpty()
        val (channels, parts, categories) = withContext(Dispatchers.Default) {
            // A favourite of a hidden group is in no list but its own: it joins the end, and "all" stays as it was.
            val places = HashMap<Long, Int>(all.size * 2)
            all.forEachIndexed { i, c -> places[c.id] = i }
            val channels = all.toMutableList()
            read.forEach { (_, list) -> list.forEach { c -> if (places.putIfAbsent(c.id, channels.size) == null) channels += c } }
            val rows = channels.map { Sent(it.id, it.name, it.displayLogoUrl, it.archiveDays) }
            val categories = read.map { (item, list) ->
                val whole = item.key == LiveKey.All && channels.size == all.size
                DrmCategory(item.key.code(), item.title ?: label(item.key), if (whole) null else list.mapNotNull { places[it.id] })
            }
            val parts = if (rows == sent) null else DrmSay.channels(channels) { it.displayLogoUrl }
            sent = rows
            Triple(channels, parts, categories)
        }
        byId = channels.associateBy { it.id }
        rails = read.associate { (item, list) -> item.key.code() to Rail(item.key, list) }
        parts?.forEach { say(it) }
        val state = shell.value
        say(DrmSay.lists(categories, state.playlists, loading = state.loading && channels.isEmpty()))
    }

    private fun label(key: LiveKey): String = context.getString(
        when (key) {
            LiveKey.Favorites -> R.string.content_category_favorites
            LiveKey.History -> R.string.content_category_history
            LiveKey.Catchup -> R.string.content_catchup
            else -> R.string.content_category_all_channels
        },
    )

    // ---- The picture.

    private fun pictureOf(e: PlaybackEngine): Flow<Picture> =
        combine(e.isPlaying, e.buffering, e.error, e.videoRes) { on, buffering, error, size -> Picture(on, buffering, error, size) }

    private suspend fun picture() {
        var opened: Long? = null
        val pictures = vm.liveOnExo.flatMapLatest { exo -> pictureOf(if (exo) vm.previewEngine else mpv) }
        val archive = combine(vm.watchingWallMs.map { it != null }.distinctUntilChanged(), vm.archiveNowNext) { on, epg -> on to epg?.now }
        val state = combine(vm.previewChannel, pictures, archive, category, combine(shell.map { it.playing }.distinctUntilChanged(), held, ::Pair)) { ch, p, rec, cat, (full, paused) ->
            val id = ch?.id?.takeIf { full }
            if (id == null) {
                opened = null
                return@combine DrmPlay("idle", null, cat)
            }
            if (p.on) opened = id
            val still = opened == id && !p.on && !p.buffering && p.error == null
            val moment = vm.watchingWallMs.value ?: System.currentTimeMillis()
            DrmPlay(
                phase = when {
                    p.error != null -> "failed"
                    p.on && !p.buffering || still -> "playing"
                    else -> "loading"
                },
                channel = id, category = cat, paused = still && (paused || p.error == null),
                archive = if (!rec.first) null else rec.second?.takeIf { moment in it.startMs until it.stopMs }
                    ?.let { DrmProgramme(it.startMs, it.stopMs, it.title, true) } ?: hourOf(moment),
                size = p.size, error = p.error?.let(failure),
            )
        }
        // A pause the viewer did not ask for is believed after a moment: between two streams the engine stands still too.
        val settled = state.distinctUntilChanged().transformLatest { p ->
            if (p.paused && !held.value) delay(PAUSE_SURE_MS)
            emit(p)
        }
        scope.launch { settled.collect { tellPlay(it) } }
        // The page counts the moment on by itself; it is corrected when the picture went another way.
        vm.watchingWallMs.collect { at ->
            val last = told ?: return@collect
            val now = System.currentTimeMillis()
            val counted = if (last.first.paused) last.second else last.second + now - last.third
            if (at != null && last.first.channel != null && abs(at - counted) > MOMENT_OFF_MS) tellPlay(last.first)
        }
    }

    private var told: Triple<DrmPlay, Long, Long>? = null

    private fun tellPlay(p: DrmPlay) {
        val now = System.currentTimeMillis()
        val moment = vm.watchingWallMs.value ?: now
        told = Triple(p, moment, now)
        say(DrmSay.play(p, moment, now))
    }

    // ---- Programmes.

    private suspend fun programmes() {
        combine(wanted, vm.guideChanged) { ids, _ -> ids }.collectLatest { ids ->
            while (ids.isNotEmpty()) {
                val list = ids.mapNotNull(byId::get)
                val now = System.currentTimeMillis()
                val found = vm.nowAndNext(list)
                val playing = vm.previewChannel.value
                val own = vm.zapGuide.value
                say(
                    DrmSay.now(
                        list.associate { ch ->
                            val (on, next) = found[ch.id] ?: (null to null)
                            val short = own?.takeIf { on == null && ch.id == playing?.id }
                            ch.id to (
                                (on?.wire(ch, now) ?: short?.now?.let { DrmProgramme(it.startMs, it.stopMs, it.title, ch.catchup) }) to
                                    (next?.wire(ch, now) ?: short?.next?.let { DrmProgramme(it.startMs, it.stopMs, it.title, false) })
                                )
                        },
                    ),
                )
                delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            }
        }
    }

    private fun EpgProgrammeEntity.wire(ch: ChannelEntity, now: Long) =
        DrmProgramme(startMs, stopMs, title, ch.catchup && startMs <= now && startMs >= now - vm.catchupWindowOf(ch) * 1000L)

    private suspend fun dayOf(ch: ChannelEntity): List<EpgProgrammeEntity> =
        day?.takeIf { it.first == ch.id }?.second ?: vm.programmesAround(ch).also { day = ch.id to it }

    // ---- What the page asks for.

    fun heard(ask: DrmAsk) {
        when (ask) {
            DrmAsk.Ready -> act.ready()
            is DrmAsk.Failed -> act.failed(ask.message)
            is DrmAsk.Open -> open(ask)
            is DrmAsk.OpenAt -> openAt(ask)
            DrmAsk.Live -> { held.value = false; vm.goToLive() }
            is DrmAsk.Pause -> { held.value = ask.on; if (engine.isPlaying.value == ask.on) engine.togglePlayPause() }
            DrmAsk.Restart -> { held.value = false; engine.retry() }
            is DrmAsk.Zoom -> zoom(ask.n)
            is DrmAsk.Tracks -> tracks(ask)
            is DrmAsk.PickTrack -> if (ask.audio) ask.id?.let(engine::selectAudio) else ask.id?.let(engine::selectSubtitle) ?: engine.disableSubtitles()
            is DrmAsk.Picture -> act.actions().picture(ask.box)
            is DrmAsk.Want -> wanted.value = ask.channels
            is DrmAsk.Day -> tellDay(ask.channel)
            is DrmAsk.Details -> scope.launch { say(DrmSay.details(ask.n, describe(ask))) }
            is DrmAsk.Favorite -> byId[ask.channel]?.let(vm::toggleFavorite)
            is DrmAsk.Playlist -> act.actions().playlist(ask.id)
            DrmAsk.Reload -> act.actions().reload()
            is DrmAsk.Prefs -> scope.launch { settings.setDrmPrefs(ask.text) }
            is DrmAsk.Settings -> act.actions().settings(ask.playlists)
            DrmAsk.Leave -> act.leave()
            DrmAsk.Exit -> act.actions().exit()
        }
    }

    private fun open(ask: DrmAsk.Open) {
        val ch = byId[ask.channel] ?: return
        val rail = rails[ask.category] ?: rails[ALL]
        held.value = false
        category.value = ask.category
        // The channels screen stands on the same category when the design is changed back.
        rail?.let { vm.select(it.key) }
        vm.watchFullscreen(ch, rail?.list.orEmpty())
        show(ch)
    }

    /** With Live TV set to another player the channel went there: no full screen of ours opens over nothing. */
    private fun show(ch: ChannelEntity) { if (vm.opensHere(ch)) act.actions().watch() }

    private fun openAt(ask: DrmAsk.OpenAt) {
        val ch = byId[ask.channel] ?: return
        held.value = false
        scope.launch {
            val back = ((System.currentTimeMillis() - ask.at) / 1000L).toInt()
            val from = if (ask.exact) null else dayOf(ch).lastOrNull { ask.at >= it.startMs && ask.at < it.stopMs }
            if (from != null) vm.playCatchupProgramme(ch, from) else if (back <= 0 || !vm.playCatchupAt(ch, back)) return@launch
            show(ch)
        }
    }

    private fun tellDay(id: Long) {
        val ch = byId[id] ?: return
        dayJob?.cancel()
        dayJob = scope.launch {
            day = null
            val now = System.currentTimeMillis()
            say(DrmSay.day(id, dayOf(ch).map { it.wire(ch, now) }))
        }
    }

    private suspend fun describe(ask: DrmAsk.Details): String? {
        val ch = byId[ask.channel] ?: return null
        val p = dayOf(ch).firstOrNull { it.startMs == ask.start }
        val stored = p?.description ?: p?.id?.takeIf { it > 0 }?.let { vm.programmeDescription(it) }
        return stored ?: vm.zapGuide.value?.now?.takeIf { it.startMs == ask.start }?.description
    }

    private fun zoom(n: Int) {
        val next = ZoomMode.entries[(engine.zoomMode.value.ordinal + 1) % ZoomMode.entries.size]
        engine.setZoomModeByUser(next)
        say(DrmSay.zoom(n, context.getString(next.labelRes)))
    }

    private fun tracks(ask: DrmAsk.Tracks) {
        val list = if (ask.audio) engine.audioTracks() else engine.textTracks()
        say(DrmSay.tracks(ask.n, list.map { Triple(it.mpvId.toString(), it.label, it.selected) }))
    }

    companion object {
        const val ALL = "~all"
        private const val LISTS_REST_MS = 250L
        private const val PAUSE_SURE_MS = 900L
        private const val MOMENT_OFF_MS = 2_500L
        private const val MINUTE_MS = 60_000L
        private const val HOUR_MS = 3_600_000L

        /** A recording of a time no guide tells about: the hour it is in stands for the programme. */
        internal fun hourOf(at: Long): DrmProgramme = (at - at % HOUR_MS).let { DrmProgramme(it, it + HOUR_MS, "", true) }

        /** The design's own names for the fixed categories, as the contract has them; a folder by its stored key. */
        internal fun LiveKey.code(): String = when (this) {
            LiveKey.All -> ALL
            LiveKey.Favorites -> "~fav"
            LiveKey.History -> "~recent"
            LiveKey.Catchup -> "~archive"
            else -> serialize()
        }
    }
}
