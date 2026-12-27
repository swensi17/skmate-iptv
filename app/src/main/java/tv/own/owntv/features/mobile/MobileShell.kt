@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.sign
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.MainActivity
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.mobile.kit.LocalLaidOutHeight
import tv.own.owntv.features.mobile.kit.LocalPagePlace
import tv.own.owntv.features.mobile.kit.LocalSwipeEdges
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileTopBar
import tv.own.owntv.features.mobile.kit.Neighbour
import tv.own.owntv.features.mobile.kit.PagePlace
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.mobile.kit.SwipeEdges
import tv.own.owntv.features.mobile.kit.SwipePages
import tv.own.owntv.features.mobile.kit.rememberTouch
import tv.own.owntv.features.mobile.live.MobileChannels
import tv.own.owntv.features.mobile.live.MobileGroups
import tv.own.owntv.features.mobile.live.MobileProgramme
import tv.own.owntv.features.mobile.player.Dock
import tv.own.owntv.features.mobile.player.DockGuide
import tv.own.owntv.features.mobile.player.DockLayout
import tv.own.owntv.features.mobile.player.DockPicture
import tv.own.owntv.features.mobile.player.DockPrefs
import tv.own.owntv.features.mobile.player.DockTitle
import tv.own.owntv.features.mobile.player.MobilePlayerHost
import tv.own.owntv.features.mobile.player.dockFor
import tv.own.owntv.features.mobile.playlist.MobileAddPlaylist
import tv.own.owntv.features.mobile.playlist.MobileEditPlaylist
import tv.own.owntv.features.mobile.playlist.MobilePlaylists
import tv.own.owntv.features.mobile.playlist.PendingGuideEffect
import tv.own.owntv.features.mobile.playlist.SettingsImport
import tv.own.owntv.features.mobile.settings.MobileGestures
import tv.own.owntv.features.mobile.settings.MobileGuides
import tv.own.owntv.features.mobile.settings.MobileSettings
import tv.own.owntv.features.mobile.settings.StartupUpdate
import tv.own.owntv.features.mobile.vod.MobileMoviePage
import tv.own.owntv.features.mobile.vod.MobileMovies
import tv.own.owntv.features.mobile.vod.MobileSeries
import tv.own.owntv.features.mobile.vod.MobileSeriesPage
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.TvNotices

private val TwoColumnsFrom = 600.dp
private const val WIDEST_TYPE = 1.5f
private const val EXIT_WINDOW_MS = 2_500L

/** The app on a phone or a tablet: the sections, the pages opened over them and the player over both. */
@Composable
internal fun MobileShell(
    shell: ShellViewModel,
    selected: MainSection,
    visible: Set<MainSection>,
    playlists: List<SourceEntity>,
    profile: Long?,
    link: LauncherDeepLink?,
    onLinkConsumed: () -> Unit,
    onSwitchProfile: () -> Unit,
    onExit: () -> Unit,
) {
    val playback = rememberMobilePlayback(shell)
    val settings: SettingsViewModel = koinViewModel()
    val nav = remember { MobileNav() }
    val tabs = mobileTabs(visible)
    val tab = tabs.tabFor(selected)
    var slot by remember { mutableStateOf<Rect?>(null) }
    var dockSlot by remember { mutableStateOf<Rect?>(null) }
    val select = { section: MainSection -> nav.clear(); shell.selectSection(section) }
    BackgroundWork(playback, playlists)
    StartupAction(playback, select)
    DeepLinks(playback, nav, link, profile, select, onLinkConsumed)
    MobileSessionEffects(playback)
    PendingGuideEffect(settings)
    CloseOnLeave(playback)
    ShellBack(nav, tabs, tab, select, onExit)
    val hasChannels by playback.models.live.hasLiveSources.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val window = remember { SmallWindow() }
        window.look(maxHeight, inPip = MainActivity.from(LocalContext.current)?.inPip == true)
        CompositionLocalProvider(LocalLaidOutHeight provides window.usual) {
            val dock = if (DockPrefs.on && hasChannels) dockFor(maxWidth.value, maxHeight.value) else Dock.NONE
            val inSight = tab == MainSection.LIVE_TV && nav.top == null
            SideEffect {
                playback.docks = dock != Dock.NONE
                playback.dockInSight = inSight
            }
            val stand = standOf(playback.mode, playback.live, playback.expanded, dock != Dock.NONE, inSight)
            // What the player or a programme lies over is out of sight, so it is not read out either.
            val covered = stand == Stand.OPEN || playback.guideOf != null
            // The player opens over a page that may still be typed in: its keyboard goes away with it.
            val focus = LocalFocusManager.current
            LaunchedEffect(covered) { if (covered) focus.clearFocus() }
            Box(if (covered) Modifier.clearAndSetSemantics {} else Modifier) {
                Frame(playback, stand, nav, tabs, tab, select, { if (!window.small) slot = it }) { wide ->
                    Section(tabs, tab, wide, dock, { if (!window.small) dockSlot = it }, playback, settings, nav, select, onSwitchProfile)
                }
            }
            MobilePlayerHost(playback, stand, window.small, if (stand == Stand.DOCK) dockSlot else slot)
            playback.guideOf?.let { channel ->
                CompositionLocalProvider(LocalPagePlace provides PagePlace(enters = true, top = true)) {
                    MobileFullPage(channel.name, playback::closeProgramme, widest = RowsWidth) { MobileProgramme(channel, playback, Modifier.fillMaxSize()) }
                }
            }
            MobileNotices(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = if (stand == Stand.STRIP) 152.dp else 80.dp))
            MobileFailures(Modifier.align(Alignment.Center).windowInsetsPadding(WindowInsets.safeDrawing))
            StartupUpdate(shell, quiet = stand != Stand.OPEN && nav.top == null)
        }
    }
}

