package tv.own.owntv.features.drm

import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.player.MpvPlaybackEngine
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.PlaybackFailure
import tv.own.owntv.player.ZoomMode

private const val PAUSE_SURE_MS = 900L
private const val MOMENT_OFF_MS = 2_500L
private const val HOUR_MS = 3_600_000L

/** A recording of a time no guide tells about: the hour it is in stands for the programme. */
internal fun drmHourOf(at: Long): DrmProgramme = (at - at % HOUR_MS).let { DrmProgramme(it, it + HOUR_MS, "", true) }

/** What the app's player shows, in the page's words, and the page's buttons for it. */
internal class DrmPicture(
    private val vm: LiveViewModel,
    private val shell: StateFlow<DrmShell>,
    private val words: DrmWords,
    private val changed: (DrmPlay) -> Unit,
) {
    private data class Frame(val on: Boolean, val buffering: Boolean, val error: PlaybackFailure?, val size: String?) {
        /** Not moving although nothing keeps it. */
        val still get() = !on && !buffering && error == null
    }

    private data class Told(val play: DrmPlay, val moment: Long, val at: Long)

    private val mpv = MpvPlaybackEngine(vm.player)
    private val engine: PlaybackEngine get() = if (vm.liveOnExo.value) vm.previewEngine else mpv
    private val held = MutableStateFlow(false)
    private val category = MutableStateFlow(DRM_ALL)
    private var started: Long? = null
    private var told: Told? = null

    /** Another channel or moment is opened: a pause asked for before is over. */
    fun opens(from: String? = null) {
        held.value = false
        from?.let { category.value = it }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun run(scope: CoroutineScope, say: (String) -> Unit) {
        val frames = vm.liveOnExo.flatMapLatest { exo -> framesOf(if (exo) vm.previewEngine else mpv) }
        val behind = vm.watchingWallMs.map { it != null }.distinctUntilChanged()
        val recorded = combine(behind, vm.archiveNowNext) { on, epg ->
            if (on) epg?.now?.let { DrmProgramme(it.startMs, it.stopMs, it.title, true) } ?: UNKNOWN else null
        }
        val whole = shell.map { it.playing }.distinctUntilChanged()
        val here = combine(vm.previewChannel, whole) { ch, on -> ch?.id?.takeIf { on } }
        val state = combine(here, frames, recorded, category, ::playOf)
        // A pause nobody asked for is believed after a moment: between two streams the engine stands still too.
        val settled = state.distinctUntilChanged().transformLatest { p ->
            if (p.paused && !held.value) delay(PAUSE_SURE_MS)
            emit(p)
        }
        scope.launch { settled.collect { tell(it, say) } }
        // The page counts the moment on by itself; it is put right when the picture went another way.
        vm.watchingWallMs.collect { at ->
            val last = told?.takeIf { it.play.channel != null }
            if (at != null && last != null && abs(at - last.counted()) > MOMENT_OFF_MS) tell(last.play, say)
        }
    }

    private fun Told.counted() = if (play.paused) moment else moment + System.currentTimeMillis() - at

    private fun framesOf(e: PlaybackEngine): Flow<Frame> =
        combine(e.isPlaying, e.buffering, e.error, e.videoRes, ::Frame)

    private fun playOf(id: Long?, frame: Frame, archive: DrmProgramme?, from: String): DrmPlay {
        if (id == null || frame.on) started = id
        if (id == null) return DrmPlay("idle", null, from)
        val paused = started == id && frame.still
        val phase = when {
            frame.error != null -> "failed"
            paused || (frame.on && !frame.buffering) -> "playing"
            else -> "loading"
        }
        val moment = vm.watchingWallMs.value ?: System.currentTimeMillis()
        return DrmPlay(
            phase = phase,
            channel = id,
            category = from,
            paused = paused,
            archive = archive?.let { if (moment in it.start until it.stop) it else drmHourOf(moment) },
            size = frame.size,
            error = frame.error?.let(words::failure),
        )
    }

    private fun tell(p: DrmPlay, say: (String) -> Unit) {
        val now = System.currentTimeMillis()
        val moment = vm.watchingWallMs.value ?: now
        told = Told(p, moment, now)
        say(DrmSay.play(p, moment, now))
        changed(p)
    }

    /** What is on now, for a page that has just come. */
    fun again(say: (String) -> Unit) { told?.let { tell(it.play, say) } }

    /** Does what the page asks of the picture; false when [ask] is about something else. */
    fun heard(ask: DrmAsk, say: (String) -> Unit): Boolean {
        when (ask) {
            DrmAsk.Live -> { opens(); vm.goToLive() }
            DrmAsk.Restart -> { opens(); engine.retry() }
            is DrmAsk.Pause -> { held.value = ask.on; if (engine.isPlaying.value == ask.on) engine.togglePlayPause() }
            is DrmAsk.Zoom -> say(DrmSay.zoom(ask.n, nextZoom()))
            is DrmAsk.Tracks -> say(DrmSay.tracks(ask.n, tracks(ask.audio)))
            is DrmAsk.PickTrack -> pick(ask)
            else -> return false
        }
        return true
    }

    private fun nextZoom(): String {
        val next = ZoomMode.entries[(engine.zoomMode.value.ordinal + 1) % ZoomMode.entries.size]
        engine.setZoomModeByUser(next)
        return words[next.labelRes]
    }

    private fun tracks(audio: Boolean) = (if (audio) engine.audioTracks() else engine.textTracks())
        .map { Triple(it.mpvId.toString(), it.label, it.selected) }

    private fun pick(ask: DrmAsk.PickTrack) {
        val id = ask.id
        when {
            id == null -> if (!ask.audio) engine.disableSubtitles()
            ask.audio -> engine.selectAudio(id)
            else -> engine.selectSubtitle(id)
        }
    }

    private companion object {
        /** A recording whose programme is not known: no moment falls into it. */
        val UNKNOWN = DrmProgramme(0, 0, "", true)
    }
}
