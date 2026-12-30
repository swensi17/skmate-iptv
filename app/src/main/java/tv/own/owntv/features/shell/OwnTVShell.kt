package tv.own.owntv.features.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.launcher.LauncherLaunch
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.core.settings.SettingsRepository.MiniPlayerStyle
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.ui.findActivity
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.features.epg.EpgScreen
import tv.own.owntv.features.home.HomeScreen
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.features.kino.KinoScreen
import tv.own.owntv.features.live.LiveScreen
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.movies.MoviesScreen
import tv.own.owntv.features.recordings.LocalRecordingsDoor
import tv.own.owntv.features.recordings.RecordingsDoor
import tv.own.owntv.features.recordings.RecordingsScreen
import tv.own.owntv.features.sdui.sduiZone
import tv.own.owntv.features.search.SearchScreen
import tv.own.owntv.features.search.SearchViewModel
import tv.own.owntv.features.series.SeriesScreen
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.components.AvatarPickerDialog
import tv.own.owntv.features.shell.components.ExitDialog
import tv.own.owntv.features.shell.components.IncompleteRestoreDialog
import tv.own.owntv.features.shell.components.SettingsScreen
import tv.own.owntv.features.shell.components.SolidAmbientBackdrop
import tv.own.owntv.features.title.LocalTitleDoor
import tv.own.owntv.features.update.UpdateDialog
import tv.own.owntv.features.update.UpdateStatusToast
import tv.own.owntv.player.MiniPlayer
import tv.own.owntv.player.MpvVideoSurface
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlayerHud
import tv.own.owntv.ui.components.LocalRemoteShortcuts
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.RemoteShortcutEnvironment
import tv.own.owntv.ui.stage.shellFill
import tv.own.owntv.ui.stage.stageGlass
import tv.own.owntv.ui.stage.stagePage
import tv.own.owntv.ui.theme.LocalGlass
import tv.own.owntv.ui.theme.mpx

/** Which layer currently holds focus (drives Back navigation). */
private enum class ShellLayer { SIDEBAR, CONTENT }

/** Player presentation: hidden, fullscreen, docked mini-player, or audio-only now-playing bar. */
internal enum class PlayerMode { NONE, FULLSCREEN, MINI, AUDIO }

/**
 * The MD3 shell: a fixed navigation panel (Layer 1) plus the active destination. Settings is a
 * single-pane sectioned screen; browse sections keep the Folder Rail → Content → Preview layout.
 */