/**
 * Whether the app is in the small window of picture in picture. The system's word and the window's size change a moment
 * apart, and a picture sent to a place squeezed in between keeps that size on some systems. So the size decides, and
 * the places under the list stay as they were in the [usual] window. Asked while laying out: what is placed in the
 * same pass already goes by it.
 */
private class SmallWindow {
    var usual = 0.dp
        private set
    var small = false
        private set

    fun look(height: Dp, inPip: Boolean) {
        small = height < SMALLEST || inPip && height < usual * GROWN
        if (!small || usual == 0.dp) usual = height
    }

    private companion object {
        /** Lower than any window the app is used in. */
        val SMALLEST = 240.dp
        const val GROWN = 0.9f
    }
}

@Composable
private fun ShellBack(nav: MobileNav, tabs: List<MainSection>, tab: MainSection, onSelect: (MainSection) -> Unit, onExit: () -> Unit) {
    val again = stringResource(R.string.shell_press_back_again)
    val feel = rememberTouch()
    var pressedAt by remember { mutableLongStateOf(0L) }
    BackHandler {
        val now = System.currentTimeMillis()
        when {
            nav.top != null -> nav.back()
            tab != tabs.first() -> onSelect(tabs.first())
            now - pressedAt < EXIT_WINDOW_MS -> {
                feel(MobileHaptics.DONE)
                onExit()
            }
            else -> {
                pressedAt = now
                feel(MobileHaptics.PRESS)
                TvNotices.show(again, millis = EXIT_WINDOW_MS)
            }
        }
    }
}

/** The tabs, the strip of the player put away, and what stands between them. */
@Composable
private fun Frame(
    playback: MobilePlayback,
    stand: Stand,
    nav: MobileNav,
    tabs: List<MainSection>,
    tab: MainSection,
    onSelect: (MainSection) -> Unit,
    onSlot: (Rect?) -> Unit,
    content: @Composable (wide: Boolean) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val side = maxWidth > maxHeight
    // Two columns only where the list keeps enough room beside the tabs and the system's buttons.
    val edgeInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val taken = edgeInsets.calculateLeftPadding(LayoutDirection.Ltr) + edgeInsets.calculateRightPadding(LayoutDirection.Ltr)
    val wide = maxWidth - taken - (if (side) sideTabsWidth else 0.dp) >= TwoColumnsFrom * LocalDensity.current.fontScale.coerceIn(1f, WIDEST_TYPE)
    // Typing leaves the window to the list: the tabs and the strip come back with the keyboard gone.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val strip = stand == Stand.STRIP && !typing
    val bottom = strip || (!side && !typing)
    Row(Modifier.fillMaxSize()) {
        if (side) {
            val edges = WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            Box(Modifier.fillMaxHeight().windowInsetsPadding(edges), contentAlignment = Alignment.Center) {
                SideTabs(tabs, tab, onSelect)
            }
        }
        Column(Modifier.weight(1f).then(if (side) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier)) {
            Box(
                Modifier.weight(1f)
                    .then(if (bottom) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier),
            ) {
                Box(if (nav.top == null) Modifier else Modifier.clearAndSetSemantics {}) { content(wide) }
                nav.shown.forEach { route -> key(route) { Opened(route, playback, nav) } }
            }
            if (bottom) {
                val edges = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                Column(Modifier.windowInsetsPadding(edges).padding(horizontal = 10.dp, vertical = 4.dp).mobilePanel()) {
                    if (strip) MiniStrip(playback, onSlot)
                    if (!side && !typing) BottomTabs(tabs, tab, onSelect)
                }
            }
        }
    }
}

