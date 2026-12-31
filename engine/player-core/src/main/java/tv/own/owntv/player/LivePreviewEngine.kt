package tv.own.owntv.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.core.timeshift.TimeshiftServer
import tv.own.owntv.player.engine.VlcEngine

/**
 * The live TV engine: one libVLC player for the preview pane and for full screen.
 *
 * It replaces an ExoPlayer engine and its mpv fallback, which between them needed thousands of lines of
 * watchdogs, reconnect ladders and engine handovers, and still froze on some channels: interlaced 576i
 * H.264 without IDR pictures (2x2, .red orig) never rendered on ExoPlayer, and the handovers to mpv
 * themselves caused the "decoder busy" screens. libVLC plays those as they are (measured on the same
 * channels: ~25 pictures a second, nothing lost, no stalls), so this engine keeps only three rules:
 *
 *  1. **Open fast**: hardware decoding, a network cache sized from the live latency setting.
 *  2. **Stuck picture → software decoding**: when frames stop arriving while the stream does, the channel
 *     reopens once with the software decoder (some TV decoders refuse field-coded pictures) and that is
 *     remembered for the channel for the rest of the session.
 *  3. **Lost stream → reconnect**: an error or an end of a live stream reopens it with a growing pause. A channel
 *     that never played gets [MAX_RECONNECTS] tries, one that dropped is tried for [DROP_PATIENCE_MS]; then the
 *     error screen says so.
 *  4. **Dropped frames → the system player**: on some boxes libVLC's hardware path loses a third of a channel's
 *     pictures (a slideshow on a Tanix W2, while the same stream is smooth elsewhere). Such a channel moves to
 *     [LiveExoBackend], ExoPlayer on the box's own decoders, and stays there across launches ([ChannelMemory]); one
 *     the system player cannot show goes back to libVLC. [LivePlayerChoice] lets the viewer pin either player.
 *
 * The public surface is the one the app and [LiveTuneController] already used, so nothing above it changed.
 */
