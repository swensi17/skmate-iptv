@file:Suppress("FunctionNaming")

package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.koin.compose.koinInject
import tv.own.owntv.core.player.PlayerControl
import tv.own.owntv.core.settings.INFO_TEXT_MIN
import tv.own.owntv.core.settings.InfoClockPlace
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.ReelSides
import tv.own.owntv.ui.components.TrailerReel

/**
 * A clip of YouTube, Rutube or Vimeo as an engine of the film player: the site's own player stands under the film
 * player's controls, and [reel] speaks for it. What a site does not let the app choose is in [absent].
 */
@Suppress("TooManyFunctions")
internal class SiteEngine(
    private val reel: TrailerReel,
    meta: MediaMeta,
    override val seekStepMs: StateFlow<Long>,
) : PlaybackEngine {
    override val isPlaying = MutableStateFlow(false)
    override val buffering = MutableStateFlow(false)
    override val error = MutableStateFlow<PlaybackFailure?>(null)
    override val videoRes = MutableStateFlow<String?>(null)
    override val volume = MutableStateFlow(reel.volume)
    override val zoomMode = MutableStateFlow(ZoomMode.FIT)
    override val audioCount = MutableStateFlow(0)
    override val subCount = MutableStateFlow(0)
    override val currentMeta = MutableStateFlow(meta)
    override val isLiveContent = false
    override val position = MutableStateFlow(0L)
    override val duration = MutableStateFlow(0L)
    override val speed = MutableStateFlow(1.0)

    /** The film player's tools a site has nothing for. */
    val absent: Set<PlayerControl> = buildSet {
        add(PlayerControl.SUBTITLES)
        add(PlayerControl.AUDIO)
        add(PlayerControl.INFO)
        if (!reel.hasSpeed) add(PlayerControl.SPEED)
    }

    override val nav = MutableStateFlow(NavState(hasPrev = false, hasNext = false))

    /** One of a list of clips: its keys go to the clips beside it, not ten seconds back and forward. */
    val isInList = MutableStateFlow(false)
    private var sides: ReelSides? = null

    fun put(beside: ReelSides?) {
        sides = beside
        isInList.value = beside != null
        nav.value = NavState(beside?.prev != null, beside?.next != null)
    }

    override fun previous() {
        sides?.prev?.play?.invoke()
    }

    override fun next() {
        sides?.next?.play?.invoke()
    }

    /** Tells what the site's player says for as long as it is on screen. */
    suspend fun follow() = snapshotFlow { shot() }.collect {
        isPlaying.value = it.isPlaying
        position.value = it.at
        duration.value = it.length
        volume.value = it.volume
        speed.value = it.speed
    }

    private fun shot() = Shot(
        reel.started && reel.playing, (reel.second * MS).toLong(), (reel.length * MS).toLong(), reel.volume, reel.speed,
    )

    private data class Shot(val isPlaying: Boolean, val at: Long, val length: Long, val volume: Int, val speed: Double)

    override fun togglePlayPause() = reel.flip()
    override fun seekBy(deltaMs: Long) = reel.jump(deltaMs / MS)
    override fun setSpeed(speed: Double) = reel.pace(speed)
    override fun adjustVolume(delta: Int) = reel.sound(reel.volume + delta)
    override fun toggleMute() = reel.sound(if (reel.volume == 0) TrailerReel.LOUD else 0)
    override fun setZoomMode(mode: ZoomMode) {
        zoomMode.value = mode
    }

    override fun retry() = Unit
    override fun selectAudio(id: Int) = Unit
    override fun selectSubtitle(id: Int) = Unit
    override fun disableSubtitles() = Unit
    override fun audioTracks(): List<TrackOption> = emptyList()
    override fun textTracks(): List<TrackOption> = emptyList()

    private companion object {
        const val MS = 1_000f
    }
}

/** A site's clip is on screen: the sleep timer has something to stop, though no engine of the app's own plays. */
internal object SiteOnScreen {
    val now = MutableStateFlow(false)
}

/** While a site's clip is open the sleep timer stops it: [stop] goes before what the app itself would stop. */
@Composable
internal fun SiteSleepEffect(stop: () -> Unit) {
    val timer = koinInject<SleepTimer>()
    val now by rememberUpdatedState(stop)
    DisposableEffect(timer) {
        val before = timer.stopPlayback
        val ours = {
            now()
            before?.invoke()
            Unit
        }
        timer.stopPlayback = ours
        SiteOnScreen.now.value = true
        onDispose {
            if (timer.stopPlayback === ours) timer.stopPlayback = before
            SiteOnScreen.now.value = false
        }
    }
}

/** Opens the app's settings from a player that stands in a window of its own; null where there is no such way. */
internal val LocalSettingsDoor = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun rememberSiteEngine(reel: TrailerReel, meta: MediaMeta): SiteEngine {
    val main = koinInject<OwnTVPlayer>()
    val engine = remember(reel) { SiteEngine(reel, meta, main.seekStepMs) }
    LaunchedEffect(engine) { engine.follow() }
    return engine
}

/** The film player's controls over a site's picture, as the viewer set them for every film. */
@Composable
internal fun SiteHud(engine: SiteEngine, onExit: () -> Unit) {
    val settings = koinInject<SettingsRepository>()
    val hasClock by settings.playerCornerClock.collectAsStateWithLifecycle(true)
    val clockPlace by settings.playerCornerClockPos.collectAsStateWithLifecycle(InfoClockPlace.TOP_RIGHT)
    val isGlass by settings.playerGlassPanel.collectAsStateWithLifecycle(false)
    val text by settings.playerInfoText.collectAsStateWithLifecycle(INFO_TEXT_MIN)
    val door = LocalSettingsDoor.current
    CompositionLocalProvider(
        LocalTvBoxCornerClock provides infoClockPlace(hasClock, clockPlace, overVideo = null),
        LocalTvBoxGlass provides isGlass,
        LocalTvBoxInfoText provides text / INFO_TEXT_MIN.toFloat(),
    ) {
        PlayerHud(
            player = engine,
            onBack = onExit,
            onOpenSettings = door?.let { open ->
                {
                    onExit()
                    open()
                }
            },
        )
    }
}

@Composable
internal fun SiteEngine.inList(): Boolean = isInList.collectAsStateWithLifecycle().value
