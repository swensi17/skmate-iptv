@file:Suppress("TooManyFunctions", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.live.ListPrefs
import tv.own.owntv.features.mobile.live.TagPrefs
import tv.own.owntv.features.mobile.player.DockPrefs
import tv.own.owntv.features.mobile.player.GesturePrefs
import tv.own.owntv.features.mobile.player.PlayFace
import tv.own.owntv.features.mobile.player.ScreenPrefs
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.recordings.RecordingsViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.player.MpvPlaybackEngine
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.PlaybackSession
import tv.own.owntv.player.SleepTimer

/** The models that start playback, all of them the same ones the TV interface uses. */
internal class MobileModels(
    val shell: ShellViewModel,
    val live: LiveViewModel,
    val movies: MovieViewModel,
    val series: SeriesViewModel,
    val recordings: RecordingsViewModel,
)

/**
 * What plays and where it is shown: over the whole app ([PlayerMode.FULLSCREEN]) or as the strip above
 * the bottom bar ([PlayerMode.MINI]). Starting and stopping go through the models, as on a TV; the mode
 * lives in [ShellViewModel], so a rotated or recreated screen keeps the picture.
 */
@Stable
internal class MobilePlayback(
    val models: MobileModels,
    val player: OwnTVPlayer,
    private val subtitles: SubtitleController,
    private val scope: CoroutineScope,
) {
    val mpv: PlaybackEngine = MpvPlaybackEngine(player)

    var mode by models.shell.playerMode
        private set

    /** The section the picture belongs to: a channel, a film, an episode or a recording. */
    var source by models.shell.zapSource
        private set

    /** The phone's full screen button was pressed: the picture alone, whichever way the phone is held. */
    var expanded by mutableStateOf(false)

    /** What the play button shows, see [PlayFaceEffect]; [held] when the viewer paused it here. */
    var face by mutableStateOf(PlayFace.WAIT)
    var held by mutableStateOf(false)

    /** The play button and the touches that stand for it. What failed is tried again. */
    fun togglePause(engine: PlaybackEngine) {
        if (engine.error.value != null) {
            engine.retry()
            return
        }
        held = engine.isPlaying.value
        engine.togglePlayPause()
    }

    /** The window keeps a place for a channel beside its list, and that list is the one in sight. Told by the shell. */
    var docks = false
    var dockInSight = false

    /** Grows whenever the player is opened: what was on its way out by then stays. */
    var opened = 0
        private set

    /** The whole screen, from the place beside the list. */
    fun whole() {
        if (mode == PlayerMode.NONE) return
        opened++
        expanded = true
        mode = PlayerMode.FULLSCREEN
    }

    /** The channel whose guide is open over everything, or null. */
    var guideOf by mutableStateOf<ChannelEntity?>(null)
        private set

    /** The strip while it is there: the picture in it follows its motion. */
    var stripMotion by mutableStateOf<StripMotion?>(null)

    fun programmeOf(channel: ChannelEntity) {
        guideOf = channel
    }

    fun closeProgramme() {
        guideOf = null
    }

    val live: Boolean get() = source == MainSection.LIVE_TV
    val shown: Boolean get() = mode != PlayerMode.NONE

    private fun open(from: MainSection) {
        opened++
        guideOf = null
        if (from != MainSection.LIVE_TV) models.live.clearLiveOnExo()
        if (from != MainSection.MOVIES && from != MainSection.SERIES && from != MainSection.RECORDINGS) subtitles.clear()
        showPicture()
        if (mode == PlayerMode.NONE) face = PlayFace.WAIT
        source = from
        // Opened from a search or a link: there is no list here for it to stand beside.
        if (from == MainSection.LIVE_TV && docks && !dockInSight) expanded = true
        mode = PlayerMode.FULLSCREEN
    }

    private fun showPicture() {
        player.exitAudioOnly()
        runCatching { models.live.previewEngine.exitAudioOnly() }
    }

    /** From a list of channels: the list is what "next channel" steps through. */
    fun channel(channel: ChannelEntity, list: List<ChannelEntity>) {
        saveProgress()
        models.live.openFromList(channel, list)
        if (models.live.opensHere(channel)) open(MainSection.LIVE_TV)
    }

    /** Another channel while one plays: what the player shows around the picture stays as it is. */
    fun switchTo(channel: ChannelEntity) {
        models.live.playPicked(channel)
        if (models.live.opensHere(channel)) open(MainSection.LIVE_TV)
    }

    fun channelById(id: Long) {
        scope.launch {
            saveProgress()
            if (models.live.ensurePlayingByIdAsync(id)) open(MainSection.LIVE_TV)
        }
    }

    fun archive(channel: ChannelEntity, programme: EpgProgrammeEntity) {
        saveProgress()
        models.live.playCatchupProgramme(channel, programme)
        open(MainSection.LIVE_TV)
    }

    fun movie(movie: MovieEntity, positionMs: Long) {
        saveProgress()
        if (models.movies.externalPlayerOn.value) {
            models.movies.playExternal(movie)
            return
        }
        models.movies.play(movie, positionMs)
        open(MainSection.MOVIES)
    }

    fun episode(episode: EpisodeEntity, positionMs: Long) {
        saveProgress()
        if (models.series.externalPlayerOn.value) {
            models.series.playEpisodeExternal(episode)
            return
        }
        models.series.playEpisode(episode, positionMs)
        open(MainSection.SERIES)
    }

    fun recording(recording: RecordingEntity) {
        saveProgress()
        models.recordings.play(recording)
        if (!models.recordings.externalPlayerOn.value) open(MainSection.RECORDINGS)
    }

    /** Something else already started the picture (a link from outside): only show it. */
    fun started(from: MainSection) = open(from)

    fun minimise() {
        expanded = false
        if (mode == PlayerMode.FULLSCREEN) mode = PlayerMode.MINI
    }

    fun restore() {
        opened++
        if (docks && live) whole() else if (mode == PlayerMode.MINI) mode = PlayerMode.FULLSCREEN
    }

    /** The place in a film is written before the stream goes: after it nobody knows whose it was. */
    private fun saveProgress() {
        models.movies.saveProgressNow()
        models.series.saveEpisodeProgressNow()
    }

    fun close() {
        if (mode == PlayerMode.NONE) return
        saveProgress()
        showPicture()
        val wasLive = live
        mode = PlayerMode.NONE
        expanded = false
        if (wasLive) models.live.leftFullscreen()
        models.live.onFullscreenExited()
        player.stop()
        subtitles.clear()
        models.live.stopPreview()
        models.live.clearLiveOnExo()
    }
}

@Composable
internal fun rememberMobilePlayback(shell: ShellViewModel): MobilePlayback {
    val models = MobileModels(shell, koinViewModel(), koinViewModel(), koinViewModel(), koinViewModel())
    val player = koinInject<OwnTVPlayer>()
    val subtitles = koinInject<SubtitleController>()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val settings = koinInject<SettingsRepository>()
    LaunchedEffect(settings) {
        settings.activeProfileId.distinctUntilChanged().collect { profile ->
            GesturePrefs.use(context, profile)
            ScreenPrefs.use(context, profile)
        }
    }
    DockPrefs.init(context)
    TagPrefs.init(context)
    BarPrefs.init(context)
    ListPrefs.init(context)
    return remember(player) { MobilePlayback(models, player, subtitles, scope) }
}

/** Where the picture stands: nowhere, in the strip, beside the list of channels, or open over the app. */
internal enum class Stand { NONE, STRIP, DOCK, OPEN }

/** One and the same playback stands where the window has room for it, so a turn or a fold only moves the picture. */
internal fun standOf(mode: PlayerMode, live: Boolean, expanded: Boolean, docks: Boolean, inSight: Boolean): Stand = when {
    mode == PlayerMode.NONE -> Stand.NONE
    docks && live && !(expanded && mode == PlayerMode.FULLSCREEN) -> if (inSight) Stand.DOCK else Stand.STRIP
    mode == PlayerMode.MINI -> Stand.STRIP
    else -> Stand.OPEN
}

/** The engine that plays now: a channel usually runs on ExoPlayer, everything else on mpv. */
@Composable
internal fun MobilePlayback.engine(): PlaybackEngine {
    val onExo by models.live.liveOnExo.collectAsStateWithLifecycle()
    return if (onExo) models.live.previewEngine else mpv
}

/** Hands the playing engine to the system (calls, headphones, media keys) and the sleep timer its "stop". */
@Suppress("FunctionNaming")
@Composable
internal fun MobileSessionEffects(playback: MobilePlayback) {
    val session = koinInject<PlaybackSession>()
    val sleep = koinInject<SleepTimer>()
    val engine = playback.engine()
    val shown = playback.shown
    LaunchedEffect(engine, shown) { session.attach(if (shown) engine else null) }
    DisposableEffect(session, sleep) {
        session.livePrevious = { playback.models.live.previousChannel() }
        sleep.stopPlayback = { playback.close() }
        onDispose {
            session.livePrevious = null
            sleep.stopPlayback = null
        }
    }
}