class LivePreviewEngine(
    private val context: Context,
    private val streamingHttp: tv.own.owntv.core.network.StreamingHttpClient,
    @Suppress("unused") private val diagnostics: PlayerDiagnostics,
    private val settings: tv.own.owntv.core.settings.SettingsRepository,
    @Suppress("unused") connectivity: tv.own.owntv.core.network.ConnectivityObserver,
    private val playbackPrefs: tv.own.owntv.core.player.PlaybackPrefsStore,
) : PlaybackEngine {

    enum class State { IDLE, LOADING, PLAYING, ERROR }

    private val main = Handler(Looper.getMainLooper())
    /** libVLC's stop/open can wait on its own threads; never on the UI thread, or a slow stream freezes the remote. */
    private var control = android.os.HandlerThread("vlc-control").apply { start() }
    @Volatile private var ctl = Handler(control.looper)

    /**
     * Runs [block] on the control thread. An exception there has no caller to catch it and takes the whole app
     * down — a surface already gone, a player released a moment before, libVLC refusing on a box short of
     * memory — so a failed step is written to the log and the stalled tune is left to the watchdog.
     */
    private fun ctlPost(block: () -> Unit) {
        val handler = ctl
        handler.post {
            if (handler === ctl) ctlBusySince = SystemClock.elapsedRealtime()
            try {
                block()
            } catch (t: Throwable) {
                LiveDiagnosticsLog.event("preview: control step failed (${t.javaClass.simpleName}: ${t.message})")
            } finally {
                if (handler === ctl) ctlBusySince = 0L
            }
        }
    }

    /** When the step now running on the control thread began, 0 when it is idle. */
    @Volatile private var ctlBusySince = 0L
    private val engineId = System.identityHashCode(this)
    /** How often the watchdog looks: every second, every two on a weak box (each look costs a native call). */
    private val watchMs: Long get() = if (lowSpec) LOW_SPEC_WATCH_MS else WATCH_MS

    private val softwareMemory by lazy { ChannelMemory.software(context) }
    private val systemMemory by lazy { ChannelMemory.systemPlayer(context) }
    private val fieldsChecked by lazy { ChannelMemory.fieldsChecked(context) }
    private val heavyMemory by lazy { ChannelMemory.heavy(context) }
    private val startBuffer by lazy { StartBuffer.of(context) }
    /** When the watchdog last saw the picture play with nothing loading, 0 after a stall or an open ([StartBuffer]). */
    private var steadyAt = 0L
    /** The buffer the channel on screen was opened with. */
    private var openedCaching = 0
    /** The [StartBuffer] step it was opened on, and when its buffer was full, which is when the sound starts. */
    private var openedStep = 0
    private var bufferedAt = 0L
    private val fieldProbe by lazy { FieldProbe(streamingHttp.client) }
    private val probing = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Wakes the channel the viewer is about to open ([ChannelWarmer]); the one playing is not touched. */
    val warmer = ChannelWarmer(
        scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main),
        now = SystemClock::elapsedRealtime,
        blamed = SavedMarks(context, "channel_warmer", ChannelWarmer.BLAMED_MS),
        slow = SavedMarks(context, "channel_warmer_slow", ChannelWarmer.SLOW_FOR_MS),
        ask = { t -> askPlaylist(streamingHttp.client, t, LiveStreamQuirks.defaultUserAgent(t.url)) },
    )

    /** The channel the viewer is about to open, already coming in ([ReadyChannel]). */
    private val readyChannel = ReadyChannel(
        scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main),
        client = { streamingHttp.client },
        defaultAgent = LiveStreamQuirks::defaultUserAgent,
    )

    /** Where the channel being opened is played from, when it was held ready: for this one open only. */
    private var readyAddress: String? = null

    /** Holds [target] ready in [afterMs]. Only beside a channel that plays well, and never on a weak box. */
    fun holdReady(target: ReadyChannel.Target, afterMs: Long) {
        if (lowSpec || weakCpu || onExo || wantsSystemPlayer(target.url)) return
        readyChannel.soon(target, keepMs = minOf(cachingMs() + READY_SPARE_MS, READY_MOST_MS), afterMs) {
            _isPlaying.value && !_buffering.value && reconnects == 0 && _networkLevel.value == 0
        }
    }

    /** The connection of the channel held ready is needed elsewhere: a recording or another tile has begun. */
    fun dropReady() = readyChannel.cancel()

    /** The system player, built the first time a channel needs it. */
    private var exoBackend: LiveExoBackend? = null
    private var soundAlone = false
    private var pictureBackAt = 0L

    /** A phone plays on off screen with its sound alone. libVLC lets go of the picture with its surface by itself. */
    fun setSoundAlone(on: Boolean) {
        if (soundAlone == on) return
        soundAlone = on
        if (!on) pictureBackAt = SystemClock.elapsedRealtime()
        exoBackend?.soundAlone = on
        if (on && bufferedOnce && !_buffering.value) heardAlone()
    }

    /**
     * Off screen no picture will come: the channel has opened once its sound is there. Waiting for a picture gave up
     * on a channel that was already heard, half a minute after it was switched to from the notification.
     */
    private fun heardAlone() {
        if (!soundAlone || shownThisOpen) return
        LiveDiagnosticsLog.event("sound alone after ${SystemClock.elapsedRealtime() - openedAt}ms")
        hasPlayed = true
        shownThisOpen = true
        reconnects = 0
        _state.value = State.PLAYING
    }

    /** The picture was just switched on again: filling its buffer is no stall of the provider's. */
    private val pictureComesBack: Boolean
        get() = pictureBackAt > 0L && SystemClock.elapsedRealtime() - pictureBackAt < PICTURE_BACK_MS

    private fun exo(): LiveExoBackend = (exoBackend ?: LiveExoBackend(context, streamingHttp, exoEvents).also { it.soundAlone = soundAlone; exoBackend = it })
        .also { it.direct = directWanted }

    /** The channel playing now is on the system player; libVLC has let go of the surface. */
    private var onExo = false

    /** The shift of the sound against the picture. The system player keeps the sound to its own clock. */
    private val audioDelay = LiveAudioDelay.of(
        scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main),
        context = context, settings = settings, prefs = playbackPrefs, onChange = ::applyAudioDelay,
    )

    private fun applyAudioDelay() {
        if (!onExo) player?.let { p -> ctlPost { applyAudioDelayNow(p) } }
    }

    /** On the control thread: libVLC forgets the shift with every new media. */
    private fun applyAudioDelayNow(p: MediaPlayer) {
        val us = audioDelay.totalUs
        if (p.audioDelay != us) p.setAudioDelay(us)
    }

    override val audioDelayMs: StateFlow<Int> get() = audioDelay.ms
    override val audioDelayRemembered: StateFlow<Boolean> get() = audioDelay.isRemembered
    override fun audioDelayAvailable(): Boolean = !onExo
    override fun adjustAudioDelay(deltaMs: Int) = audioDelay.adjust(deltaMs)
    override fun toggleRememberAudioDelay() = audioDelay.toggleRemember()

    private val lowSpec: Boolean by lazy { tv.own.owntv.core.player.PlayerBudget.of(context).lowSpec }
    private val weakCpu: Boolean by lazy { tv.own.owntv.core.player.PlayerBudget.of(context).weakCpu }

    private val vlc: LibVLC get() = SharedLibVlc.get(context)
    private var player: MediaPlayer? = null
    private var surface: Surface? = null

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
    private val _buffering = MutableStateFlow(false)
    override val buffering: StateFlow<Boolean> = _buffering.asStateFlow()

    private val _softwareDecoding = MutableStateFlow(false)

    /** The current channel is on the software decoder (no hardware padding rows to hide). */
    val softwareDecoding: StateFlow<Boolean> = _softwareDecoding.asStateFlow()

    private val _pictureReady = MutableStateFlow(false)

    /** The new channel's buffer is full and its picture really moves: the moment to uncover it. */
    val pictureReady: StateFlow<Boolean> = _pictureReady.asStateFlow()

    private val _pictureShown = MutableStateFlow(false)

    /**
     * This channel's first picture is on the surface. On the direct output the decoder's first frame follows its video
     * output opening within a frame or two, so it is set a moment after that: until then the surface still holds the
     * last channel's final frame. libVLC's own count of displayed pictures comes up to a second late, and the
     * picture waited behind black while the sound already played.
     */
    val pictureShown: StateFlow<Boolean> = _pictureShown.asStateFlow()
    private val markShown = Runnable { _pictureShown.value = true }
    private val _error = MutableStateFlow<PlaybackFailure?>(null)
    override val error: StateFlow<PlaybackFailure?> = _error.asStateFlow()
    private val _errorInfo = MutableStateFlow<ErrorInfo?>(null)
    override val errorInfo: StateFlow<ErrorInfo?> = _errorInfo.asStateFlow()
    private val _stalledSinceMs = MutableStateFlow<Long?>(null)
    override val stalledSinceMs: StateFlow<Long?> = _stalledSinceMs.asStateFlow()
    private val _videoRes = MutableStateFlow<String?>(null)
    override val videoRes: StateFlow<String?> = _videoRes.asStateFlow()
    private val _streamChips = MutableStateFlow<List<String>>(emptyList())
    override val streamChips: StateFlow<List<String>> = _streamChips.asStateFlow()
    private val _volume = MutableStateFlow(100)
    override val volume: StateFlow<Int> = _volume.asStateFlow()
    private val zoom = LiveZoom.of(
        scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main),
        settings = settings, prefs = playbackPrefs,
    )
    override val zoomMode: StateFlow<ZoomMode> = zoom.mode
    private val _audioCount = MutableStateFlow(0)
    override val audioCount: StateFlow<Int> = _audioCount.asStateFlow()
    private val _subCount = MutableStateFlow(0)
    override val subCount: StateFlow<Int> = _subCount.asStateFlow()
    private val _currentMeta = MutableStateFlow(MediaMeta())
    override val currentMeta: StateFlow<MediaMeta> = _currentMeta.asStateFlow()
    override val isLiveContent: Boolean = true
    private val _audioOnly = MutableStateFlow(false)
    override val audioOnly: StateFlow<Boolean> = _audioOnly.asStateFlow()
    private val _audioOnlyMedia = MutableStateFlow(false)
    override val audioOnlyMedia: StateFlow<Boolean> = _audioOnlyMedia.asStateFlow()

    private val _videoAspect = MutableStateFlow<Float?>(null)
    val videoAspect: StateFlow<Float?> = _videoAspect.asStateFlow()
    private val _videoSize = MutableStateFlow<Pair<Int, Int>?>(null)
    val videoSize: StateFlow<Pair<Int, Int>?> = _videoSize.asStateFlow()
    private val _framePadding = MutableStateFlow(FramePadding.NONE)

    /** What the surface has to be larger by than the picture's place. */
    val framePadding: StateFlow<FramePadding> = _framePadding.asStateFlow()
    private val layoutListener = VideoLayoutListener()
    private val _streamFacts = MutableStateFlow<StreamFacts?>(null)
    override val streamFacts: StateFlow<StreamFacts?> = _streamFacts.asStateFlow()

    /** When [lastRead] was taken: the bitrate is the bytes read between two of the watchdog's looks. */
    private var lastReadAt = 0L
    private val _videoFps = MutableStateFlow<Float?>(null)
    val videoFps: StateFlow<Float?> = _videoFps.asStateFlow()
    val cues: StateFlow<List<androidx.media3.common.text.Cue>> = MutableStateFlow(emptyList())
    val subtitleOn: StateFlow<Boolean> = MutableStateFlow(false)
    val audioUnsupported: StateFlow<Boolean> = MutableStateFlow(false)
    val noVideoDetected: StateFlow<Boolean> = MutableStateFlow(false)
    val segmentsRefused: StateFlow<Boolean> = MutableStateFlow(false)

    /** The URL of the tune in progress; null while stopped. */
    var currentUrl: String? = null
        private set
    @Volatile var reconnectUrlProvider: tv.own.owntv.core.stalker.ReconnectUrlProvider? = null
    var onAudioFallback: (() -> Unit)? = null

    private var muted = false

    /** Dolby and DTS straight to the amplifier, as the viewer asked ([DirectAudio]). */
    @Volatile private var directWanted = false
    private val soundRoute = LiveSoundRoute(context)
    private var userAgent: String? = null
    private var headers: String? = null
    @Volatile private var liveBufferSecs: Int? = null
    /** "Pre-buffer live streams": the global choice, and the playlist's own when it has one. */
    @Volatile private var prerollSecs = LiveBuffer.PREROLL_OFF
    private var prerollOverride: Int? = null
    /** The viewer turned the TV's decoder off in the player settings: live decodes in software too. */
    @Volatile private var hardwareOff = false
    private var liveBufferOverride: LiveBuffer.Override? = null
    private var hasPlayed = false
    private var gaveUp = false
    private var reconnects = 0
    private var droppedAt = 0L
    private var softwareTried = false
    private var lastShown = 0
    private var bufferedOnce = false
    private var lastRead = 0L
    private var stuckChecks = 0
    private var openedAt = 0L
    /** Bumped by every open; [startedGen] catches up once libVLC has really switched to that media. Events
     *  in between still belong to the channel being left, and must not mark the new one as showing. */
    @Volatile private var openGen = 0
    @Volatile private var startedGen = 0
    @Volatile private var audioTracks: List<TrackOption> = emptyList()
    @Volatile private var textTracks: List<TrackOption> = emptyList()

    private val settingsScope =
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    init {
        LiveDiagnosticsLog.init(context)
        // A channel given up because only libVLC can show it opens by itself when libVLC comes.
        settingsScope.launch {
            VlcEngine.here.first { it }
            main.post { if (gaveUp && !backgrounded && currentUrl?.let { it in SYSTEM_REFUSED } == true) retry() }
        }
        // The global "Live latency" choice: a playlist's own choice still wins (liveBufferOverride).
        settingsScope.launch {
            kotlinx.coroutines.flow.combine(settings.liveLatencyMode, settings.liveLatencyCustomSecs) { mode, custom ->
                tv.own.owntv.core.settings.LiveBuffer.effectiveSeconds(
                    tv.own.owntv.core.settings.LiveLatency.fromName(mode),
                    custom,
                )
            }.collect { liveBufferSecs = it }
        }
        settingsScope.launch { settings.livePrerollSecs.collect { prerollSecs = it } }
        settingsScope.launch { settings.preferredAudioLang.collect { audioWish = it } }
        // Some boxes paint a hardware-decoded stream as green noise. Frames still arrive, so the stuck-picture
        // fallback never fires: the setting is the viewer's way out and must reach live, not only films.
        settingsScope.launch { settings.hwDecoding.collect { hardwareOff = !it } }
        settingsScope.launch { settings.tunneledPlayback.collect { tunnelWanted = it } }
        settingsScope.launch {
            kotlinx.coroutines.flow.combine(settings.audioDirect, settings.nightMode, settings.volumeLevelling) { direct, night, level ->
                AudioDynamics.passthroughAllowed(direct, night, level)
            }.collect { direct ->
                val changed = directWanted != direct
                directWanted = direct
                // The system player's way out is set as it is built: the channel on it opens anew to change it.
                main.post { if (changed && onExo) retry() else routeSound() }
            }
        }
    }

    // ---- surfaces -----------------------------------------------------------------------------------------

    /** [overlay]: a SurfaceView's own surface, the only kind tunneled playback can draw on. */
    fun setSurface(s: Surface?, overlay: Boolean = false) {
        if (s == null) return
        surface = s
        surfaceOverlay = overlay
        // Tunneling starts or stops with the screen the picture moved to: the channel opens anew for it.
        val url = currentUrl
        if (url != null && !gaveUp && tunnels(url) != openedTunneled) { open(url); return }
        if (onExo) exoBackend?.setSurface(s) else player?.let { attach(it, s) }
    }

    fun detachSurface(s: Surface, afterDetach: (() -> Unit)? = null) {
        if (surface !== s) { afterDetach?.invoke(); return }
        surface = null
        // ExoPlayer has let go of the surface when this returns; libVLC's views are checked as well, in case a hand-over
        // to the system player had not detached them yet.
        exoBackend?.clearSurface(s)
        val vout = player?.vlcVout
        if (vout == null || detachBounded(vout)) afterDetach?.invoke()
        // Still attached after the wait: freeing the surface now would leave libVLC drawing into freed memory,
        // so it is freed on the control thread, right after the detach that is queued there has run.
        else ctlPost { afterDetach?.invoke() }
    }

    /**
     * libVLC takes its own lock to detach the views, and a connection stuck on a dead server holds that
     * lock: called on the main thread that froze the whole interface (an ANR the moment the preview gave
     * way to full screen). The detach runs on the control thread and the caller waits a short, bounded time.
     */
    private fun detachBounded(vout: org.videolan.libvlc.interfaces.IVLCVout): Boolean {
        if (!vout.areViewsAttached()) return true
        val done = java.util.concurrent.CountDownLatch(1)
        ctlPost { try { if (vout.areViewsAttached()) vout.detachViews() } finally { done.countDown() } }
        return done.await(DETACH_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    @Volatile private var surfaceW = 0
    @Volatile private var surfaceH = 0

    /** The surface's size in pixels: libVLC scales the picture to it (Fit), the composable sizes the view. */
    fun setSurfaceSize(s: Surface, width: Int, height: Int) {
        // The preview's view on its way out reports its small size after the full screen one is in place:
        // taken, it left the picture in the top left corner.
        if (s !== surface) return
        surfaceW = width; surfaceH = height
        if (!onExo) player?.let { applyWindow(it) }
    }

    /** On the control thread: libVLC's calls on a surface can wait on a lock a stuck connection holds. */
    private fun applyWindow(p: MediaPlayer, anew: Boolean = false) {
        if (surfaceW <= 0 || surfaceH <= 0) return
        // The size is read when the call runs, not when it is queued: the latest size always wins.
        ctlPost { if (surfaceW > 0 && surfaceH > 0) applyWindowNow(p, surfaceW, surfaceH, anew) }
    }

    /**
     * [anew]: libVLC may have missed the size, so it is told again. A window that grew while the video output was
     * being built is told to nobody, and the same size a second time is dropped by libVLC as nothing new: the picture
     * stayed in the top left corner at the size of the small player. One line less first makes it a change.
     */
    private fun applyWindowNow(p: MediaPlayer, w: Int, h: Int, anew: Boolean = false) {
        if (anew && h > 1) p.vlcVout.setWindowSize(w, h - 1)
        p.vlcVout.setWindowSize(w, h)
        p.aspectRatio = null
        p.scale = 0f
        // A size change on a picture already showing (the channel panel closing round a docked picture) is only
        // picked up when the video output is told to lay itself out again.
        p.videoScale = MediaPlayer.ScaleType.SURFACE_BEST_FIT
        p.updateVideoSurfaces()
    }

    /** An attach is queued on the control thread: an open that clears the queue must queue it again. */
    @Volatile private var attachPending = false

    private fun attach(p: MediaPlayer, s: Surface) {
        val vout = p.vlcVout
        attachPending = true
        ctlPost {
            attachPending = false
            if (vout.areViewsAttached()) vout.detachViews()
            vout.setVideoSurface(s, null)
            // With a layout listener libVLC can draw on the surface directly (its android_display output, as VLC for
            // Android does): the decoder's own frames go to the screen and the box's video hardware converts their
            // colours. Without one it falls back to its OpenGL output, where each GPU driver picks the colour range
            // and matrix itself: green pictures on some Amlogic boxes, different colours from box to box.
            vout.attachViews(layoutListener)
            if (surfaceW > 0 && surfaceH > 0) applyWindowNow(p, surfaceW, surfaceH)
            if (!onExo && startedGen == openGen) wakeVideo(p, openGen, SystemClock.elapsedRealtime())
        }
    }

    /** The video outputs libVLC has open, as it last said. */
    @Volatile private var vouts = 0

    /**
     * Losing its surface, libVLC switches the video track off; given a new one, it switches the track back on only if
     * the old video output has closed by then. A decoder slow to stop (MediaTek TVs) closes it later, and the channel
     * went on with its sound and no picture. So the track is looked at until it is on again, and switched on here as
     * soon as the old output is gone.
     */
    private fun wakeVideo(p: MediaPlayer, gen: Int, since: Long) {
        if (gen != openGen || player !== p || surface == null || !p.hasMedia()) return
        val waited = SystemClock.elapsedRealtime() - since
        when (VideoWake.step(p.videoTrack, p.videoTracksCount, vouts, waited)) {
            VideoWake.Step.DONE -> return
            VideoWake.Step.ENABLE -> {
                LiveDiagnosticsLog.event("preview: video track left off, on again after ${waited}ms")
                p.setVideoTrackEnabled(true)
            }
            VideoWake.Step.WAIT -> Unit
        }
        ctl.postDelayed({ runCatching { wakeVideo(p, gen, since) } }, VideoWake.LOOK_MS)
    }

    fun setAutoFrameRateEnabled(@Suppress("UNUSED_PARAMETER") enabled: Boolean) {}

    /**
     * The picture's size and aspect are already laid out by the composable from the track: the listener is there so
     * libVLC takes the direct output, and says how much of its buffer is the picture ([framePadding]).
     */
    private inner class VideoLayoutListener : org.videolan.libvlc.interfaces.IVLCVout.OnNewVideoLayoutListener {
        /** What libVLC laid out last, for the problem report. */
        @Volatile var last: String? = null

        override fun onNewVideoLayout(
            vlcVout: org.videolan.libvlc.interfaces.IVLCVout?,
            width: Int,
            height: Int,
            visibleWidth: Int,
            visibleHeight: Int,
            sarNum: Int,
            sarDen: Int,
        ) {
            // An answer of the output already left behind: the system player has the surface now.
            if (!onExo) _framePadding.value = FramePadding.of(width, height, visibleWidth, visibleHeight)
            last = "buffer ${FrameFacts.size(width, height)}, picture ${FrameFacts.size(visibleWidth, visibleHeight)}, sar $sarNum:$sarDen"
        }
    }

    // ---- tuning -------------------------------------------------------------------------------------------

    fun play(
        url: String,
        muted: Boolean,
        meta: MediaMeta = MediaMeta(),
        userAgent: String? = null,
        prerollSecsOverride: Int? = null,
        liveBufferOverride: LiveBuffer.Override? = null,
        httpHeaders: String? = null,
        drmConfig: String? = null,
        manifestType: String? = null,
        directSource: String? = null,
        fromStart: Boolean = false,
        continues: Boolean = false,
    ) {
        LiveDiagnosticsLog.event("play() engine=$engineId url=${HttpClient.redactUrl(url)} muted=$muted")
        // The probe of the channel being left is a second connection; many providers allow one.
        if (url != currentUrl) { fieldProbe.cancel(); if (!continues) standing.forget() }
        warmer.cancel(keep = url)
        currentUrl = url
        readyAddress = readyChannel.take(url)
        this.fromStart = fromStart
        this.muted = muted
        this.userAgent = userAgent
        this.headers = httpHeaders
        silentServer.begin()
        this.liveBufferOverride = liveBufferOverride
        prerollOverride = prerollSecsOverride
        this.manifestType = manifestType
        _currentMeta.value = meta
        recallAudio(meta.trackKey ?: meta.contentKey)
        audioDelay.open(meta.contentKey)
        val key = meta.contentKey ?: url
        zoom.open(key)
        qualityKey = key
        _videoQualityPick.value = channelQuality.of(key)
        if (!continues) _videoQualities.value = emptyList()
        // The same archive or saved copy opened further on after a drop keeps what is known about it: how long it has
        // been away, and the decoder it needed.
        if (!continues) {
            hasPlayed = false; reconnects = 0; softwareTried = false
            // The channel before it: its stall, its "sound only" mark and its picture's shape are not this one's.
            _stalledSinceMs.value = null; _audioOnlyMedia.value = false
            _videoAspect.value = null; _videoRes.value = null; _streamChips.value = emptyList()
            forgetFinished()
        }
        gaveUp = false
        backgrounded = false; lostWhileAway = false; heldByCall = false; main.removeCallbacks(letGoRun)
        zapPressAt = ZapTiming.shared.claim(SystemClock.elapsedRealtime())
        softwareTried = softwareTried || url in SOFTWARE_URLS || url in softwareMemory
        // Its link arrived after the app had left the screen: the channel is only remembered, and opens on return.
        if (_offScreen.value) { backgrounded = true; lostWhileAway = true; return }
        open(url)
    }

    /** [samePicture]: the channel on screen only changes its player, so its last picture may stay up meanwhile. */
    private fun open(url: String, samePicture: Boolean = false) {
        openedTunneled = tunnels(url)
        val from = readyAddress ?: url
        readyAddress = null
        if (wantsSystemPlayer(url)) { openSystem(url, samePicture && _pictureShown.value); return }
        dropWedgedPlayer()
        leaveSystem()
        main.removeCallbacks(watchdog); main.removeCallbacks(reconnectRun); main.removeCallbacks(fieldsRun)
        val p = player ?: MediaPlayer(vlc).also { player = it; it.setEventListener(::onEvent) }
        surface?.let { attach(p, it) }
        val software = softwareTried || hardwareOff
        _softwareDecoding.value = software
        // A weak box never asks an adaptive stream for more than 1080p: 4K only filled its memory. On small cores
        // the software decoder asks for 720p at most, all they can decode in time.
        val boxLimit = when {
            software && weakCpu -> SOFTWARE_WEAK_MAX_HEIGHT
            lowSpec -> LOW_SPEC_MAX_HEIGHT
            else -> null
        }
        val maxHeight = maxVideoHeight ?: VideoQuality.lower(_videoQualityPick.value, boxLimit)
        _videoQualities.value = emptyList() // libVLC names no variants of an adaptive stream, it only takes a limit
        val caching = cachingMs().also { openedCaching = it }
        val resumeAt = videoClock.resumeAt()
        val agent = streamAgent()
        val referer = headerValue("Referer")
        val vol = if (muted) 0 else _volume.value
        val gen = ++openGen
        ctl.removeCallbacksAndMessages(null)
        // A stats read waiting in the queue went with it: without this the health check stayed off for good.
        snapshotBusy = false
        if (attachPending) surface?.let { attach(p, it) }
        // The window size goes in before every open, and after the queue is cleared: a new channel builds a new
        // video output, and a size request dropped with the queue left the picture at the preview's size in
        // the corner of the full screen.
        applyWindow(p)
        val queuedAt = SystemClock.elapsedRealtime()
        if (from != url) LiveDiagnosticsLog.event("the channel was held ready")
        ctlPost {
            if (gen != openGen) return@ctlPost
            val startedAt = SystemClock.elapsedRealtime()
            // Built here, not above: a channel the viewer has already scrolled past never gets here, and
            // a Media made for it on the interface thread would be dropped with the queue and never freed — one
            // native object leaked per skipped channel, which a box with little memory pays for within minutes.
            val media = Media(vlc, Uri.parse(from)).apply {
                setHWDecoderEnabled(!software, false)
                // Interlaced sport (1080i50): on the hardware decoder the box's own video processor deinterlaces it to
                // 50 pictures a second on its direct path. A libVLC filter there took every frame off that path
                // (a duller picture) and its yadif made 25 of the 50 fields (football that stutters). In software
                // the filter is the only one, and its 2x mode keeps all 50. Small cores bob instead: still 50 pictures,
                // for next to nothing. Dropping a field there left 25 of them, and viewers saw it as stutter.
                if (software) {
                    addOption(":deinterlace=-1")
                    addOption(if (weakCpu) ":deinterlace-mode=bob" else ":deinterlace-mode=yadif2x")
                } else {
                    addOption(":deinterlace=0")
                }
                addOption(":network-caching=$caching")
                // Its first sound is already the right one; switched later, the viewer heard the other for a moment.
                languageToOpen()?.let { addOption(":audio-language=${mpvLanguageList(it)}") }
                addOption(":http-user-agent=$agent")
                referer?.let { addOption(":http-referrer=$it") }
                maxHeight?.let { addOption(":adaptive-maxheight=$it") }
                // An archive of a programme still on air: a growing playlist with no end mark, which libVLC takes
                // for live and joins 15 s from its end, most of a minute after the moment asked for. A delay longer
                // than the playlist joins it at its start (libVLC still steps two segments in, a few seconds).
                if (fromStart) addOption(":adaptive-livedelay=$ARCHIVE_LIVE_DELAY_MS")
                if (resumeAt > 0L) addOption(":start-time=${resumeAt / MS_PER_SEC}")
                // A weak box: a shorter HLS read-ahead (30 s by default) and, on the software decoder, the
                // in-loop deblocking skipped, which is most of its cost on a 2-core chip.
                if (lowSpec) {
                    // Never below the start buffer: one the viewer made deeper could not fill.
                    addOption(":adaptive-maxbuffer=${maxOf(LOW_SPEC_HLS_BUFFER_MS, caching)}")
                }
                // Software decoding as VLC for Android sets it up (VLCOptions.getLibOptions): the in-loop deblocking
                // skipped on non-key pictures on a weak chip and on non-reference ones otherwise, and the rest left at
                // libVLC's defaults. FFmpeg's "fast" shortcuts are not standard decoding and VLC never turns them on;
                // the same channels play smoothly in VLC for Android on boxes (Tanix W2) where ours stuttered.
                if (software) {
                    addOption(":avcodec-skiploopfilter=${if (weakCpu) SKIP_LOOP_FILTER_NON_KEY else SKIP_LOOP_FILTER_NON_REF}")
                }
            }
            try {
                p.media = media
            } finally {
                media.release()
            }
            // Stuck here while the viewer moved on: this channel must not start, nor claim the events.
            if (gen != openGen) return@ctlPost
            // set_media stops the previous channel first: how much of a zap that costs, against the wait in
            // the queue and the play() call.
            val mediaSetAt = SystemClock.elapsedRealtime()
            p.volume = vol
            soundRoute.apply(p, directWanted && !muted)
            // Through the interface thread's queue: an error or an end the channel being left had already put
            // there is read before this and dropped, not taken for the new channel's.
            main.post {
                startedGen = gen
                startedAtMs = SystemClock.elapsedRealtime()
                if (gen == openGen) progressAt = startedAtMs
            }
            p.play()
            LiveDiagnosticsLog.event(
                "open timing: queue ${startedAt - queuedAt}ms, stop+set ${mediaSetAt - startedAt}ms, " +
                    "play ${SystemClock.elapsedRealtime() - mediaSetAt}ms",
            )
        }
        freshOpen()
    }

    /**
     * On Auto, an HLS channel not read before is read once in the background: coded as fields, it moves to the system
     * player now and opens there from then on ([FieldCoding]). An archive is left alone: its address changes.
     */
    private fun checkFields(url: String) {
        if (fromStart || LivePlayerChoice.effective(context, url) != LivePlayerChoice.AUTO) return
        if (LiveStreamQuirks.isSingleSession(url)) return
        if (url in fieldsChecked || url in fieldsUnknown || !looksHls(url) || !probing.add(url)) return
        val parsed = tv.own.owntv.core.network.StreamHeaders.decode(headers)
        val agent = streamAgent()
        Thread({
            val scan = fieldProbe.probe(url, agent, parsed)
            probing.remove(url)
            if (scan == FieldCoding.Scan.UNKNOWN) {
                // Asked once a session, not on every return to the channel. One cut short by a zap asks again.
                if (currentUrl == url) fieldsUnknown.add(url)
                return@Thread
            }
            fieldsChecked.remember(url)
            LiveDiagnosticsLog.event("stream coding: ${if (scan == FieldCoding.Scan.FIELDS) "fields (1080i)" else "frames"}")
            if (scan != FieldCoding.Scan.FIELDS) return@Thread
            systemMemory.remember(url)
            main.post {
                if (currentUrl == url && !onExo && url !in SYSTEM_REFUSED) {
                    LiveDiagnosticsLog.event("coded as fields — the channel moves to the system player")
                    open(url, samePicture = true)
                }
            }
        }, "live-fields").apply { isDaemon = true }.start()
    }

    private val fieldsRun = Runnable { currentUrl?.let { if (!onExo) checkFields(it) } }
    private val fieldsUnknown = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun looksHls(url: String): Boolean =
        manifestType.equals("hls", ignoreCase = true) || url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)

    /** What every open starts from, on either player: nothing known yet about the new channel, the watchdog armed. */
    private fun freshOpen(keepPicture: Boolean = false) {
        _error.value = null; _errorInfo.value = null
        _buffering.value = true; _isPlaying.value = false
        if (!keepPicture) _state.value = State.LOADING
        lastShown = 0; lastRead = 0L; stuckChecks = 0; sawLife = false; bufferedOnce = false; shownThisOpen = false
        bufferedAt = 0L
        progressAt = SystemClock.elapsedRealtime(); bufferedPercent = 0f; bufferingWatch.reset()
        standing.opened(); readAnewAt = 0L
        vlcPositionMs = 0L; heldPositionMs = null; pausedArchive.reset()
        vlcLengthMs = 0L; vlcSeekable = false; main.removeCallbacks(seekRun)
        loss.reset(); steadyAt = 0L
        _streamFacts.value = null // the last channel's facts are not this one's
        shownFps.reset()
        // Nor its sound and subtitle tracks: the engine that opens this one lists its own.
        audioTracks = emptyList(); textTracks = emptyList(); _audioCount.value = 0; _subCount.value = 0
        audioPickedThisOpen = false
        audioRecalled = false
        subtitleRecalled = false
        _pictureReady.value = false
        if (!keepPicture) {
            _videoSize.value = null // nor its picture's size: this channel's is read afresh
            _pictureShown.value = false; main.removeCallbacks(markShown)
        }
        openedAt = SystemClock.elapsedRealtime()
        decoderNoteAt = openedAt + DECODER_FIRST_NOTE_MS; decoderBase = null
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, watchMs)
    }

    // ---- the system player --------------------------------------------------------------------------------

    private var manifestType: String? = null
    private var zapPressAt: Long? = null
    /** This stream is an archive: it plays from its first second, not from a live edge. */
    private var fromStart = false

    private fun wantsSystemPlayer(url: String): Boolean {
        val refused = url in SYSTEM_REFUSED
        val choice = LivePlayerChoice.effective(context, url)
        if (!refused && choice == LivePlayerChoice.SYSTEM) return true
        // libVLC has no way past a bad certificate the viewer accepted for this playlist; the system player has.
        if (!refused && (url in pastCertificate || streamingHttp.trusted.isUnverified(url))) return true
        // Its libraries may still be on their way, or never come: the channel does not wait for them.
        if (!SharedLibVlc.usable(context)) return true
        return !refused && choice == LivePlayerChoice.AUTO && AutoPlayer.system(tunnelOn, url in systemMemory, SharedLibVlc.fontsReady)
    }

    /** Channels libVLC could not open on a server whose certificate need not be good: the system player tries them. */
    private val pastCertificate = HashSet<String>()

    // Tunneled playback, the viewer's choice and off by default. libVLC cannot tunnel, so while it is on the
    // full-screen picture goes to the system player; a viewer who picked libVLC keeps libVLC.
    @Volatile private var tunnelWanted = false
    private var tunnelAllowed = true
    private var surfaceOverlay = false
    private var openedTunneled = false

    private val tunnelOn: Boolean
        get() = tunnelWanted && tunnelAllowed && surfaceOverlay && !hardwareOff &&
            Tunneling.supported && !Tunneling.failedThisSession

    private fun tunnels(url: String) = tunnelOn && wantsSystemPlayer(url)

    /** A channel the system player could not show: tunneling is the first suspect and is switched off. */
    private fun systemFailed(why: String) {
        if (!openedTunneled) { refuseSystem(why); return }
        LiveDiagnosticsLog.event("tunneled playback failed ($why) — switched off")
        Tunneling.failedThisSession = true
        settingsScope.launch { settings.disableTunnelingAfterFailure() }
        currentUrl?.let(::open)
    }

    /** The channel's own User-Agent from the playlist, else the one set for the playlist; null when neither is given. */
    private fun ownAgent(): String? {
        val own = tv.own.owntv.core.network.StreamHeaders.userAgentOf(tv.own.owntv.core.network.StreamHeaders.decode(headers))
        return own ?: userAgent?.takeIf { it.isNotBlank() }
    }

    private fun streamAgent(): String = ownAgent() ?: silentServer.agent(currentUrl.orEmpty())

    private val silentServer = SilentServerRetry()

    /**
     * Opens [url] on the system player. libVLC stops and lets go of the surface first, on its control thread (two
     * players cannot draw on one surface), and the system player starts once it has. That stop can take seconds on a
     * slow server: a channel only changing its player ([keepPicture]) shows its last picture for that time instead of
     * black, and the system player is built meanwhile, with no connection and no surface yet.
     */
    private fun openSystem(url: String, keepPicture: Boolean = false) {
        main.removeCallbacks(watchdog); main.removeCallbacks(reconnectRun); main.removeCallbacks(fieldsRun)
        val gen = ++openGen
        ctl.removeCallbacksAndMessages(null)
        snapshotBusy = false; attachPending = false
        exoBackend?.stop()
        // Also from one system channel to the next: the first one's stop of libVLC may be running, or still
        // queued and just cleared, and the system player must not start beside it.
        dropWedgedPlayer()
        val leaving = player
        if (leaving != null) {
            ctlPost {
                leaving.stop()
                if (leaving.vlcVout.areViewsAttached()) leaving.vlcVout.detachViews()
                main.post { if (gen == openGen) startSystem(url) }
            }
        } else {
            main.post { if (gen == openGen) startSystem(url) }
        }
        onExo = true
        _framePadding.value = FramePadding.NONE // the system player's picture fills its buffer
        _softwareDecoding.value = hardwareOff
        freshOpen(keepPicture)
        if (keepPicture) {
            exo().warm(
                streamAgent(), systemHeaders(), cachingMs(),
                softwareFirst = hardwareOff, lowSpec = lowSpec, tunneled = openedTunneled,
            )
        }
    }

    /** The channel's own request headers, less the agent, which is given to the system player on its own. */
    private fun systemHeaders(): Map<String, String> =
        tv.own.owntv.core.network.StreamHeaders.decode(headers).filterKeys { !it.equals("User-Agent", ignoreCase = true) }

    private fun startSystem(url: String) {
        if (currentUrl == null) return
        startedGen = openGen
        val agent = streamAgent()
        val mime = when (manifestType?.lowercase()) {
            "hls" -> androidx.media3.common.MimeTypes.APPLICATION_M3U8
            "mpd" -> androidx.media3.common.MimeTypes.APPLICATION_MPD
            else -> null
        }
        LiveDiagnosticsLog.event("system player: opening")
        exo().quality = _videoQualityPick.value.takeIf { maxVideoHeight == null }
        exo().open(
            url, agent, systemHeaders(), mime, surface,
            volume = if (muted) 0f else _volume.value / PERCENT, bufferMs = cachingMs().also { openedCaching = it },
            softwareFirst = hardwareOff, lowSpec = lowSpec,
            startAtMs = if (fromStart) 0L else videoClock.resumeAt().takeIf { it > 0L }, tunneled = openedTunneled,
            hear = languageToOpen(), fromAir = !hasClock(url),
        )
    }

    /** Back to libVLC: the system player is released, which frees the surface before libVLC attaches to it. */
    private fun leaveSystem() {
        if (!onExo) return
        onExo = false
        exoBackend?.release()
        exoBackend = null
    }

    /** The system player could not show this channel: it goes back to libVLC for the session, and is not remembered. */
    private fun refuseSystem(why: String) {
        val url = currentUrl ?: return
        LiveDiagnosticsLog.event("system player cannot show this channel ($why) — back to libVLC")
        SYSTEM_REFUSED += url
        systemMemory.forget(url)
        if (SharedLibVlc.usable(context)) { open(url); return }
        // Nothing else can show it yet: the usual tries and their error, and libVLC opens it once it has come.
        VlcEngine.want()
        lost(why)
    }

    private val exoEvents = object : LiveExoBackend.Listener {
        override fun onExoBuffering(buffering: Boolean) {
            if (!onExo) return
            if (buffering) {
                // Filling the buffer after a move to this player is the start, not the provider's stall.
                if (hasPlayed && bufferedOnce && _stalledSinceMs.value == null && !pictureComesBack) {
                    _stalledSinceMs.value = SystemClock.elapsedRealtime()
                    noteStall(playingFor())
                }
                _buffering.value = true
                _audioOnlyMedia.value = false
            } else {
                if (!bufferedOnce) {
                    bufferedOnce = true
                    _pictureReady.value = true
                    LiveDiagnosticsLog.event("picture ready after ${SystemClock.elapsedRealtime() - openedAt}ms")
                }
                _buffering.value = false; _stalledSinceMs.value = null
                heardAlone()
                exoBackend?.finishedLengthMs()?.let { if (it >= FinishedVideoClock.MIN_LENGTH_MS) noteFinished(it) }
            }
        }

        override fun onExoPlaying(playing: Boolean) {
            if (!onExo) return
            if (playing && !_isPlaying.value) progressAt = SystemClock.elapsedRealtime()
            _isPlaying.value = playing
        }
        override fun onExoFirstFrame() { if (onExo) onFirstPicture() }
        override fun onExoTracks() { if (onExo) readTracks() }
        override fun onExoEnded() { if (onExo) ended() }

        override fun onExoMoved(fromMs: Long, toMs: Long) {
            if (onExo && fromStart && heldPositionMs == null && PausedArchiveClock.toStart(fromMs, toMs)) backTo(fromMs)
        }

        override fun onExoError(why: String, network: Boolean) {
            if (!onExo) return
            LiveDiagnosticsLog.event("system player error: $why")
            // A server or a connection that failed would fail libVLC as well: the usual reconnects. Anything else is
            // the stream or the decoder, which libVLC may well read.
            if (network) lost(why) else systemFailed(why)
        }
    }

    /** On the main thread, from the system player's formats: the same facts libVLC's tracks give on the other path. */
    private fun readSystemTracks() {
        val backend = exoBackend ?: return
        val video = backend.videoFormat
        val channels = backend.audioFormat?.channelCount?.takeIf { it > 0 }
        if (video != null && video.width > 0 && video.height > 0) {
            val w = video.width; val h = video.height
            val sar = video.pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
            _videoSize.value = w to h
            noteHeavy(h)
            _videoAspect.value = w * sar / h
            _videoRes.value = "${h}p"
            val fps = video.frameRate.takeIf { it in 1f..MAX_FPS }
            _videoFps.value = fps
            showChips(aspectLabel(w * sar / h), h, channels)
        }
        if (video != null) {
            val was = _streamFacts.value
            _streamFacts.value = StreamFacts(
                height = video.height.takeIf { it > 0 } ?: was?.height,
                fps = _videoFps.value ?: was?.fps,
                codec = codecName(video.sampleMimeType),
                channels = channels ?: was?.channels,
                kbps = was?.kbps,
            )
        }
        _videoQualities.value = backend.videoHeights()
        audioTracks = backend.audioTracks()
        textTracks = emptyList()
        _audioCount.value = audioTracks.size
        _subCount.value = 0
        rememberedAudioPick()?.let { if (it.playable) backend.selectAudio(it.mpvId) else hearOnVlc(it) }
    }

    /** The window's chips, remembered so that a frame rate learned later joins them. */
    private var chips: () -> List<String> = { emptyList() }

    /** The frame rate is the one the full screen shows ([StreamFacts.fps]): what the stream says, else what was counted. */
    private fun showChips(aspect: String?, height: Int, channels: Int?) {
        chips = {
            val fps = _videoFps.value ?: shownFps.known?.toFloat()
            listOfNotNull(aspect, "${height}p".uppercase(), fps?.let(::standardFps)?.let { "$it FPS" }, channels?.let(::channelsLabel))
        }
        _streamChips.value = chips()
    }

    // ---- frames lost on libVLC ----------------------------------------------------------------------------

    private val loss = FrameLossMeter()
    private var playedAt = 0L

    /**
     * True when libVLC has lost a large share of this channel's pictures for a while ([FrameLossMeter]): the slideshow
     * viewers see on some boxes, not a moment's hiccup. Only on Auto, on the box's decoder (a viewer who turned it off
     * wants no hardware path), and never across a stall or the first seconds of a channel, when late pictures are
     * dropped by design.
     */
    private fun framesLost(snap: Snapshot, url: String): Boolean {
        val at = SystemClock.elapsedRealtime()
        // A channel whose sound track the viewer chose stays on libVLC: the system player lists only those the box
        // decodes, and the choice of language would vanish with the move. Unchosen, a smooth picture comes first.
        val watching = !onExo && hasPlayed && !_buffering.value && !hardwareOff && url !in SYSTEM_REFUSED &&
            (audioTracks.size <= 1 || !audioChosen()) &&
            at - playedAt >= LOSS_SETTLE_MS && LivePlayerChoice.effective(context, url) == LivePlayerChoice.AUTO
        if (!watching) { loss.reset(); return false }
        val moved = loss.sample(snap.decoded, snap.lost, at)
        loss.lastLoss?.let { (lost, decoded, secs) -> LiveDiagnosticsLog.event("libVLC lost $lost of $decoded pictures in ${secs}s") }
        return moved
    }

    private fun headerValue(name: String): String? = headers?.lineSequence()
        ?.map { it.split(':', limit = 2) }?.firstOrNull { it.size == 2 && it[0].trim().equals(name, true) }
        ?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    /** A 4K picture is seen: the next open of this channel reads further ahead, so its bursts of data no longer stutter. */
    private fun noteHeavy(height: Int) {
        val url = currentUrl ?: return
        if (height >= UHD_HEIGHT && url !in heavyMemory) heavyMemory.remember(url)
    }

    private fun cachingMs(): Int {
        val secs = LiveBuffer.chosenSeconds(liveBufferOverride, liveBufferSecs)
        val preroll = activePrerollSecs
        // A connection that keeps stalling gets a deeper buffer on the next open (see [StallMeter]).
        // libVLC holds the first picture until this much is buffered, so it is most of the zap time: 1 s
        // (libVLC's own default), 1.5 s on a weak box. A channel that has stalled once, where a short buffer
        // stuttered on a slow provider, reads 3 s ahead there from then on.
        val stalled = reconnects > 0 || currentUrl?.let { it in stalledUrls } == true
        val weak = if (stalled) LOW_SPEC_STALLED_CACHE_MS else LOW_SPEC_CACHE_MS
        val base = LiveBuffer.startMs(secs, preroll, autoMs = if (lowSpec) weak else DEFAULT_CACHE_MS)
        // Without a buffer means without this one too: only a stall still deepens it.
        val heavy = if (secs != LiveBuffer.NONE_SECS && currentUrl?.let { it in heavyMemory } == true) HEAVY_EXTRA_MS else 0
        // The viewer said nothing, and the channel is neither weak nor 4K: a server that has long played without a
        // stall starts on less ([StartBuffer]).
        openedStep = if (secs == null && preroll == 0 && !stalled && heavy == 0) startStep() else 0
        if (openedStep > 0) return StartBuffer.of(base, openedStep).coerceAtLeast(MIN_CACHE_MS)
        // A new channel opens at once; the deeper buffer is for the one that stalled and its reconnects.
        // Coming back to it later costs a couple of seconds at most, not the whole depth a bad minute built up.
        val deeper = stalls.extraSecs() * MS_PER_SEC
        val extra = when {
            reconnects > 0 -> deeper
            stalled -> minOf(deeper, RETURN_EXTRA_MS)
            else -> 0
        }
        return (base + heavy + extra).coerceIn(MIN_CACHE_MS, MAX_CACHE_MS)
    }

    private fun startStep(): Int = if (fromStart) 0 else currentUrl?.let { startBuffer.step(it) } ?: 0

    /** The watchdog's look at a playing channel: time without a stall counts for its server ([StartBuffer]). */
    private fun noteSteady(url: String) {
        val at = SystemClock.elapsedRealtime()
        val playing = hasPlayed && bufferedOnce && _isPlaying.value && !_buffering.value && !fromStart
        if (playing && steadyAt > 0L) startBuffer.onPlaying(url, minOf(at - steadyAt, 2 * watchMs))
        steadyAt = if (playing) at else 0L
    }

    /**
     * The first picture came [lateMs] after the sound. On a start shortened for this server the stream's next key
     * picture had not arrived yet when the sound began: the server goes back to the longer start, as after a stall.
     */
    private fun notePictureLate(lateMs: Long) {
        if (onExo || !StartBuffer.pictureLate(lateMs)) return
        LiveDiagnosticsLog.event("the sound came ${lateMs}ms before the picture, start step $openedStep")
        if (openedStep > 0 && !fromStart) currentUrl?.let { startBuffer.onStall(it) }
    }

    private val stalls = StallMeter(SystemClock::elapsedRealtime)
    private val _networkLevel = MutableStateFlow(0)

    /** 0 on a healthy connection; 1..3 as stalls pile up and the buffer is deepened. The app says so once. */
    val networkLevel: StateFlow<Int> = _networkLevel.asStateFlow()

    private val stalledUrls = HashSet<String>()

    private fun playingFor(): Long = SystemClock.elapsedRealtime() - playedAt

    /** [playedMs]: see [StallMeter.onStall]. */
    private fun noteStall(playedMs: Long? = null) {
        currentUrl?.let { stalledUrls += it; warmer.blame(it); readyChannel.blame(it); if (!fromStart) startBuffer.onStall(it) }
        stalls.onStall(playedMs)
        _networkLevel.value = stalls.level()
    }

    private fun onEvent(e: MediaPlayer.Event) {
        if (e.type == MediaPlayer.Event.Vout) vouts = e.voutCount
        if (startedGen != openGen) return // still the channel being left
        if (onExo) return // libVLC stopping while the system player has the channel
        when (e.type) {
            MediaPlayer.Event.Buffering -> if (e.buffering < 100f) {
                if (e.buffering > bufferedPercent || !_buffering.value) progressAt = SystemClock.elapsedRealtime()
                bufferedPercent = e.buffering
                // The first picture can come before the buffer is full: filling it then is the start, not a stall.
                if (hasPlayed && bufferedOnce && _stalledSinceMs.value == null) { _stalledSinceMs.value = SystemClock.elapsedRealtime(); noteStall(playingFor()) }
                _buffering.value = true
                // Loading is shown by its own spinner; "sound only" is a verdict on a stream that plays.
                _audioOnlyMedia.value = false
            } else {
                // The honest zap time: the buffer is full and the picture really moves (Vout comes earlier).
                if (!bufferedOnce) {
                    bufferedOnce = true
                    bufferedAt = SystemClock.elapsedRealtime()
                    _pictureReady.value = true
                    LiveDiagnosticsLog.event("picture ready after ${bufferedAt - openedAt}ms")
                }
                _buffering.value = false; _stalledSinceMs.value = null
                heardAlone()
            }
            MediaPlayer.Event.Playing -> {
                // Nothing moved during a pause, and that is no stall: the count of quiet seconds starts here.
                if (!_isPlaying.value) progressAt = SystemClock.elapsedRealtime()
                _isPlaying.value = true
                pausedArchive.onPlay()
            }
            MediaPlayer.Event.TimeChanged -> if (!startedOver(e.timeChanged)) { vlcPositionMs = e.timeChanged; showVideoTime(e.timeChanged) }
            MediaPlayer.Event.LengthChanged -> { vlcLengthMs = e.lengthChanged; checkFinished() }
            MediaPlayer.Event.SeekableChanged -> { vlcSeekable = e.seekable; checkFinished() }
            // The tracks are read again with the first picture: when they were added the size was still 0×0.
            MediaPlayer.Event.Vout -> if (e.voutCount > 0) { player?.let { applyWindow(it, anew = true) }; onFirstPicture(); readTracks() }
            MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESSelected -> readTracks()
            MediaPlayer.Event.EncounteredError -> lost("error")
            MediaPlayer.Event.EndReached -> ended()
            MediaPlayer.Event.Stopped -> { _isPlaying.value = false }
            // A pause is said by its own event; without it the player's pause key kept showing "playing".
            MediaPlayer.Event.Paused -> { _isPlaying.value = false; if (fromStart) pausedArchive.onPause() }
            else -> Unit
        }
    }

    private val pausedArchive = PausedArchiveClock(SystemClock::elapsedRealtime)

    /** The archive began anew after a pause (see [PausedArchiveClock]): it is opened again where it was paused. */
    private fun startedOver(to: Long): Boolean {
        if (!fromStart || !pausedArchive.startedOver(from = vlcPositionMs, to = to)) return false
        return backTo(vlcPositionMs)
    }

    /** The recording itself is whole there, so the moment is asked for as it is, not taken for a hole to step over. */
    private fun backTo(left: Long): Boolean {
        heldPositionMs = left
        if (resumeAtMoment?.invoke(false) != true) { heldPositionMs = null; return false }
        LiveDiagnosticsLog.event("the archive started over, back to ${left / MS_PER_SEC}s")
        return true
    }

    // ---- a finished video in a channel's place ------------------------------------------------------------

    private val videoClock = FinishedVideoClock(SystemClock::elapsedRealtime)
    private val _finishedVideo = MutableStateFlow(false)
    override val finishedVideo: StateFlow<Boolean> = _finishedVideo.asStateFlow()
    private val _position = MutableStateFlow(0L)
    override val position: StateFlow<Long> = _position.asStateFlow()
    private val _duration = MutableStateFlow(0L)
    override val duration: StateFlow<Long> = _duration.asStateFlow()

    private var vlcLengthMs = 0L
    private var vlcSeekable = false

    /** The address already asked about since the channel was opened: once is enough. */
    private var askedFinished: String? = null

    private fun forgetFinished() {
        videoClock.reset()
        askedFinished = null
        main.removeCallbacks(seekRun); main.removeCallbacks(askRun)
        _finishedVideo.value = false; _position.value = 0L; _duration.value = 0L
    }

    /**
     * libVLC gives a length to a finished video, and to a live playlist with a long window as well: the playlist
     * itself says which it is. An archive and a saved copy have a timeline of their own and are left alone.
     */
    private fun checkFinished() {
        val url = currentUrl ?: return
        if (!vlcSeekable || vlcLengthMs < FinishedVideoClock.MIN_LENGTH_MS || hasClock(url)) return
        if (videoClock.known) { noteFinished(vlcLengthMs); return }
        if (askedFinished == url) return
        askedFinished = url
        // The question is one more viewing to a provider that counts them, as the look at the fields is.
        val personal = tv.own.owntv.core.live.PersonalAddress.isPersonal(url)
        if (personal) main.postDelayed(askRun, FIELDS_AFTER_PERSONAL_MS) else askFinished(url)
    }

    private val askRun = Runnable { if (backgrounded) askedFinished = null else currentUrl?.let(::askFinished) }

    private fun askFinished(url: String) {
        val agent = streamAgent()
        val parsed = tv.own.owntv.core.network.StreamHeaders.decode(headers)
        Thread({
            val finished = runCatching { FinishedVideo.ask(streamingHttp.client, url, agent, parsed) }.getOrNull()
            LiveDiagnosticsLog.event("the stream has a length, finished: ${finished ?: "?"}")
            if (finished == true) main.post { if (currentUrl == url && vlcLengthMs > 0L) noteFinished(vlcLengthMs) }
        }, "live-finished").apply { isDaemon = true }.start()
    }

    private fun noteFinished(lengthMs: Long) {
        if (currentUrl?.let(::hasClock) != false) return
        videoClock.learn(lengthMs)
        _finishedVideo.value = true
        _duration.value = lengthMs
        livePositionMs().let { if (it > 0L) showVideoTime(it) }
    }

    /** To the whole second: that is what the screen shows, and every change redraws it. */
    private fun showVideoTime(ms: Long) {
        if (videoClock.known) _position.value = videoClock.onTime(ms) / MS_PER_SEC * MS_PER_SEC
    }

    override fun seekBy(deltaMs: Long) {
        if (!videoClock.known) return
        _position.value = videoClock.seekBy(deltaMs)
        main.removeCallbacks(seekRun)
        main.postDelayed(seekRun, SEEK_REST_MS)
    }

    /** A row of presses is one seek, made when it rests. */
    private val seekRun = Runnable {
        val to = videoClock.positionMs
        // Loading at the new place is a start, not the provider's stall.
        bufferedOnce = false
        progressAt = SystemClock.elapsedRealtime()
        if (onExo) exoBackend?.seekTo(to) else player?.let { p -> ctlPost { p.time = to } }
    }

    /** The end of a finished video is no lost connection: it starts over, as a channel goes on. */
    private fun ended() {
        val url = currentUrl
        if (url == null || !videoClock.atEnd()) { lost("end of stream"); return }
        LiveDiagnosticsLog.event("the video ended, from its start again")
        videoClock.restart()
        open(url)
    }

    private fun onFirstPicture() {
        if (!hasPlayed) {
            val now = SystemClock.elapsedRealtime()
            val press = ZapTiming.pressSuffix(ZapTiming.sincePress(zapPressAt, now))
            LiveDiagnosticsLog.event("first frame after ${now - openedAt}ms$press")
            currentUrl?.let { warmer.opened(it, openingFor()) }
            if (bufferedOnce && bufferedAt > 0L) notePictureLate(now - bufferedAt)
        }
        hasPlayed = true
        shownThisOpen = true
        playedAt = SystemClock.elapsedRealtime()
        // A picture means playing: a "playing" event that came before this open was counted was lost, and the
        // player then took the channel for paused and never put its information away.
        _isPlaying.value = true
        reconnects = 0
        _state.value = State.PLAYING; _buffering.value = false; _stalledSinceMs.value = null
        _audioOnlyMedia.value = false
        readTracks()
        // Not while the channel opens: the probe is a second connection, and many providers allow one.
        main.removeCallbacks(fieldsRun)
        // The look at the stream is one more viewing to a provider that counts them: only for a channel that is watched.
        val personal = currentUrl?.let(tv.own.owntv.core.live.PersonalAddress::isPersonal) == true
        if (!onExo) main.postDelayed(fieldsRun, if (personal) FIELDS_AFTER_PERSONAL_MS else FIELDS_AFTER_MS)
        if (!_pictureShown.value) { main.removeCallbacks(markShown); main.postDelayed(markShown, FIRST_FRAME_DRAW_MS) }
    }

    /** Reads the tracks on the control thread: libVLC's calls can wait on a lock a stuck stream holds. */
    private fun readTracks() {
        if (onExo) { readSystemTracks(); return }
        val p = player ?: return
        ctlPost { readTracksNow(p) }
    }

    /** The stream's sounds as libVLC describes them. getMedia() retains the native Media, so it is released here. */
    private fun vlcSounds(p: MediaPlayer): List<IMedia.AudioTrack> = p.media?.let { m ->
        try {
            VlcTracks.sounds(m)
        } finally {
            m.release()
        }
    }.orEmpty()

    private fun vlcAudioTracks(p: MediaPlayer, sounds: List<IMedia.AudioTrack>): List<TrackOption> {
        val listed = p.audioTracks?.filter { it.id >= 0 }.orEmpty()
        val names = SoundTrackText.distinct(listed.map { it.name })
        val details = VlcTracks.details(sounds, listed.size)
        val languages = VlcTracks.languages(sounds, listed.size)
        return listed.mapIndexed { i, t ->
            TrackOption(names[i], t.id, t.id == p.audioTrack, lang = languages[i], typeIndex = i, detail = details[i])
        }
    }

    private fun readTracksNow(p: MediaPlayer) {
        val video = (p.currentVideoTrack)
        val sounds = vlcSounds(p)
        if (video != null && video.width > 0 && video.height > 0) {
            val w = video.width; val h = video.height
            val sar = if (video.sarDen > 0 && video.sarNum > 0) video.sarNum.toFloat() / video.sarDen else 1f
            // A channel changing resolution mid-stream (an SD programme after an HD advert) builds its picture at the
            // new size: the window size is handed over again, or the picture stays in a corner at its own size.
            if (_videoSize.value != (w to h) && surfaceW > 0 && surfaceH > 0) applyWindowNow(p, surfaceW, surfaceH, anew = true)
            _videoSize.value = w to h
            noteHeavy(h)
            _videoAspect.value = w * sar / h
            _videoRes.value = "${h}p"
            val fps = if (video.frameRateDen > 0) video.frameRateNum.toFloat() / video.frameRateDen else null
            _videoFps.value = fps?.takeIf { it in 1f..MAX_FPS }
            showChips(aspectLabel(w * sar / h), h, sounds.firstOrNull()?.channels)
        }
        if (video != null) noteFacts(p, video)
        audioTracks = vlcAudioTracks(p, sounds)
        textTracks = p.spuTracks?.filter { it.id >= 0 }?.map { TrackOption(it.name ?: "", it.id, it.id == p.spuTrack) } ?: emptyList()
        _audioCount.value = audioTracks.size
        applyAudioFromSystem(p)
        applyRememberedAudio(p)
        applyAudioDelayNow(p)
        _subCount.value = textTracks.size
        applyRememberedSubtitles(p)
    }

    /** What libVLC reports about the stream, read off the main thread (see [watchdog]). */
    private class Snapshot(
        val shown: Int, val read: Long, val videoTracks: Int, val audioTracks: Int,
        val decoded: Int = 0, val lost: Int = 0,
    )

    @Volatile private var snapshotBusy = false

    /** Anything at all came back from the stream since the open: bytes, a decoded picture or a found track (HLS reports no bytes). */
    @Volatile private var sawLife = false

    /** When the stream last moved: more of the buffer filled, more bytes, more pictures. */
    private var progressAt = 0L
    private val bufferingWatch = BufferingWatch()
    private val standing = StandingBuffer()

    /** When this open's stream was read anew ([StandingBuffer]); 0 while it was not. */
    private var readAnewAt = 0L
    private var bufferedPercent = 0f

    /** A picture came on screen since the last open (the first one, or a reconnect). */
    private var shownThisOpen = false

    /** The last snapshot saw more bytes than the one before: the stream is flowing. */
    @Volatile private var receivingNow = false

    /**
     * Every [WATCH_MS]: is the picture moving? The counters come from libVLC, whose calls wait on a lock a
     * connection stuck on a dead server holds, so they are read on the control thread and only the verdict
     * is taken here. The "nothing arrived" verdict needs no libVLC call at all.
     */
    private var backgrounded = false
    private var lostWhileAway = false

    /** When libVLC was given the newest channel it started. */
    private var startedAtMs = 0L

    /**
     * How long this channel has had to show itself. Not counted while the one before is still being stopped: that took
     * up to 6 s of the new channel's time, which was then opened over again or sent to the software decoder.
     */
    private fun openingFor(): Long =
        openingFor(SystemClock.elapsedRealtime(), openedAt, startedAtMs, stopping = !onExo && startedGen != openGen && ctlBusySince != 0L)

    private val watchdog = object : Runnable {
        override fun run() {
            val url = currentUrl ?: return
            // libVLC is still stopping the channel before this one: a server that went silent held it for up to half a
            // minute, with a spinner. A new player takes this channel, as it did on the viewer's next press.
            val busyFor = ctlBusySince.let { if (it == 0L) 0L else SystemClock.elapsedRealtime() - it }
            if (!onExo && !backgrounded && stopHangs(busyFor, started = startedGen == openGen)) {
                open(url)
                return
            }
            // Nothing has arrived since the open: an unreachable or silent server raises no event of its own,
            // and without this the picture stayed black for good. Two silent opens is a failure.
            // The same for a reconnect of a channel that had played: a server that takes the connection and sends
            // nothing raises no event, and the spinner stayed for good. That channel keeps its patience for drops.
            // libVLC says "playing" once it has the playlist, before the first segment is read.
            val answered = sawLife || shownThisOpen || (startedGen == openGen &&
                (_isPlaying.value || bufferedPercent > 0f || (onExo && (exoBackend?.receivedBytes ?: 0L) > 0L)))
            if (answered) {
                silentServer.answered(url, ownAgent() != null)
            } else if (!hasPlayed && !backgrounded && !gaveUp && silentServer.due(url, openingFor(), ownAgent() != null)) {
                // The first connection is closed by the open itself, before the new one is made.
                LiveDiagnosticsLog.event("no answer after ${openingFor()}ms — asking once more under another player name")
                open(url)
                return
            }
            if (!shownThisOpen && openingFor() > silentServer.openTimeoutMs(OPEN_TIMEOUT_MS) && !sawLife) {
                // Silent to both names: a third try only kept the viewer under the spinner for as long again.
                val tries = if (hasPlayed) MAX_RECONNECTS else if (silentServer.spent(url)) 0 else 1
                lost(OPEN_TIMEOUT_WHY, fatalAfter = tries)
                return
            }
            // A server that sends a little and falls silent without closing raises no event either: the spinner
            // stayed for good, most often on a return to the channel just left.
            // The same while playing with no buffering event: the picture stood still until the app was reopened.
            val quiet = _buffering.value || (hasPlayed && _isPlaying.value && !_audioOnlyMedia.value)
            if (quiet && !gaveUp && SystemClock.elapsedRealtime() - progressAt > STALL_QUIET_MS) {
                lost("stalled")
                return
            }
            // The system player's counters are plain fields on this thread: read at once.
            if (onExo) {
                exoBackend?.let { showVideoTime(it.positionMs) }
                val c = exoBackend?.counters()
                judge(c?.let { Snapshot(it.rendered + it.dropped, it.bytes, it.videoTracks, it.audioTracks, it.rendered + it.dropped, it.dropped) }, url)
                main.postDelayed(this, watchMs)
                return
            }
            val p = player ?: return
            if (!snapshotBusy) {
                snapshotBusy = true
                val gen = openGen
                ctlPost {
                    val snap = runCatching {
                        // Released at once: the watchdog asks every second, and each ask retained the Media.
                        val stats = p.media?.let { m ->
                            try {
                                // Size still unknown: libVLC keeps the track list it read first, when many streams
                                // had no size yet, so it is read afresh until the picture's size is there.
                                if (p.currentVideoTrack?.height == 0) VlcTracks.forget(m)
                                m.stats
                            } finally {
                                m.release()
                            }
                        }
                        if (stats == null) null else Snapshot(
                            maxOf(stats.decodedVideo, stats.displayedPictures),
                            stats.demuxReadBytes.toLong(), p.videoTracksCount, p.audioTracksCount,
                            stats.decodedVideo, stats.lostPictures,
                        )
                    }.getOrNull()
                    // A resolution change mid-stream raises no track event: the size is compared here as well.
                    runCatching {
                        val v = p.currentVideoTrack
                        if (v != null && v.width > 0 && v.height > 0 && _videoSize.value != (v.width to v.height)) readTracksNow(p)
                    }
                    main.post { snapshotBusy = false; if (gen == openGen && currentUrl == url) judge(snap, url) }
                }
            }
            main.postDelayed(this, watchMs)
        }
    }

    private fun judge(snap: Snapshot?, url: String) {
        if (snap == null) return
        // Decoded pictures, not displayed ones: with the hardware decoder rendering straight to the surface
        // libVLC never counts a displayed picture, and that read as a frozen channel.
        val shown = snap.shown
        val read = snap.read
        val noVideo = snap.videoTracks == 0 && snap.audioTracks > 0
        _audioOnlyMedia.value = noVideo && !_buffering.value && SystemClock.elapsedRealtime() - openedAt > AUDIO_ONLY_AFTER_MS
        if (read > 0L || shown > 0 || snap.videoTracks > 0 || snap.audioTracks > 0) sawLife = true
        val dataFlows = read > lastRead
        noteSteady(url)
        if (dataFlows || shown != lastShown) progressAt = SystemClock.elapsedRealtime()
        receivingNow = dataFlows
        // Pictures decoded in this open, not only a video output made: some hardware decoders make one and never decode.
        // Read anew it counts its pictures from nothing, and is still the channel that was on screen.
        val pictured = hasPlayed && (shown > 0 || readAnewAt != 0L)
        // With nothing to draw on (sound only, the picture put away) no picture is decoded, and that is no failure.
        val drawn = surface != null
        val frozen = drawn && !noVideo && dataFlows && shown == lastShown && !_buffering.value
        if (frozen && pictured && _isPlaying.value) stuckChecks++ else if (pictured || shown != lastShown) stuckChecks = 0
        // One that never came has its own allowance: a stream may bring its first whole picture only seconds in.
        // While libVLC still reads the fonts no picture can come, and the decoder is not to blame.
        val late = openingFor() > FIRST_PICTURE_MS && (onExo || SharedLibVlc.fontsReady)
        if (drawn && !noVideo && dataFlows && shown == lastShown && late && !pictured && !pictureComesBack) stuckChecks++
        // Kept for the next launches only once that decoder has shown the picture the other did not.
        if (pictured && !onExo && softwareTried && url in SOFTWARE_URLS && url !in softwareMemory) softwareMemory.remember(url)
        countPictures(shown)
        noteRates(read)
        noteDecoder(snap)
        lastShown = shown; lastRead = read
        val loading = pictured && drawn && _buffering.value
        // The system player went on asking for the playlist, and that alone counted as data: a stream it could not
        // take any further stood under the spinner for good.
        val buffered = if (onExo) (exoBackend?.bufferedMs ?: 0L).toFloat() else bufferedPercent
        // A saved copy paused on a joint is left as it is: opened further on, it would play by itself.
        val follows = playsFromAir(url) || TimeshiftServer.isLocal(url) && exoBackend?.wantsPlay == true
        if (onExo && follows && readsAnew(url, loading, shown, read)) return
        if (bufferingWatch.isStuck(SystemClock.elapsedRealtime(), loading, buffered, shown)) {
            // The next look belongs to the reopened channel, which arms the watchdog itself.
            main.removeCallbacks(watchdog)
            lost("the buffer stands still")
            return
        }
        if (framesLost(snap, url)) {
            LiveDiagnosticsLog.event("libVLC keeps losing pictures on this box — the channel moves to the system player")
            systemMemory.remember(url)
            open(url, samePicture = true)
            return
        }
        // A picture that froze in the middle of watching is given longer than one that never came.
        if (stuckChecks >= if (pictured) STUCK_CHECKS_PLAYING else STUCK_CHECKS) {
            stuckChecks = 0
            if (onExo) {
                systemFailed("picture stuck while data arrives")
            } else if (pictured) {
                // It decoded here a moment ago: a fresh open, as a switch away and back, and nothing remembered.
                LiveDiagnosticsLog.event("picture froze while data arrives — reopening the channel")
                reopen(url, played = true)
            } else if (!softwareTried) {
                LiveDiagnosticsLog.event("picture stuck while data arrives — reopening on the software decoder")
                softwareTried = true
                SOFTWARE_URLS += url
                open(url)
            }
        }
    }

    /** An archive, a saved copy and a finished video keep their place, which a stream read anew would lose. */
    private fun playsFromAir(url: String): Boolean = !hasClock(url) && exoBackend?.finishedLengthMs() == 0L

    /** Data comes and nothing of it can be played ([StandingBuffer]); true when the channel is being opened again. */
    private fun readsAnew(url: String, loading: Boolean, shown: Int, read: Long): Boolean {
        val now = SystemClock.elapsedRealtime()
        val verdict = standing.look(now, loading, exoBackend?.bufferedMs ?: 0L, shown, read)
        // Read anew from its address a saved copy would begin where the rewind did: it is opened past the joint instead.
        if (verdict != StandingBuffer.Verdict.WAIT && TimeshiftServer.isLocal(url)) {
            LiveDiagnosticsLog.event("system player: the saved copy cannot be played on from here, opened a little further")
            if (passJoint?.invoke() == true) return true
            if (verdict == StandingBuffer.Verdict.READ_ANEW) return false
        }
        when (verdict) {
            StandingBuffer.Verdict.WAIT -> return false
            StandingBuffer.Verdict.READ_ANEW -> {
                LiveDiagnosticsLog.event("system player: data comes and nothing plays, the stream is read anew")
                readAnewAt = now
                bufferingWatch.reset()
                exoBackend?.readAnew()
                return false
            }
            StandingBuffer.Verdict.REOPEN -> {
                main.removeCallbacks(watchdog)
                lost("data comes and nothing plays")
                return true
            }
        }
    }

    /**
     * What the info's corner says about the stream. libVLC often leaves a live stream's size and frame rate at
     * zero for good, so the frames a second are measured from decoded pictures (see [noteRates]) and the size is
     * shown only once it is known; the codec and the sound come from the tracks.
     */
    private fun noteFacts(p: MediaPlayer, video: org.videolan.libvlc.interfaces.IMedia.VideoTrack) {
        // getMedia() retains the native Media: it is released here, or every channel's stayed in memory.
        val channels = p.media?.let { m ->
            try {
                (0 until m.trackCount).map { m.getTrack(it) }
                    .firstNotNullOfOrNull { it as? org.videolan.libvlc.interfaces.IMedia.AudioTrack }?.channels
            } finally {
                m.release()
            }
        }?.takeIf { it > 0 }
        val was = _streamFacts.value
        _streamFacts.value = StreamFacts(
            height = video.height.takeIf { it > 0 } ?: was?.height,
            fps = _videoFps.value ?: was?.fps,
            codec = codecName(video.codec),
            channels = channels ?: was?.channels,
            kbps = was?.kbps,
        )
    }

    private val shownFps = ShownFps()

    private fun countPictures(shown: Int) {
        if (_videoFps.value != null) return
        val was = shownFps.known
        // A pause and a spinner are not the channel's pace.
        if (!_isPlaying.value || _buffering.value) return shownFps.add(SystemClock.elapsedRealtime(), lastShown)
        shownFps.add(SystemClock.elapsedRealtime(), shown)
        if (shownFps.known != was && _streamChips.value.isNotEmpty()) _streamChips.value = chips()
    }

    /**
     * The bitrate from the bytes the watchdog already reads each second: nothing more is asked of libVLC. Smoothed,
     * so the figure does not jump with every burst of a segmented stream.
     */
    private fun noteRates(read: Long) {
        val at = SystemClock.elapsedRealtime()
        val facts = _streamFacts.value
        val elapsed = at - lastReadAt
        lastReadAt = at
        if (facts == null || read <= lastRead || elapsed <= 0 || lastRead == 0L) return
        val kbps = ((read - lastRead) * BITS_PER_BYTE / elapsed).toInt()
        val smooth = facts.kbps?.let { (it * (1 - BITRATE_WEIGHT) + kbps * BITRATE_WEIGHT).toInt() } ?: kbps
        // Counted when the stream does not say its frame rate: a round figure, as a TV shows it.
        val fps = _videoFps.value ?: shownFps.known?.toFloat()
        // Live, but at a steady beat: the smoothed figures go on screen every two seconds, so the line keeps moving
        // with the stream without re-writing itself on every look of the watchdog.
        if (facts.fps == null || facts.kbps == null || at - factsShownAt >= FACTS_BEAT_MS) {
            factsShownAt = at
            _streamFacts.value = facts.copy(kbps = smooth, fps = fps ?: facts.fps)
        }
    }

    /** When the next decoder line goes to the diagnostics log, and the counters it is measured from. */
    private var decoderNoteAt = 0L
    private var decoderBase: Snapshot? = null
    private var decoderBaseAt = 0L

    /**
     * A line for the problem report about how the channel decodes: hardware or software, size, frame rate,
     * and pictures decoded and lost since the last line. Stutter shows there as lost pictures or a low rate.
     */
    private fun noteDecoder(snap: Snapshot) {
        val at = SystemClock.elapsedRealtime()
        val base = decoderBase
        if (base == null) { decoderBase = snap; decoderBaseAt = at; return }
        if (!hasPlayed || at < decoderNoteAt) return
        val seconds = (at - decoderBaseAt) / MS_PER_SECOND.toDouble()
        if (seconds <= 0) return
        val facts = _streamFacts.value
        val size = _videoSize.value?.let { "${it.first}x${it.second}" } ?: "size unknown"
        val rate = (snap.decoded - base.decoded) / seconds
        // The system player names its decoder ("c2.amlogic.avc.decoder"); libVLC says only which path it took.
        val how = if (onExo) "system player ${exoBackend?.decoderName ?: "?"}" else if (_softwareDecoding.value) "software" else "hardware"
        LiveDiagnosticsLog.event(
            "decoder: $how ${facts?.codec ?: "?"} $size, " +
                "stream ${facts?.fps?.let { "%.1f".format(java.util.Locale.ROOT, it) } ?: "?"} fps, " +
                "decoded ${"%.1f".format(java.util.Locale.ROOT, rate)}/s, lost ${snap.lost - base.lost} in ${seconds.toInt()}s, " +
                "output ${if (onExo) "exoplayer" else VlcVideoOutput.module(context)}, " +
                "${(if (onExo) exoBackend?.frameFacts() else layoutListener.last) ?: "buffer ?"}, " +
                "surface ${FrameFacts.size(surfaceW, surfaceH)}",
        )
        decoderBase = snap; decoderBaseAt = at
        decoderNoteAt = at + DECODER_NOTE_MS
    }

    /** When the stream facts last changed on screen. */
    private var factsShownAt = 0L

    private val reconnectRun = Runnable { currentUrl?.let { reopen(it, played = shownThisOpen) } }

    /**
     * Opens a stream with a clock of its own again at the moment on screen, and says whether it did. An archive and a
     * saved copy start at the beginning of their address, so a drop two hours into a rewind threw the viewer back
     * two hours. The argument: a picture came since the last open. Null for a Multiview tile, which plays only live.
     */
    var resumeAtMoment: ((played: Boolean) -> Boolean)? = null

    /** Opens the saved copy on screen at the piece after the one it stands in; false when there is none yet. */
    var passJoint: (() -> Boolean)? = null

    private fun hasClock(url: String): Boolean =
        fromStart || TimeshiftServer.isLocal(url)

    /** [open] for the stream that was on screen a moment ago. */
    private fun reopen(url: String, played: Boolean) {
        if (hasPlayed && hasClock(url) && resumeAtMoment?.invoke(played) == true) return
        open(url)
    }

    private fun lost(why: String, fatalAfter: Int = MAX_RECONNECTS) {
        val url = currentUrl ?: return
        if (gaveUp) return
        // Off screen nothing reconnects: a reopen there played sound from an app the viewer had left.
        if (backgrounded) { lostWhileAway = true; return }
        if (!onExo && !hasPlayed && url !in SYSTEM_REFUSED && streamingHttp.trusted.covers(url) && pastCertificate.add(url)) {
            LiveDiagnosticsLog.event("not opened ($why), its server is trusted: the system player tries it")
            open(url)
            return
        }
        silentServer.lost()
        val now = SystemClock.elapsedRealtime()
        if (reconnects == 0) droppedAt = now
        if (reconnectSpent(hasPlayed, reconnects, fatalAfter, now - droppedAt)) {
            gaveUp = true
            LiveDiagnosticsLog.event("gave up after $reconnects reconnects ($why)")
            _state.value = State.ERROR; _isPlaying.value = false; _buffering.value = false
            _error.value = PlaybackFailure.LostConnection
            _errorInfo.value = ErrorInfo(null, null, why)
            // A server that never answered leaves libVLC's input thread holding the player's lock, and every
            // later call on it (the next channel's open included) would queue behind. Start over on a new player.
            // Any other is stopped: a server that woke up later played its sound under the error.
            if (why == OPEN_TIMEOUT_WHY && !onExo) replaceWedgedPlayer() else halt()
            probeWhy(url)
            return
        }
        reconnects++
        // A stream that was playing and dropped: the connection, not the channel. Once per stall.
        if (hasPlayed && _stalledSinceMs.value == null) noteStall()
        LiveDiagnosticsLog.event("reconnect $reconnects, ${(now - droppedAt) / MS_PER_SEC}s after the drop: $why")
        _state.value = State.LOADING; _buffering.value = true
        if (_stalledSinceMs.value == null) _stalledSinceMs.value = SystemClock.elapsedRealtime()
        main.removeCallbacks(reconnectRun)
        main.postDelayed(reconnectRun, RECONNECT_BASE_MS * minOf(reconnects, MAX_RECONNECTS))
        val provider = reconnectUrlProvider ?: return
        Thread {
            val fresh = runCatching { kotlinx.coroutines.runBlocking { provider.freshUrl() } }.getOrNull()
            if (fresh != null && fresh != url) main.post { if (currentUrl == url) currentUrl = fresh }
        }.start()
    }

    /**
     * libVLC says only "error" when it gives up, and the screen said "connection lost" over a channel the provider
     * answers with 404 or 403. One short request to the same address with the same headers says what really
     * happened: the status, or that the server cannot be reached. The answer replaces the bare reason while the
     * error is still that channel's.
     */
    private fun probeWhy(url: String) {
        val agent = streamAgent()
        val referer = headerValue("Referer")
        Thread({
            val raw = runCatching {
                val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                try {
                    c.connectTimeout = PROBE_TIMEOUT_MS; c.readTimeout = PROBE_TIMEOUT_MS
                    c.setRequestProperty("User-Agent", agent)
                    referer?.let { c.setRequestProperty("Referer", it) }
                    "http error ${c.responseCode}"
                } finally { c.disconnect() }
            }.getOrElse { "network timeout" }
            val reason = PlayerErrors.classify(raw)
                ?: if (raw.removePrefix("http error ").toIntOrNull()?.let { it >= HTTP_SERVER_ERROR } == true) {
                    PlayerFailureReason.NETWORK
                } else {
                    null
                }
            LiveDiagnosticsLog.event("probe after give-up: $raw")
            main.post { if (gaveUp && currentUrl == url && reason != null) _errorInfo.value = ErrorInfo(reason, null, raw) }
        }, "vlc-probe").start()
    }

    /**
     * A server that never answered leaves libVLC's input thread holding the player's lock, and every later
     * call on that player (the next channel's open included) would queue behind it. The next open starts on
     * a new player, and the old one is shut down on a thread of its own, where waiting on that lock costs
     * nothing: muted first, then stopped (which waits for the input thread to end), and only then released.
     * Releasing it while the input thread still held the lock aborted the whole process; leaving it alone
     * was worse in another way: a slow server answered later and that channel's sound played on, under the
     * next channel and after leaving the app, one more voice for every such channel.
     */
    /**
     * A stop that never returns holds every channel opened after it behind itself, and each press starts the
     * watchdog over: the spinner then stays for as long as the viewer keeps trying. A step this old is wedged.
     */
    private fun dropWedgedPlayer() {
        val since = ctlBusySince
        if (since == 0L || SystemClock.elapsedRealtime() - since < WEDGED_STEP_MS) return
        LiveDiagnosticsLog.event("control thread stuck, a new player takes the channel")
        replaceWedgedPlayer()
    }

    private fun replaceWedgedPlayer() {
        val oldPlayer = player ?: return
        val oldControl = control
        val oldCtl = ctl
        player = null
        attachPending = false
        control = android.os.HandlerThread("vlc-control").apply { start() }
        ctl = Handler(control.looper)
        ctlBusySince = 0L
        Thread({
            runCatching { oldPlayer.setEventListener(null); oldPlayer.vlcVout.detachViews() }
            runCatching { oldPlayer.volume = 0 }
        }, "vlc-reap").start()
        // Stopped and released on its own old control thread, after whatever it still has queued: a step
        // that ran on a released player there would take the process down.
        oldCtl.post {
            runCatching { oldPlayer.stop() }
            runCatching { oldPlayer.release() }
            LiveDiagnosticsLog.event("wedged player shut down")
            oldControl.quitSafely()
        }
    }

    fun stop() {
        LiveDiagnosticsLog.event("stop() — intentional")
        main.removeCallbacks(watchdog); main.removeCallbacks(reconnectRun); main.removeCallbacks(fieldsRun); main.removeCallbacks(markShown)
        currentUrl = null; reconnects = 0; heldByCall = false
        fieldProbe.cancel()
        warmer.cancel()
        readyChannel.close()
        exoBackend?.stop()
        player?.let { p -> ctl.removeCallbacksAndMessages(null); snapshotBusy = false; ctlPost { p.stop() } }
        _state.value = State.IDLE; _isPlaying.value = false; _buffering.value = false
        _error.value = null; _errorInfo.value = null; _stalledSinceMs.value = null
        _videoRes.value = null; _videoSize.value = null; _videoAspect.value = null; _videoFps.value = null
        _streamChips.value = emptyList(); _audioOnlyMedia.value = false; _streamFacts.value = null
        forgetFinished()
    }

    fun release() {
        settingsScope.cancel()
        stop()
        exoBackend?.release(); exoBackend = null; onExo = false
        // Detached on the control thread too: a stuck stream holds libVLC's lock, and waiting for it here froze the screen.
        player?.let { p -> p.setEventListener(null); ctlPost { runCatching { p.vlcVout.detachViews() }; p.release() } }
        player = null
        ctl.post { control.quitSafely() }
    }

    /**
     * Stops whatever plays the stream and keeps the channel, to be opened again: the connection and the decoder are
     * free. An open still waiting for its turn is dropped, and so are the events of the stopped one.
     */
    private fun halt() {
        heldPositionMs = livePositionMs()
        openGen++
        main.removeCallbacks(watchdog); main.removeCallbacks(reconnectRun); main.removeCallbacks(fieldsRun)
        exoBackend?.stop()
        player?.let { p -> ctlPost { p.stop() } }
        _isPlaying.value = false
    }

    fun abandon(reason: String) {
        LiveDiagnosticsLog.event("abandon: $reason")
        gaveUp = true
        // A reopen already waiting would bring the spinner back over the error, with nothing left to end it.
        halt()
        _state.value = State.ERROR
        // Without these the screen kept its spinner: the error screen is drawn only when an error is named.
        _buffering.value = false; _isPlaying.value = false; _stalledSinceMs.value = null
        _error.value = PlaybackFailure.LostConnection
        _errorInfo.value = ErrorInfo(null, null, reason)
    }

    // ---- what the tune controller asks --------------------------------------------------------------------

    val contentBroken: Boolean get() = false
    val stillReconnecting: Boolean get() = !gaveUp && reconnects > 0

    /**
     * A channel that has not opened yet and that this engine is still working on: a reconnect or a request
     * under the other player name ([SilentServerRetry]) is under way, or data arrives without a picture and the
     * software decoder has not had its chance yet ([SOFTWARE_GRACE_MS] after its open). The tune's watchdog waits for this instead of giving the channel up.
     */
    val stillOpening: Boolean
        get() = when {
            gaveUp || hasPlayed -> false
            reconnects > 0 || silentServer.trying -> true
            !sawLife -> false
            else -> !softwareTried || SystemClock.elapsedRealtime() - openedAt < SOFTWARE_GRACE_MS
        }
    val receivingData: Boolean get() = receivingNow
    val isHlsStream: Boolean get() = currentUrl?.contains(".m3u8", ignoreCase = true) == true
    val providerBackOffsSpent: Int get() = 0
    /** The pre-buffer this channel opens with: the playlist's own, or the global one. */
    val activePrerollSecs: Int get() = prerollOverride ?: prerollSecs
    /**
     * How far the live picture on screen trails the present, in ms: a rewind from live counts back from the frame
     * the viewer saw, not from the clock. ExoPlayer measures it; libVLC joins HLS [VLC_HLS_LIVE_DELAY_MS] before the
     * playlist's end and holds its cache behind that. Null when nothing is playing.
     */
    fun liveLagMs(): Long? {
        if (currentUrl == null) return null
        if (onExo) return exoBackend?.liveOffsetMs()
        val caching = openedCaching.toLong()
        return if (isHlsStream) VLC_HLS_LIVE_DELAY_MS + caching else caching
    }

    /** libVLC's clock as its own events tell it: asked directly, it waits for a lock a stuck stream holds, and the
     *  whole screen waited with it. */
    @Volatile private var vlcPositionMs = 0L

    /** Where the stream was when it was stopped to be opened again later; the player itself has forgotten. */
    private var heldPositionMs: Long? = null

    fun livePositionMs(): Long =
        heldPositionMs ?: (if (onExo) exoBackend?.positionMs ?: 0L else vlcPositionMs).coerceAtLeast(0L)
    fun releaseDecoderForUhd() {}
    /** The channel is watched full screen, not looked at in the pane. */
    @Volatile var fullScreen = false

    /**
     * Critical memory: the preview is the first thing a box short of memory can do without. The channel being
     * watched is not: stopped here, it left a black screen with no word until the next channel.
     */
    fun onMemoryPressure() {
        main.post { dropReady() }
        if (fullScreen) return
        LiveDiagnosticsLog.event("memory pressure: the preview lets go")
        main.post { stop() }
    }
    /** A cap on the stream variant (Multiview tiles ask for 720p); applied on the next open, HLS only. */
    @Volatile private var maxVideoHeight: Int? = null

    fun setMaxVideoHeight(height: Int?) { maxVideoHeight = height }

    // ---- the picture size of an adaptive channel, kept for the channel ------------------------------------

    private val channelQuality by lazy { ChannelQuality.of(context) }
    private var qualityKey: String? = null
    private val _videoQualities = MutableStateFlow<List<Int>>(emptyList())
    override val videoQualities: StateFlow<List<Int>> = _videoQualities.asStateFlow()
    private val _videoQualityPick = MutableStateFlow<Int?>(null)
    override val videoQualityPick: StateFlow<Int?> = _videoQualityPick.asStateFlow()

    override fun selectVideoQuality(height: Int?) {
        _videoQualityPick.value = height
        qualityKey?.let { channelQuality.remember(it, height) }
        exoBackend?.quality = height
    }

    fun setTunnelingAllowed(allowed: Boolean) { tunnelAllowed = allowed }

    /**
     * Off screen. A live channel is let go at once: paused, it kept the provider's only connection and the box's
     * decoder for as long as the viewer was in another app, and came back to a stream long dropped. An archive waits
     * [ARCHIVE_KEEP_MS] first, because opening it again steps back to a whole minute. A saved copy stays paused: it
     * goes on being saved while the viewer is away, which is what it is for.
     */
    fun onAppBackgrounded() {
        backgrounded = true
        _offScreen.value = true
        readyChannel.cancel()
        main.removeCallbacks(watchdog); main.removeCallbacks(reconnectRun)
        val url = currentUrl ?: return
        if (!hasClock(url)) { letGoRun.run(); return }
        // libVLC's pause() is a toggle: asked a second time, or of a paused picture, it would play on in the dark.
        if (onExo) exoBackend?.pause() else player?.let { p -> ctlPost { if (p.isPlaying) p.pause() } }
        main.removeCallbacks(letGoRun)
        if (fromStart) main.postDelayed(letGoRun, ARCHIVE_KEEP_MS)
    }

    /** The box sleeps: as [onAppBackgrounded], but an archive or a saved copy lets its connection go at once too. */
    fun onAppAsleep() {
        onAppBackgrounded()
        main.removeCallbacks(letGoRun)
        letGoRun.run()
    }

    private val letGoRun = Runnable {
        if (!backgrounded || currentUrl == null || gaveUp) return@Runnable
        LiveDiagnosticsLog.event("off screen: the stream is let go")
        lostWhileAway = true
        halt()
    }

    private val _offScreen = MutableStateFlow(false)

    /** The app is not on screen: nothing may start playing, whatever ran out of patience meanwhile. */
    val offScreen: StateFlow<Boolean> = _offScreen.asStateFlow()

    /** Back in front during a call: the channel starts with the next Play, the call's end or the viewer's. */
    private var heldByCall = false

    fun onAppForegrounded(interrupted: Boolean = false) {
        backgrounded = false
        _offScreen.value = false
        main.removeCallbacks(letGoRun)
        heldByCall = interrupted && currentUrl != null
        if (heldByCall) return
        val url = currentUrl ?: return
        // A channel given up on, one still loading, or one let go or dropped while away opens anew: nothing watched
        // it meanwhile. One given up on used to play its sound under the error.
        if (gaveUp || lostWhileAway || _buffering.value) {
            gaveUp = false; reconnects = 0; lostWhileAway = false
            reopen(url, played = false)
            return
        }
        progressAt = SystemClock.elapsedRealtime()
        if (onExo) exoBackend?.resume() else player?.let { p -> ctlPost { p.play() } }
        main.removeCallbacks(watchdog); main.postDelayed(watchdog, watchMs)
    }
    fun discardBackgroundRestore() {}

    fun setMuted(m: Boolean) {
        muted = m
        val vol = if (m) 0 else _volume.value
        if (onExo) exoBackend?.setVolume(vol / PERCENT) else player?.let { p -> ctlPost { p.volume = vol } }
        if (directWanted) routeSound()
    }

    /** The channel playing now follows the switch at once on libVLC. */
    private fun routeSound() {
        if (!onExo) player?.let { p -> ctlPost { soundRoute.apply(p, directWanted && !muted) } }
    }

    fun setLiveBufferSecs(secs: Int?) { liveBufferSecs = secs }

    private fun aspectLabel(ratio: Float): String = when {
        kotlin.math.abs(ratio - 16f / 9f) < 0.05f -> "16:9"
        kotlin.math.abs(ratio - 4f / 3f) < 0.05f -> "4:3"
        else -> "%.2f:1".format(java.util.Locale.ROOT, ratio)
    }

    // ---- PlaybackEngine -----------------------------------------------------------------------------------

    override fun togglePlayPause() {
        // The remote's Play for whatever is in front now: a stream behind it must not start sounding.
        if (backgrounded) return
        if (heldByCall) { onAppForegrounded(); return }
        progressAt = SystemClock.elapsedRealtime()
        if (onExo) { exoBackend?.togglePause(); return }
        val p = player ?: return
        ctlPost { if (p.isPlaying) p.pause() else p.play() }
    }
    override fun setZoomMode(mode: ZoomMode) = zoom.show(mode)
    override fun setZoomModeByUser(mode: ZoomMode) = zoom.choose(mode)
    override fun adjustVolume(delta: Int) {
        _volume.value = (_volume.value + delta).coerceIn(0, 100)
        val vol = _volume.value
        if (muted) return
        if (onExo) exoBackend?.setVolume(vol / PERCENT) else player?.let { p -> ctlPost { p.volume = vol } }
    }
    override fun toggleMute() = setMuted(!muted)
    /** Retry on a channel that never got an address to open: who tunes the channels asks for it again. */
    val tuneAgain = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override fun retry() {
        reconnects = 0; gaveUp = false
        silentServer.begin()
        val url = currentUrl
        if (url != null) { reopen(url, played = false); return }
        _error.value = null; _errorInfo.value = null
        _state.value = State.LOADING; _buffering.value = true
        tuneAgain.tryEmit(Unit)
    }
    override fun selectAudio(id: Int) {
        rememberAudio(audioTracks.firstOrNull { it.mpvId == id })
        audioPickedThisOpen = true
        if (onExo) {
            val pick = audioTracks.firstOrNull { it.mpvId == id }
            // A track the box cannot decode: libVLC plays it, so the channel moves there on that track.
            if (pick != null && !pick.playable) { hearOnVlc(pick); return }
            exoBackend?.selectAudio(id); return
        }
        player?.let { p -> ctlPost { p.audioTrack = id; readTracksNow(p) } }
    }

    private fun hearOnVlc(pick: TrackOption) {
        // libVLC is not here yet: the sound that plays goes on.
        if (!SharedLibVlc.usable(context)) { VlcEngine.want(); return }
        audioOnVlc = audioTracks.indexOf(pick)
        refuseSystem("sound track ${pick.label}")
    }

    /**
     * The sound track a channel was last switched to, by its name ("Track 2 - [English]"): a channel opened
     * again starts on it, as films and series do on the other engine. Applied once per open, when the stream's
     * tracks are known; a pick by the viewer in the meantime wins.
     */
    @Volatile private var audioKey: String? = null
    @Volatile private var rememberedAudio: String? = null
    @Volatile private var audioRecalled = true

    /** What was remembered for this channel is known: until then no language is chosen for the viewer. */
    @Volatile private var audioAnswered = true

    /** Settings: the language to hear, see [audioPreference]. */
    @Volatile private var audioWish = ""

    /** The sound track, by its place in the list, picked on the system player that libVLC is to start on; -1 for none. */
    @Volatile private var audioOnVlc = -1

    /** The viewer switched this channel's sound track since it opened. */
    @Volatile private var audioPickedThisOpen = false

    /** A sound track the viewer chose on this channel, now or on an earlier visit ([rememberAudio]). */
    private fun audioChosen(): Boolean = audioPickedThisOpen || rememberedAudio != null

    private fun recallAudio(key: String?) {
        audioKey = key; rememberedAudio = null; audioRecalled = false; audioAnswered = key == null; audioOnVlc = -1
        subtitleChoice = null; subtitleRecalled = false
        if (key == null) return
        settingsScope.launch {
            val saved = playbackPrefs.tracksFor(key)
            val name = saved?.first
            main.post {
                if (audioKey == key && subtitleChoice == null && saved?.second != null) {
                    subtitleChoice = saved.second
                    player?.let { readTracks() }
                }
                if (audioKey != key) return@post
                audioAnswered = true
                if (rememberedAudio != null) return@post // picked by the viewer meanwhile
                rememberedAudio = name
                if (name != null) lastHeard.put(key, name) else lastHeard.remove(key)
                if (onExo || player != null) readTracks()
            }
        }
    }

    /**
     * The picks met since the start: a channel come back to opens in its language before the database has answered.
     * Only a hint for the opening, the database's answer still decides (another profile has its own).
     */
    private val lastHeard = android.util.LruCache<String, String>(HEARD_CHANNELS)

    /** The language the engine is asked to begin with: the remembered track's, else the viewer's. */
    private fun languageToOpen(): String? {
        val kept = rememberedAudio ?: audioKey?.let(lastHeard::get)
        val language = if (kept != null) TrackMemory.languageOf(kept) else audioPreference(audioWish)
        return language?.ifBlank { null }
    }

    private fun rememberAudio(track: TrackOption?) {
        audioRecalled = true
        val name = track?.let(TrackMemory::choiceOf) ?: return
        rememberedAudio = name // a reconnect of this channel starts on it as well
        val key = audioKey ?: return
        lastHeard.put(key, name)
        settingsScope.launch { playbackPrefs.rememberAudioLang(key, name) }
    }

    /** On the control thread: the track picked on the system player, the same place in libVLC's list, once it is there. */
    private fun applyAudioFromSystem(p: MediaPlayer) {
        val track = audioTracks.getOrNull(audioOnVlc.takeIf { it >= 0 } ?: return) ?: return
        audioOnVlc = -1
        audioPickedThisOpen = true
        if (!track.selected) { p.audioTrack = track.mpvId; readTracksNow(p) }
    }

    /** On the control thread, with the tracks just read: switch to the remembered one if it is there. */
    private fun applyRememberedAudio(p: MediaPlayer) {
        rememberedAudioPick()?.let { p.audioTrack = it.mpvId; readTracksNow(p) }
    }

    /**
     * The remembered sound track, once per open, when it is there and not already playing. With none remembered, the
     * one in the viewer's language.
     */
    private fun rememberedAudioPick(): TrackOption? {
        if (!audioAnswered || audioRecalled || audioTracks.size < 2) return null
        val pick = TrackMemory.audioToSelect(audioTracks, rememberedAudio, audioPreference(audioWish))
        // Not there yet, it may still come: a stream lists its sounds one after another.
        audioRecalled = rememberedAudio?.let { TrackMemory.remembered(audioTracks, it) != null } ?: (pick != null)
        return pick
    }

    /** The subtitles last chosen on this channel: a track's name, "off", or null when nothing was. */
    @Volatile private var subtitleChoice: String? = null
    @Volatile private var subtitleRecalled = false

    override fun selectSubtitle(id: Int) {
        rememberSubtitles(textTracks.firstOrNull { it.mpvId == id }?.label)
        if (!onExo) player?.let { p -> ctlPost { p.spuTrack = id; readTracksNow(p) } }
    }

    override fun disableSubtitles() {
        rememberSubtitles(PlaybackPrefsStore.SUBTITLES_OFF)
        if (!onExo) player?.let { p -> ctlPost { p.spuTrack = -1; readTracksNow(p) } }
    }

    private fun rememberSubtitles(choice: String?) {
        subtitleRecalled = true
        if (choice.isNullOrBlank()) return
        subtitleChoice = choice // a reconnect of this channel starts with it as well
        val key = audioKey ?: return
        settingsScope.launch { playbackPrefs.rememberSubtitleLang(key, choice) }
    }

    /**
     * On the control thread, with the tracks just read. "Off" holds for as long as the channel plays: libVLC turns
     * a stream's default subtitles on by itself at every open, and again when the stream brings a new track.
     */
    private fun applyRememberedSubtitles(p: MediaPlayer) {
        when (val action = TrackMemory.liveSubtitleAction(textTracks, subtitleChoice, subtitleRecalled)) {
            TrackMemory.SubtitleAction.None -> Unit
            TrackMemory.SubtitleAction.Off -> {
                p.spuTrack = -1
                textTracks = textTracks.map { it.copy(selected = false) }
            }
            is TrackMemory.SubtitleAction.Select -> {
                subtitleRecalled = true
                p.spuTrack = action.track.mpvId
                textTracks = textTracks.map { it.copy(selected = it.mpvId == action.track.mpvId) }
            }
        }
    }
    override fun audioTracks(): List<TrackOption> = audioTracks
    override fun textTracks(): List<TrackOption> = textTracks
    override fun enterAudioOnly() { _audioOnly.value = true }
    override fun exitAudioOnly() { _audioOnly.value = false }

    companion object {
        /** Channels whose sound track is kept at hand ([lastHeard]). */
        private const val HEARD_CHANNELS = 100

        /** Kept for the tune controller's watchers: playback this long earns back the reconnect budget. */
        internal const val HEALTHY_MS = 60_000L
        internal const val DEATH_VERDICT_MS = 30_000L
        private const val PICTURE_BACK_MS = 5_000L
        /** The give-up probe's connect and read limits, and where a status starts meaning "the server failed". */
        private const val PROBE_TIMEOUT_MS = 4_000
        /** From the video output opening to the decoder's first frame drawn on the direct output. */
        private const val FIRST_FRAME_DRAW_MS = 150L
        /** "5.1" for six channels: from there on one of them is the subwoofer. */
        internal fun channelsLabel(channels: Int): String = when {
            channels == 1 -> "MONO"
            channels == 2 -> "STEREO"
            channels >= SURROUND_CHANNELS -> "${channels - 1}.1"
            else -> "$channels.0"
        }
        private const val SURROUND_CHANNELS = 6
        private const val WEDGED_STEP_MS = 4_000L
        /** Longer than a slow stop that still ends (measured: 5.3 and 6.3 s), shorter than the open's own timeout. */
        private const val HUNG_STOP_MS = 7_000L

        internal fun openingFor(now: Long, openedAt: Long, startedAt: Long, stopping: Boolean): Long =
            if (stopping) 0L else now - maxOf(openedAt, startedAt)

        /** The control thread has been on one step for [busyForMs] and the channel wanted has not [started] yet. */
        internal fun stopHangs(busyForMs: Long, started: Boolean): Boolean = !started && busyForMs >= HUNG_STOP_MS
        private const val HTTP_SERVER_ERROR = 500
        /** The cache behind the picture when the latency setting says nothing: enough for a slow segment. */
        private const val DEFAULT_CACHE_MS = 1_000
        /** libVLC's own `adaptive-livedelay`: how far before a live playlist's end it starts. */
        private const val VLC_HLS_LIVE_DELAY_MS = 15_000L
        private const val LOW_SPEC_CACHE_MS = 2_000
        private const val LOW_SPEC_STALLED_CACHE_MS = 3_000
        private const val LOW_SPEC_HLS_BUFFER_MS = 10_000
        private const val SKIP_LOOP_FILTER_NON_KEY = 3
        private const val SKIP_LOOP_FILTER_NON_REF = 1
        private const val MS_PER_SEC = 1_000
        private const val MIN_CACHE_MS = 500
        private const val UHD_HEIGHT = 2000
        private const val HEAVY_EXTRA_MS = 3_000
        private const val MAX_CACHE_MS = 30_000
        private const val WATCH_MS = 1_000L
        private const val DECODER_FIRST_NOTE_MS = 15_000L
        private const val DECODER_NOTE_MS = 60_000L
        private const val BITS_PER_BYTE = 8
        private const val BITRATE_WEIGHT = 0.3
        private const val MS_PER_SECOND = 1000.0
        private const val FACTS_BEAT_MS = 2_000L

        /** libVLC's four-letter codec as people know it: "hevc" is H.265, "mpgv" MPEG-2. */
        internal fun codecName(fourcc: String?): String? {
            // libVLC hands over "H264 - MPEG-4 AVC (part 10)" as often as "h264": the short code is the first word.
            val c = fourcc?.substringBefore(" - ")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            return CODEC_NAMES[c] ?: c.uppercase()
        }

        private val CODEC_NAMES = mapOf(
            "h264" to "H.264", "mpeg-2" to "MPEG-2", "avc1" to "H.264", "x264" to "H.264",
            "hevc" to "H.265", "h265" to "H.265", "hev1" to "H.265", "hvc1" to "H.265",
            "mpgv" to "MPEG-2", "mp2v" to "MPEG-2", "mp4v" to "MPEG-4",
            "av01" to "AV1", "vp90" to "VP9", "vp80" to "VP8",
            // The system player's names for the same codecs.
            "video/avc" to "H.264", "video/hevc" to "H.265", "video/mpeg2" to "MPEG-2", "video/mp4v-es" to "MPEG-4",
            "video/av01" to "AV1", "video/x-vnd.on2.vp9" to "VP9", "video/x-vnd.on2.vp8" to "VP8",
        )
        private const val LOW_SPEC_WATCH_MS = 2_000L
        private const val LOW_SPEC_MAX_HEIGHT = 1080
        private const val SOFTWARE_WEAK_MAX_HEIGHT = 720
        /** The longest the main thread waits for libVLC to let go of a surface. */
        private const val DETACH_WAIT_MS = 400L
        /** No byte received this long after opening: the server is not answering. */
        private const val OPEN_TIMEOUT_MS = 10_000L
        private const val OPEN_TIMEOUT_WHY = "open timeout"
        private const val STUCK_CHECKS = 2
        /** A channel held ready has this much more than the player's buffer, and never more than the second. */
        private const val READY_SPARE_MS = 400L
        private const val READY_MOST_MS = 4_000L
        private const val STUCK_CHECKS_PLAYING = 6
        private const val RETURN_EXTRA_MS = 2_000
        private const val SOFTWARE_GRACE_MS = 12_000L
        private const val FIRST_PICTURE_MS = 6_000L
        private const val AUDIO_ONLY_AFTER_MS = 5_000L
        private const val MAX_RECONNECTS = 6
        private const val PERCENT = 100f
        /** Longer than any programme on air runs: libVLC's live join then lands on the playlist's first segment. */
        private const val ARCHIVE_LIVE_DELAY_MS = 24 * 3600 * 1000

        /** The first seconds of a channel, when libVLC drops late pictures by design, are not counted as loss. */
        private const val LOSS_SETTLE_MS = 4_000L

        /**
         * How long a channel that was playing is tried again before it is called lost. A provider's channel can
         * answer 404 for about a minute and come back by itself (measured: 53 to 65 s); six tries gave up at 25 s.
         */
        internal const val DROP_PATIENCE_MS = 150_000L

        /** A channel that never played has [fatalAfter] tries; one that dropped has [DROP_PATIENCE_MS] of them. */
        internal fun reconnectSpent(played: Boolean, tries: Int, fatalAfter: Int, droppedForMs: Long): Boolean =
            if (played && fatalAfter == MAX_RECONNECTS) droppedForMs >= DROP_PATIENCE_MS else tries >= fatalAfter
        private const val RECONNECT_BASE_MS = 1_000L
        private const val STALL_QUIET_MS = 20_000L
        private const val SEEK_REST_MS = 250L

        /** How long a paused archive keeps its connection with the app off screen: a look at another app, not an evening. */
        private const val ARCHIVE_KEEP_MS = 60_000L
        private const val FIELDS_AFTER_MS = 4_000L
        private const val FIELDS_AFTER_PERSONAL_MS = 20_000L
        /** Channels that needed the software decoder this session: they open on it straight away. */
        private val SOFTWARE_URLS = java.util.Collections.synchronizedSet(HashSet<String>())

        /** Channels the system player could not show this session: they stay on libVLC whatever the choice. */
        private val SYSTEM_REFUSED = java.util.Collections.synchronizedSet(HashSet<String>())
    }
}