@Composable
fun OwnTVShell(
    selectedSection: MainSection,
    visibleSections: Set<MainSection>,
    onSelectSection: (MainSection) -> Unit,
    themeMode: ThemeMode,
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    fontCustomization: tv.own.owntv.core.theme.FontCustomization,
    onSetFontCustomization: (tv.own.owntv.core.theme.FontCustomization) -> Unit,
    avatarId: Int,
    onSetAvatar: (Int) -> Unit,
    // The active profile's own picture, and the two things that can be done to it. Blank = none.
    avatarPath: String = "",
    onSetCustomAvatar: (java.io.File) -> Unit = {},
    onClearCustomAvatar: () -> Unit = {},
    profileName: String,
    sourceSummary: String?,
    playlists: List<tv.own.owntv.core.database.entity.SourceEntity> = emptyList(),
    activePlaylistId: Long = -1L,
    onSelectPlaylist: (Long) -> Unit = {},
    weatherInfo: tv.own.owntv.core.weather.WeatherInfo? = null,
    weatherFahrenheit: Boolean = false,
    activeProfileId: Long?,
    pendingDeepLink: LauncherDeepLink?,
    onDeepLinkConsumed: () -> Unit,
    isOffline: Boolean = false,
    onExitApp: () -> Unit,
    onSwitchProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val noSourceLabel = stringResource(R.string.shell_no_source)
    val subtitleLoadFailed = stringResource(R.string.content_subtitle_load_failed)

    val scope = rememberCoroutineScope()
    val sidebarFocus = remember { FocusRequester() }
    // Where focus goes when the menu, opened over a full-screen picture, is closed again.
    val playerFocus = remember { FocusRequester() }
    // The menu is being opened over the picture: the HUD must not take focus back meanwhile.
    var menuPending by remember { mutableStateOf(false) }
    // The menu over the full-screen picture is on screen from the ◀ chain until focus leaves it.
    var playerMenuOpen by remember { mutableStateOf(false) }
    // When focus was last sent to the rail on purpose: ◀ / ▶ from the content, or the app itself
    // ([focusRail]). A rail visit that follows neither does not open the floating rail (#7.1).
    var railKeyAt by remember { mutableLongStateOf(0L) }
    val focusRail = {
        railKeyAt = android.os.SystemClock.uptimeMillis()
        runCatching { sidebarFocus.requestFocus() }
        Unit
    }
    val contentFocusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val contentLtr = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Ltr
    val homeFirstRowFocus = remember { FocusRequester() }
    var focusedLayer by remember { mutableStateOf(ShellLayer.SIDEBAR) }
    var showExit by remember { mutableStateOf(false) }
    var showAvatarPicker by remember { mutableStateOf(false) }
    var showAvatarChooser by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    // Held by the Activity-scoped ShellViewModel, so a recreation (a script-family language switch)
    // does not close a film that is playing.
    val shellVm = org.koin.androidx.compose.koinViewModel<ShellViewModel>()
    var playerMode by shellVm.playerMode
    // Deep-link: the Guide's "Add EPG" button switches to Settings and opens EPG Sources → add.
    var openEpgAdd by remember { mutableStateOf(false) }
    // Setup's "Add a TV guide" lands on the same page once the shell is up.
    LaunchedEffect(Unit) {
        if (PendingShellRequest.addEpg) {
            PendingShellRequest.addEpg = false
            openEpgAdd = true
            onSelectSection(MainSection.SETTINGS)
        }
    }
    // One-shot: set when leaving the player so the returning browse screen re-focuses the item you played.
    var restoreFocus by remember { mutableStateOf(false) }
    val pictureReturn = remember { PictureReturn<LeftPicture>() }
    val recordingsDoor = remember { RecordingsDoor() }
    var searchReturn by remember { mutableStateOf<MainSection?>(null) }
    // Where [searchReturn] leads: Search, or the film hall a show was opened from.
    var returnsTo by remember { mutableStateOf(MainSection.SEARCH) }
    var restoreTrendingSearchFocus by remember { mutableStateOf(false) }
    var trendingSearchActive by remember { mutableStateOf(false) }
    val player = koinInject<OwnTVPlayer>()
    // Docked mini-player size (% of screen width) + position, configurable in Settings and from the
    // mini-player's own controls. Read straight from settings so both entry points stay in sync.
    val settingsRepo = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val remoteShortcutsEnabled by settingsRepo.chNavEnabled.collectAsStateWithLifecycle(initialValue = true)
    // A library is not chosen to be shown: its films are beside every playlist's.
    val libraryIds by settingsRepo.librarySourceIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val choosable = remember(playlists, libraryIds) { playlists.filter { it.id !in libraryIds } }
    val clockColors by settingsRepo.clockColors.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.settings.ClockColors())
    val remoteShortcutBindings by settingsRepo.remoteShortcutBindings.collectAsStateWithLifecycle(
        initialValue = RemoteShortcutBindings.defaults,
    )
    val miniSizePct by settingsRepo.miniPlayerSizePct.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.player.MiniPlayerSize.DEFAULT)
    val miniPosName by settingsRepo.miniPlayerPosition.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.player.MiniPlayerPosition.DEFAULT.name)
    // Switched off: the picture never goes to a corner, leaving full screen for another screen stops it.
    val miniStyle by settingsRepo.miniPlayerStyle.collectAsStateWithLifecycle(initialValue = MiniPlayerStyle.FLOATING)
    val miniOff = miniStyle == MiniPlayerStyle.OFF
    val channelSpinner by settingsRepo.channelSpinner.collectAsStateWithLifecycle(initialValue = true)
    val ambientGlowEnabled by settingsRepo.ambientGlowEnabled.collectAsStateWithLifecycle(initialValue = false)
    val ambientGlowPulse by settingsRepo.ambientGlowPulse.collectAsStateWithLifecycle(initialValue = true)
    val shellAnimationLevel by settingsRepo.animationLevel.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.theme.AnimationLevel.FULL)
    val miniPos = tv.own.owntv.core.player.MiniPlayerPosition.fromName(miniPosName)
    // Reaching the mini player: the mini window floats above the content panel, so D-pad focus
    // search has no spatial path into it from most screens. These are the three deliberate ways in:
    // the rail's Now Playing item, long-press Back, and the media keys.
    val miniEntryFocus = remember { FocusRequester() }
    val audioEntryFocus = remember { FocusRequester() }
    // The browse UI is one focus group with a restorer, so handing focus back to it after the mini
    // player returns to the exact control the user left rather than to the top of the screen.
    val shellContentFocus = remember { FocusRequester() }
    // Stage navigation: where the rail sits, what it shows, its length, the floating hide delay.
    val navStyle by settingsRepo.navStyle.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.settings.SettingsRepository.NavStyle.DOCKED)
    val navSize by settingsRepo.navSize.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.settings.SettingsRepository.NavSize.COMPACT)
    val navWiden by settingsRepo.navWiden.collectAsStateWithLifecycle(initialValue = null)
    val navLength by settingsRepo.navLength.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.settings.SettingsRepository.NavLength.FIT)
    val navHideAfterMs by settingsRepo.navHideAfterMs.collectAsStateWithLifecycle(
        initialValue = tv.own.owntv.core.settings.SettingsRepository.NavHideAfter.DEFAULT_MS,
    )
    val railVm = org.koin.androidx.compose.koinViewModel<RailCountsViewModel>()
    val railCounts by railVm.counts.collectAsStateWithLifecycle()
    val railDetails by railVm.details.collectAsStateWithLifecycle()
    // Where ▶ out of the Stage rail returns to: the content, exactly as it was left.
    val contentAreaFocus = remember { FocusRequester() }
    var homeEntry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    // The guide's entry hook: the TV Guide, or Live TV in Guide view (null while Live TV shows its list).
    var guideEntry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var vodEntry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var recordingsEntry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var moreEntry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var sportsEntry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    // Home's Live sports row opens a match page through the same request the player's Match button uses.
    val sportsMatchRequests = koinInject<tv.own.owntv.features.sports.SportsPlayback>()
    // More › Settings opens Settings at a group, or with its search open.
    var settingsStart by remember { mutableStateOf<tv.own.owntv.features.shell.components.SettingsStart?>(null) }
    // The playlist pill's place on screen, where the playlist menu redraws it above its scrim.
    var playlistPillBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var miniHasFocus by remember { mutableStateOf(false) }
    val subtitleController = koinInject<tv.own.owntv.core.subtitles.SubtitleController>()
    val subtitleContext by subtitleController.current.collectAsStateWithLifecycle()
    var showSubtitleSearch by remember { mutableStateOf(false) }
    // Local subtitle-file picker — the same TV-safe in-app browser local M3U import uses.
    var showLocalSubPicker by remember { mutableStateOf(false) }
    val localSubToast = tv.own.owntv.ui.components.rememberInAppToast()
    val mpvEngine = remember(player) { tv.own.owntv.player.MpvPlaybackEngine(player) }
    // Audio focus + MediaSession. This is the only place that knows which engine currently owns
    // the speaker, so it hands that engine over and takes it back when the player closes.
    val playbackSession = koinInject<tv.own.owntv.player.PlaybackSession>()
    val launcherIntegrationRepository = koinInject<LauncherIntegrationRepository>()
    val homeVm = org.koin.androidx.compose.koinViewModel<HomeViewModel>()
    val movieVm = org.koin.androidx.compose.koinViewModel<MovieViewModel>()
    val seriesVm = org.koin.androidx.compose.koinViewModel<SeriesViewModel>()
    val searchVm = org.koin.androidx.compose.koinViewModel<SearchViewModel>()
    // Same activity-scoped instances the Live/Guide screens use — lets the fullscreen HUD zap channels
    // up/down (CH+/CH-). Guide tunes start through LiveViewModel too (they set zapSource = LIVE_TV), so
    // there is exactly ONE zap path: liveVm's. The Guide keeps its own EpgViewModel only for the grid.
    val liveVm = org.koin.androidx.compose.koinViewModel<LiveViewModel>()
    // Films and Series of a playlist made of cinema channels: the visible channels of its film groups, all along.
    val cinema = koinInject<tv.own.owntv.features.movies.CinemaCatalog>()
    LaunchedEffect(liveVm) { liveVm.cinemaChannels.collect { cinema.feed(it) } }
    // "Previous" from the system media controls on a live channel goes back a channel.
    DisposableEffect(playbackSession, liveVm) {
        playbackSession.livePrevious = { liveVm.previousChannel() }
        onDispose { playbackSession.livePrevious = null }
    }
    val epgVm = org.koin.androidx.compose.koinViewModel<tv.own.owntv.features.epg.EpgViewModel>()
    val liveCanZap by liveVm.canZap.collectAsStateWithLifecycle()
    // Full-screen is running on the ExoPlayer engine (a promoted Live preview) rather than mpv.
    val liveOnExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val previousLiveChannel by liveVm.previousChannelTarget.collectAsStateWithLifecycle()
    // A catch-up archive programme is playing (Guide "Watch from start" or the Live TV catch-up picker)
    // rather than the live stream — the HUD swaps live-only controls for the VOD ones.
    val catchupActive by liveVm.catchupActive.collectAsStateWithLifecycle()
    val archiveSaved by liveVm.archiveSaved.collectAsStateWithLifecycle()
    // Auto frame rate: only ever applied to the FULL-SCREEN surface (never the mini-player or the
    // in-pane Live preview) — see FrameRateController.
    val autoFrameRate by settingsRepo.autoFrameRate.collectAsStateWithLifecycle(initialValue = false)
    val afrMatchResolution by settingsRepo.afrMatchResolution.collectAsStateWithLifecycle(initialValue = false)
    val afrPauseSecs by settingsRepo.afrPauseSecs.collectAsStateWithLifecycle(initialValue = 0)
    // ...and the one-time suggestion to turn it on, for the 25-fps-on-60-Hz judder the direct render path
    // cannot fix by itself. `true` until the flag is read, so it can never flash on first frame.
    val afrPrompted by settingsRepo.autoFrameRatePrompted.collectAsStateWithLifecycle(initialValue = true)
    val playerClock by settingsRepo.playerClock.collectAsStateWithLifecycle(initialValue = false)
    val playerClockStyle by settingsRepo.playerClockStyle.collectAsStateWithLifecycle(
        initialValue = tv.own.owntv.core.settings.ClockStyle.DEFAULT,
    )
    // Direct tune (type a channel number on the remote). Settings › Live TV › Channel numbers; default on.
    val directTuneEnabled by settingsRepo.directTune.collectAsStateWithLifecycle(initialValue = true)
    // Where channel logos come from: followed from here on rather than from Application.onCreate.
    val epgDaoForLogos = koinInject<tv.own.owntv.core.database.dao.EpgDao>()
    val customizeForLogos = koinInject<tv.own.owntv.core.customize.CustomizationStore>()
    val guidesForLogos = koinInject<tv.own.owntv.core.epg.EpgSourceStore>()
    val filesForLogos = koinInject<tv.own.owntv.core.epg.LogoFiles>()
    val assetsForLogos = LocalContext.current.applicationContext.assets
    val logoScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        tv.own.owntv.core.epg.EpgLogoStore.start(
            logoScope, settingsRepo, epgDaoForLogos, customizeForLogos, guidesForLogos, filesForLogos,
        ) {
            tv.own.owntv.core.epg.GuideDefaults.read(assetsForLogos).sharedKeys
        }
    }
    // Live rewind / timeshift: whether the live channel supports catch-up, and how far behind live we are.
    val canRewindLive by liveVm.canRewindLive.collectAsStateWithLifecycle()
    // The offset itself ticks once a second while an archive plays. Held as State and deliberately NOT
    // read here — reading it in the shell's own scope invalidated the whole shell body every second.
    // It is handed to the HUD as a lambda, so only the HUD reads the ticking value; the shell needs
    // just the on/off fact, which changes when the user enters or leaves the rewind and no oftener.
    val timeshiftOffsetState = liveVm.timeshiftOffsetSec.collectAsStateWithLifecycle()
    val watchingWallState = liveVm.watchingWallMs.collectAsStateWithLifecycle()
    val timeshifted by remember(liveVm) {
        liveVm.timeshiftOffsetSec.map { it != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    // Which section armed the current fullscreen stream — picks whose channel list CH+/CH- step through.
    var zapSource by shellVm.zapSource
    // The multi-day guide for the rewind timeline is read only while it can be shown (the same test
    // the HUD applies below); otherwise its query would re-run on every channel-list focus step.
    val wantTimeline = playerMode == PlayerMode.FULLSCREEN && zapSource == MainSection.LIVE_TV && !catchupActive && canRewindLive
    val timelineProgrammes by remember(liveVm, wantTimeline) {
        if (wantTimeline) liveVm.timelineProgrammes else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())
    // In-player channel-list overlay (Left while controls hidden, live only).
    var showChannelList by remember { mutableStateOf(false) }
    // TV-box look: the guide over the full-screen picture, opened from the player's tiles.
    var showGuideOverlay by remember { mutableStateOf(false) }
    // How far the categories column has pushed the channel panel and the picture right.
    val panelInset = remember { androidx.compose.animation.core.Animatable(0.dp, androidx.compose.ui.unit.Dp.VectorConverter) }
    // How far the full-screen picture has moved into the channel panel's corner — read by the picture's
    // layout and by the panel's window, so both move in the same frame without recomposing anything.
    val playerDock = remember { androidx.compose.animation.core.Animatable(0f) }
    // ◀ past the player's categories: back to the channels screen with the app menu open.
    var menuAfterExit by remember { mutableStateOf(false) }
    LaunchedEffect(playerMode) { if (playerMode != PlayerMode.FULLSCREEN) showGuideOverlay = false }
    // In-player watch-history list (Right while controls hidden, live only).
    var showHistoryList by remember { mutableStateOf(false) }
    // Multiview: the grid, while it is up, and which tile is waiting for a channel to be picked.
    val multiviewEnabled by settingsRepo.multiviewEnabled.collectAsStateWithLifecycle(false)
    val recordWatchingEnabled by settingsRepo.recordWhatImWatching.collectAsStateWithLifecycle(false)
    val liveLeftRightRewinds by settingsRepo.liveLeftRightRewinds.collectAsStateWithLifecycle(false)
    val backToChannel by settingsRepo.backToChannel.collectAsStateWithLifecycle(true)
    val liveKeys by settingsRepo.liveKeys.collectAsStateWithLifecycle(tv.own.owntv.core.settings.LiveKeyMap.DEFAULT)
    val playerTiles by settingsRepo.playerTiles.collectAsStateWithLifecycle(tv.own.owntv.core.settings.PlayerTileLayout.DEFAULT)
    val multiviewTileCount by settingsRepo.multiviewTiles.collectAsStateWithLifecycle(
        tv.own.owntv.core.live.DEFAULT_MULTIVIEW_TILES,
    )
    val enginePool = koinInject<tv.own.owntv.player.LiveEnginePool>()
    val streamRegistry = koinInject<tv.own.owntv.core.live.OpenStreamRegistry>()
    var multiview by remember { mutableStateOf<tv.own.owntv.features.multiview.MultiviewState?>(null) }
    var multiviewPickFor by remember { mutableStateOf<Int?>(null) }
    // Publish the active engine to the system (audio focus + MediaSession), and detach when the player
    // is closed — an inactive session must not keep answering the TV's transport keys or the Assistant.
    // During Multiview that is the tile with the sound; the preview engine it used to stay on is stopped.
    val multiviewAudibleEngine = multiview?.let { it.pool.peek(it.audible) }
    LaunchedEffect(liveOnExo, playerMode, multiviewAudibleEngine) {
        playbackSession.attach(
            when {
                multiview != null -> multiviewAudibleEngine
                playerMode == PlayerMode.NONE -> null
                liveOnExo -> liveVm.previewEngine
                else -> mpvEngine
            },
        )
    }
    // The pool outlives this composable (it is app-wide), the grid state does not. If the shell is torn
    // down with the grid up, release its engines and stream claims, or they play on as ghosts that
    // refuse later tiles and recordings.
    val currentMultiview by rememberUpdatedState(multiview)
    DisposableEffect(Unit) {
        onDispose { currentMultiview?.releaseAll() }
    }
    // Channels kept from the Live list (the second way into the grid). Pressing play on any channel is
    // what says "now": the grid opens with them already in it, and the selection is spent.
    val drmDesign = tv.own.owntv.features.drm.rememberDrmChosen(settingsRepo)
    // The DRM design stands in the place of the channels screen and of the player's own controls.
    val liveWhole = playerMode == PlayerMode.FULLSCREEN && zapSource == MainSection.LIVE_TV
    val drmPlayer = playerMode == PlayerMode.NONE || liveWhole
    val drmHere = drmDesign && drmPlayer && multiview == null && selectedSection == MainSection.LIVE_TV
    var drmBox by remember { mutableStateOf<tv.own.owntv.features.drm.DrmBox?>(null) }
    val multiviewSelection by liveVm.multiviewSelection.collectAsStateWithLifecycle()
    val zapChannels by liveVm.zapChannels.collectAsStateWithLifecycle()
    val zapListTitle by liveVm.zapListTitle.collectAsStateWithLifecycle()
    val zapListKey by liveVm.zapListKey.collectAsStateWithLifecycle()
    // Favorites and History have no provider name to show — their labels are UI strings, so the overlay
    // used to head both of them "All channels".
    val zapOverlayTitle = zapListTitle ?: when (zapListKey) {
        LiveKey.Favorites -> stringResource(R.string.content_category_favorites)
        LiveKey.History -> stringResource(R.string.content_category_history)
        LiveKey.Catchup -> stringResource(R.string.content_catchup)
        else -> stringResource(R.string.content_category_all_channels)
    }
    val showCategoryBrowser by liveVm.showCategoryBrowser.collectAsStateWithLifecycle()
    val browserRailItems by liveVm.railItems.collectAsStateWithLifecycle()
    val browserRailCounts by liveVm.railCounts.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val recordingOnScreen by liveVm.recordingOnScreen.collectAsStateWithLifecycle()
    val overlayProgrammes by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val overlayFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val overlayPlaylistMarks by liveVm.playlistMarks.collectAsStateWithLifecycle()
    // Favorite state for the player HUD's in-stream favorite toggle (live channel / movie / series).
    val liveFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val playingMovie by movieVm.playingMovie.collectAsStateWithLifecycle()
    val movieFavoriteIds by movieVm.favoriteIds.collectAsStateWithLifecycle()
    val playingSeries by seriesVm.playingSeries.collectAsStateWithLifecycle()
    val seriesFavoriteIds by seriesVm.favoriteIds.collectAsStateWithLifecycle()
    // Favorite toggle for whatever is playing: the live channel, the movie, or the series (episodes
    // favorite their parent series). Picked by the section that armed the stream. Hoisted here because
    // the audio capsule in the top bar carries the same control as the fullscreen HUD.
    val favToggle: (() -> Unit)? = when (zapSource) {
        MainSection.LIVE_TV -> previewChannel?.let { ch -> { liveVm.toggleFavorite(ch) } }
        MainSection.MOVIES -> playingMovie?.takeIf { it.id > 0 }?.let { m -> { movieVm.toggleFavorite(m) } }
        MainSection.SERIES -> playingSeries?.let { s -> { seriesVm.toggleFavorite(s) } }
        else -> null
    }
    val favActive = when (zapSource) {
        MainSection.LIVE_TV -> previewChannel?.let { liveFavoriteIds.contains(it.id) } ?: false
        MainSection.MOVIES -> playingMovie?.let { movieFavoriteIds.contains(it.id) } ?: false
        MainSection.SERIES -> playingSeries?.let { seriesFavoriteIds.contains(it.id) } ?: false
        else -> false
    }
    // Tell core which playlist is on screen, so its background catalogue drain steps aside while the
    // user is watching. Core cannot work this out alone: the player engines are handed
    // a URL and have no notion of a sourceId, and fullscreen playback deliberately never claims a
    // connection in OpenStreamRegistry — that register is the Multiview/recording budget. This screen
    // holds the row, so this is the only place the answer exists.
    val watchSession = koinInject<tv.own.owntv.core.live.WatchSession>()
    val watchingSourceId = if (playerMode == PlayerMode.NONE) {
        null
    } else {
        when (zapSource) {
            MainSection.LIVE_TV -> previewChannel?.sourceId
            MainSection.MOVIES -> playingMovie?.sourceId?.takeIf { it > 0 }
            MainSection.SERIES -> playingSeries?.sourceId
            else -> null
        }
    }
    // DisposableEffect, not LaunchedEffect: zapping to another playlist has to close the old session
    // before opening the new one, and leaving the shell has to close the last one — a leaked session
    // would hold the drain off for good.
    DisposableEffect(watchingSourceId) {
        watchingSourceId?.let { watchSession.open(it) }
        onDispose { watchingSourceId?.let { watchSession.close(it) } }
    }
    // Current programme per channel for the in-player channel list overlay (small subtitle under each row).
    // Only resolved while the overlay is actually open. Keyed on the channel set so a zap-list change re-resolves.
    // Shares the Live list's resolved titles, so opening the overlay over a list already on screen
    // asks for nothing, and only genuinely new channels cost a query.
    LaunchedEffect(showChannelList, zapChannels) {
        if (showChannelList && zapChannels.size > 1) liveVm.ensureNowPlaying(zapChannels)
    }
    // Recently-watched channels for the right-hand history overlay — re-read each time it opens (and
    // after a zap, since tuning writes a new history row) so the newest channel is always on top.
    val historyEntries by produceState(emptyList<tv.own.owntv.core.database.dao.ChannelWithWatchedAt>(), showHistoryList, previewChannel?.id) {
        if (!showHistoryList) { value = emptyList(); return@produceState }
        value = runCatching { liveVm.historyChannels() }.getOrDefault(emptyList())
        // Nothing to show: an open panel with no rows would only take the remote away from the player.
        if (isActive && value.isEmpty()) showHistoryList = false
    }
    val historyChannels = remember(historyEntries) { historyEntries.map { it.channel } }
    // The channels watched before this one, for the row under the player's tiles: read again after each zap.
    val recentChannels by produceState(emptyList<tv.own.owntv.core.database.entity.ChannelEntity>(), previewChannel?.id) {
        // Once the channel is settled: a held CH± or a guide leafed through would read the history on every step.
        kotlinx.coroutines.delay(RECENT_SETTLE_MS)
        value = runCatching { liveVm.historyChannels() }.getOrDefault(emptyList()).map { it.channel }
            .filter { it.id != previewChannel?.id }.take(tv.own.owntv.player.TV_BOX_RECENT_MAX)
    }
    // What is on them comes from the same guide reads the channel lists use: no extra request of its own.
    LaunchedEffect(recentChannels) { liveVm.ensureNowPlaying(recentChannels, onScreen = false) }
    val historyWatchedAt = remember(historyEntries) { historyEntries.associate { it.channel.id to it.watchedAt } }
    LaunchedEffect(historyChannels) { liveVm.ensureNowPlaying(historyChannels, onScreen = false) }
    // The single most-recent resumable item, surfaced as a shared top-bar "Continue" chip.
    val continueTarget by homeVm.continueTarget.collectAsStateWithLifecycle()

    // Per-profile startup action runs once when the authenticated shell first appears. With one unlocked
    // profile that is immediately; profile/PIN gates keep the shell out of composition until authorized.
    val resumeSettings = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val startupChannelUnavailable = androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.settings_startup_channel_unavailable)
    LaunchedEffect(Unit) {
        if (playerMode != PlayerMode.NONE) return@LaunchedEffect
        val pid = resumeSettings.activeProfileId.first()
        when (resumeSettings.startupMode(pid).first()) {
            tv.own.owntv.core.settings.StartupMode.LAST_CHANNEL -> {
                val ch = liveVm.lastWatchedLiveChannel()
                if (ch != null && liveVm.isVisibleToActiveProfile(ch) && playerMode == PlayerMode.NONE) {
                    zapSource = MainSection.LIVE_TV
                    // There is no caller-owned browse rail here. Let LiveViewModel build the channel's
                    // provider context instead of permanently arming a one-item list that disables CH+/CH-.
                    liveVm.resumeFullscreen(ch)
                    if (liveVm.opensHere(ch)) playerMode = PlayerMode.FULLSCREEN
                }
            }
            // Open straight to Live TV on the Favorites folder, with focus landing inside the channel list
            // (restoreFocus drives LiveScreen to focus the first/last channel, not the nav panel).
            tv.own.owntv.core.settings.StartupMode.FAVORITES -> {
                onSelectSection(MainSection.LIVE_TV)
                liveVm.select(tv.own.owntv.core.live.LiveKey.Favorites)
                restoreFocus = true
            }
            tv.own.owntv.core.settings.StartupMode.SPECIFIC_CHANNEL -> {
                val ref = resumeSettings.startupChannel(pid).first()
                var launch: LauncherLaunch? = null
                if (ref != null) {
                    if (!ref.remoteId.isNullOrBlank()) {
                        launch = launcherIntegrationRepository.resolveLaunch(
                            pid,
                            LauncherDeepLink.Live(sourceId = ref.sourceId, remoteId = ref.remoteId),
                        )
                    }
                    if (launch == null) {
                        launch = launcherIntegrationRepository.resolveLaunch(
                            pid,
                            LauncherDeepLink.Live(sourceId = ref.sourceId, name = ref.name),
                        )
                    }
                    if (launch == null && ref.itemId > 0L) {
                        launch = launcherIntegrationRepository.resolveLaunch(
                            pid,
                            LauncherDeepLink.Live(sourceId = ref.sourceId, itemId = ref.itemId),
                        )
                    }
                }
                val channel = (launch as? LauncherLaunch.Live)?.channel
                if (channel != null && liveVm.isVisibleToActiveProfile(channel) && playerMode == PlayerMode.NONE) {
                    zapSource = MainSection.LIVE_TV
                    liveVm.watchFullscreen(channel, emptyList())
                    if (liveVm.opensHere(channel)) playerMode = PlayerMode.FULLSCREEN
                } else {
                    onSelectSection(MainSection.HOME)
                    localSubToast.show(startupChannelUnavailable)
                }
            }
            tv.own.owntv.core.settings.StartupMode.HOME -> Unit
        }
    }

    // Movies/Series/Live load on first open via their reactive Paging flows — their indexed first page is
    // cheap, so they need NO preloading (a Live-TV-only user pays nothing for them). The TV Guide is the ONE
    // exception: load() pulls every guide channel + a programme window, which is heavy enough that doing it on
    // open felt slow. So warm EPG in the background shortly after the shell renders — opening the Guide is then
    // instant, matching how it behaved before. (EpgScreen also calls load() on mount, so this is a pure pre-warm
    // and is skipped if the user is already on EPG.)
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1_200)
        // Only the time it covers: the channel list is read when the guide opens.
        if (selectedSection != MainSection.EPG) { tv.own.owntv.core.util.Perf.stamp("epg-preload"); epgVm.loadWindow() }
    }

    // Opening content from a browse screen goes fullscreen — UNLESS the player is already docked as a
    // mini-player, in which case it stays docked and just swaps to the newly-selected stream (the VM
    // already started it), so picking a channel updates the PiP window in place (#6).
    fun openFullscreen(source: MainSection = selectedSection) {
        restoreFocus = false
        pictureReturn.forget()
        zapSource = source
        // Every caller has already stopped it before tuning (see stopPreview's note in HomeViewModel); this
        // one is for the paths that open the player without a new tune.
        homeVm.stopPreview()
        // Only Live TV promotes a channel to the ExoPlayer engine. Movies/Series/Search/EPG/recordings all
        // play on mpv — clear any stale live-on-ExoPlayer flag so the shell renders mpv, not the old channel.
        if (source != MainSection.LIVE_TV) liveVm.clearLiveOnExo()
        // Only Movies/Series and those saved earlier (on the recordings screen) carry an external-subtitle item
        // context (set by their play paths). Anything else (Live/EPG/Search-channel) clears it so ADD SUBTITLES
        // never shows stale.
        if (source != MainSection.MOVIES && source != MainSection.SERIES && source != MainSection.RECORDINGS) {
            subtitleController.clear()
        }
        // A new stream is opening — make sure any Audio Mode video-off state is cleared, else mpv keeps
        // `vid=no` and the new item would play with no picture.
        player.exitAudioOnly(); runCatching { liveVm.previewEngine.exitAudioOnly() }
        // OK on a channel of the channels screen opens it full screen, a docked mini player included.
        val liveTile = TvBoxNav && source == MainSection.LIVE_TV
        if (playerMode != PlayerMode.MINI || liveTile) playerMode = PlayerMode.FULLSCREEN
    }

    // Picks made outside the Live TV list (Home, Search, Sports). Home's preview lets go of its stream
    // before the tune starts, not after: on a one-stream account the tune is refused otherwise.
    fun playChannelById(id: Long, zap: List<ChannelEntity> = emptyList()) {
        homeVm.stopPreview()
        scope.launch { if (liveVm.ensurePlayingByIdAsync(id, zap)) openFullscreen(MainSection.LIVE_TV) }
    }

    fun playMovieById(id: Long, positionMs: Long) {
        homeVm.stopPreview()
        scope.launch {
            val played = movieVm.playByIdAsync(id, positionMs)
            if (played && !movieVm.externalPlayerOn.value) openFullscreen(MainSection.MOVIES)
        }
    }

    fun playEpisodeById(seriesId: Long, episodeId: Long, positionMs: Long) {
        homeVm.stopPreview()
        scope.launch {
            val played = seriesVm.playFromHomeAsync(seriesId, episodeId, positionMs)
            if (played && !seriesVm.externalPlayerOn.value) openFullscreen(MainSection.SERIES)
        }
    }

    // The assistant's remote: open a section, play something, type a search, say what is shown. It runs on the main thread.
    val bridgeExit = remember { arrayOf<(() -> Unit)?>(null) }
    val bridgeSection by androidx.compose.runtime.rememberUpdatedState(selectedSection)
    val bridgeMode by androidx.compose.runtime.rememberUpdatedState(playerMode)
    val bridgeSelect by androidx.compose.runtime.rememberUpdatedState(onSelectSection)
    val bridgeChannel by androidx.compose.runtime.rememberUpdatedState({ id: Long -> playChannelById(id) })
    val bridgeMovie by androidx.compose.runtime.rememberUpdatedState({ id: Long, pos: Long -> playMovieById(id, pos) })
    val bridgeEpisode by androidx.compose.runtime.rememberUpdatedState({ series: Long, ep: Long, pos: Long -> playEpisodeById(series, ep, pos) })
    DisposableEffect(Unit) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val impl = object : tv.own.owntv.core.mcp.McpBridge.Shell {
            override fun navigate(section: String): String? {
                val target = MainSection.entries.firstOrNull { it.name == section } ?: return "no such screen"
                main.post { bridgeSelect(target) }
                return null
            }

            override fun play(kind: String, id: Long, seriesId: Long, positionMs: Long): String? {
                main.post {
                    when (kind) {
                        "channel" -> bridgeChannel(id)
                        "movie" -> bridgeMovie(id, positionMs)
                        else -> bridgeEpisode(seriesId, id, positionMs)
                    }
                }
                return null
            }

            override fun closePlayer() {
                main.post { bridgeExit[0]?.invoke() }
            }

            override fun search(query: String): String? {
                main.post {
                    bridgeSelect(MainSection.LIVE_TV)
                    liveVm.setSearchQuery(query)
                }
                return null
            }

            override fun state(): org.json.JSONObject = org.json.JSONObject()
                .put("section", bridgeSection.name)
                .put("player", bridgeMode.name.lowercase())
        }
        tv.own.owntv.core.mcp.McpBridge.shell = impl
        onDispose { if (tv.own.owntv.core.mcp.McpBridge.shell === impl) tv.own.owntv.core.mcp.McpBridge.shell = null }
    }

    // Restore video output on both engines (no-op unless we were in Audio Mode). mpv `vid=auto` /
    // ExoPlayer surface is re-attached by the surface remount right after.
    val resumeVideo = {
        player.exitAudioOnly()
        runCatching { liveVm.previewEngine.exitAudioOnly() }
    }
    // The mini-player's own expand button always maximizes.
    val expandPlayer = { resumeVideo(); restoreFocus = false; playerMode = PlayerMode.FULLSCREEN }
    PictureReturnEffect(pictureReturn, selectedSection, playerMode == PlayerMode.MINI, expandPlayer)
    // TV-box look: Back from full screen first shrinks the picture back into the preview, then leaves.
    var collapsingFull by remember { mutableStateOf(false) }
    // The picture has finished growing out of the preview to full screen. Until then the channels stay drawn
    // under it: decided in the same frame full screen opens, so the list never drops out for a frame.
    var fullSettled by remember { mutableStateOf(false) }
    LaunchedEffect(playerMode) { if (playerMode != PlayerMode.FULLSCREEN) fullSettled = false }
    val growsFromPreview = !drmHere && tv.own.owntv.ui.theme.MotionPrefs.smoothPlayer &&
        tv.own.owntv.features.shell.components.TvBoxPanels.previewRect != null
    val growingFull = TvBoxNav && playerMode == PlayerMode.FULLSCREEN && !fullSettled && growsFromPreview
    val exitPlayerNow = {
        collapsingFull = false
        // Flush the resume position BEFORE the stream is torn down — stop() drops the loaded item's
        // identity, after which neither view model can tell the position was theirs. Both calls are
        // no-ops unless the player is on that section's item.
        movieVm.saveProgressNow()
        seriesVm.saveEpisodeProgressNow()
        resumeVideo() // restore mpv `vid=auto` before stop so the next played item isn't left video-less
        playerMode = PlayerMode.NONE
        showChannelList = false
        showHistoryList = false
        liveVm.hideCategoryBrowser()
        if (zapSource == MainSection.LIVE_TV) liveVm.leftFullscreen()
        liveVm.onFullscreenExited() // no longer full-screen on ExoPlayer → let the preview re-take the engine
        player.stop()
        subtitleController.clear() // leaving the player drops the OpenSubtitles item context
        if (selectedSection != MainSection.LIVE_TV) liveVm.clearLiveOnExo()
        restoreFocus = true
        // TV-box channels: the screen takes its focus back itself (restoreFocus); focusing the rail here
        // would open the side menu for a beat and close it again, a flash on every exit from full screen.
        // Search and Sports take their focus back themselves (to the row that was opened): the rail stays shut.
        // The settings sheet keeps its focus too when the docked picture beside it closes.
        val inSettings = selectedSection == MainSection.SETTINGS || selectedSection == MainSection.MORE
        val keepsFocus = inSettings && !miniHasFocus
        miniHasFocus = false
        if (!keepsFocus) {
            if (!(TvBoxNav && (selectedSection == MainSection.LIVE_TV || selectedSection == MainSection.SEARCH || selectedSection == MainSection.SPORTS))) focusRail()
        }
        Unit
    }
    // A playlist removed (or switched off) while one of its channels plays: the picture stops with it, instead of
    // playing on from a source that is no longer there.
    LaunchedEffect(playlists, watchingSourceId) {
        val id = watchingSourceId ?: return@LaunchedEffect
        if (playlists.isNotEmpty() && playlists.none { it.id == id }) exitPlayerNow()
    }
    val exitPlayer = {
        // Only the Live TV screen has a preview to shrink into; from Search or Sports the picture simply closes.
        if (TvBoxNav && playerMode == PlayerMode.FULLSCREEN && selectedSection == MainSection.LIVE_TV && tv.own.owntv.features.shell.components.TvBoxPanels.previewRect != null) collapsingFull = true
        else exitPlayerNow()
    }
    androidx.compose.runtime.SideEffect { bridgeExit[0] = exitPlayer }
    LaunchedEffect(menuAfterExit) {
        if (!menuAfterExit || playerMode != PlayerMode.FULLSCREEN) return@LaunchedEffect
        kotlinx.coroutines.delay(MenuAfterExitMs)
        exitPlayer()
    }
    LaunchedEffect(playerMode, menuAfterExit) {
        if (!menuAfterExit || playerMode != PlayerMode.NONE) return@LaunchedEffect
        kotlinx.coroutines.delay(MenuAfterExitMs)
        focusRail()
        menuAfterExit = false
    }
    /**
     * Turn the channel on screen into tile 1 of the grid, with [extra] filling the tiles after it.
     *
     * The fullscreen stream is stopped first, always: tile 1 opens an engine of its own, and a
     * playlist that allows two streams would otherwise be asked for three.
     */
    val openMultiview = { first: tv.own.owntv.core.database.entity.ChannelEntity?,
                          extra: List<tv.own.owntv.core.database.entity.ChannelEntity> ->
        liveVm.clearLiveOnExo()
        player.stop()
        val state = tv.own.owntv.features.multiview.MultiviewState(
            pool = enginePool,
            registry = streamRegistry,
            live = liveVm,
            maxTiles = multiviewTileCount,
        )
        var tile = 0
        first?.let { state.fill(tile++, it) }
        // Channels kept with "Add to Multiview" grow the grid as they are placed, up to the ceiling —
        // the user asked for these by name, so they are the one case that sizes the grid itself.
        extra.filter { it.id != first?.id }.forEach { channel ->
            if (tile >= state.tiles.size) state.addTile()
            if (tile < state.tiles.size) state.fill(tile++, channel)
        }
        liveVm.clearMultiviewSelection()
        state
    }

    // Something else asks for the picture (a reminder, the bot, a launcher tile): the grid goes first. It is drawn
    // over the player and holds the connections, so the channel would have opened unseen under it, or not at all.
    fun leaveMultiview() {
        val grid = multiview ?: return
        grid.releaseAll()
        multiview = null
        multiviewPickFor = null
        exitPlayerNow()
    }

    // The sleep timer's "stop" on a television. Closing the player alone is not a stop here: a
    // live channel carries on in the preview pane, and a Multiview grid is not the player at all. So
    // all three go, in the order Multiview's own Back uses, and the preview last.
    val sleepTimer = koinInject<tv.own.owntv.player.SleepTimer>()
    val stopForSleep by rememberUpdatedState {
        multiview?.let { grid ->
            grid.releaseAll()
            multiview = null
            multiviewPickFor = null
        }
        if (playerMode != PlayerMode.NONE) exitPlayer()
        liveVm.stopPreview()
    }
    DisposableEffect(sleepTimer) {
        sleepTimer.stopPlayback = { stopForSleep() }
        onDispose { sleepTimer.stopPlayback = null }
    }
    // The kept selection is spent the moment a channel actually starts playing full screen: that
    // press is the "and now open it" the plan describes, and nothing else in the app claims it.
    LaunchedEffect(playerMode, previewChannel?.id, multiviewSelection.size) {
        if (multiviewEnabled &&
            multiview == null &&
            multiviewSelection.isNotEmpty() &&
            playerMode == PlayerMode.FULLSCREEN &&
            zapSource == MainSection.LIVE_TV &&
            previewChannel != null
        ) {
            multiview = openMultiview(previewChannel, multiviewSelection)
        }
    }

    val dockPlayer = {
        resumeVideo()
        playerMode = PlayerMode.MINI
        restoreFocus = true
        focusRail()
        Unit
    }

    // What is on screen, to open again at the same moment on the way back when its picture is closed, not docked.
    fun pictureToReturnTo(): LeftPicture? {
        val source = zapSource ?: return null
        val replay: (suspend () -> Boolean)? = when (source) {
            // Its archive goes on where it was left, the live picture is tuned again.
            MainSection.LIVE_TV -> previewChannel?.takeIf { !catchupActive }?.let { ch ->
                replayOf { liveVm.returnTo(ch); liveVm.opensHere(ch) }
            }
            MainSection.MOVIES -> movieVm.leftOff()
            MainSection.SERIES -> seriesVm.leftOff()
            MainSection.RECORDINGS -> recordingsDoor.replay?.let { play ->
                val at = player.position.value
                replayOf { play(at); true }
            }
            else -> null
        }
        // A film found in Search closes back into Search; a channel, always into the channels.
        val over = selectedSection in PictureReturn.overPicture
        val from = if (source == MainSection.LIVE_TV || over) source else selectedSection
        return replay?.let { LeftPicture(from, source, it) }
    }

    // Settings (or More) over the picture: it waits in its corner and Back brings it to full screen again. With the
    // mini player off it stops, and Back opens it again.
    val leavePictureFor = { section: MainSection ->
        if (miniOff) {
            pictureReturn.closedFor(section, pictureToReturnTo())
            exitPlayerNow()
        } else {
            dockPlayer()
            pictureReturn.dockedFor(section)
        }
    }
    val leavePicture = { if (miniOff) exitPlayerNow() else dockPlayer() }
    // Switched off while a picture is in the corner: it closes there and then.
    LaunchedEffect(miniOff, playerMode) {
        if (!miniOff || playerMode != PlayerMode.MINI) return@LaunchedEffect
        pictureReturn.closeDocked(pictureToReturnTo())
        exitPlayerNow()
    }
    // "Who's watching?" stops everything: a player mode left behind came back as an empty black window.
    val switchProfile = {
        if (playerMode != PlayerMode.NONE) exitPlayerNow()
        pictureReturn.forget()
        onSwitchProfile()
    }

    val outOfMore = if (TvBoxNav) MainSection.LIVE_TV else MainSection.HOME

    // Back out of a section opened over the picture. False when nothing waits there.
    fun returnToPicture(): Boolean {
        if (!pictureReturn.leadsBack(selectedSection)) return false
        // Nothing to open again when the picture waits in its corner: the channels bring it back.
        val left = pictureReturn.takeClosed()
        restoreFocus = true
        onSelectSection(left?.from ?: MainSection.LIVE_TV)
        if (left != null) {
            scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                // The section change stops the channels' preview, and mpv with it: a film starts after that.
                if (left.source != MainSection.LIVE_TV) repeat(SECTION_SETTLE_FRAMES) { withFrameNanos { } }
                if (left.replay()) openFullscreen(left.source)
            }
        }
        return true
    }

    // From the list back to the channel that was on, in one press.
    fun backToWatching(): Boolean {
        val inList = playerMode == PlayerMode.NONE && selectedSection == MainSection.LIVE_TV
        val channel = liveVm.returnChannel()?.takeIf { inList } ?: return false
        liveVm.returnTo(channel)
        if (liveVm.opensHere(channel)) openFullscreen(MainSection.LIVE_TV)
        return true
    }

    // Settings are reached through More, so Back goes there; opened from the picture, it goes back to the picture.
    val leaveSettings = {
        if (!returnToPicture()) {
            restoreFocus = true
            onSelectSection(if (drmDesign) MainSection.LIVE_TV else MainSection.MORE)
        }
    }

    val openLite = {
        if (!returnToPicture()) {
            restoreFocus = true
            onSelectSection(MainSection.LIVE_TV)
        }
    }

    // Switch the current stream to audio-only and surface the now-playing bar in the top bar. Stop the
    // video decoder FIRST, then drop the video surface by leaving FULLSCREEN/MINI.
    val toAudioMode = {
        (if (liveOnExo) liveVm.previewEngine else mpvEngine).enterAudioOnly()
        playerMode = PlayerMode.AUDIO
        restoreFocus = true
        focusRail()
        Unit
    }

    // Whichever engine is on the speaker right now — what the rail item pictures and what the media
    // keys act on while the window is docked.
    val dockedEngine = if (liveOnExo) liveVm.previewEngine else mpvEngine
    val dockedPlaying by dockedEngine.isPlaying.collectAsStateWithLifecycle()
    val nowPlayingRail = when (playerMode) {
        PlayerMode.MINI, PlayerMode.AUDIO -> tv.own.owntv.features.shell.components.NowPlayingRail(
            // Only a live channel has a logo to show; a movie or an episode falls back to the play mark.
            logoUrl = if (zapSource == MainSection.LIVE_TV) previewChannel?.displayLogoUrl else null,
            audioMode = playerMode == PlayerMode.AUDIO,
            playing = dockedPlaying,
        )
        else -> null
    }
    // Auto-hide: once focus has been in the content for the chosen delay, the capsule slides away.
    var railIdleHidden by remember { mutableStateOf(false) }
    // Focus on a top-right pill (reached from the rail) is not "in the rail": the rail closes, so its
    // scrim never covers the pill that holds focus.
    var clusterFocused by remember { mutableStateOf(false) }
    val railHasFocus = focusedLayer == ShellLayer.SIDEBAR && !clusterFocused
    // Whether the rail *looks* focused. Focus also lands on the rail by itself — for a moment while a
    // page swaps, or for as long as a series is still loading and has nothing to focus — and showing
    // those visits opened the floating rail and restarted its hide delay, so it popped up on every
    // page (#7.1). So a visit opens it only when it was meant: within [RAIL_KEY_WINDOW_MS] of ◀ / ▶ or
    // of [focusRail], or once a key is pressed while the rail holds focus.
    var railFocused by remember { mutableStateOf(false) }
    // Keyed on [railKeyAt] too: at start-up focus already counts as on the rail before [focusRail] runs.
    LaunchedEffect(railHasFocus, railKeyAt) {
        railFocused = railHasFocus && android.os.SystemClock.uptimeMillis() - railKeyAt <= RAIL_KEY_WINDOW_MS
    }
    // The player's menu closes with the focus that left it (▶ back to the categories, Back, a pick).
    LaunchedEffect(railFocused, menuPending) { if (!railFocused && !menuPending) playerMenuOpen = false }
    LaunchedEffect(railFocused, navStyle, navHideAfterMs) {
        railIdleHidden = false
        if (navStyle == tv.own.owntv.core.settings.SettingsRepository.NavStyle.FLOATING && !railFocused) {
            kotlinx.coroutines.delay(navHideAfterMs.toLong())
            railIdleHidden = true
        }
    }
    // Docked always shows its Size; Floating rests as the capsule, opens at its Size while it holds
    // focus and hides once focus has been in the content for the delay. Compact stays the capsule —
    // except Docked + Compact with Widen on focus, which opens at that size over the content (the content
    // keeps the compact room, so nothing behind it moves).
    val widenDocked = navStyle == tv.own.owntv.core.settings.SettingsRepository.NavStyle.DOCKED && navSize == tv.own.owntv.core.settings.SettingsRepository.NavSize.COMPACT && navWiden != null && railFocused
    val railSize = if (widenDocked) navWiden ?: navSize else navSize
    // A tap beside the open TV-box menu closes it even where touch mode keeps focus on it; the next ◀ / ▶
    // (a new rail key time) opens it again.
    var menuTappedAway by remember { mutableStateOf(false) }
    LaunchedEffect(railKeyAt) { menuTappedAway = false }
    val railState = when {
        // As TV boxes do it: no side menu on screen until ◀ brings focus to it.
        // Opens in the very frame focus reaches it after ◀, not one effect later: the frame in between showed
        // nothing lit and the screen moved after it, which read as a jerk with a dark flash.
        TvBoxNav -> if (tvBoxMenuOpen(railFocused, railHasFocus, railKeyAt) && !menuTappedAway) {
            tv.own.owntv.features.shell.components.RailState.OPEN
        } else {
            tv.own.owntv.features.shell.components.RailState.HIDDEN
        }
        widenDocked -> tv.own.owntv.features.shell.components.RailState.OPEN
        navStyle == tv.own.owntv.core.settings.SettingsRepository.NavStyle.DOCKED -> tv.own.owntv.features.shell.components.RailState.PINNED
        railFocused -> tv.own.owntv.features.shell.components.RailState.OPEN
        railIdleHidden -> tv.own.owntv.features.shell.components.RailState.HIDDEN
        else -> tv.own.owntv.features.shell.components.RailState.CAPSULE
    }
    // The open TV-box menu's width, by which the screen moves right while it is open.
    val menuPushTarget = if (TvBoxNav && railState == tv.own.owntv.features.shell.components.RailState.OPEN) {
        tv.own.owntv.features.shell.components.tvBoxMenuWidth(navSize)
    } else {
        0.dp
    }
    androidx.compose.runtime.SideEffect {
        tv.own.owntv.features.shell.components.TvBoxPanels.menuWidth = menuPushTarget
    }
    // Eased; read only inside layer and placement lambdas, so a step redraws layers, never recomposes.
    val menuPushEased by androidx.compose.animation.core.animateDpAsState(
        menuPushTarget,
        androidx.compose.animation.core.tween(
            tv.own.owntv.ui.theme.MotionPrefs.layerMs(MENU_PUSH_MS),
            easing = androidx.compose.animation.core.FastOutSlowInEasing,
        ),
        label = "menuPush",
    )
    // With animations off (or held back on a struggling box) the screen moves in the same frame the menu
    // appears; an animation of no length still landed a frame late.
    // A weak box moves it too, briefly: the push is a layer offset, so it costs no layout.
    val menuPush = if (tv.own.owntv.ui.theme.MotionPrefs.layerMs(MENU_PUSH_MS) > 0) menuPushEased else menuPushTarget
    // The playlist chip reflects the active filter: "All playlists" when none is chosen (id <= 0), the
    // chosen playlist's name otherwise. With a single playlist there's nothing to switch, so just its name.
    val playlistLabel = when {
        choosable.size <= 1 -> sourceSummary ?: noSourceLabel
        activePlaylistId <= 0L -> stringResource(R.string.content_all_playlists)
        else -> choosable.firstOrNull { it.id == activePlaylistId }?.name ?: (sourceSummary ?: noSourceLabel)
    }
    // OK on the rail item moves focus INTO the window (it is not a section and navigates nowhere).
    val enterNowPlaying = {
        when (playerMode) {
            PlayerMode.MINI -> runCatching { miniEntryFocus.requestFocus() }
            PlayerMode.AUDIO -> runCatching { audioEntryFocus.requestFocus() }
            else -> Unit
        }
        Unit
    }
    // Long-press Back toggles: into the window, and back out to the control you came from.
    val toggleNowPlayingFocus = {
        if (miniHasFocus) runCatching { shellContentFocus.requestFocus() } else enterNowPlaying()
        Unit
    }

    val continueLastWatched = {
        if (continueTarget != null) {
            scope.launch {
                val target = homeVm.continueNow() ?: return@launch
                homeVm.stopPreview()
                when (target.kind) {
                    tv.own.owntv.features.home.ContinueKind.LIVE ->
                        if (liveVm.goOnWatching(target.channelId)) openFullscreen(MainSection.LIVE_TV)
                    tv.own.owntv.features.home.ContinueKind.MOVIE ->
                        if (movieVm.playByIdAsync(target.movieId, target.positionMs) && !movieVm.externalPlayerOn.value) openFullscreen(MainSection.MOVIES)
                    tv.own.owntv.features.home.ContinueKind.EPISODE ->
                        if (seriesVm.playFromHomeAsync(target.seriesId, target.episodeId, target.positionMs) && !seriesVm.externalPlayerOn.value) openFullscreen(MainSection.SERIES)
                }
            }
        }
        Unit
    }
    // Settings open on the same sheet from the menu, the player's tile and the remote; the DRM design has only the one.
    val settingsDoor = if (drmDesign) MainSection.SETTINGS else MainSection.MORE
    // The search opened by a key, a tile or the menu starts empty.
    val freshSearch = {
        searchVm.setQuery("")
        trendingSearchActive = false
        restoreTrendingSearchFocus = false
    }
    val openShortcutSection: (MainSection) -> Unit = { asked ->
        val section = MainSection.shownFor(asked, visibleSections)
        if (playerMode == PlayerMode.FULLSCREEN) {
            val live = zapSource == MainSection.LIVE_TV
            // A film docked for another section plays on in its corner there; closed, Back opens it again.
            val waits = live || miniOff || section == MainSection.MORE || section == MainSection.SETTINGS
            val toChannels = live && section == MainSection.LIVE_TV
            if (waits && !toChannels && section != selectedSection) leavePictureFor(section) else leavePicture()
        }
        if (section == MainSection.SEARCH) freshSearch()
        onSelectSection(section)
        // A shortcut may be fired by a control inside the destination being replaced (most notably
        // Settings). Once that screen leaves composition its focused node disappears, so hand focus
        // to the persistent sidebar after the new destination has rendered.
        scope.launch {
            withFrameNanos { }
            focusRail()
        }
    }
    val dispatchRemoteShortcut: (RemoteShortcutAction) -> Unit = { action ->
        when (action) {
            RemoteShortcutAction.OPEN_HOME -> openShortcutSection(MainSection.HOME)
            RemoteShortcutAction.OPEN_LIVE_TV -> openShortcutSection(MainSection.LIVE_TV)
            RemoteShortcutAction.OPEN_MOVIES -> openShortcutSection(MainSection.MOVIES)
            RemoteShortcutAction.OPEN_SERIES -> openShortcutSection(MainSection.SERIES)
            RemoteShortcutAction.OPEN_LIBRARY -> openShortcutSection(MainSection.KINO)
            RemoteShortcutAction.OPEN_RECORDINGS -> openShortcutSection(MainSection.RECORDINGS)
            RemoteShortcutAction.OPEN_GUIDE -> openShortcutSection(MainSection.EPG)
            RemoteShortcutAction.OPEN_SEARCH -> openShortcutSection(MainSection.SEARCH)
            RemoteShortcutAction.OPEN_SETTINGS -> openShortcutSection(settingsDoor)
            RemoteShortcutAction.OPEN_PROFILE_SWITCHER -> switchProfile()
            // With one playlist there is nothing to pick, and the picture stays as it is.
            RemoteShortcutAction.OPEN_PLAYLIST_SWITCHER -> if (choosable.size > 1) {
                if (playerMode == PlayerMode.FULLSCREEN) leavePicture()
                showPlaylistPicker = true
            }
            RemoteShortcutAction.CONTINUE_LAST_WATCHED -> continueLastWatched()
            RemoteShortcutAction.FOCUS_NOW_PLAYING -> enterNowPlaying()
            RemoteShortcutAction.EXPAND_NOW_PLAYING ->
                if (playerMode == PlayerMode.MINI || playerMode == PlayerMode.AUDIO) expandPlayer()
                else backToWatching()
            // Asked for by name, as from a channel's menu: with the mini player switched off the key did nothing.
            RemoteShortcutAction.ENTER_MINI_PLAYER -> if (playerMode == PlayerMode.FULLSCREEN) {
                scope.launch {
                    settingsRepo.turnMiniPlayerOn { miniStyle == MiniPlayerStyle.OFF }
                    if (playerMode == PlayerMode.FULLSCREEN) dockPlayer()
                }
            }
            RemoteShortcutAction.ENTER_AUDIO_MODE -> if (playerMode == PlayerMode.FULLSCREEN || playerMode == PlayerMode.MINI) toAudioMode()
            RemoteShortcutAction.PLAY_PAUSE -> if (playerMode != PlayerMode.NONE) dockedEngine.togglePlayPause()
            RemoteShortcutAction.RETURN_TO_LIVE -> if (playerMode != PlayerMode.NONE && zapSource == MainSection.LIVE_TV && timeshifted) liveVm.goToLive()
            RemoteShortcutAction.PREVIOUS_CHANNEL -> if (playerMode != PlayerMode.NONE && zapSource == MainSection.LIVE_TV) liveVm.previousChannel()
            RemoteShortcutAction.TOGGLE_MUTE -> if (playerMode != PlayerMode.NONE) dockedEngine.toggleMute()
            // The jobs of a list and of the full-screen player: each does its own.
            else -> Unit
        }
    }
    val latestRemoteShortcutDispatch by rememberUpdatedState(dispatchRemoteShortcut)
    // The Telegram remote: a channel picked in the bot opens full screen, as from a launcher tile.
    LaunchedEffect(Unit) {
        tv.own.owntv.features.remote.RemoteShellRequests.play.collect { channel ->
            onSelectSection(MainSection.LIVE_TV)
            if (!liveVm.isVisibleToActiveProfile(channel)) return@collect
            leaveMultiview()
            liveVm.watchFullscreen(channel, emptyList())
            if (liveVm.opensHere(channel)) openFullscreen(MainSection.LIVE_TV)
        }
    }
    LaunchedEffect(Unit) {
        tv.own.owntv.features.remote.RemoteShellRequests.shortcut.collect { action ->
            leaveMultiview()
            latestRemoteShortcutDispatch(action)
        }
    }
    val hasLibrary = MainSection.KINO in visibleSections
    val remoteShortcutEnvironment = remember(remoteShortcutsEnabled, remoteShortcutBindings, hasLibrary) {
        RemoteShortcutEnvironment(
            enabled = remoteShortcutsEnabled,
            bindings = remoteShortcutBindings,
            dispatch = { action -> latestRemoteShortcutDispatch(action) },
            hasLibrary = hasLibrary,
        )
    }

    LaunchedEffect(sidebarFocus) {
        tv.own.owntv.core.util.Perf.stamp("shell-composed")
        withFrameNanos { }
        focusRail()
    }

    LaunchedEffect(pendingDeepLink, activeProfileId) {
        val deepLink = pendingDeepLink ?: return@LaunchedEffect
        val pid = activeProfileId ?: return@LaunchedEffect
        if (pid < 0) return@LaunchedEffect
        leaveMultiview()
        when (deepLink) {
            LauncherDeepLink.OpenLiveSection -> {
                onSelectSection(MainSection.LIVE_TV)
                onDeepLinkConsumed()
            }
            else -> when (val launch = launcherIntegrationRepository.resolveLaunch(pid, deepLink)) {
                is LauncherLaunch.Movie -> {
                    onSelectSection(MainSection.MOVIES)
                    movieVm.play(launch.movie, launch.startPositionMs)
                    openFullscreen(MainSection.MOVIES)
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Episode -> {
                    onSelectSection(MainSection.SERIES)
                    seriesVm.playEpisodeQueue(launch.show, launch.queue, launch.episode, launch.startPositionMs)
                    openFullscreen(MainSection.SERIES)
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Live -> {
                    onSelectSection(MainSection.LIVE_TV)
                    // A link from outside opens only what the lists show this profile: a channel hidden, or
                    // behind the 18+ lock or a kids profile, does not play because another app asked for it.
                    if (liveVm.isVisibleToActiveProfile(launch.channel)) {
                        // A launcher tile has no browse rail, so arm the channel's provider context before
                        // opening the player. A bare ensurePlaying() leaves CH+/CH- with no list to step through.
                        liveVm.watchFullscreen(launch.channel, emptyList())
                        if (liveVm.opensHere(launch.channel)) openFullscreen(MainSection.LIVE_TV)
                    }
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Series -> {
                    onSelectSection(MainSection.SERIES)
                    seriesVm.openSeries(launch.show)
                    onDeepLinkConsumed()
                }
                null -> {
                    onDeepLinkConsumed()
                }
            }
        }
    }

    // Stop a leftover live preview when you leave the Live section or the Guide, which previews through it
    // too (but never while fullscreen/mini plays).
    // The preview runs on the ExoPlayer live engine, not mpv: stopping only mpv here (as when the preview
    // was mpv) left it decoding and holding a provider connection after a shortcut or deep link out.
    // TV-box style there is no Home screen: the channels are the home.
    LaunchedEffect(selectedSection) {
        if (TvBoxNav && selectedSection in tv.own.owntv.features.shell.components.TvBoxHiddenSections) onSelectSection(MainSection.LIVE_TV)
    }
    val sectionBefore = remember { arrayOf(selectedSection) }
    LaunchedEffect(selectedSection, playerMode) {
        val from = sectionBefore[0]
        sectionBefore[0] = selectedSection
        // TV-box style Settings is a sheet over the channels screen: the preview behind it keeps playing.
        val settingsOverLive = TvBoxNav && (selectedSection == MainSection.MORE || selectedSection == MainSection.SETTINGS)
        if (selectedSection != MainSection.LIVE_TV && selectedSection != MainSection.EPG && !settingsOverLive && playerMode == PlayerMode.NONE) {
            // A row of the guide is only looked at: it is not the channel to come back to.
            if (from == MainSection.EPG) liveVm.stopPreview() else liveVm.leaveList()
        }
        if (selectedSection != MainSection.HOME || playerMode != PlayerMode.NONE) homeVm.stopPreview()
    }

    LaunchedEffect(selectedSection, playerMode, activeProfileId, activePlaylistId) {
        if (selectedSection == MainSection.HOME && playerMode == PlayerMode.NONE && (activeProfileId?.let { it >= 0 } == true)) {
            homeVm.refresh(activeProfileId)
        }
    }

    // The section a Search result opened ("Go to"), so the first Back there returns to Search. Leaving
    // that section any other way forgets it. The series page closes itself on Back (its own handler),
    // so for a series the return follows the show closing.
    fun returnToSearch() {
        searchReturn = null
        if (returnsTo == MainSection.KINO) restoreFocus = true
        onSelectSection(returnsTo)
    }
    LaunchedEffect(selectedSection) {
        if (selectedSection != returnsTo && selectedSection != searchReturn) searchReturn = null
    }
    val openedSeries by seriesVm.openedSeries.collectAsStateWithLifecycle()
    LaunchedEffect(openedSeries == null) {
        if (openedSeries == null && searchReturn == MainSection.SERIES && selectedSection == MainSection.SERIES) returnToSearch()
    }

    var lastBackAt by remember { mutableLongStateOf(0L) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val pressBackAgain = androidx.compose.ui.res.stringResource(R.string.shell_press_back_again)
        fun closeMenuToContent() {
        if (playerMode == PlayerMode.FULLSCREEN) { runCatching { playerFocus.requestFocus() }; return }
        val entry = when (selectedSection) {
            MainSection.HOME -> homeEntry
            MainSection.EPG, MainSection.LIVE_TV -> guideEntry
            MainSection.MOVIES, MainSection.SERIES, MainSection.KINO -> vodEntry
            MainSection.RECORDINGS -> recordingsEntry
            MainSection.MORE -> moreEntry
            MainSection.SPORTS -> sportsEntry
            else -> null
        }
        if (entry?.invoke() != true) runCatching { contentAreaFocus.requestFocus() }
    }
    // TV-box look: the screen, not the menu, has focus when the app opens and after a menu item is chosen.
    // The new screen registers its entry a frame or two after it composes, so this asks a few times.
    var contentFocusPending by remember { mutableStateOf(TvBoxNav) }
    LaunchedEffect(contentFocusPending, selectedSection) {
        if (!contentFocusPending) return@LaunchedEffect
        repeat(ContentFocusTries) {
            kotlinx.coroutines.delay(ContentFocusStepMs)
            val entry = when (selectedSection) {
                MainSection.HOME -> homeEntry
                MainSection.EPG, MainSection.LIVE_TV -> guideEntry
                MainSection.SPORTS -> sportsEntry
                MainSection.RECORDINGS -> recordingsEntry
                MainSection.MORE -> moreEntry
                MainSection.KINO -> vodEntry
                else -> null
            }
            if (entry?.invoke() == true) { contentFocusPending = false; return@LaunchedEffect }
        }
        // The settings sheet takes focus itself. Asked for here three seconds later, it was taken from the field the
        // viewer was already typing in, and the keyboard closed.
        if (selectedSection != MainSection.SETTINGS) runCatching { contentAreaFocus.requestFocus() }
        contentFocusPending = false
    }
    val openPlayerMenu = {
        playerMenuOpen = true
        menuPending = true
        scope.launch {
            // The panels stay, so the menu can take focus at once; ask until it has it.
            var tries = 0
            while (focusedLayer != ShellLayer.SIDEBAR && tries++ < 12) {
                focusRail()
                kotlinx.coroutines.delay(90)
            }
            menuPending = false
        }
        Unit
    }
    // The recordings are no menu item: Back leads to where they were opened from.
    var recordingsFrom by rememberSaveable { mutableStateOf(MainSection.SETTINGS) }
    LaunchedEffect(selectedSection) {
        // Settings opened over a recording that comes back to them is no place they were opened from.
        val passing = pictureReturn.closed?.from == MainSection.RECORDINGS
        if (selectedSection != MainSection.RECORDINGS && !passing) recordingsFrom = selectedSection
    }
    val openRecordings by rememberUpdatedState<() -> Unit> {
        // Over the picture they open as Settings do: it waits in its corner and Back brings it to full screen again.
        if (playerMode == PlayerMode.FULLSCREEN) {
            playerMenuOpen = false
            showChannelList = false
            showHistoryList = false
            liveVm.hideCategoryBrowser()
            leavePictureFor(MainSection.RECORDINGS)
        }
        contentFocusPending = true
        onSelectSection(MainSection.RECORDINGS)
    }
    androidx.compose.runtime.SideEffect { recordingsDoor.onOpen = { openRecordings() } }
    fun leaveRecordings() {
        if (returnToPicture()) return
        if (recordingsFrom == MainSection.SETTINGS) {
            settingsStart = tv.own.owntv.features.shell.components.SettingsStart.watching()
            recordingsDoor.returning = true
        } else {
            restoreFocus = true
        }
        onSelectSection(recordingsFrom)
    }
    BackHandler {
        when {
            playerMode == PlayerMode.FULLSCREEN -> exitPlayer()
            showAvatarPicker -> showAvatarPicker = false
            showPlaylistPicker -> showPlaylistPicker = false
            showExit -> showExit = false
            // Settings is reached through More now, so Back out of its root goes back there — one
            // level out, not two. `SettingsScreen` passes its own `onBack` for the same purpose, but
            // its root handler does not always win against this one, which left Back looking dead on
            // the first press: the fallback below simply moved focus to the rail and nothing else
            // happened. Handled here as well so the answer is the same whichever handler fires; a
            // sub-screen of Settings still wins, because its handler is composed deeper than this.
            selectedSection == MainSection.SETTINGS -> leaveSettings()
            // Reached from a Search result: Back returns to Search once, its query, tab and row kept.
            searchReturn == selectedSection && focusedLayer != ShellLayer.SIDEBAR -> returnToSearch()
            // TV-box style: Back on the open menu closes it (focus back to the screen); on the screen it asks to exit.
            TvBoxNav && focusedLayer == ShellLayer.SIDEBAR -> closeMenuToContent()
            // Opened over the picture: Back returns to the channel that was on.
            TvBoxNav && pictureReturn.leadsBack(selectedSection) -> returnToPicture()
            selectedSection == MainSection.RECORDINGS -> leaveRecordings()
            // TV-box style: Back from anything but the channels goes to the channels; there, a second
            // Back within two seconds leaves the app (no question asked).
            // The guide opened from the side menu: Back returns to the menu it came from, always.
            TvBoxNav && selectedSection == MainSection.EPG -> focusRail()
            TvBoxNav && selectedSection != MainSection.LIVE_TV -> { restoreFocus = true; onSelectSection(MainSection.LIVE_TV) }
            TvBoxNav -> {
                val now = android.os.SystemClock.uptimeMillis()
                val answer = listBack(now - lastBackAt, ExitBackWindowMs, backToChannel) {
                    liveVm.returnChannel()?.let(liveVm::opensHere) == true && backToWatching()
                }
                if (answer == ListBack.CLOSE_APP) context.findActivity()?.finish()
                // TO_CHANNEL: back to what was on, the channel or its archive at the same minute, and nothing more.
                else if (answer == ListBack.ASK_AGAIN) {
                    lastBackAt = now
                    // The cursor goes to the channel that was on, wherever it had wandered: OK opens it again.
                    val back = liveVm.returnChannel().takeIf { playerMode == PlayerMode.NONE }
                    back?.let(liveVm::showInList)
                    val hint = back?.let { context.resources.getString(R.string.live_return_hint, it.name) }
                    tv.own.owntv.ui.components.TvNotices.show(pressBackAgain, hint, 2_000L)
                }
            }
            focusedLayer == ShellLayer.SIDEBAR -> showExit = true
            else -> focusRail()
        }
    }

    // The finger's buttons and swipes do what the arrows do.
    androidx.compose.runtime.SideEffect {
        val inSettings = selectedSection == MainSection.MORE || selectedSection == MainSection.SETTINGS
        val full = playerMode == PlayerMode.FULLSCREEN
        tv.own.owntv.features.touch.TouchNav.actions = tv.own.owntv.features.touch.TouchActions(
            menu = {
                when {
                    focusedLayer == ShellLayer.SIDEBAR && !full -> closeMenuToContent()
                    full -> openPlayerMenu()
                    else -> focusRail()
                }
            },
            settings = {
                if (full) leavePictureFor(MainSection.MORE)
                // Pressed again, it closes them: nothing deeper in Settings can keep the finger there.
                val closes = inSettings && !full
                if (!closes || !returnToPicture()) {
                    tv.own.owntv.features.shell.components.TvBoxPanels.closeBeside++
                    contentFocusPending = true
                    onSelectSection(if (closes) MainSection.LIVE_TV else MainSection.MORE)
                }
            },
            closeSide = {
                if (focusedLayer == ShellLayer.SIDEBAR) closeMenuToContent()
                else tv.own.owntv.features.shell.components.TvBoxPanels.closeBeside++
            },
        ).takeUnless { drmHere }
    }
    DisposableEffect(Unit) { onDispose { tv.own.owntv.features.touch.TouchNav.actions = null } }

    // With Glass on, the shell's own base paints must be transparent so the background (rendered in
    // MainActivity behind this shell) shows through the gaps between and around panels. Solid otherwise.
    // TV-box dark look: the whole screen is the side menu's grey, not black, so the panels and the page are one surface.
    val darkTvBox = TvBoxNav && !tv.own.owntv.ui.theme.LocalStagePalette.current.isLight
    // An assistant's picture behind the whole app must show: the shell's own base paints nothing then.
    val artBehind = tv.own.owntv.features.sdui.rememberSduiScreen("shell")?.has("behind") == true
    val shellBase = when {
        LocalGlass.current.enabled || artBehind -> Color.Transparent
        darkTvBox -> tv.own.owntv.features.shell.components.TvBoxMenuFill
        else -> tv.own.owntv.ui.theme.LocalStagePalette.current.page
    }

    // Long-press Back (the second way in). Deliberately timed from the FIRST KeyDown rather than counted from
    // key repeats: several TVs re-fire KeyDown while a key is held, so a repeat-counting version fires
    // the long-press the instant Back is touched. Short Back is never consumed, so every existing Back
    // handler — HUD hide, search clear, dialog dismiss, direct-tune cancel — behaves exactly as before.
    val backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    var backHoldJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var backLongFired by remember { mutableStateOf(false) }
    var shortcutKeyCode by remember { mutableStateOf(android.view.KeyEvent.KEYCODE_UNKNOWN) }
    var shortcutLongFired by remember { mutableStateOf(false) }
    var shortcutHoldJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val longPressBackArmed = playerMode == PlayerMode.MINI && !showExit && !showAvatarPicker && !showPlaylistPicker
    // Media keys (the third way in) act on the docked window wherever focus is — but only if nothing nearer
    // claimed them first, which is why this is a bubbling handler: a focused browse list still gets its
    // CH+/CH− paging, and the full-screen HUD still owns zapping.
    val dockedZap: ((Int) -> Unit)? = when {
        playerMode != PlayerMode.MINI -> null
        zapSource == MainSection.LIVE_TV && liveCanZap && (liveOnExo || player.isLiveContent) -> liveVm::zap
        else -> null
    }

    CompositionLocalProvider(
        LocalRemoteShortcuts provides remoteShortcutEnvironment,
        LocalRecordingsDoor provides recordingsDoor,
        LocalMiniPlayerDoor provides rememberMiniPlayerDoor(settingsRepo, miniOff) { channel ->
            val full = playerMode == PlayerMode.FULLSCREEN
            liveVm.returnTo(channel)
            if (liveVm.opensHere(channel)) {
                openFullscreen(MainSection.LIVE_TV)
                // From the channels the focus stays on its row.
                if (full) dockPlayer() else playerMode = PlayerMode.MINI
            }
        },
        tv.own.owntv.player.LocalSettingsDoor provides {
            if (playerMode == PlayerMode.FULLSCREEN) leavePictureFor(MainSection.SETTINGS)
            onSelectSection(MainSection.SETTINGS)
        },
        LocalTitleDoor provides shellTitleDoor(movieVm, seriesVm) { section ->
            if (playerMode == PlayerMode.FULLSCREEN) exitPlayerNow()
            restoreFocus = true
            onSelectSection(section)
        },
        tv.own.owntv.features.shell.components.LocalClockWeather provides (weatherInfo to weatherFahrenheit),
        tv.own.owntv.ui.components.LocalChannelSpinner provides channelSpinner,
    ) {
    Box(
        modifier = modifier.fillMaxSize().then(Modifier.shellFill(shellBase))
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) {
                    if (e.key == Key.DirectionLeft || e.key == Key.DirectionRight) railKeyAt = android.os.SystemClock.uptimeMillis()
                    // A key pressed on the rail is the user using it, however focus got there.
                    if (railHasFocus) railFocused = true
                }
                val leaves = tv.own.owntv.player.secondBackLeaves(e, playerMode == PlayerMode.FULLSCREEN) {
                    if (showChannelList || showHistoryList || showGuideOverlay) exitPlayerNow() else exitPlayer()
                }
                if (leaves) return@onPreviewKeyEvent true
                if (e.key != Key.Back) return@onPreviewKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (longPressBackArmed && backHoldJob == null) {
                            backLongFired = false
                            backHoldJob = scope.launch {
                                kotlinx.coroutines.delay(600)
                                backLongFired = true
                                toggleNowPlayingFocus()
                            }
                        }
                        false
                    }
                    KeyEventType.KeyUp -> {
                        backHoldJob?.cancel()
                        backHoldJob = null
                        val fired = backLongFired
                        backLongFired = false
                        fired // consume ONLY when the long-press already acted, so Back isn't run twice
                    }
                    else -> false
                }
            }
            .onKeyEvent { e ->
                val shortcutKey = e.nativeKeyEvent.keyCode
                val shellBindings = remoteShortcutBindings.filter {
                    it.keyCode == shortcutKey &&
                        it.action != RemoteShortcutAction.PAGE_TOWARD_FIRST &&
                        it.action != RemoteShortcutAction.PAGE_TOWARD_LAST &&
                        it.action != RemoteShortcutAction.JUMP_TO_FIRST &&
                        it.action != RemoteShortcutAction.JUMP_TO_LAST
                }
                if (remoteShortcutsEnabled && shellBindings.isNotEmpty()) {
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (shortcutKeyCode != shortcutKey) {
                                shortcutHoldJob?.cancel()
                                shortcutKeyCode = shortcutKey
                                shortcutLongFired = false
                                shellBindings.firstOrNull { it.press == tv.own.owntv.core.settings.RemoteShortcutPress.LONG }
                                    ?.let { binding ->
                                        shortcutHoldJob = scope.launch {
                                            kotlinx.coroutines.delay(600)
                                            if (shortcutKeyCode == shortcutKey) {
                                                shortcutLongFired = true
                                                dispatchRemoteShortcut(binding.action)
                                            }
                                        }
                                    }
                            }
                            return@onKeyEvent true
                        }
                        KeyEventType.KeyUp -> if (shortcutKeyCode == shortcutKey) {
                            shortcutHoldJob?.cancel()
                            shortcutHoldJob = null
                            if (!shortcutLongFired) {
                                shellBindings.firstOrNull { it.press == tv.own.owntv.core.settings.RemoteShortcutPress.SHORT }
                                    ?.let { dispatchRemoteShortcut(it.action) }
                            }
                            shortcutKeyCode = android.view.KeyEvent.KEYCODE_UNKNOWN
                            shortcutLongFired = false
                            return@onKeyEvent true
                        }
                    }
                }
                // Back that bubbled all the way up here is a Back nothing nearer wanted as a key, so it
                // is ours to turn into a back-press. Compose would otherwise map it to
                // FocusDirection.Exit and spend it moving focus one level out of whatever focus target
                // holds it — silently, because the highlight usually does not visibly move. That
                // consumed the KeyDown before Activity.onKeyDown could startTracking(), so the KeyUp
                // was discarded as untracked and NO BackHandler ran: Back out of Settings looked dead
                // until a second press, by which time the exit had nowhere left to go. Running the
                // dispatcher here keeps the answer the same on the first press, everywhere.
                // Deeper key handlers (a text field's Back-to-close, the direct-tune cancel) still win,
                // because this is a bubbling handler and they have already declined by the time it runs.
                if (e.key == Key.Back) {
                    if (e.type == KeyEventType.KeyUp && !e.nativeKeyEvent.isCanceled) backDispatcher?.onBackPressed()
                    return@onKeyEvent backDispatcher != null
                }
                // ▶ on the remote, in the channel list: back to the channel that was on.
                val play = e.key == Key.MediaPlay || e.key == Key.MediaPlayPause
                if (e.type == KeyEventType.KeyDown && play && backToWatching()) return@onKeyEvent true
                if (e.type != KeyEventType.KeyDown || playerMode != PlayerMode.MINI) return@onKeyEvent false
                when (e.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { dockedEngine.togglePlayPause(); true }
                    Key.ChannelUp -> dockedZap?.let { it(1); true } ?: false
                    Key.ChannelDown -> dockedZap?.let { it(-1); true } ?: false
                    else -> false
                }
            },
    ) {
    // First, so everything else is drawn over it: the live picture shows through windows cut in the screens above.
    tv.own.owntv.player.LiveVideoStage(liveVm.previewEngine)
    // The side menu, one definition for the browse screens and for the one called up over a full-screen picture.
    val railMenu: @Composable (onSelect: (MainSection) -> Unit, enterContent: (() -> Boolean)?) -> Unit = { onSelect, enterContent ->
            tv.own.owntv.features.shell.components.StageRail(
                modifier = Modifier.zIndex(1f),
                state = railState,
                size = railSize,
                length = navLength,
                selected = MainSection.shownFor(selectedSection, visibleSections),
                visibleSections = visibleSections,
                onSelect = onSelect,
                count = { section -> railCounts[section]?.takeIf { it > 0 } },
                detail = { section -> railDetail(section, railDetails) },
                profileName = profileName.ifBlank { stringResource(R.string.common_own_tv_user) },
                profileLine = stringResource(R.string.shell_rail_profile_line, playlistLabel),
                onSwitchProfile = switchProfile,
                onPickAvatar = { showAvatarPicker = true },
                avatarId = avatarId,
                avatarPath = avatarPath,
                selectedItemFocusRequester = sidebarFocus,
                contentFocusRequester = contentAreaFocus,
                enterContent = enterContent,
                onFocused = { focusedLayer = ShellLayer.SIDEBAR },
                nowPlaying = nowPlayingRail,
                onNowPlaying = enterNowPlaying,
            )
    }
      // Browse UI — hidden while the player is fullscreen (stays visible behind the docked mini-player), and
      // kept while the picture grows over it or shrinks back into it, so nothing vanishes under the motion.
      // TV-box channels stay composed under full screen too, unseen and out of the remote's reach: Back then
      // shows the screen that is already there instead of building the whole list again, a second's freeze
      // on a weak box.
      val browseUnder = playerMode == PlayerMode.FULLSCREEN && !growingFull && !collapsingFull
      val keepBrowse = TvBoxNav && selectedSection == MainSection.LIVE_TV && multiview == null
      if ((!browseUnder || keepBrowse) && !drmHere) {
        // Out of sight it gives up Back as well: a side panel or the categories left open must not take the
        // press meant for the player.
        val realBack = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
        val browseLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
        val mutedBack = remember(browseLifecycle) {
            object : androidx.activity.OnBackPressedDispatcherOwner {
                override val lifecycle get() = browseLifecycle.lifecycle
                override val onBackPressedDispatcher = androidx.activity.OnBackPressedDispatcher()
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides
                (if (browseUnder || realBack == null) mutedBack else realBack),
        ) {
        Column(
            modifier = Modifier.fillMaxSize()
                .then(
                    if (browseUnder) {
                        Modifier
                            .graphicsLayer { alpha = 0f }
                            .focusProperties { canFocus = false; onEnter = { cancelFocusChange() } }
                    } else Modifier,
                )
                // One group with a restorer: leaving for the mini player and coming back lands on the
                // exact control that was focused, without every screen having to remember its own.
                .focusRequester(shellContentFocus)
                .focusRestorer()
                .focusGroup(),
        ) {
          if (isOffline) OfflineBanner()
          val selectFromNav: (MainSection) -> Unit = { section ->
              if (trendingSearchActive || section == MainSection.SEARCH) {
                  searchVm.setQuery("")
                  trendingSearchActive = false
                  restoreTrendingSearchFocus = false
              }
              // TV-box look: OK on a menu item opens that screen and the menu closes, focus in the screen —
              // also on the screen already open, which before only re-selected it and left the menu up.
              if (TvBoxNav && section != MainSection.SEARCH) {
                  // Settings over the channels: the categories beside the list close with it, or the whole screen stays
                  // pushed to the right and the clock and weather go off its edge.
                  if (section == MainSection.MORE || section == MainSection.SETTINGS) {
                      if (tv.own.owntv.features.shell.components.TvBoxPanels.besideOpen) tv.own.owntv.features.shell.components.TvBoxPanels.closeBeside++
                  }
                  if (section != selectedSection) { contentFocusPending = true; onSelectSection(section) } else if (tv.own.owntv.features.shell.components.TvBoxPanels.besideOpen) tv.own.owntv.features.shell.components.TvBoxPanels.closeBeside++
                  else closeMenuToContent()
              } else onSelectSection(section)
          }
          // Audio Mode: the now-playing bar — in the top bar left of the weather chip, or in the Stage
          // cluster in the Continue pill's place. Present only while PlayerMode.AUDIO.
          val audioBarContent: (@Composable () -> Unit)? = if (playerMode == PlayerMode.AUDIO) {
              {
                  val isLiveStream = liveOnExo || player.isLiveContent
                  val zapFn: ((Int) -> Unit)? = when {
                      !isLiveStream -> null
                      zapSource == MainSection.LIVE_TV && liveCanZap -> liveVm::zap
                      else -> null
                  }
                  val audioEngine = if (liveOnExo) liveVm.previewEngine else mpvEngine
                  val vodNav by audioEngine.nav.collectAsStateWithLifecycle()
                  tv.own.owntv.player.AudioNowPlayingBar(
                      player = audioEngine,
                      isLive = isLiveStream,
                      canPrev = if (isLiveStream) zapFn != null else vodNav.hasPrev,
                      canNext = if (isLiveStream) zapFn != null else vodNav.hasNext,
                      onPrev = { if (isLiveStream) zapFn?.invoke(-1) else mpvEngine.previous() },
                      onNext = { if (isLiveStream) zapFn?.invoke(1) else mpvEngine.next() },
                      onExpand = expandPlayer,
                      onClose = exitPlayer,
                      // Always reachable while Audio Mode is active (from the Search/Continue
                      // pills on the left or the playlist chip on the right) — not gated on the
                      // nav panel like the other chips, because its own D-pad trap keeps focus
                      // inside once entered and Back is the only way out.
                      focusable = true,
                      entryFocusRequester = audioEntryFocus,
                      favorite = favActive,
                      onToggleFavorite = favToggle,
                  )
              }
          } else null
          Box(Modifier.weight(1f).fillMaxWidth()) {
          Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    // The Stage page, across the whole width — under a docked rail's reserve too. Over a picture
                    // it draws only the Accent light; Glass leaves the shell's fill transparent so it shows through.
                    .then(Modifier.stagePage(shellBase, darkTvBox, tv.own.owntv.ui.theme.stageAccent.accent))
                    .sduiZone("content"),
            ) {
                // Live TV's view (List / Guide), and how a guide — the TV Guide or Live TV's Guide view —
                // starts a channel or an archive programme: through LiveViewModel, the one live path.
                val liveView by liveVm.liveView.collectAsStateWithLifecycle()
                // An external player that could not take the channel (none installed, or it closed at once):
                // the channel plays in the built-in player instead of leaving a dead screen.
                LaunchedEffect(liveVm) {
                    liveVm.internalFallback.collect {
                        zapSource = MainSection.LIVE_TV
                        homeVm.stopPreview()
                        if (playerMode != PlayerMode.MINI) playerMode = PlayerMode.FULLSCREEN
                    }
                }
                androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { liveVm.onAppResumed() }
                val guidePlayChannel: (ChannelEntity, List<ChannelEntity>) -> Unit = { ch, _ ->
                    restoreFocus = false
                    liveVm.watchFromGuide(ch)
                    zapSource = MainSection.LIVE_TV
                    homeVm.stopPreview()
                    // Live TV set to play externally → the channel went to another app;
                    // don't mount the fullscreen player over it.
                    if (playerMode != PlayerMode.MINI && liveVm.opensHere(ch)) playerMode = PlayerMode.FULLSCREEN
                }
                val guidePlayCatchup: (ChannelEntity, tv.own.owntv.core.database.entity.EpgProgrammeEntity) -> Unit = { ch, prog ->
                    restoreFocus = false
                    liveVm.playCatchupProgramme(ch, prog)
                    zapSource = MainSection.LIVE_TV
                    homeVm.stopPreview()
                    if (playerMode != PlayerMode.MINI) playerMode = PlayerMode.FULLSCREEN
                }
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .then(
                            // The floating rail sits over the content, so the content starts at the screen
                            // edge (or beside a docked rail).
                            Modifier
                                .padding(
                                    start = if (!TvBoxNav && navStyle == tv.own.owntv.core.settings.SettingsRepository.NavStyle.DOCKED) {
                                        tv.own.owntv.features.shell.components.railDockedReserve(navSize)
                                    } else 0.dp,
                                )
                                // TV-box style the open menu pushes the screen to the right, as one strip.
                                .pushedFromStart { menuPush }
                                // ◀ with nothing further left in the content goes back to the rail, however the
                                // content was entered. The D-pad search alone missed it whenever the open rail
                                // overlapped the content's left edge, which left Back as the only way out.
                                .onKeyEvent { e ->
                                    val back = if (contentLtr) Key.DirectionLeft else Key.DirectionRight
                                    if (e.key != back || e.type != KeyEventType.KeyDown) return@onKeyEvent false
                                    if (!contentFocusManager.moveFocus(if (contentLtr) androidx.compose.ui.focus.FocusDirection.Left else androidx.compose.ui.focus.FocusDirection.Right)) {
                                        focusRail()
                                    }
                                    true
                                }
                                .focusRequester(contentAreaFocus)
                                .focusRestorer()
                                .focusGroup(),
                        ),
                ) {
                    // TV-box style the channels list is one screen that stays put: the settings sheet opens over it, and
                    // the picture in its preview goes on playing, because it is the same screen and the same video
                    // surface, not a copy built anew behind the sheet. Behind the sheet it is out of the remote's reach.
                    val channelsHere = selectedSection == MainSection.LIVE_TV
                    if (TvBoxNav && (
                        (channelsHere && liveView != tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE) ||
                            selectedSection == MainSection.MORE || selectedSection == MainSection.SETTINGS
                    )
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (channelsHere) Modifier
                                    else androidx.compose.ui.Modifier.focusProperties { canFocus = false; onEnter = { cancelFocusChange() } }.focusGroup(),
                                ),
                        ) {
                            LiveScreen(
                                onFullscreen = { if (channelsHere) openFullscreen() },
                                onOpenGuide = { liveVm.setLiveView(tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE) },
                                onEntryHook = { if (channelsHere) guideEntry = it },
                                onChildFocused = { if (channelsHere) focusedLayer = ShellLayer.CONTENT },
                                previewEnabled = playerMode == PlayerMode.NONE,
                                restoreFocus = channelsHere && restoreFocus,
                                onRestored = { if (channelsHere) restoreFocus = false },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    // More and Settings are one sheet over the channels screen: it slides in from the right edge and
                    // back out the same way (a plain move when animations are off). It stays composed while it
                    // leaves, so there is something to slide, and cannot take focus meanwhile.
                    val sheetOn = selectedSection == MainSection.MORE || selectedSection == MainSection.SETTINGS
                    androidx.compose.runtime.SideEffect {
                        tv.own.owntv.features.shell.components.TvBoxPanels.settingsOpen = sheetOn
                    }
                    var sheetSection by remember { mutableStateOf(MainSection.MORE) }
                    if (sheetOn) sheetSection = selectedSection
                    val sheetProgress by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (sheetOn) 1f else 0f,
                        animationSpec = androidx.compose.animation.core.tween(
                            tv.own.owntv.ui.theme.MotionPrefs.dur(SheetSlideMs),
                            easing = androidx.compose.animation.core.FastOutSlowInEasing,
                        ),
                        label = "settingsSheet",
                    )
                    if (sheetOn || sheetProgress > 0f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .slidOverEnd { 1f - sheetProgress }
                                .graphicsLayer { alpha = sheetProgress.coerceIn(0f, 1f) }
                                .then(if (sheetOn) Modifier else Modifier.focusProperties { canFocus = false })
                                // ◀ the sheet's rows leave alone opens the side menu, as from any screen; found by a
                                // focus search it landed behind the sheet, where nothing showed it.
                                .onKeyEvent { e ->
                                    if (TvBoxNav && sheetOn && e.towardsMenu) { focusRail(); true } else false
                                },
                        ) {
                            tv.own.owntv.features.sdui.SduiHostBox(
                                id = if (sheetSection == MainSection.SETTINGS) "settings" else null,
                                values = mapOf("section.title" to sheetSection.name, "profile.name" to profileName),
                                pageZone = "page",
                                modifier = Modifier.fillMaxSize(),
                            ) {
                            when (sheetSection) {
                                MainSection.SETTINGS ->
                                                    SettingsScreen(
                                                        themeMode = themeMode,
                                                        uiZoomPercent = uiZoomPercent,
                                                        onSetZoom = onSetZoom,
                                                        fontCustomization = fontCustomization,
                                                        onSetFontCustomization = onSetFontCustomization,
                                                        onOpenPlaylist = {},
                                                        // Settings is reached through More now, so Back out of its root goes
                                                        // back there rather than to the rail — one level out, not two.
                                                        onBack = leaveSettings,
                                                        openEpgAdd = openEpgAdd,
                                                        onEpgAddConsumed = { openEpgAdd = false },
                                                        start = settingsStart,
                                                        onStartConsumed = { settingsStart = null },
                                                        onLite = openLite,
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .onFocusChanged { if (it.hasFocus) focusedLayer = ShellLayer.CONTENT }
                                                            .focusGroup(),
                                                    )
                                else ->
                                                    tv.own.owntv.features.more.MoreScreen(
                                                        profileName = profileName.ifBlank { stringResource(R.string.common_own_tv_user) },
                                                        playlistLabel = playlistLabel,
                                                        avatarId = avatarId,
                                                        avatarPath = avatarPath,
                                                        onSwitchProfile = switchProfile,
                                                        onPickAvatar = { showAvatarPicker = true },
                                                        onOpenSettings = { group, search ->
                                                            settingsStart = tv.own.owntv.features.shell.components.SettingsStart(group, search)
                                                            onSelectSection(MainSection.SETTINGS)
                                                        },
                                                        // The same paths Home uses, so the engine ladder, resume and Continue all apply.
                                                        onPlayChannel = { id -> playChannelById(id) },
                                                        onPlayMovie = { id, pos -> playMovieById(id, pos) },
                                                        onPlayEpisode = ::playEpisodeById,
                                                        onOpenSeries = { id -> seriesVm.openSeriesById(id); restoreFocus = true; onSelectSection(MainSection.SERIES) },
                                                        onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                                                        onEntryHook = { moreEntry = it },
                                                        restoreFocus = restoreFocus,
                                                        onRestored = { restoreFocus = false },
                                                        onLeave = {
                                                            if (!returnToPicture()) onSelectSection(outOfMore)
                                                        },
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .onFocusChanged { if (it.hasFocus) focusedLayer = ShellLayer.CONTENT }
                                                            .focusGroup(),
                                                    )
                            }
                            }
                        }
                    }
                    val homeDrawn = tv.own.owntv.features.sdui.rememberSduiScreen("home")
                    tv.own.owntv.features.sdui.SduiHostBox(
                        id = when (selectedSection) {
                            MainSection.EPG -> "epg"
                            MainSection.MOVIES -> "movies"
                            MainSection.SERIES -> "series"
                            MainSection.SEARCH -> "search"
                            else -> null
                        },
                        values = mapOf("section.title" to selectedSection.name, "profile.name" to profileName),
                        pageZone = "page",
                        modifier = Modifier.fillMaxSize(),
                    ) {
                    when {
                        selectedSection == MainSection.HOME && homeDrawn != null -> tv.own.owntv.features.sdui.SduiHome(
                            root = homeDrawn,
                            vm = homeVm,
                            profileName = profileName.ifBlank { stringResource(R.string.common_own_tv_user) },
                            contentStart = if (TvBoxNav || navStyle == tv.own.owntv.core.settings.SettingsRepository.NavStyle.DOCKED) 64.mpx else 150.mpx,
                            onPlayChannel = { id -> playChannelById(id) },
                            onPlayMovie = { id, pos -> playMovieById(id, pos) },
                            onPlayEpisode = { seriesId, epId, pos -> playEpisodeById(seriesId, epId, pos) },
                            onOpenMovie = { movie -> restoreFocus = false; movieVm.revealMovie(movie); onSelectSection(MainSection.MOVIES) },
                            onOpenSeries = { series -> seriesVm.openSeries(series); restoreFocus = true; onSelectSection(MainSection.SERIES) },
                            onOpenSection = { onSelectSection(MainSection.shownFor(it, visibleSections)) },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            modifier = Modifier.fillMaxSize(),
                        )
                        selectedSection == MainSection.HOME -> HomeScreen(
                            vm = homeVm,
                            // Skip the fullscreen player when the global external-player toggle is on
                            // (mounting it spins up mpv even though playback went to the external app).
                            onPlayMovie = { id, pos -> playMovieById(id, pos) },
                            onPlayEpisode = { seriesId, epId, pos -> playEpisodeById(seriesId, epId, pos) },
                            onPlayChannel = { id, zap -> playChannelById(id, zap) },
                            onActivateTrending = { selected, onUnavailable ->
                                scope.launch {
                                    when (val current = homeVm.revalidateTrendingItem(selected)) {
                                        is TrendingHomeItem.Movie -> {
                                            val played = movieVm.playByIdAsync(current.movie.id)
                                            if (!played) onUnavailable()
                                            else if (!movieVm.externalPlayerOn.value) openFullscreen(MainSection.MOVIES)
                                        }
                                        is TrendingHomeItem.Series -> {
                                            seriesVm.openSeries(current.series)
                                            restoreFocus = true
                                            onSelectSection(MainSection.SERIES)
                                        }
                                        null -> onUnavailable()
                                    }
                                }
                            },
                            onOpenMovie = { movie ->
                                restoreFocus = false
                                movieVm.revealMovie(movie)
                                onSelectSection(MainSection.MOVIES)
                            },
                            onOpenSeries = { series ->
                                seriesVm.openSeries(series)
                                restoreFocus = true
                                onSelectSection(MainSection.SERIES)
                            },
                            onOpenTrendingSearch = { query ->
                                searchVm.setQuery(query)
                                trendingSearchActive = true
                                restoreTrendingSearchFocus = false
                                onSelectSection(MainSection.SEARCH)
                            },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            restoreFocus = restoreFocus,
                            restoreTrendingSearchFocus = restoreTrendingSearchFocus,
                            onRestored = {
                                restoreFocus = false
                                restoreTrendingSearchFocus = false
                            },
                            previewEnabled = playerMode == PlayerMode.NONE,
                            firstRowFocusRequester = homeFirstRowFocus,
                            // Beside the resting capsule; a docked rail already reserves its own width.
                            onEntryHook = { homeEntry = it },
                            onOpenMatch = { m ->
                                sportsMatchRequests.pendingMatch.value = m to null
                                onSelectSection(MainSection.SPORTS)
                            },
                            contentStart = if (TvBoxNav || navStyle == tv.own.owntv.core.settings.SettingsRepository.NavStyle.DOCKED) 64.mpx else 150.mpx,
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.SEARCH -> SearchScreen(
                            vm = searchVm,
                            liveVm = liveVm,
                            previewEnabled = playerMode == PlayerMode.NONE,
                            // OK on a result goes to it and Back comes back here once
                            // (searchReturn). The series page is the same SeriesViewModel the Series
                            // section shows; a channel or movie is revealed in its own category.
                            onOpenSeries = { series ->
                                seriesVm.openSeries(series)
                                returnsTo = MainSection.SEARCH
                                searchReturn = MainSection.SERIES
                                onSelectSection(MainSection.SERIES)
                            },
                            // A channel or a programme plays at once, full screen; Back returns to this same search.
                            onGoToChannel = { ch ->
                                restoreFocus = false
                                playChannelById(ch.id)
                            },
                            onGoToMovie = { movie ->
                                restoreFocus = false
                                movieVm.revealMovie(movie)
                                returnsTo = MainSection.SEARCH
                                searchReturn = MainSection.MOVIES
                                onSelectSection(MainSection.MOVIES)
                            },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            returnToHomeOnBack = trendingSearchActive,
                            onReturnToHome = {
                                trendingSearchActive = false
                                restoreTrendingSearchFocus = true
                                restoreFocus = false
                                onSelectSection(MainSection.HOME)
                            },
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.LIVE_TV && liveView == tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE -> PanelEnter(fromY = 24f, startAlpha = 0.7f) {
                            EpgScreen(
                            onPlayChannel = guidePlayChannel,
                            onPlayCatchup = guidePlayCatchup,
                            onAddEpg = { openEpgAdd = true; onSelectSection(MainSection.SETTINGS) },
                            previewEnabled = playerMode == PlayerMode.NONE,
                            liveMode = true,
                            onEntryHook = { guideEntry = it },
                            onListView = { liveVm.setLiveView(tv.own.owntv.core.settings.SettingsRepository.LiveView.LIST) },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            modifier = Modifier
                                .fillMaxSize()
                                .onFocusChanged { if (it.hasFocus) focusedLayer = ShellLayer.CONTENT }
                                .focusGroup(),
                        )
                        }

                        // The channels list is drawn above, outside this switch, so it survives the settings sheet.
                        selectedSection == MainSection.LIVE_TV -> Unit

                        selectedSection == MainSection.MOVIES -> MoviesScreen(
                            onFullscreen = { openFullscreen() },
                            onPlayChannel = { id -> playChannelById(id) },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            onEntryHook = { vodEntry = it },
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.SERIES -> SeriesScreen(
                            onFullscreen = { openFullscreen() },
                            onPlayChannel = { id -> playChannelById(id) },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            onEntryHook = { vodEntry = it },
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.KINO -> KinoScreen(
                            movies = movieVm,
                            onPlay = { film, at ->
                                homeVm.stopPreview()
                                movieVm.play(film, at)
                                if (!movieVm.externalPlayerOn.value) openFullscreen(MainSection.MOVIES)
                            },
                            onShow = { show ->
                                seriesVm.openSeries(show)
                                returnsTo = MainSection.KINO
                                searchReturn = MainSection.SERIES
                                onSelectSection(MainSection.SERIES)
                            },
                            onChannel = { id -> playChannelById(id) },
                            onSetUp = {
                                settingsStart = tv.own.owntv.features.shell.components.SettingsStart.sources()
                                onSelectSection(MainSection.SETTINGS)
                            },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            // The pages are windows of their own: none may lie over the film that plays.
                            isUnderPlayer = playerMode == PlayerMode.FULLSCREEN,
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            onEntryHook = { vodEntry = it },
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.RECORDINGS -> RecordingsScreen(
                            // A recording is live TV: a film's subtitles left from before must not follow it.
                            onFullscreen = { subtitles ->
                                if (!subtitles) subtitleController.clear()
                                openFullscreen()
                            },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            onOpenGuide = { onSelectSection(MainSection.EPG) },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            onEntryHook = { recordingsEntry = it },
                            contentStart = if (TvBoxNav || navStyle == tv.own.owntv.core.settings.SettingsRepository.NavStyle.DOCKED) 64.mpx else 150.mpx,
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.SPORTS -> tv.own.owntv.features.sports.SportsScreen(
                            onPlayChannel = { ch, zap -> playChannelById(ch.id, zap) },
                            onAddPlaylist = { onSelectSection(MainSection.SETTINGS) },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            onEntryHook = { sportsEntry = it },
                            active = playerMode == PlayerMode.NONE,
                            contentStart = if (TvBoxNav || navStyle == tv.own.owntv.core.settings.SettingsRepository.NavStyle.DOCKED) 64.mpx else 150.mpx,
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.EPG -> PanelEnter(fromY = 24f, startAlpha = 0.7f) {
                            EpgScreen(
                            onFullscreen = { openFullscreen() },
                            onPlayChannel = guidePlayChannel,
                            onPlayCatchup = guidePlayCatchup,
                            previewEnabled = playerMode == PlayerMode.NONE,
                            onEntryHook = { guideEntry = it },
                            onAddEpg = { openEpgAdd = true; onSelectSection(MainSection.SETTINGS) },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            modifier = Modifier
                                .fillMaxSize()
                                .onFocusChanged { if (it.hasFocus) focusedLayer = ShellLayer.CONTENT }
                                .focusGroup(),
                        )
                        }
                    }
                    }
                }
            }
          }
            // Settings (and More, which opens it) is a sheet over the right side: the clock and the playlist pill would sit on its title.
            if ((selectedSection != MainSection.SETTINGS && selectedSection != MainSection.MORE) || !tv.own.owntv.features.settings.SettingsAsSidePanel) {
            tv.own.owntv.features.shell.components.StageStatusCluster(
                continuePill = continueTarget?.let { target ->
                    val live = target.kind == tv.own.owntv.features.home.ContinueKind.LIVE
                    tv.own.owntv.features.shell.components.ContinuePill(
                        icon = if (live) OwnTVIcon.LIVE_TV else OwnTVIcon.PLAY,
                        iconFilled = !live,
                        action = stringResource(
                            when (target.action) {
                                tv.own.owntv.features.home.ContinueAction.RESUME -> R.string.content_action_resume
                                tv.own.owntv.features.home.ContinueAction.PLAY -> R.string.content_action_play
                                tv.own.owntv.features.home.ContinueAction.NEXT_UP -> R.string.content_action_next_episode
                                tv.own.owntv.features.home.ContinueAction.LAST_CHANNEL -> R.string.content_action_last_channel
                            },
                        ),
                        title = target.name,
                        onClick = continueLastWatched,
                    )
                },
                audioBar = audioBarContent,
                playlistLabel = playlistLabel,
                playlistInteractive = choosable.size > 1,
                onPlaylistClick = { showPlaylistPicker = true },
                // Out of reach from deep in a list: from the rail or on Home only.
                pillsFocusable = focusedLayer == ShellLayer.SIDEBAR || clusterFocused || selectedSection == MainSection.HOME,
                weatherInfo = weatherInfo,
                weatherFahrenheit = weatherFahrenheit,
                clockColors = clockColors,
                playlistDownFocusRequester = homeFirstRowFocus.takeIf { selectedSection == MainSection.HOME },
                onPlaylistPillBounds = { playlistPillBounds = it },
                modifier = Modifier.align(Alignment.TopEnd)
                    // Over the media library it stands at the edge of the last filter, as everything there.
                    .offset(x = if (selectedSection == MainSection.KINO) KINO_CLOCK_SHIFT.mpx else 0.dp)
                    .onFocusChanged { clusterFocused = it.hasFocus }.focusGroup(),
            )
            }
            // While the menu is open a tap anywhere beside it closes it, focus going back to the screen.
            if (TvBoxNav && railState == tv.own.owntv.features.shell.components.RailState.OPEN) {
                val entry = when (selectedSection) {
                    MainSection.HOME -> homeEntry
                    MainSection.EPG, MainSection.LIVE_TV -> guideEntry
                    MainSection.MOVIES, MainSection.SERIES, MainSection.KINO -> vodEntry
                    MainSection.RECORDINGS -> recordingsEntry
                    MainSection.MORE -> moreEntry
                    MainSection.SPORTS -> sportsEntry
                    else -> null
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        // Read at layout time: a padding here recomposed the whole screen on every
                        // frame of the menu's slide, which is what made it stutter on slower TVs.
                        .offset { androidx.compose.ui.unit.IntOffset(menuPush.roundToPx(), 0) }
                        .pointerInput(entry) {
                            detectTapGestures {
                                menuTappedAway = true
                                if (entry?.invoke() != true) runCatching { contentAreaFocus.requestFocus() }
                            }
                        },
                )
            }
            railMenu(
                selectFromNav,
                if (playerMode == PlayerMode.FULLSCREEN) ({ runCatching { playerFocus.requestFocus() }.isSuccess }) else when (selectedSection) {
                MainSection.HOME -> homeEntry
                MainSection.EPG, MainSection.LIVE_TV -> guideEntry
                MainSection.MOVIES, MainSection.SERIES, MainSection.KINO -> vodEntry
                MainSection.RECORDINGS -> recordingsEntry
                MainSection.MORE -> moreEntry
                MainSection.SPORTS -> sportsEntry
                else -> null
            }
            )
          }
        }
        }
        // The solid-mode wizard aura is deliberately drawn after the opaque browse surfaces so it
        // remains visible, exactly like the approved concept. It never intercepts input; fullscreen
        // video and glass mode skip it entirely. Global Animations Off also freezes the slow pulse.
        if (!browseUnder) SolidAmbientBackdrop(
            glowEnabled = ambientGlowEnabled,
            pulseEnabled = ambientGlowPulse && shellAnimationLevel != tv.own.owntv.core.theme.AnimationLevel.OFF,
            modifier = Modifier.fillMaxSize(),
        )
      }

      // Unobtrusive background-sync pill (bottom middle): visible while any catalog sync runs —
      // backgrounded first import, remainder worker, auto refresh — but never over fullscreen video.
      if (playerMode != PlayerMode.FULLSCREEN) {
          tv.own.owntv.features.shell.components.SyncStatusPill(modifier = Modifier.align(Alignment.BottomCenter))
      }

      // Player surface — hoisted so it persists across fullscreen <-> mini (same call site = the
      // SurfaceView isn't recreated when docking/expanding, so playback never blips). NOT composed in
      // AUDIO mode: there's no video surface — audio plays and the top-bar now-playing bar drives it.
      // Multiview draws over everything, including the player it grew out of, and owns its own
      // engines. The player surface below is not composed while it is up: its stream was stopped when
      // the grid opened, so there is nothing behind the tiles to keep alive.
      multiview?.let { grid ->
          tv.own.owntv.features.multiview.MultiviewScreen(
              state = grid,
              // Categories first, then that category's channels. The player's overlay starts at the
              // channels because it already has one playing and its category is the obvious place to
              // look; an empty tile has no such context, and a flat list of every channel across
              // every playlist is tens of thousands of rows to scroll.
              onPickChannel = { tile -> multiviewPickFor = tile; liveVm.showCategories() },
              onFullscreen = { channel ->
                  grid.releaseAll()
                  multiview = null
                  multiviewPickFor = null
                  liveVm.playPicked(channel)
                  playerMode = PlayerMode.FULLSCREEN
              },
              // Leaving the grid leaves *playback*, by design.
              //
              // It used to promote the focused tile to full screen, which is what the plan asked for.
              // In use that is wrong twice over: a grid of four is put away by someone who has
              // finished watching, and being handed one of the four full screen means a stream is
              // still running and still costing a connection when the user believes they closed
              // everything. Back now lands on the Live TV list, with nothing playing.
              onExit = {
                  grid.releaseAll()
                  multiview = null
                  multiviewPickFor = null
                  exitPlayer()
              },
              modifier = Modifier.fillMaxSize(),
              picking = multiviewPickFor != null,
          )
          // Filling a tile reuses the very list the Live screen and the in-player overlay use, so the
          // categories, ordering and hidden channels can never disagree between them.
          multiviewPickFor?.let { tile ->
              if (showCategoryBrowser) {
                  // Step one, and where the picker always starts: every Live TV category across every
                  // playlist, so a tile can be filled from a playlist the user was not browsing —
                  // which is the whole point of the grid. Back here leaves the picker entirely.
                  tv.own.owntv.features.shell.components.CategoryBrowserOverlay(
                      railItems = browserRailItems,
                      railCounts = browserRailCounts,
                      currentKey = grid.tiles.getOrNull(tile)?.channel?.categoryId?.let { tv.own.owntv.core.live.LiveKey.Folder(it) },
                      onSelect = { key -> liveVm.loadChannelsForCategory(key) },
                      onDismiss = { liveVm.hideCategoryBrowser(); multiviewPickFor = null },
                      modifier = Modifier.fillMaxSize(),
                  )
              } else if (zapChannels.isNotEmpty()) {
                  tv.own.owntv.features.shell.components.ChannelListOverlay(
                      channels = zapChannels,
                      currentId = grid.tiles.getOrNull(tile)?.channel?.id,
                      title = zapOverlayTitle,
                      showNumbers = directTuneEnabled,
                      nowProgrammes = overlayProgrammes,
                      favoriteIds = overlayFavoriteIds,
                      playlistMarks = overlayPlaylistMarks,
                      alignEnd = true,
                      // Step two: that category's channels. Back goes up to the categories rather than
                      // out, so a wrong turn costs one press instead of starting again.
                      onOpenCategories = { liveVm.showCategories() },
                      onSelect = { grid.fill(tile, it); multiviewPickFor = null },
                      onDismiss = { liveVm.showCategories() },
                      modifier = Modifier.fillMaxSize(),
                  )
              } else {
                  // A category that turns out to be empty must not leave the picker with nothing
                  // drawn: Back would fall past it to the grid's own handler and close Multiview
                  // altogether. Go back to the categories instead, which is where the user was.
                  LaunchedEffect(Unit) { liveVm.showCategories() }
              }
          }
      }

      // The menu over the full-screen picture: the browse screens (and the menu with them) are not composed
      // then, so it is its own copy of the same menu. Picking another screen leaves the player for it.
      // Only when the player's ◀ chain asked for it: focus also brushes the rail for a frame while full
      // screen opens, and that flashed the menu over the black picture.
      val playerMenuShown = playerMenuOpen || menuPending
      if (multiview == null && playerMode == PlayerMode.FULLSCREEN && playerMenuShown) {
          railMenu(
              { section ->
                  val live = zapSource == MainSection.LIVE_TV
                  val opens = menuOverPicture(section, selectedSection, live, onAir = live && !catchupActive)
                  val lists = opens == MenuOverPicture.GUIDE_OVER || opens == MenuOverPicture.DOCK
                  if (lists) {
                      playerMenuOpen = false
                      showChannelList = false
                      showHistoryList = false
                      liveVm.hideCategoryBrowser()
                  }
                  when (opens) {
                      MenuOverPicture.STAY -> runCatching { playerFocus.requestFocus() }
                      MenuOverPicture.GUIDE_OVER -> showGuideOverlay = true
                      MenuOverPicture.DOCK -> {
                          if (section == MainSection.SEARCH) freshSearch()
                          leavePictureFor(section)
                          // The search takes focus itself, into its field.
                          contentFocusPending = section != MainSection.SEARCH
                          onSelectSection(section)
                      }
                      MenuOverPicture.CLOSE -> {
                          pictureReturn.closedFor(section, pictureToReturnTo())
                          exitPlayer()
                          onSelectSection(section)
                      }
                  }
              },
              { runCatching { playerFocus.requestFocus() }.isSuccess },
          )
      }
      if (multiview == null && (playerMode == PlayerMode.FULLSCREEN || playerMode == PlayerMode.MINI)) {
      // One player, one look: its chrome is dark whatever theme the rest of the app wears. Only the engine under it changes.
      androidx.compose.runtime.CompositionLocalProvider(tv.own.owntv.ui.theme.LocalStagePalette provides tv.own.owntv.ui.theme.StagePalette.Dark) {
        val isFull = playerMode == PlayerMode.FULLSCREEN
        val pipActivity = tv.own.owntv.MainActivity.from(androidx.compose.ui.platform.LocalContext.current)
        val pipActive = pipActivity?.inPip == true
        HomeShrinks(pipActivity, isFull)
        // TV-box look: full screen grows out of the channels screen's preview (and shrinks back into it on
        // Back), by laying the picture out at the in-between size — a SurfaceView ignores layer scaling.
        // Smooth (the default): the picture opens out of the preview like a curtain, black while it moves (see
        // ExoPreviewSurface), the picture shown once in place. Instant when the user turned it off.
        val ownPlayer = isFull && !drmHere
        val growFrom = if (TvBoxNav && ownPlayer && tv.own.owntv.ui.theme.MotionPrefs.smoothPlayer) tv.own.owntv.features.shell.components.TvBoxPanels.previewRect else null
        val grow = remember(isFull) { androidx.compose.animation.core.Animatable(if (growFrom != null) 0f else 1f) }
        LaunchedEffect(grow) {
            grow.animateTo(
                1f,
                androidx.compose.animation.core.tween(
                    FullGrowMs,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
            )
            if (isFull) fullSettled = true
        }
        LaunchedEffect(collapsingFull) {
            if (!collapsingFull) return@LaunchedEffect
            grow.animateTo(0f, androidx.compose.animation.core.tween(FullShrinkMs, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            exitPlayerNow()
        }
        var parentOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        Box(
            modifier = (
                if (isFull) {
                Modifier.fillMaxSize()
                    .onPlaced { parentOrigin = it.parentLayoutCoordinates?.positionInRoot() ?: androidx.compose.ui.geometry.Offset.Zero }
                    .layout { measurable, constraints ->
                        val w = constraints.maxWidth
                        val h = constraints.maxHeight
                        val t = grow.value
                        val from = growFrom
                        if (from == null || t >= 1f) {
                            val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                            layout(w, h) { p.place(0, 0) }
                        } else {
                            fun lerp(a: Float, b: Float) = a + (b - a) * t
                            val left = lerp(from.left - parentOrigin.x, 0f)
                            val top = lerp(from.top - parentOrigin.y, 0f)
                            val pw = lerp(from.width, w.toFloat()).roundToInt().coerceAtLeast(1)
                            val ph = lerp(from.height, h.toFloat()).roundToInt().coerceAtLeast(1)
                            val p = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(pw, ph))
                            layout(w, h) { p.place(left.roundToInt(), top.roundToInt()) }
                        }
                    }
                    .background(Color.Black)
            } else {
                // Dynamic docked size/position: a screen-width fraction at the chosen corner/edge, so it
                // scales with the panel + UI zoom (never a fixed-size box).
                // It is drawn over everything, so it steps aside from the settings sheet, the menu and the lists.
                val sheet = selectedSection == MainSection.SETTINGS || selectedSection == MainSection.MORE
                Modifier.miniPlayerWindow(miniSizePct, miniPos, sheet)
                    .clip(RoundedCornerShape(4.mpx)).background(Color.Black)
            }
            ).then(if (isFull) Modifier.focusRequester(playerFocus).onFocusChanged { if (it.hasFocus) focusedLayer = ShellLayer.CONTENT }.focusGroup() else Modifier),
        ) {
            // TV-box look: with the channel panel open the picture moves into the top-right corner beside it,
            // laid out at that size (a SurfaceView ignores layer scaling), and comes back when it closes.
            val docked = TvBoxNav && isFull && zapSource == MainSection.LIVE_TV && (showChannelList || showHistoryList)
            val videoDock = rememberVideoDock(
                docked, docked && showCategoryBrowser, playerDock, panelInset,
            ) { menuPush }
            val pictureAt = if (drmHere) tv.own.owntv.features.drm.rememberDrmPicture { drmBox } else videoDock
            // "Promote Preview": a Live channel playing on ExoPlayer renders the ExoPlayer surface — in BOTH
            // full-screen AND the docked mini-player (same call site = the surface persists across dock/
            // expand, so playback never blips). Everything else (mpv) renders mpv's surface.
            if (liveOnExo) {
                tv.own.owntv.player.ExoPreviewSurface(
                    engine = liveVm.previewEngine, modifier = pictureAt, revealKey = docked,
                    // The picture keeps showing while it grows to full screen and shrinks back: covering it black
                    // on every step read as the channel dropping out at each open and close.
                    coverOnResize = !(growingFull || collapsingFull || drmHere),
                    keepAwake = true, autoFrameRate = isFull && autoFrameRate,
                )
            } else {
                MpvVideoSurface(
                    player = player, modifier = pictureAt, autoFrameRate = isFull && autoFrameRate,
                    afrMatchResolution = afrMatchResolution, afrHoldSecs = afrPauseSecs,
                )
            }
            val filmStart = if (liveOnExo) null else tv.own.owntv.player.rememberFilmStart(mpvEngine, zapSource)
            if (isFull && filmStart != null) {
                tv.own.owntv.player.FilmStartWait(filmStart, mpvEngine, zapSource, movieVm, seriesVm)
            }
            // Opening a channel on full screen: black while the stream connects, then the picture fades in
            // instead of jumping out of the black. Only for that first picture; a zap after it keeps its own look.
            if (isFull && liveOnExo) {
                val engineState by liveVm.previewEngine.state.collectAsStateWithLifecycle()
                val showing = engineState == tv.own.owntv.player.LivePreviewEngine.State.PLAYING
                var revealed by remember(isFull) { mutableStateOf(showing) }
                // The engine reports the picture as its output opens, a few frames before the first one is on
                // screen: the fade starts a moment later, so it lifts off the picture rather than off black.
                LaunchedEffect(showing) {
                    if (!showing) return@LaunchedEffect
                    if (tv.own.owntv.ui.theme.MotionPrefs.smoothPlayer) {
                        kotlinx.coroutines.delay(PICTURE_REVEAL_DELAY_MS)
                    }
                    revealed = true
                }
                val cover by androidx.compose.animation.core.animateFloatAsState(
                    if (revealed) 0f else 1f,
                    androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.dur(PICTURE_FADE_MS)),
                    label = "pictureFade",
                )
                if (cover > 0f) {
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer { alpha = cover }
                            .background(androidx.compose.ui.graphics.Color.Black),
                    )
                }
            }
            // The item has no video track of its own (a radio channel, a music-only "movie"). Playing it is
            // correct — but a black screen with sound reads as a broken player, so name what is happening.
            // Read from whichever engine is on screen; only ever composed when there is no video to lose.
            val audioOnlyMedia by if (liveOnExo) {
                liveVm.previewEngine.audioOnlyMedia.collectAsStateWithLifecycle()
            } else {
                player.audioOnlyMedia.collectAsStateWithLifecycle()
            }
            if (audioOnlyMedia) {
                tv.own.owntv.player.AudioOnlyBadge(modifier = Modifier.fillMaxSize(), compact = !isFull)
            }
            // Direct render mode: mpv can't draw subtitles on the decoder-owned surface — the app does.
            // Also drawn docked: the mini-player is a real watching mode for a subtitled film, and
            // dropping the only line of dialogue there made subtitles look broken. Scaled to the box.
            if (!liveOnExo) {
                tv.own.owntv.player.SubtitleOverlay(
                    player = player, modifier = Modifier.fillMaxSize(),
                    // Tied to the chosen mini size, but nudged up and floored: a strictly proportional
                    // line would be unreadable in the smallest box.
                    sizeScale = if (isFull) 1f else {
                        (tv.own.owntv.core.player.MiniPlayerSize.fraction(miniSizePct) * 1.5f).coerceIn(0.35f, 0.7f)
                    },
                )
            }
            // Only over the whole picture: never over the docked one beside the channel panel, nor while it grows.
            val clockShown = isFull && playerClock
            if (clockShown && !docked && !growingFull) {
                tv.own.owntv.features.sdui.SduiHostBox("player", emptyMap(), null, Modifier.fillMaxSize(), layers = false) {
                    tv.own.owntv.player.PlayerCornerClock(Modifier.fillMaxSize().sduiZone("clock"), playerClockStyle)
                }
            }
            if (ownPlayer && !autoFrameRate && !afrPrompted) {
                // Frame rate of whichever engine is on screen. On the mpv side this is what the direct
                // path judders on; on Exo it now survives "Measured stream stats" being off.
                val activeFps by if (liveOnExo) {
                    liveVm.previewEngine.videoFps.collectAsStateWithLifecycle()
                } else {
                    player.videoFps.collectAsStateWithLifecycle()
                }
                tv.own.owntv.player.AutoFrameRatePrompt(
                    fps = activeFps,
                    afrEnabled = autoFrameRate,
                    alreadyPrompted = afrPrompted,
                    // Mark it answered on BOTH paths. Enabling only set the setting, so a user who later
                    // turned Auto frame rate back off was offered the "once ever" suggestion all over again.
                    onEnable = {
                        scope.launch {
                            settingsRepo.setAutoFrameRate(true)
                            settingsRepo.setAutoFrameRatePrompted()
                        }
                    },
                    onDismiss = { scope.launch { settingsRepo.setAutoFrameRatePrompted() } },
                )
            }
            if (isFull) {
                // Engine state still distinguishes the live edge from catch-up/archive playback for
                // controls such as direct number tuning. It must not gate the physical CH keys below.
                // A Live TV channel is live before the engine says so: mpv's flag is set late and not watched.
                val tunedLiveChannel = zapSource == MainSection.LIVE_TV && !catchupActive
                val isLiveStream = liveOnExo || player.isLiveContent || tunedLiveChannel
                // Dedicated CH+/CH- belong to a Live TV/catch-up player for its whole lifetime. Do not
                // derive this callback from the active engine or current list readiness: both legitimately
                // go through short false/empty windows during startup and ExoPlayer/mpv handoffs. Browse
                // panels keep their configurable paging because PlayerHud exists only in full-screen here.
                val zap: ((Int) -> Unit)? =
                    if (zapSource == MainSection.LIVE_TV) liveVm::zap else null
                // Live rewind controls apply to a Live-TV channel (live OR its timeshift archive).
                val isLiveChannel = zapSource == MainSection.LIVE_TV
                // ...but NOT to a catch-up archive programme. That's VOD-style playback of a past
                // programme, so it gets the VOD engine toggle (the same archive URL at the same position on
                // the other engine): Live TV's compatibility toggle would jump to the current programme.
                val isTunedLive = isLiveChannel && !catchupActive
                tv.own.owntv.features.live.LiveRevivalEffect(liveVm, enabled = isTunedLive)
                val onArchive = catchupActive || timeshiftOffsetState.value != null
                // Sports Hub: the extras exist only while the playing channel is one of the match's.
                val sportsPlayback = koinInject<tv.own.owntv.features.sports.SportsPlayback>()
                val sportsSession by sportsPlayback.session.collectAsStateWithLifecycle()
                val sportsConfig by settingsRepo.activeSportsConfig.collectAsStateWithLifecycle(tv.own.owntv.core.sports.SportsConfig())
                val matchSession = sportsSession?.takeIf { s -> isTunedLive && s.options.any { it.channel.id == previewChannel?.id } }
                var showOtherChannels by remember { mutableStateOf(false) }
                var goalToast by remember { mutableStateOf<tv.own.owntv.core.sports.MatchAlert?>(null) }
                LaunchedEffect(isTunedLive) { if (isTunedLive) sportsPlayback.goals().collect { goalToast = it } }
                LaunchedEffect(goalToast) { if (goalToast != null) { kotlinx.coroutines.delay(GOAL_TOAST_MS); goalToast = null } }
                // A goal elsewhere: play that match's best channel if Find channels already found one,
                // else open its match page, where they can be found.
                val switchToMatch: (tv.own.owntv.core.sports.model.Match) -> Unit = { m ->
                    goalToast = null
                    scope.launch {
                        val options = sportsPlayback.channelsFor(m)
                        val best = options.firstOrNull()
                        if (best == null) {
                            sportsPlayback.pendingMatch.value = m to previewChannel
                            exitPlayer()
                            onSelectSection(MainSection.SPORTS)
                        } else if (liveVm.ensurePlayingByIdAsync(best.channel.id, options.map { it.channel })) {
                            sportsPlayback.start(m, options)
                        }
                    }
                }
                // In the system's Picture-in-Picture window the picture stands alone: no controls in the corner.
                if (!pipActive && !drmHere) {
                  // The viewer may switch the recently watched row off: the tools then open straight away.
                  val repository = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
                  val showRecents by repository.playerRecents.collectAsStateWithLifecycle(true)
                  val cornerClock by repository.playerCornerClock.collectAsStateWithLifecycle(true)
                  val cornerClockPos by repository.playerCornerClockPos.collectAsStateWithLifecycle(
                      tv.own.owntv.core.settings.InfoClockPlace.TOP_RIGHT,
                  )
                  val glassPanel by repository.playerGlassPanel.collectAsStateWithLifecycle(false)
                  val infoTextBase = tv.own.owntv.core.settings.INFO_TEXT_MIN
                  val infoText by repository.playerInfoText.collectAsStateWithLifecycle(infoTextBase)
                  val hudEngine = if (liveOnExo) liveVm.previewEngine else mpvEngine
                  // A finished video in a channel's place is wound as a channel's archive is, over its own length.
                  val clip = tv.own.owntv.player.rememberFinishedVideo(hudEngine, channel = isTunedLive)
                  // With the channel panel open the picture is in its window, and so is its error.
                  androidx.compose.runtime.CompositionLocalProvider(
                      tv.own.owntv.player.LocalFinishedVideo provides clip,
                      tv.own.owntv.player.LocalFilmStart provides filmStart,
                      tv.own.owntv.player.LocalFilmExtras provides remember(zapSource) {
                          tv.own.owntv.player.filmExtras(zapSource, movieVm, seriesVm)
                      },
                      tv.own.owntv.player.LocalFilmSkips provides
                          tv.own.owntv.player.rememberFilmSkips(hudEngine, zapSource, movieVm, seriesVm),
                      tv.own.owntv.player.LocalHudErrorFrame provides (if (docked) videoDock else null),
                      tv.own.owntv.player.LocalTvBoxCornerClock provides tv.own.owntv.player.infoClockPlace(
                          cornerClock, cornerClockPos, overVideo = playerClockStyle.position.takeIf { playerClock },
                      ),
                      tv.own.owntv.player.LocalTvBoxGlass provides glassPanel,
                      tv.own.owntv.player.LocalTvBoxInfoText provides infoText / infoTextBase.toFloat(),
                      tv.own.owntv.player.LocalTvBoxRecent provides remember(
                          recentChannels, overlayProgrammes, showRecents, recentChannels.map { it.displayLogoUrl },
                      ) {
                          recentChannels.takeIf { showRecents }.orEmpty().map { ch ->
                              val on = overlayProgrammes[ch.id]
                              tv.own.owntv.player.TvBoxRecent(
                                  ch.id, ch.name, ch.displayLogoUrl, on?.title, on?.startMs ?: 0L, on?.stopMs ?: 0L,
                              ) { liveVm.returnTo(ch) }
                          }
                      },
                  ) {
                    tv.own.owntv.features.sdui.SduiHostBox(
                        id = "player",
                        values = mapOf(
                            "channel.name" to previewChannel?.name.orEmpty(),
                            "channel.number" to previewChannel?.number?.toString().orEmpty(),
                            "channel.logo" to previewChannel?.displayLogoUrl.orEmpty(),
                        ),
                        pageZone = "controls",
                        modifier = Modifier.fillMaxSize(),
                    ) {
                    PlayerHud(
                        player = hudEngine, // HUD drives the active engine
                        onBack = exitPlayer,
                        onPip = dockPlayer.takeUnless { miniOff }, // PiP/dock works for live on either engine now
                        onOpenSettings = if (TvBoxNav) {
                            {
                                leavePictureFor(settingsDoor)
                                contentFocusPending = true
                                onSelectSection(settingsDoor)
                            }
                        } else null,
                        onAudioMode = toAudioMode,
                        // The channel-list overlay draws ABOVE the HUD; while it's open the HUD goes inert so
                        // its hide/error focus grabs can't yank D-pad focus off the overlay.
                        inert = showChannelList || showHistoryList || showCategoryBrowser || showSubtitleSearch || showLocalSubPicker || showOtherChannels || showGuideOverlay ||
                            // The menu opened over the picture owns the D-pad: the HUD must not pull focus back to itself.
                            (railHasFocus && playerMode == PlayerMode.FULLSCREEN) || menuPending,
                        onChannelUp = zap?.let { z -> { z(-1) } },
                        onChannelDown = zap?.let { z -> { z(1) } },
                        onOpenChannelList = { liveVm.listOfPlaying(); showChannelList = true }
                            .takeIf { isTunedLive && zapChannels.isNotEmpty() },
                        // Live channels only, and only once Multiview is switched on: the channel on screen
                        // becomes tile 1 and the grid takes over. Everything it needs is already tuned.
                        onMultiview = if (multiviewEnabled && isTunedLive && previewChannel != null) {
                            { multiview = openMultiview(previewChannel, emptyList()) }
                        } else {
                            null
                        },
                        // The button exists only once the setting is on, and only on a live
                        // channel: there is nothing to record off a film that is already a file.
                        // The engine does not come into it. Recording fetches the channel itself rather
                        // than copying the open stream, so it works the same whichever engine is playing.
                        // On an archive programme (replayed, or the rewind inside one) the same button saves that
                        // programme from the provider's archive, whatever the live-recording setting says.
                        onRecordThis = when {
                            previewChannel?.catchup == true && onArchive -> liveVm::recordArchiveOnScreen
                            else -> previewChannel
                                ?.takeIf { recordWatchingEnabled && isTunedLive }
                                ?.let { channel -> { liveVm.togglePlayerRecording(channel) } }
                        },
                        recordingThis = if (onArchive) archiveSaved else recordingOnScreen,
                        onOpenHistoryList = if (isTunedLive) { { showHistoryList = true } } else null,
                        onGoToLive = if (isTunedLive && clip == null) liveVm::goToLive else null,
                        onScrubLive = clip?.let { it::scrub }
                            ?: if (isTunedLive && canRewindLive) liveVm::scrubLive else null,
                        rewindReachSec = clip?.let { it::reachSec }
                            ?: if (isTunedLive && canRewindLive) liveVm::currentRewindReachSec else null,
                        // Only collected where there is a timeline to draw them on.
                        liveProgrammes =
                            timelineProgrammes.takeIf { isTunedLive && canRewindLive && clip == null }.orEmpty(),
                        onPreviousChannel = if (isTunedLive && previousLiveChannel != null) liveVm::previousChannel else null,
                        // Non-null only while an archive is on screen, so movies, episodes and live TV get
                        // the single real clock and catch-up gets the pair.
                        watchingWallMs = { watchingWallState.value },
                        // "End of programme" only at the live edge: rewound, the programme on air is not the one being watched.
                        sleepProgrammeEndMs = if (isTunedLive && !timeshifted) {
                            { liveVm.zapGuide.value?.now?.stopMs }
                        } else null,
                        liveLeftRightRewinds = liveLeftRightRewinds,
                        liveKeys = liveKeys,
                        playerTiles = playerTiles,
                        timeshiftOffsetSec = clip?.let { it::leftSec }
                            ?: if (isTunedLive) { { timeshiftOffsetState.value } } else null,
                        onTuneToNumber = if (directTuneEnabled && isTunedLive && isLiveStream && !timeshifted && previewChannel != null) liveVm::tuneByNumber else null,
                        directTuneContextKey = previewChannel?.id ?: 0L,
                        // ADD SUBTITLES entry: movies/episodes only, and only when the play path set an
                        // item context. Opens the OpenSubtitles search overlay below.
                        onSearchSubtitles = if (!isLiveStream && !isLiveChannel && subtitleContext != null) {
                            { showSubtitleSearch = true }
                        } else null,
                        // Local subtitle file: same movie/episode gating, no account needed.
                        onSelectLocalSubtitle = if (!isLiveStream && !isLiveChannel && subtitleContext != null) {
                            { showLocalSubPicker = true }
                        } else null,
                        // In-stream favorite toggle for the current channel/movie/series.
                        favorite = favActive,
                        onToggleFavorite = favToggle,
                        // TV-box look: the channel info at the bottom, and the guide over the picture.
                        // Every live channel, also in the beat between two of them when the engine has not yet said it is live:
                        // the old full control bar must never show there.
                        liveChannel = isTunedLive,
                        // Empty right after CH± until the answer is this channel's, never the previous one's programme.
                        tvBoxInfo = if (TvBoxNav && !catchupActive) { _, behind ->
                            val offset = behind.takeIf { clip == null } // of a finished video it is the time left
                            val epg by liveVm.zapGuide.collectAsStateWithLifecycle()
                            val archiveEpg by liveVm.archiveNowNext.collectAsStateWithLifecycle()
                            val clock by tv.own.owntv.features.shell.components.rememberInfoClock()
                            // In the archive: the programme being watched and its progress at the watched moment. The
                            // live one shown here read as "it went back to live" and the bar as a broken seek.
                            // The moment itself is the clock less the offset (the info works it out): passing the
                            // watched instant as the clock took the offset off twice, the dot twice as far back.
                            val shownEpg = tv.own.owntv.features.live.archiveOrLiveGuide(offset, archiveEpg, epg, clock)
                            androidx.compose.foundation.layout.Box(Modifier.sduiZone("info")) {
                            tv.own.owntv.features.shell.components.TvBoxPlayerInfo(
                                tv.own.owntv.ui.theme.NumberingPrefs.numbered(previewChannel, zapChannels, zapListKey),
                                shownEpg, offset, clock,
                            )
                            }
                        } else null,
                        onOpenGuide = if (TvBoxNav && (isTunedLive || (isLiveStream && !catchupActive))) { { showGuideOverlay = true } } else null,
                        // The zap banner's now/next. Collected inside the slot, so only the banner redraws.
                        zapGuide = if (isLiveChannel) {
                            {
                                val guide by liveVm.zapGuide.collectAsStateWithLifecycle()
                                tv.own.owntv.features.shell.components.ZapGuideLines(guide)
                            }
                        } else null,
                        matchLine = matchSession?.takeIf { sportsConfig.scoreInInfoBar }?.let { s ->
                            { tv.own.owntv.features.sports.MatchScoreLine(sportsPlayback, s.match, sportsConfig.spoilerFree) }
                        },
                        onOtherChannels = matchSession?.takeIf { it.options.size > 1 }?.let { { showOtherChannels = true } },
                        otherChannelsCount = (matchSession?.options?.size ?: 1) - 1,
                        onToastOk = goalToast?.let { a -> { switchToMatch(a.match) } },
                        // The controls stay out of the way while the picture grows or shrinks.
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (collapsingFull) 0f else ((grow.value - 0.7f) / 0.3f).coerceIn(0f, 1f) },
                    )
                    }
                  }
                }
                goalToast?.let { a ->
                    tv.own.owntv.features.sports.GoalToast(a, Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(top = 45.mpx, end = 60.mpx))
                }
                if (showOtherChannels) {
                    val s = matchSession
                    if (s == null) showOtherChannels = false
                    else tv.own.owntv.features.sports.OtherChannelsPanel(
                        session = s,
                        playingId = previewChannel?.id,
                        onSwitch = { session, i ->
                            liveVm.playPicked(session.options[i].channel)
                            showOtherChannels = false
                        },
                        onDismiss = { showOtherChannels = false },
                    )
                }
                // OpenSubtitles search overlay (movies/episodes) — drawn above the HUD; the HUD is inert
                // while it's open so the D-pad stays on the overlay.
                if (showSubtitleSearch) {
                    tv.own.owntv.features.subtitles.SubtitleSearchScreen(
                        onDismiss = { showSubtitleSearch = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Local subtitle-file picker — hosted in a Dialog window, so D-pad focus
                // can't fall through to the HUD behind; picking imports a managed UTF-8 copy and
                // attaches it live to whichever engine is playing.
                if (showLocalSubPicker) {
                    tv.own.owntv.ui.components.StorageBrowser(
                        title = stringResource(R.string.content_subtitle_select_file),
                        mode = tv.own.owntv.ui.components.BrowseMode.FILE,
                        fileExtensions = setOf("srt", "ass", "ssa", "vtt", "webvtt"),
                        onPick = { file ->
                            showLocalSubPicker = false
                            scope.launch {
                                runCatching { subtitleController.applyLocal(file) }
                                    .onFailure { e ->
                                        localSubToast.show(e.message ?: subtitleLoadFailed)
                                    }
                            }
                        },
                        onDismiss = { showLocalSubPicker = false },
                    )
                }
                tv.own.owntv.ui.components.InAppToast(localSubToast)
                // A catch-up pick that could not be resolved. Raised from Live TV wherever an archive
                // URL comes back null — "Watch from start", "Go back to…" and the external hand-off —
                // all of which used to fail in complete silence.
                val catchupUnavailable = stringResource(R.string.content_epg_catchup_unavailable)
                LaunchedEffect(liveVm) {
                    liveVm.catchupUnavailable.collect { localSubToast.show(catchupUnavailable) }
                }
                // Back on a channel whose saved copy was kept: continue from there, or stay live.
                val timeshiftResumeAt by liveVm.timeshiftResumeAt.collectAsStateWithLifecycle()
                if (isFull && timeshiftResumeAt != null) {
                    tv.own.owntv.ui.components.TimeshiftResumeDialog(
                        onResume = liveVm::resumeTimeshift,
                        onGoLive = liveVm::dismissTimeshiftResume,
                    )
                }
                // TV-box look: the guide over the picture, and the channel panel with the categories beside it.
                if (showGuideOverlay && isFull && isLiveChannel) {
                    PanelEnter(fromY = 40f) { TvBoxGuideOverlay(liveVm, previewChannel?.id, onClose = { showGuideOverlay = false }) }
                }
                // Left — the playing channel's own provider category.
                if (showChannelList && isLiveChannel) {
                    if (TvBoxNav) {
                      Box(Modifier.pushedFromStart { menuPush }) {
                      PanelEnter(fromX = -48f) {
                        TvBoxPlayerPanels(
                            liveVm = liveVm,
                            previewChannel = previewChannel,
                            zapChannels = zapChannels,
                            title = zapOverlayTitle ?: stringResource(R.string.content_channel_overlay_title),
                            categoryKey = zapListKey ?: previewChannel?.categoryId?.let { tv.own.owntv.core.live.LiveKey.Folder(it) },
                            nowProgrammes = overlayProgrammes,
                            railItems = browserRailItems,
                            railCounts = browserRailCounts,
                            categoriesOpen = showCategoryBrowser,
                            inset = panelInset.value,
                            menuShift = menuPush,
                            categoriesWidth = CategoriesColumnWidth,
                            dockProgress = { playerDock.value },
                            onClose = { showChannelList = false },
                            // The picture first comes back from its corner, then shrinks into the preview:
                            // both at once resized the video surface faster than some decoders follow.
                            // The menu opens where the viewer is: over the picture, which stays playing.
                            // The same side menu as on the home screen: it slides in from the left and moves
                            // the channels, the categories and the picture aside; nothing closes under it.
                            onOpenMenu = openPlayerMenu,
                        )
                      }
                      }
                    } else if (showCategoryBrowser) {
                        // Second Left — every Live TV category (dark glass over the picture in the TV-box look).
                        androidx.compose.runtime.CompositionLocalProvider(
                            tv.own.owntv.ui.theme.LocalStagePalette provides if (TvBoxNav) tv.own.owntv.ui.theme.StagePalette.Dark else tv.own.owntv.ui.theme.LocalStagePalette.current,
                        ) {
                        tv.own.owntv.features.shell.components.CategoryBrowserOverlay(
                            railItems = browserRailItems,
                            railCounts = browserRailCounts,
                            // The list the player zaps in: a built-in rail or custom category when it came from one.
                            currentKey = zapListKey ?: previewChannel?.categoryId?.let { tv.own.owntv.core.live.LiveKey.Folder(it) },
                            onSelect = { key -> liveVm.loadChannelsForCategory(key) },
                            onDismiss = { liveVm.hideCategoryBrowser() },
                            modifier = Modifier.fillMaxSize(),
                        )
                        }
                    } else if (zapChannels.isNotEmpty() && !TvBoxNav) {
                        // First Left — the channels of the current category. A browsed-to category may
                        // hold a single channel, so this renders for any non-empty list.
                        tv.own.owntv.features.shell.components.ChannelListOverlay(
                            channels = tv.own.owntv.ui.theme.NumberingPrefs.placed(zapChannels, zapListKey),
                            currentId = previewChannel?.id,
                            nowProgrammes = overlayProgrammes,
                            favoriteIds = overlayFavoriteIds,
                            playlistMarks = overlayPlaylistMarks,
                            title = zapOverlayTitle,
                            showNumbers = directTuneEnabled,
                            onSelect = { liveVm.returnTo(it); showChannelList = false },
                            onDismiss = { showChannelList = false },
                            onOpenCategories = { liveVm.showCategories() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                // Right — recently watched, to hop straight back to the previous channel.
                if (showHistoryList && isLiveChannel && historyChannels.isNotEmpty() && TvBoxNav) {
                    TvBoxHistoryPanel(
                        liveVm, historyChannels, previewChannel?.id, overlayProgrammes, historyWatchedAt,
                        onClose = { showHistoryList = false },
                    )
                } else if (showHistoryList && isLiveChannel && historyChannels.isNotEmpty()) {
                    tv.own.owntv.features.shell.components.ChannelListOverlay(
                        channels = historyChannels,
                        currentId = previewChannel?.id,
                        nowProgrammes = overlayProgrammes,
                        favoriteIds = overlayFavoriteIds,
                        playlistMarks = overlayPlaylistMarks,
                        watchedAt = historyWatchedAt,
                        title = stringResource(R.string.content_category_recently_watched),
                        showNumbers = directTuneEnabled,
                        alignEnd = true,
                        onSelect = { liveVm.returnTo(it); showHistoryList = false },
                        onDismiss = { showHistoryList = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else if (!MiniPlayerPlace.outOfSight) { // its buttons must not take the remote past the screen's edge
                MiniPlayer(
                    player = if (liveOnExo) liveVm.previewEngine else mpvEngine,
                    onExpand = expandPlayer,
                    onClose = exitPlayer,
                    onCycleSize = { scope.launch { settingsRepo.setMiniPlayerSizePct(tv.own.owntv.core.player.MiniPlayerSize.next(miniSizePct)) } },
                    onCyclePosition = { scope.launch { settingsRepo.setMiniPlayerPosition(miniPos.next().name) } },
                    onAudioMode = toAudioMode,
                    entryFocusRequester = miniEntryFocus,
                    onBack = { runCatching { shellContentFocus.requestFocus() } },
                    modifier = Modifier.fillMaxSize().onFocusChanged { miniHasFocus = it.hasFocus },
                )
            }
        }
      } // the player is one screen, always dark
      }
    val drmStays = selectedSection == MainSection.LIVE_TV || selectedSection in PictureReturn.overPicture
    if (drmDesign && drmStays && multiview == null) {
        tv.own.owntv.features.drm.DrmScreen(
            here = drmHere && tv.own.owntv.MainActivity.from(context)?.inPip != true,
            liveVm = liveVm,
            shell = tv.own.owntv.features.drm.rememberDrmShell(playlists, activePlaylistId, liveWhole),
            actions = object : tv.own.owntv.features.drm.DrmActions {
                override fun watch() = openFullscreen(MainSection.LIVE_TV)
                override fun picture(box: tv.own.owntv.features.drm.DrmBox?) { drmBox = box }
                override fun playlist(id: Long) {
                    if (playerMode != PlayerMode.NONE) exitPlayerNow()
                    onSelectPlaylist(id)
                }
                override fun reload() =
                    shellVm.resync(playlists.filter { it.id == activePlaylistId }.ifEmpty { playlists })
                override fun settings(playlists: Boolean) {
                    if (playerMode == PlayerMode.FULLSCREEN) leavePictureFor(MainSection.SETTINGS)
                    settingsStart =
                        if (playlists) tv.own.owntv.features.shell.components.SettingsStart.sources() else null
                    contentFocusPending = true
                    onSelectSection(MainSection.SETTINGS)
                }
                override fun search() {
                    if (playerMode == PlayerMode.FULLSCREEN) leavePictureFor(MainSection.SEARCH)
                    contentFocusPending = true
                    onSelectSection(MainSection.SEARCH)
                }
                override fun left() {
                    restoreFocus = true
                    if (playerMode == PlayerMode.NONE) contentFocusPending = true
                }
                override fun exit() = onExitApp()
            },
        )
    }

    // Programme reminders: when one comes up, ask to switch, switch, or only say so (the
    // Programme reminders setting) — over whatever is on screen, the player included.
    val reminderManager = koinInject<tv.own.owntv.core.reminder.ReminderManager>()
    val dueReminders by reminderManager.due.collectAsStateWithLifecycle()
    val reminderMode by settingsRepo.reminderMode.collectAsStateWithLifecycle(tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK)
    val dueReminder = dueReminders.firstOrNull { it.profileId == activeProfileId }
    val watchReminder: (tv.own.owntv.core.database.entity.ReminderEntity) -> Unit = { r ->
        scope.launch {
            reminderManager.dismiss(r.id)
            homeVm.stopPreview()
            leaveMultiview()
            if (liveVm.ensurePlayingByIdAsync(r.channelId)) openFullscreen(MainSection.LIVE_TV)
        }
    }
    val reminderText = dueReminder?.let { listOf(it.title, tv.own.owntv.features.epg.reminderEyebrow(it)).joinToString(" · ") }
    LaunchedEffect(dueReminder?.id, reminderMode) {
        val r = dueReminder ?: return@LaunchedEffect
        // Woken from standby the list can still be the one from before: a programme that is over is not switched to.
        if (r.stopMs <= System.currentTimeMillis()) { reminderManager.dismiss(r.id); return@LaunchedEffect }
        when (reminderMode) {
            tv.own.owntv.core.settings.SettingsRepository.ReminderMode.SWITCH -> watchReminder(r)
            tv.own.owntv.core.settings.SettingsRepository.ReminderMode.NOTIFY -> {
                reminderText?.let(localSubToast::show)
                reminderManager.dismiss(r.id)
            }
            tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK -> Unit
        }
    }
    if (dueReminder != null && reminderMode == tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK) {
        tv.own.owntv.features.epg.ReminderPrompt(
            reminder = dueReminder,
            onWatch = { watchReminder(dueReminder) },
            onDismiss = { scope.launch { reminderManager.dismiss(dueReminder.id) } },
        )
    }
    if (showExit) {
        ExitDialog(onConfirm = onExitApp, onDismiss = { showExit = false })
    }
    if (showAvatarPicker) {
        AvatarPickerDialog(
                selectedId = avatarId,
                onSelect = onSetAvatar,
                customPath = avatarPath,
                onPickCustom = { showAvatarPicker = false; showAvatarChooser = true },
                onClearCustom = { onClearCustomAvatar(); showAvatarPicker = false },
                onDismiss = { showAvatarPicker = false },
        )
    }
    if (showAvatarChooser) {
        tv.own.owntv.features.profiles.ProfilePictureChooser(
                hasImage = avatarPath.isNotBlank(),
                onPicked = { file -> onSetCustomAvatar(file); showAvatarChooser = false },
                onClear = { onClearCustomAvatar(); showAvatarChooser = false },
                onDismiss = { showAvatarChooser = false },
            )
    }
    if (showPlaylistPicker) {
        tv.own.owntv.ui.components.OwnTVPopup(onDismissRequest = { showPlaylistPicker = false }, stageLayout = true) {
            tv.own.owntv.features.shell.components.StagePlaylistMenu(
                playlists = choosable,
                activeId = activePlaylistId,
                pillLabel = playlistLabel,
                pillBounds = playlistPillBounds,
                onSelect = onSelectPlaylist,
                onResync = { shellVm.resync(playlists.filter { it.id == activePlaylistId }.ifEmpty { playlists }) },
                onDismiss = { showPlaylistPicker = false },
            )
        }
    }

    // A Guide auto-match keeps running when the Guide is left, and its review waits there for the
    // Guide to come back — but finishing off the Guide said nothing at all. Say how it went, here
    // because this layer is on screen everywhere, the player included. Not on the Guide itself:
    // there the line beside the button, or the review window, already says it.
    val epgMatchToast = tv.own.owntv.ui.components.rememberInAppToast()
    val shellLiveView by liveVm.liveView.collectAsStateWithLifecycle()
    val guideOnScreen = playerMode != PlayerMode.FULLSCREEN && multiview == null &&
        (
            selectedSection == MainSection.EPG ||
            (selectedSection == MainSection.LIVE_TV && shellLiveView == tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE)
        )
    val currentGuideOnScreen by rememberUpdatedState(guideOnScreen)
    var finishedMatch by remember { mutableStateOf<tv.own.owntv.features.epg.EpgMatchSummary?>(null) }
    LaunchedEffect(epgVm) {
        epgVm.matchFinished.collect { if (!currentGuideOnScreen) finishedMatch = it }
    }
    finishedMatch?.let { summary ->
        val text = tv.own.owntv.features.epg.epgMatchSummaryText(summary)
        LaunchedEffect(summary) {
            epgMatchToast.show(text, durationMs = EPG_MATCH_TOAST_MS)
            finishedMatch = null
        }
    }
    tv.own.owntv.ui.components.InAppToast(epgMatchToast)

    // Automatic update check (GitHub Releases) shortly after launch, once per session: a small
        // top-right status card shows "Checking… / up to date" (auto-hides) or stays with
        // Update now / Later when a release is newer. Hidden while in Settings (its manual
        // "Check for updates" dialog drives the same state machine) and during playback.
        // Interrupted restore: the marker outlives the process, so if it's still set at launch
        // the last restore didn't complete. Acknowledging clears it.
        val restoreSettings = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val incompleteRestore by restoreSettings.restoreInProgress.collectAsStateWithLifecycle(initialValue = null)
    var restoreNoticeDismissed by remember { mutableStateOf(false) }
    incompleteRestore?.takeIf { !restoreNoticeDismissed }?.let { description ->
        val dismissRestoreNotice: () -> Unit = {
            restoreNoticeDismissed = true
            scope.launch { restoreSettings.clearRestoreMarker() }
        }
        IncompleteRestoreDialog(
                description = description,
                onDismiss = dismissRestoreNotice,
            )
    }

        val updateManager = koinInject<UpdateManager>()
        var showStartupToast by remember { mutableStateOf(false) }
        // A download the viewer put away with Later comes back as "Install" by itself once the file is in.
        LaunchedEffect(Unit) {
            var wasDownloading = false
            updateManager.state.collect { s ->
                if (s is UpdateManager.State.Ready && wasDownloading) showStartupToast = true
                wasDownloading = s is UpdateManager.State.Downloading
            }
        }
        var showChangelog by remember { mutableStateOf(false) }
        // The Telegram note: at the first entry, then now and then (see TelegramWelcomePrefs), only on a quiet
        // screen and never over an update the viewer is being asked about.
        val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
        var showTelegram by remember { mutableStateOf(false) }
        val quiet = selectedSection != MainSection.SETTINGS && playerMode == PlayerMode.NONE
        val updateState by updateManager.state.collectAsStateWithLifecycle()
        // While the update card is up (asking, downloading or ready to install) the Telegram note waits.
        val updateAsking = updateState is UpdateManager.State.Available || updateState is UpdateManager.State.Ready ||
            updateState is UpdateManager.State.Downloading || updateState is UpdateManager.State.Installing
        LaunchedEffect(quiet) {
            if (quiet && !showTelegram && !shellVm.telegramAsked && TelegramWelcomePrefs.due(appContext)) {
                kotlinx.coroutines.delay(1_500)
                shellVm.telegramAsked = true
                showTelegram = true
            }
        }
        if (showTelegram && quiet && !updateAsking) {
            TelegramWelcome(
                onDismiss = { showTelegram = false; TelegramWelcomePrefs.markShown(appContext) },
                onNever = { showTelegram = false; TelegramWelcomePrefs.never(appContext) },
            )
        }
        val settingsRepo = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
        val updateCheckOnStart by settingsRepo.updateCheckOnStart.collectAsStateWithLifecycle(initialValue = false)
        // Looks again every few hours while the TV is on, as the update settings say; an update found that way is
        // shown (and installed, when automatic) by the same card as the one at start.
        LaunchedEffect(tv.own.owntv.ui.theme.UpdatePrefs.every) {
            val hours = tv.own.owntv.ui.theme.UpdatePrefs.every.hours
            if (hours <= 0) return@LaunchedEffect
            while (true) {
                kotlinx.coroutines.delay(hours * 3_600_000L)
                if (!showStartupToast) { showStartupToast = true; updateManager.checkByItself() }
            }
        }
        LaunchedEffect(updateCheckOnStart) {
            // Once per launch: a rebuilt shell must not bring the "latest version" card back.
            if (updateCheckOnStart && !showStartupToast && !shellVm.startupUpdateCheckDone) {
                kotlinx.coroutines.delay(5_000)
                shellVm.startupUpdateCheckDone = true
                showStartupToast = true
                updateManager.checkByItself()
            }
        }
        if (showChangelog) {
            // Full "What's New" changelog (same dialog the manual Settings check uses), shown when
            // the startup card's "What's New" is pressed. No re-check — the release is already loaded.
            val dismissChangelog: () -> Unit = {
                showChangelog = false
                showStartupToast = false
                updateManager.reset()
            }
            UpdateDialog(onDismiss = dismissChangelog, checkOnOpen = false)
        } else if (showStartupToast && selectedSection != MainSection.SETTINGS && playerMode == PlayerMode.NONE) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                androidx.compose.foundation.layout.Column(
                    Modifier.padding(top = 40.mpx, end = 40.mpx),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.mpx),
                ) {
                    UpdateStatusToast(
                        onDone = { showStartupToast = false; updateManager.reset() },
                        onViewChangelog = { showChangelog = true },
                    )
                    tv.own.owntv.ui.components.TvNoticeStack()
                }
            }
        } else if (tv.own.owntv.ui.components.TvNotices.items.isNotEmpty()) {
            Box(Modifier.fillMaxSize().padding(top = 40.mpx), contentAlignment = Alignment.TopCenter) {
                tv.own.owntv.ui.components.TvNoticeStack()
            }
        }
    }
    }
}

/** A goal toast stays this long. */
private const val GOAL_TOAST_MS = 8_000L

/** How long a channel stays on screen before the ones watched before it are read again. */
private const val RECENT_SETTLE_MS = 300L

/** Long enough to read "Auto-matched 12 channels. 40 channels need review." from the sofa. */
private const val EPG_MATCH_TOAST_MS = 6_000L

/** A thin bar shown above the browse UI when the device loses internet. */
@Composable
private fun OfflineBanner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .stageGlass(0.dp, overContent = true)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.content_offline_banner),
            style = tv.own.owntv.ui.theme.stageText(25, 600),
            color = tv.own.owntv.ui.theme.StageColors.Text,
        )
    }
    }

/** The line under a rail item at Size = Extra wide; real data only, so most items can have none. */
@Composable
private fun railDetail(section: MainSection, d: RailDetails): String? = when (section) {
    MainSection.LIVE_TV -> d.lastChannel?.let { stringResource(R.string.shell_rail_detail_last, it) }
    MainSection.MOVIES -> d.resumeMovie?.let { stringResource(R.string.shell_rail_detail_resume, it) }
    MainSection.SERIES -> d.episode?.let { e ->
        val title = stringResource(R.string.shell_rail_detail_episode, e.series, stringResource(R.string.content_season_episode, e.season, e.episode))
        stringResource(if (e.resume) R.string.shell_rail_detail_resume else R.string.shell_rail_detail_next, title)
    }
    MainSection.MORE -> stringResource(R.string.shell_rail_detail_more)
    else -> null
}

/** How recently ◀ / ▶ or [focusRail] must have happened for a rail visit to open the rail. */
private const val RAIL_KEY_WINDOW_MS = 400L

/**
 * The TV-box menu is open once the user brought focus to it: already counted, or arriving right now just after
 * ◀ / ▶ (focus landing on the menu at start-up does not open it).
 */
private fun tvBoxMenuOpen(counted: Boolean, hasFocus: Boolean, keyAt: Long): Boolean =
    counted || (hasFocus && android.os.SystemClock.uptimeMillis() - keyAt <= RAIL_KEY_WINDOW_MS)

/**
 * The side menu as TV boxes show it: hidden, nothing at the screen edge, until ◀ from the content's
 * left edge focuses it; it opens over the content and goes again when focus leaves it. Overrides the
 * Navigation style setting (Docked / Floating) while on.
 */
@Suppress("ktlint:standard:property-naming")
internal const val TvBoxNav = true

/** Two Back presses this close together on the channels leave the app. */
@Suppress("ktlint:standard:property-naming")
private const val ExitBackWindowMs = 2_000L

/** How long the Settings sheet takes to slide in and out. */
private const val SheetSlideMs = 300

/** From the clock's own margin of 64 to the media library's of 36. */
private const val KINO_CLOCK_SHIFT = 28

/** Resizing the picture frame by frame reallocates the video's buffers each step: weak TVs jump straight to the result. */
private val FullGrowMs: Int get() = if (tv.own.owntv.ui.theme.MotionPrefs.smoothPlayer) tv.own.owntv.ui.theme.MotionPrefs.ms(320) else 0
private val FullShrinkMs: Int get() = if (tv.own.owntv.ui.theme.MotionPrefs.smoothPlayer) tv.own.owntv.ui.theme.MotionPrefs.ms(260) else 0

/** After leaving full screen for the app menu: long enough for the channels screen to take its focus first. */
private val MenuAfterExitMs: Long get() = if (tv.own.owntv.ui.theme.DevicePerf.lite) 60L else 450L

/** The categories column beside the player's channel panel. */
internal val CategoriesColumnWidth = tv.own.owntv.features.shell.components.CATEGORIES_WIDTH.mpx

/** The picture moving into the corner beside the channel panel, and back. */

/** The picture moves into the corner beside the channel panel, and back, at once: a sliding picture showed its old frame. */
private val DockMs: Int get() = 0

/** How often, and how far apart, the shell tries to put focus in a screen that is still composing. */
private const val ContentFocusTries = 60
private const val ContentFocusStepMs = 50L

/** How long the side menu takes to move the screen aside. */
private const val MENU_PUSH_MS = 300

/** How long the first picture of a channel takes to fade in from black. */
private const val PICTURE_FADE_MS = 320

/** How long after the engine reports the picture the fade starts. */
private const val PICTURE_REVEAL_DELAY_MS = 250L

/** Frames a section takes to change, its effects included. */
private const val SECTION_SETTLE_FRAMES = 3
