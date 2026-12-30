@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.epg.GuideDefaults
import tv.own.owntv.core.epg.LogoFiles
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.launcher.LauncherLaunch
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.WatchSession
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.StartupMode
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.mobile.away.AwayEffects
import tv.own.owntv.features.movies.CinemaCatalog
import tv.own.owntv.features.remote.RemoteShellRequests

private const val GUIDE_AFTER_MS = 1_200L

/** Everything that runs behind the sections all along: the same work the TV's shell starts. */
@Composable
internal fun BackgroundWork(playback: MobilePlayback, playlists: List<SourceEntity>) {
    val live = playback.models.live
    val cinema = koinInject<CinemaCatalog>()
    LaunchedEffect(live) { live.cinemaChannels.collect { cinema.feed(it) } }
    LogoWork()
    val epg: EpgViewModel = koinViewModel()
    LaunchedEffect(Unit) {
        delay(GUIDE_AFTER_MS)
        epg.loadWindow()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { live.onAppResumed() }
    val unavailable = stringResource(R.string.content_epg_catchup_unavailable)
    LaunchedEffect(live) { live.catchupUnavailable.collect { showFailure(unavailable) } }
    // An external player that could not take the channel: it plays here instead.
    LaunchedEffect(live) { live.internalFallback.collect { playback.started(MainSection.LIVE_TV) } }
    LaunchedEffect(live) { RemoteShellRequests.play.collect { playback.fromOutside(it) } }
    StopWithPlaylist(playback, playlists)
    RecordingNews(playback)
    AwayEffects(playback)
}

@Composable
private fun LogoWork() {
    val settings = koinInject<SettingsRepository>()
    val guides = koinInject<EpgDao>()
    val customize = koinInject<CustomizationStore>()
    val sources = koinInject<EpgSourceStore>()
    val files = koinInject<LogoFiles>()
    val assets = LocalContext.current.applicationContext.assets
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { EpgLogoStore.start(scope, settings, guides, customize, sources, files) { GuideDefaults.read(assets).sharedKeys } }
}

/** The playlist being watched: a refresh of it waits, and with it removed the picture goes too. */
@Composable
private fun StopWithPlaylist(playback: MobilePlayback, playlists: List<SourceEntity>) {
    val channel by playback.models.live.previewChannel.collectAsStateWithLifecycle()
    val movie by playback.models.movies.playingMovie.collectAsStateWithLifecycle()
    val show by playback.models.series.playingSeries.collectAsStateWithLifecycle()
    val source = when (playback.source.takeIf { playback.shown }) {
        MainSection.LIVE_TV -> channel?.sourceId
        MainSection.MOVIES -> movie?.sourceId?.takeIf { it > 0 }
        MainSection.SERIES -> show?.sourceId
        else -> null
    }
    val session = koinInject<WatchSession>()
    DisposableEffect(source) {
        source?.let(session::open)
        onDispose { source?.let(session::close) }
    }
    LaunchedEffect(playlists, source) {
        if (source != null && playlists.isNotEmpty() && playlists.none { it.id == source }) playback.close()
    }
}

/** A channel asked for from outside opens only when this profile's lists show it. */
private suspend fun MobilePlayback.fromOutside(channel: ChannelEntity) {
    val live = models.live
    if (!live.isVisibleToActiveProfile(channel)) return
    live.watchFullscreen(channel, emptyList())
    if (live.opensHere(channel)) started(MainSection.LIVE_TV)
}

/** Settings › what opens at the start: once, when the app comes up with nothing playing. */
@Composable
internal fun StartupAction(playback: MobilePlayback, onSelect: (MainSection) -> Unit) {
    val settings = koinInject<SettingsRepository>()
    val links = koinInject<LauncherIntegrationRepository>()
    val gone = stringResource(R.string.settings_startup_channel_unavailable)
    LaunchedEffect(Unit) {
        if (playback.shown) return@LaunchedEffect
        val profile = settings.activeProfileId.first()
        val live = playback.models.live
        when (settings.startupMode(profile).first()) {
            StartupMode.HOME -> Unit
            StartupMode.FAVORITES -> {
                onSelect(MainSection.LIVE_TV)
                live.select(LiveKey.Favorites)
            }
            StartupMode.LAST_CHANNEL -> {
                val channel = live.lastWatchedLiveChannel()
                if (channel != null && live.isVisibleToActiveProfile(channel)) {
                    live.resumeFullscreen(channel)
                    if (live.opensHere(channel)) playback.started(MainSection.LIVE_TV)
                }
            }
            StartupMode.SPECIFIC_CHANNEL -> {
                val channel = settings.startupChannel(profile).first()?.let { ref ->
                    // By the provider's own id, then by name, then by the row it had: a refresh renumbers rows.
                    listOfNotNull(
                        ref.remoteId?.takeIf { it.isNotBlank() }?.let { LauncherDeepLink.Live(sourceId = ref.sourceId, remoteId = it) },
                        LauncherDeepLink.Live(sourceId = ref.sourceId, name = ref.name),
                        ref.itemId.takeIf { it > 0 }?.let { LauncherDeepLink.Live(sourceId = ref.sourceId, itemId = it) },
                    ).firstNotNullOfOrNull { links.resolveLaunch(profile, it) as? LauncherLaunch.Live }?.channel
                }
                if (channel != null) playback.fromOutside(channel) else showFailure(gone)
            }
        }
    }
}

/** A link from another app or a launcher. */
@Composable
internal fun DeepLinks(
    playback: MobilePlayback,
    nav: MobileNav,
    link: LauncherDeepLink?,
    profile: Long?,
    onSelect: (MainSection) -> Unit,
    onConsumed: () -> Unit,
) {
    val links = koinInject<LauncherIntegrationRepository>()
    LaunchedEffect(link, profile) {
        if (link == null || profile == null || profile < 0) return@LaunchedEffect
        nav.clear()
        if (link == LauncherDeepLink.OpenLiveSection) {
            onSelect(MainSection.LIVE_TV)
        } else {
            when (val launch = links.resolveLaunch(profile, link)) {
                is LauncherLaunch.Movie -> playback.movie(launch.movie, launch.startPositionMs)
                is LauncherLaunch.Episode -> {
                    playback.models.series.playEpisodeQueue(launch.show, launch.queue, launch.episode, launch.startPositionMs)
                    playback.started(MainSection.SERIES)
                }
                is LauncherLaunch.Live -> playback.fromOutside(launch.channel)
                is LauncherLaunch.Series -> nav.open(MobileRoute.Series(launch.show))
                null -> Unit
            }
        }
        onConsumed()
    }
}

/** The picture belongs to the page: leaving it (another profile, another interface) stops the stream. */
@Composable
internal fun CloseOnLeave(playback: MobilePlayback) = DisposableEffect(playback) { onDispose { playback.close() } }
