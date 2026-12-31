package tv.own.owntv.player

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import java.util.concurrent.atomic.AtomicLong

/** The stream marks this sound as a commentary or a description for the blind. */
internal fun isCommentary(f: androidx.media3.common.Format): Boolean =
    f.roleFlags and (C.ROLE_FLAG_COMMENTARY or C.ROLE_FLAG_DESCRIBES_VIDEO) != 0

/**
 * The system player for live channels: ExoPlayer on the box's own MediaCodec decoders, the path most Android TV
 * players take. [LivePreviewEngine] plays live on libVLC and hands a channel to this one only where libVLC drops
 * frames on the box's decoder (a slideshow on some Amlogic boxes, Tanix W2, while the same stream is smooth
 * elsewhere), or where the viewer chose the system player. Everything here runs on the main thread, as ExoPlayer
 * expects; nothing in it blocks on the network.
 *
 * The engine keeps its own rules (reconnects, the watchdog, the stream facts): this class only plays a URL and says
 * what happened through [Listener].
 */
@OptIn(UnstableApi::class)
internal class LiveExoBackend(
    private val context: Context,
    private val streamingHttp: tv.own.owntv.core.network.StreamingHttpClient,
    private val listener: Listener,
) {
    interface Listener {
        fun onExoBuffering(buffering: Boolean)
        fun onExoPlaying(playing: Boolean)
        fun onExoFirstFrame()
        fun onExoTracks()

        /** [network]: the server or the connection failed, which libVLC would meet as well; otherwise the stream or the decoder. */
        fun onExoError(why: String, network: Boolean)
        fun onExoEnded()

        /** The player moved to another place by itself: a server that cannot send from the middle began again. */
        fun onExoMoved(fromMs: Long, toMs: Long)
    }

    /** What the watchdog reads each second, as libVLC's counters are read on the other path. */
    class Counters(val rendered: Int, val dropped: Int, val bytes: Long, val videoTracks: Int, val audioTracks: Int)

    private val calls = OpenCalls(streamingHttp.client)
    private var player: ExoPlayer? = null
    private var builtFor: List<Any>? = null
    private var surface: Surface? = null
    private var url: String? = null
    private var userAgent: String = ""
    private var headers: Map<String, String> = emptyMap()
    private var mime: String? = null
    private var bufferMs = DEFAULT_BUFFER_MS
    private var lowSpec = false

    /** Dolby and DTS go undecoded where the output takes them ([DirectAudio]); set before [open]. */
    var direct = false

    /** The stream was opened as HLS after the progressive readers did not recognise it. */
    private var triedHls = false

    /** What this open has received. A new one for every open: the last bytes of the channel being left still arrive. */
    @Volatile private var bytes = AtomicLong(0L)
    val receivedBytes: Long get() = bytes.get()

    /** How much is ready to play ahead of the picture. Unlike [receivedBytes], a playlist asked for again adds nothing. */
    val bufferedMs: Long get() = player?.totalBufferedDuration ?: 0L

    /** The video decoder ExoPlayer picked, for the problem report ("c2.amlogic.avc.decoder"). */
    var decoderName: String? = null
        private set

    /** The picture height the viewer chose for this channel; null leaves it to the player. A height not offered is only a limit. */
    var quality: Int? = null
        set(value) { field = value; applyQuality() }

    private fun applyQuality() {
        val p = player ?: return
        val pick = quality
        val now = p.trackSelectionParameters
        val next = now.buildUpon()
            .apply {
                if (pick == null) clearVideoSizeConstraints() else setMaxVideoSize(Int.MAX_VALUE, pick)
                clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                pick?.let { VideoQuality.overrideFor(p.currentTracks, it) }?.let { addOverride(it) }
            }
            .build()
        // Every choice of tracks comes back here through [Player.Listener.onTracksChanged]: the same one is not made twice.
        if (next != now) p.trackSelectionParameters = next
    }

    fun videoHeights(): List<Int> = player?.let { VideoQuality.heightsOf(it.currentTracks) }.orEmpty()

    val active: Boolean get() = player != null && url != null

    /** The decoder's output format of the last picture drawn: its buffer and crop, for the problem report. */
    @Volatile private var outputFormat: MediaFormat? = null

    /** Null until a picture is drawn. */
    fun frameFacts(): String? = outputFormat?.let { f ->
        FrameFacts.ofDecoder { key -> if (f.containsKey(key)) runCatching { f.getInteger(key) }.getOrNull() else null }
    }

    private val frames = VideoFrameMetadataListener { _, _, _, format -> if (format !== outputFormat) outputFormat = format }

    private fun transferInto(count: AtomicLong) = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            count.addAndGet(bytesTransferred.toLong())
        }
    }

    private val events = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_BUFFERING -> listener.onExoBuffering(true)
                Player.STATE_READY -> listener.onExoBuffering(false)
                Player.STATE_ENDED -> listener.onExoEnded()
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) = listener.onExoPlaying(isPlaying)
        override fun onRenderedFirstFrame() = listener.onExoFirstFrame()
        override fun onTracksChanged(tracks: Tracks) {
            applyQuality()
            listener.onExoTracks()
        }
        override fun onVideoSizeChanged(videoSize: VideoSize) = listener.onExoTracks()

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_INTERNAL) listener.onExoMoved(oldPosition.positionMs, newPosition.positionMs)
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = player ?: return
            val behind = error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
            when {
                // An archive paused past its window: its edge is another moment, so it is opened again at its own.
                behind && archive -> listener.onExoError("behind the archive's window", network = true)
                // A live window that moved on while the box caught up: back to the live edge, not an error.
                behind -> {
                    LiveDiagnosticsLog.event("system player: behind the live window, back to the edge")
                    p.seekToDefaultPosition(); p.prepare()
                }
                // An address without ".m3u8" that turns out to be a playlist: libVLC reads its content, ExoPlayer
                // goes by the address and tried the plain stream readers first. Once more as HLS.
                !triedHls && hasCause<UnrecognizedInputFormatException>(error) -> {
                    triedHls = true
                    LiveDiagnosticsLog.event("system player: not a plain stream, opening as HLS")
                    prepare(p, MimeTypes.APPLICATION_M3U8)
                }
                else -> listener.onExoError(
                    "${error.errorCodeName}${error.cause?.let { " (${it.javaClass.simpleName})" }.orEmpty()}",
                    network = error.errorCode in IO_ERRORS,
                )
            }
        }
    }

    private val analytics = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            this@LiveExoBackend.decoderName = decoderName
        }
    }

    /**
     * Plays [url] on [surface]. The player is kept across channels and rebuilt only when what it was built with
     * changes: the request's agent and headers, and the decoder order.
     */
    /** Where the next prepare starts, not at the live edge: 0 for an archive, the last place for a finished video. */
    private var startAtMs: Long? = null
    private var archive = false
    private var fromAir = false

    fun open(
        url: String,
        userAgent: String,
        headers: Map<String, String>,
        mimeHint: String?,
        surface: Surface?,
        volume: Float,
        bufferMs: Int,
        softwareFirst: Boolean,
        lowSpec: Boolean,
        startAtMs: Long? = null,
        tunneled: Boolean = false,
        /** The language to start in, so the sound does not change a moment later; null for the stream's own. */
        hear: String? = null,
        /** Straight from the air, not something kept: a jump of its clock is smoothed out ([SteadyClock]). */
        fromAir: Boolean = false,
    ) {
        main.removeCallbacks(anew)
        this.url = url
        this.startAtMs = startAtMs
        archive = startAtMs == 0L
        this.fromAir = fromAir
        this.mime = mimeHint
        triedHls = mimeHint == MimeTypes.APPLICATION_M3U8
        decoderName = null
        outputFormat = null
        bytes = AtomicLong(0L)
        warm(userAgent, headers, bufferMs, softwareFirst, lowSpec, tunneled)
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO).setPreferredAudioLanguage(hear).build()
        this.surface = surface
        if (surface != null) p.setVideoSurface(surface) else p.clearVideoSurface()
        decodePicture(!soundAlone)
        setVolume(volume)
        applyQuality()
        prepare(p, mimeHint)
    }

    /**
     * Builds the player [open] will need, unless the one kept already fits. It opens no connection and takes no
     * surface, so it may run while libVLC still holds both.
     */
    fun warm(
        userAgent: String,
        headers: Map<String, String>,
        bufferMs: Int,
        softwareFirst: Boolean,
        lowSpec: Boolean,
        tunneled: Boolean = false,
    ) {
        this.userAgent = userAgent
        this.headers = headers
        this.bufferMs = bufferMs
        this.lowSpec = lowSpec
        // The buffer is set when the player is built: one kept for another depth would start the channel with it.
        val identity = listOf(userAgent, headers, softwareFirst, bufferMs, lowSpec, tunneled, direct)
        if (builtFor != identity) { player?.release(); player = null }
        if (player == null) { player = build(softwareFirst, tunneled); builtFor = identity }
    }

    private fun prepare(p: ExoPlayer, mimeHint: String?) {
        val u = url ?: return
        // An archive of a programme still on air is a playlist that keeps growing, with no end mark: taken for
        // live it started at its end, minutes after the moment asked for. It starts at its first second, once.
        val at = startAtMs
        if (at != null) p.setMediaSource(mediaSource(u, mimeHint), at) else p.setMediaSource(mediaSource(u, mimeHint))
        startAtMs = null
        p.prepare()
        p.playWhenReady = true
    }

    /**
     * The stream once more from where it is now, in the same player; its last picture stays up. The connection is
     * closed first and the new one waits [READ_ANEW_AFTER_MS]: many providers allow one, and refuse the second.
     */
    fun readAnew() {
        val p = player ?: return
        p.stop()
        calls.cancel()
        main.removeCallbacks(anew)
        main.postDelayed(anew, READ_ANEW_AFTER_MS)
    }

    private val main = Handler(Looper.getMainLooper())
    private val anew = Runnable {
        player?.let { p ->
            val plays = p.playWhenReady
            prepare(p, if (triedHls) MimeTypes.APPLICATION_M3U8 else mime)
            p.playWhenReady = plays
        }
    }

    private fun mediaSource(url: String, mimeHint: String?): MediaSource {
        val item = MediaItem.Builder().setUri(url).apply { mimeHint?.let { setMimeType(it) } }.build()
        val data = OkHttpDataSource.Factory(calls.client)
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(headers)
            .setTransferListener(transferInto(bytes))
        return when (Util.inferContentTypeForUriAndMimeType(Uri.parse(url), mimeHint)) {
            C.CONTENT_TYPE_HLS -> HlsMediaSource.Factory(data)
                .setExtractorFactory(DefaultHlsExtractorFactory(TS_FLAGS, true))
                .setAllowChunklessPreparation(true)
                .createMediaSource(item)
            C.CONTENT_TYPE_DASH -> DefaultMediaSourceFactory(data).createMediaSource(item)
            else -> ProgressiveMediaSource.Factory(data, readers()).createMediaSource(item)
        }
    }

    private fun readers(): ExtractorsFactory {
        val plain = DefaultExtractorsFactory().setTsExtractorFlags(TS_FLAGS)
        if (!fromAir) return plain
        return SteadyReaders(plain) { LiveDiagnosticsLog.event("system player: the stream's clock jumped by $it ms, played on") }
    }

    private fun build(softwareFirst: Boolean, tunneled: Boolean): ExoPlayer {
        // A live buffer like libVLC's network cache: playback starts once [bufferMs] is in, as the other path does,
        // and the read-ahead stays short, so a zap never waits behind a long buffer and memory stays small.
        val start = bufferMs.coerceIn(MIN_START_MS, MAX_START_MS)
        val min = maxOf(start * 2, MIN_BUFFER_MS)
        val max = maxOf(min, if (lowSpec) LOW_SPEC_MAX_BUFFER_MS else MAX_BUFFER_MS)
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(min, max, start, minOf(start * 2, min))
            .setTargetBufferBytes(if (lowSpec) LOW_SPEC_TARGET_BYTES else TARGET_BYTES)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        return ExoPlayer.Builder(context)
            // The renderers every player here shares (the decode-path workarounds live there). Stereo PCM and no
            // passthrough, as libVLC plays live: a soundbar that takes Dolby on one channel and not the next would
            // otherwise fall silent on a zap. The viewer can ask for it all the same ([direct]).
            .setRenderersFactory(
                ownTVRenderers(
                    context, forceStereo = !direct, softwareFirst = softwareFirst, passthrough = direct, noPlaceholder = true,
                ),
            )
            .setLoadControl(load)
            // Picture and sound go through the TV's hardware together; where a renderer cannot, it plays as usual.
            .setTrackSelector(DefaultTrackSelector(context).apply { setParameters(buildUponParameters().setTunnelingEnabled(tunneled)) })
            .setAudioAttributes(OWNTV_MEDIA_AUDIO, false)
            .build()
            .apply {
                // Live subtitles stay with libVLC; here no text decoder is started for a track nobody sees.
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
                setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
                addListener(events)
                addAnalyticsListener(analytics)
                setVideoFrameMetadataListener(frames)
            }
    }

    fun setSurface(s: Surface?) {
        surface = s
        val p = player ?: return
        // ExoPlayer waits here until the decoder has let go of the old surface: after it returns the surface is free.
        if (s != null) p.setVideoSurface(s) else p.clearVideoSurface()
        if (s != null && !soundAlone) decodePicture(true)
    }

    /** The app is off screen and only its sound goes on: no picture is decoded until there is a surface for it again. */
    var soundAlone = false
        set(on) {
            field = on
            if (on || surface != null) decodePicture(!on)
        }

    private fun decodePicture(on: Boolean) {
        val p = player ?: return
        if (on != (C.TRACK_TYPE_VIDEO in p.trackSelectionParameters.disabledTrackTypes)) return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).build()
    }

    /** Lets go of [s] if it is the one being drawn on; ExoPlayer has released it when this returns. */
    fun clearSurface(s: Surface) {
        if (surface !== s) return
        surface = null
        player?.clearVideoSurface(s)
    }

    fun setVolume(v: Float) {
        val p = player ?: return
        p.volume = v
        // Undecoded sound has no volume to turn down: muted, its track is left out instead.
        val off = direct && v == 0f
        if (off == (C.TRACK_TYPE_AUDIO in p.trackSelectionParameters.disabledTrackTypes)) return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, off).build()
    }

    /** How far the live picture trails the stream's own clock, as ExoPlayer measures it; null when it cannot say. */
    fun liveOffsetMs(): Long? = player?.currentLiveOffset?.takeIf { it != C.TIME_UNSET && it >= 0 }
    val wantsPlay: Boolean get() = player?.playWhenReady == true
    fun pause() { player?.playWhenReady = false }
    fun resume() { if (url != null) player?.playWhenReady = true }
    fun togglePause() { player?.let { it.playWhenReady = !it.playWhenReady } }
    fun seekTo(ms: Long) { player?.seekTo(ms) }

    /** The length of a stream that has its end (a finished playlist, a file); 0 for a live one. */
    fun finishedLengthMs(): Long {
        val p = player ?: return 0L
        val whole = !p.isCurrentMediaItemLive && !p.isCurrentMediaItemDynamic && p.isCurrentMediaItemSeekable
        return if (whole) p.duration.takeIf { it != C.TIME_UNSET } ?: 0L else 0L
    }

    /**
     * From where the stream was opened. A provider's archive may come as a playlist whose start moves on: there
     * ExoPlayer counts from the moving start, so what has already gone out of the window is added.
     */
    val positionMs: Long get() {
        val p = player ?: return 0L
        val timeline = p.currentTimeline
        val gone = if (timeline.isEmpty) 0L else timeline.getWindow(p.currentMediaItemIndex, Timeline.Window()).positionInFirstPeriodMs
        return (p.currentPosition + gone.coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    fun stop() {
        main.removeCallbacks(anew)
        url = null
        player?.run { stop(); clearMediaItems() }
        calls.cancel()
    }

    /** Gives up the player, its decoders and its connections; the surface is free when this returns. */
    fun release() {
        main.removeCallbacks(anew)
        url = null
        player?.run { removeListener(events); removeAnalyticsListener(analytics); release() }
        calls.cancel()
        player = null
        builtFor = null
        surface = null
    }

    fun counters(): Counters? {
        val p = player ?: return null
        val c = p.videoDecoderCounters?.also { it.ensureUpdated() }
        val groups = p.currentTracks.groups
        return Counters(
            rendered = c?.renderedOutputBufferCount ?: 0,
            dropped = c?.droppedBufferCount ?: 0,
            bytes = bytes.get(),
            videoTracks = groups.count { it.type == C.TRACK_TYPE_VIDEO },
            audioTracks = groups.count { it.type == C.TRACK_TYPE_AUDIO },
        )
    }

    val videoFormat: Format? get() = player?.videoFormat
    val audioFormat: Format? get() = player?.audioFormat

    /** The sound tracks as the player panel lists them; the id is the track's place in this list. */
    fun audioTracks(): List<TrackOption> {
        val refs = audioRefs()
        val formats = refs.map { (group, track) -> group.getTrackFormat(track) }
        val names = SoundTrackText.distinct(
            formats.map { f -> f.label ?: f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage.ifEmpty { it } } },
        )
        return refs.mapIndexed { i, (group, track) ->
            val f = formats[i]
            TrackOption(
                names[i], i, group.isTrackSelected(track), lang = f.language, typeIndex = i,
                playable = group.isTrackSupported(track),
                detail = SoundTrackText.detail(f.sampleMimeType, f.channelCount),
                commentary = isCommentary(f),
            )
        }
    }

    fun selectAudio(id: Int) {
        val p = player ?: return
        val (group, track) = audioRefs().getOrNull(id) ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track))
            .build()
    }

    /** Every sound track of the stream, those the box cannot decode too: the viewer sees all the channel has. */
    private fun audioRefs(): List<Pair<Tracks.Group, Int>> =
        player?.currentTracks?.groups.orEmpty()
            .filter { it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { g -> (0 until g.length).map { g to it } }

    private inline fun <reified T : Throwable> hasCause(error: Throwable): Boolean =
        generateSequence(error as Throwable?) { it.cause }.take(MAX_CAUSES).any { it is T }

    private companion object {
        /**
         * Live TS as libVLC takes it: a stream may start on a key picture that is not an IDR, as many broadcast
         * encoders send them. Not FLAG_DETECT_ACCESS_UNITS: on HLS channels it froze the picture after a few frames
         * while the sound played on (measured on megogo channels; without it the same channels played smoothly).
         */
        const val TS_FLAGS = DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
        val IO_ERRORS = 2000..2999
        /** After this the server has the old connection counted out; a channel opened again waits as long. */
        const val READ_ANEW_AFTER_MS = 1_000L
        const val DEFAULT_BUFFER_MS = 1_000
        const val MIN_START_MS = 500
        const val MAX_START_MS = 10_000
        const val MIN_BUFFER_MS = 4_000
        const val MAX_BUFFER_MS = 15_000
        const val LOW_SPEC_MAX_BUFFER_MS = 8_000
        const val TARGET_BYTES = 24 * 1024 * 1024
        const val LOW_SPEC_TARGET_BYTES = 12 * 1024 * 1024
        const val MAX_CAUSES = 8
    }
}