/** A page opened over the sections; one under another waits there, out of reach and with its keyboard put away. */
@Composable
private fun Opened(route: MobileRoute, playback: MobilePlayback, nav: MobileNav) {
    val top = route == nav.top
    val focus = LocalFocusManager.current
    LaunchedEffect(top) { if (!top) focus.clearFocus() }
    val enters = remember { nav.fresh == route }
    CompositionLocalProvider(LocalPagePlace provides PagePlace(enters, top)) {
        Box(if (top) Modifier else Modifier.clearAndSetSemantics {}) { Page(route, playback, nav) }
    }
}

/** The section open, between the ones beside it: a swipe goes to them, and it comes in from where it lies. */
@Composable
private fun SectionPages(tabs: List<MainSection>, tab: MainSection, onSelect: (MainSection) -> Unit, content: @Composable () -> Unit) {
    val index = tabs.indexOf(tab)
    val last = remember { intArrayOf(index) }
    val side = remember(tab) { (index - last[0]).sign.also { last[0] = index } }
    val names = tabs.map { it.mobileTitle() }
    fun beside(at: Int) = tabs.getOrNull(at)?.let { Neighbour(names[at]) { onSelect(it) } }
    val edges = SwipeEdges(beside(index - 1), beside(index + 1))
    key(tab) {
        CompositionLocalProvider(LocalSwipeEdges provides edges) { SwipePages(edges.before, edges.after, enter = side, content = content) }
    }
}

@Composable
private fun Section(
    tabs: List<MainSection>,
    tab: MainSection,
    wide: Boolean,
    dock: Dock,
    onDockSlot: (Rect?) -> Unit,
    playback: MobilePlayback,
    settings: SettingsViewModel,
    nav: MobileNav,
    onSelect: (MainSection) -> Unit,
    onSwitchProfile: () -> Unit,
) {
    val kept = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        MobileTopBar(tab.mobileTitle()) {
            if (tab == MainSection.LIVE_TV) {
                MobileIconButton(OwnTVIcon.REC, stringResource(R.string.recording_title), { nav.open(MobileRoute.Recordings) })
            }
            MobileIconButton(OwnTVIcon.SEARCH, stringResource(R.string.common_nav_search), { nav.open(MobileRoute.Search) })
        }
        Box(Modifier.weight(1f)) {
            val docked = if (tab == MainSection.LIVE_TV) dock else Dock.NONE
            val plays = playback.shown && playback.live
            DockLayout(
                docked, wide,
                picture = { DockPicture(plays, onDockSlot) },
                title = { if (plays) DockTitle(playback) },
                guide = { if (plays) DockGuide(playback) },
            ) { columns ->
                SectionPages(tabs, tab, onSelect) {
                    kept.SaveableStateProvider(tab.name) {
                        when (tab) {
                            MainSection.MOVIES -> MobileMovies(playback, columns, { nav.open(MobileRoute.Groups(MediaType.MOVIE)) }) { nav.open(MobileRoute.Movie(it)) }
                            MainSection.SERIES -> MobileSeries(playback, columns, { nav.open(MobileRoute.Groups(MediaType.SERIES)) }) { nav.open(MobileRoute.Series(it)) }
                            MainSection.SETTINGS -> MobileSettings(settings, playback.models.live, nav, onSwitchProfile)
                            else -> MobileChannels(playback, columns, docked != Dock.NONE, { nav.open(MobileRoute.Groups(MediaType.LIVE)) }, playback::programmeOf) { nav.open(MobileRoute.AddPlaylist) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Page(route: MobileRoute, playback: MobilePlayback, nav: MobileNav) {
    val settings: SettingsViewModel = koinViewModel()
    when (route) {
        is MobileRoute.Movie -> MobileMoviePage(route.movie, playback, nav::back)
        is MobileRoute.Series -> MobileSeriesPage(route.show, playback, nav::back)
        MobileRoute.Playlists -> MobilePlaylists(settings, nav)
        is MobileRoute.EditPlaylist -> MobileEditPlaylist(route.source, settings, nav::back)
        MobileRoute.AddPlaylist -> {
            val import = remember(settings) { SettingsImport(settings) }
            val done = { settings.resetImport(); nav.back() }
            // The import runs in the view model: leaving the page does not stop it.
            MobileAddPlaylist(import, onDone = done, onBackground = nav::back, onBack = nav::back)
        }
        is MobileRoute.Groups -> MobileGroups(route.playlist, route.name, route.section, nav::back)
        MobileRoute.Gestures -> MobileGestures(nav::back)
        MobileRoute.Guides -> MobileGuides(nav::back)
        MobileRoute.Recordings -> MobileRecordings(playback, nav::back)
        MobileRoute.Search -> MobileSearch(playback, nav)
    }
}
