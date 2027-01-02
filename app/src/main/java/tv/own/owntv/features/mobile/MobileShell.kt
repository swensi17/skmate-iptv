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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.sign
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.mobile.kino.MobileKino
import tv.own.owntv.features.mobile.kino.MobileKinoPage
import tv.own.owntv.features.mobile.kit.LocalPagePlace
import tv.own.owntv.features.mobile.kit.LocalSwipeEdges
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.features.mobile.kit.MobileTopBar
import tv.own.owntv.features.mobile.kit.Neighbour
import tv.own.owntv.features.mobile.kit.PageCover
import tv.own.owntv.features.mobile.kit.PagePlace
import tv.own.owntv.features.mobile.kit.RowsWidth
import tv.own.owntv.features.mobile.kit.SwipeEdges
import tv.own.owntv.features.mobile.kit.SwipePages
import tv.own.owntv.features.mobile.kit.drawnUnless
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
import tv.own.owntv.features.mobile.player.PlayerStands
import tv.own.owntv.features.mobile.player.dockFor
import tv.own.owntv.features.mobile.playlist.MobileAddPlaylist
import tv.own.owntv.features.mobile.playlist.MobileEditPlaylist
import tv.own.owntv.features.mobile.playlist.MobilePlaylists
import tv.own.owntv.features.mobile.playlist.PendingGuideEffect
import tv.own.owntv.features.mobile.playlist.SettingsImport
import tv.own.owntv.features.mobile.settings.MobileBackup
import tv.own.owntv.features.mobile.settings.MobileBarSettings
import tv.own.owntv.features.mobile.settings.MobileGestures
import tv.own.owntv.features.mobile.settings.MobileGuides
import tv.own.owntv.features.mobile.settings.MobileMotionSettings
import tv.own.owntv.features.mobile.settings.MobileRowsSettings
import tv.own.owntv.features.mobile.settings.MobileSettings
import tv.own.owntv.features.mobile.settings.MobileSubtitleSettings
import tv.own.owntv.features.mobile.settings.MobileTags
import tv.own.owntv.features.mobile.settings.MobileVersions
import tv.own.owntv.features.mobile.settings.StartupUpdate
import tv.own.owntv.features.mobile.vod.MobileMoviePage
import tv.own.owntv.features.mobile.vod.MobileMovies
import tv.own.owntv.features.mobile.vod.MobileSeries
import tv.own.owntv.features.mobile.vod.MobileSeriesPage
import tv.own.owntv.features.mobile.vod.phoneDoor
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.libraryNews
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.title.LocalTitleDoor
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
    val live = playback.models.live
    val key by live.selectedKey.collectAsStateWithLifecycle()
    val tabs = BarRules.shown(visible, BarPrefs.chosen)
    val tab = BarRules.lit(tabs, selected, key)
    var slot by remember { mutableStateOf<Rect?>(null) }
    var dockSlot by remember { mutableStateOf<Rect?>(null) }
    val select = { section: MainSection -> nav.clear(); shell.selectSection(section) }
    val open = rememberTabOpener(live, tabs, key, select)
    nav.home = { open(tabs.first()) }
    BackgroundWork(playback, playlists)
    StartupAction(playback, select)
    DeepLinks(playback, nav, link, profile, select, onLinkConsumed)
    MobileSessionEffects(playback)
    PendingGuideEffect(settings)
    libraryNews(settings)
    CloseOnLeave(playback)
    ShellBack(nav, tabs, tab, open, onExit)
    val hasChannels by live.hasLiveSources.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalTitleDoor provides phoneDoor(playback, nav)) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dock = if (DockPrefs.on && hasChannels) dockFor(maxWidth.value, maxHeight.value) else Dock.NONE
        val inSight = tab.section == MainSection.LIVE_TV && nav.top == null
        SideEffect {
            playback.docks = dock != Dock.NONE
            playback.dockInSight = inSight
        }
        val stand = standOf(playback.mode, playback.live, playback.expanded, dock != Dock.NONE, inSight)
        // Under an open player the strip already keeps its place: the picture has where to go, and the list does not jump.
        val away = if (stand == Stand.NONE) stand else standOf(PlayerMode.MINI, playback.live, expanded = false, dock != Dock.NONE, inSight)
        val after = if (playback.expanded) standOf(playback.mode, playback.live, expanded = false, dock != Dock.NONE, inSight) else away
        // What the player or a programme lies over is out of sight, so it is not read out either.
        val covered = stand == Stand.OPEN || playback.guideOf != null
        // The player opens over a page that may still be typed in: its keyboard goes away with it.
        val focus = LocalFocusManager.current
        LaunchedEffect(covered) { if (covered) focus.clearFocus() }
        val cover = remember { PageCover() }
        Box((if (covered) Modifier.clearAndSetSemantics {} else Modifier).drawnUnless { cover.isWhole }) {
            Frame(playback, away == Stand.STRIP, nav, tabs, tab, open, { Page(it, playback, nav, visible) }, { slot = it }) { wide ->
                Section(tabs, tab, wide, dock, { dockSlot = it }, playback, settings, nav, open, onSwitchProfile)
            }
        }
        MobilePlayerHost(playback, PlayerStands(stand, after, slot, dockSlot), cover)
        playback.guideOf?.let { channel ->
            CompositionLocalProvider(LocalPagePlace provides PagePlace(enters = true, top = true)) {
                MobileFullPage(channel.name, playback::closeProgramme, widest = RowsWidth) { MobileProgramme(channel, playback, Modifier.fillMaxSize()) }
            }
        }
        MobileNotices(Modifier.align(Alignment.TopCenter))
        MobileFailures(Modifier.align(Alignment.Center).windowInsetsPadding(WindowInsets.safeDrawing))
        StartupUpdate(shell, quiet = stand != Stand.OPEN && nav.top == null) { nav.open(MobileRoute.Versions) }
    }
    }
}

/** Opens a button's page. The channels come back to the category they were left in, not to one with a button of its own. */
@Composable
private fun rememberTabOpener(live: LiveViewModel, tabs: List<MobileTab>, key: LiveKey, onSection: (MainSection) -> Unit): (MobileTab) -> Unit {
    val own = tabs.mapNotNull { it.key }
    val last = remember { arrayOf<LiveKey>(LiveKey.All) }
    SideEffect { if (key !in own) last[0] = key }
    return { tab ->
        onSection(tab.section)
        val wanted = tab.key ?: last[0].takeIf { tab == MobileTab.CHANNELS && key in own }
        if (wanted != null) live.select(wanted)
    }
}

@Composable
private fun ShellBack(nav: MobileNav, tabs: List<MobileTab>, tab: MobileTab, onSelect: (MobileTab) -> Unit, onExit: () -> Unit) {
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
@Suppress("CyclomaticComplexMethod")
@Composable
private fun Frame(
    playback: MobilePlayback,
    putAway: Boolean,
    nav: MobileNav,
    tabs: List<MobileTab>,
    tab: MobileTab,
    onSelect: (MobileTab) -> Unit,
    page: @Composable (MobileRoute) -> Unit,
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
    val strip = putAway && !typing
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
                val covers = remember { mutableMapOf<MobileRoute, PageCover>() }
                val shown = nav.shown
                covers.keys.retainAll(shown.toSet())
                val over = shown.map { route -> covers.getOrPut(route) { PageCover() } }
                Box((if (nav.top == null) Modifier else Modifier.clearAndSetSemantics {}).drawnUnless { over.any { it.isWhole } }) { content(wide) }
                shown.forEachIndexed { at, route ->
                    key(route) { Opened(route, nav, over[at], Modifier.drawnUnless { over.getOrNull(at + 1)?.isWhole == true }) { page(route) } }
                }
            }
            if (bottom) {
                val edges = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                Column(Modifier.windowInsetsPadding(edges).padding(horizontal = 10.dp, vertical = 4.dp).mobilePanel()) {
                    if (strip) MiniStrip(playback, onSlot)
                    if (strip && !side) PanelLine()
                    if (!side && !typing) BottomTabs(tabs, tab, onSelect)
                }
            }
        }
    }
}

/** A page opened over the sections; one under another waits there, out of reach and with its keyboard put away. */
@Composable
private fun Opened(route: MobileRoute, nav: MobileNav, cover: PageCover, modifier: Modifier, page: @Composable () -> Unit) {
    val top = route == nav.top
    val focus = LocalFocusManager.current
    LaunchedEffect(top) { if (!top) focus.clearFocus() }
    val enters = remember { nav.fresh == route }
    CompositionLocalProvider(LocalPagePlace provides PagePlace(enters, top, cover = cover)) {
        Box(if (top) modifier else modifier.clearAndSetSemantics {}) { page() }
    }
}

/** The section open, between the ones beside it: a swipe goes to them, and it comes in from where it lies. */
@Composable
private fun SectionPages(tabs: List<MobileTab>, tab: MobileTab, onSelect: (MobileTab) -> Unit, content: @Composable () -> Unit) {
    val index = tabs.indexOf(tab)
    val last = remember { intArrayOf(index) }
    val side = remember(tab.section) { (index - last[0]).sign }
    SideEffect { last[0] = index }
    @Composable
    fun beside(step: Int) = BarRules.beside(tabs, tab, step)?.let { Neighbour(stringResource(it.label)) { onSelect(it) } }
    val edges = SwipeEdges(beside(-1), beside(1))
    key(tab.section) {
        CompositionLocalProvider(LocalSwipeEdges provides edges) { SwipePages(edges.before, edges.after, enter = side, content = content) }
    }
}

/** The section's name, and the search at its end: over a list it is always there, whatever stands on the bar below. */
@Composable
private fun SectionBar(tabs: List<MobileTab>, tab: MobileTab, nav: MobileNav) = MobileTopBar(stringResource(if (tab == MobileTab.KINO) R.string.kino_title else tab.label)) {
    if (tab.section == MainSection.LIVE_TV && MobileTab.RECORDINGS !in tabs) {
        MobileIconButton(OwnTVIcon.REC, stringResource(R.string.recording_title), { nav.open(MobileRoute.Recordings) })
    }
    if (tab.section != MainSection.SETTINGS || MobileTab.SEARCH !in tabs) MobileIconButton(OwnTVIcon.SEARCH, stringResource(R.string.common_nav_search), { nav.open(MobileRoute.Search) })
}

@Composable
private fun Section(
    tabs: List<MobileTab>,
    tab: MobileTab,
    wide: Boolean,
    dock: Dock,
    onDockSlot: (Rect?) -> Unit,
    playback: MobilePlayback,
    settings: SettingsViewModel,
    nav: MobileNav,
    onSelect: (MobileTab) -> Unit,
    onSwitchProfile: () -> Unit,
) {
    val kept = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (!tab.ownBar) SectionBar(tabs, tab, nav)
        Box(Modifier.weight(1f)) {
            val docked = if (tab.section == MainSection.LIVE_TV) dock else Dock.NONE
            val plays = playback.shown && playback.live
            DockLayout(
                docked, wide, plays,
                picture = { DockPicture(plays, onDockSlot) },
                title = { if (plays) DockTitle(playback) },
                guide = { if (plays) DockGuide(playback) },
            ) { columns ->
                SectionPages(tabs, tab, onSelect) {
                    kept.SaveableStateProvider(tab.section.name) {
                        when (tab.section) {
                            MainSection.MOVIES -> MobileMovies(playback, columns, { nav.open(MobileRoute.Groups(MediaType.MOVIE)) }) { nav.open(MobileRoute.Movie(it)) }
                            MainSection.SERIES -> MobileSeries(playback, columns, { nav.open(MobileRoute.Groups(MediaType.SERIES)) }) { nav.open(MobileRoute.Series(it)) }
                            MainSection.KINO -> MobileKino(playback, nav)
                            MainSection.SETTINGS -> MobileSettings(settings, playback.models.live, nav, onSwitchProfile)
                            MainSection.RECORDINGS -> TabPage { MobileRecordings(playback, nav::back) }
                            MainSection.SEARCH -> TabPage { MobileSearch(playback, nav) }
                            else -> MobileChannels(playback, columns, docked != Dock.NONE, { nav.open(MobileRoute.Groups(MediaType.LIVE)) }, playback::programmeOf) { nav.open(MobileRoute.AddPlaylist) }
                        }
                    }
                }
            }
        }
    }
}

/** A page that also opens over the sections, here as a section itself. */
@Composable
private fun TabPage(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalPagePlace provides PagePlace(enters = false, top = true, tab = true), content = content)

@Suppress("CyclomaticComplexMethod")
@Composable
private fun Page(route: MobileRoute, playback: MobilePlayback, nav: MobileNav, visible: Set<MainSection>) {
    val settings: SettingsViewModel = koinViewModel()
    when (route) {
        is MobileRoute.Movie -> MobileMoviePage(route.movie, playback, nav::back, route.place)
        is MobileRoute.Series -> MobileSeriesPage(route.show, playback, nav::back, route.place)
        is MobileRoute.KinoFilm -> MobileKinoPage(route.film, playback, nav::back, route.place) { nav.open(MobileRoute.KinoFilm(it)) }
        MobileRoute.Playlists -> MobilePlaylists(settings, nav)
        is MobileRoute.EditPlaylist -> MobileEditPlaylist(route.source, settings, nav::back)
        MobileRoute.AddPlaylist, MobileRoute.AddLibrary -> {
            val isLibrary = route == MobileRoute.AddLibrary
            DisposableEffect(isLibrary) {
                settings.addsLibrary = isLibrary
                onDispose { settings.addsLibrary = false }
            }
            val import = remember(settings) { SettingsImport(settings) }
            val done = { settings.resetImport(); nav.back() }
            // The import runs in the view model: leaving the page does not stop it.
            MobileAddPlaylist(
                import, onDone = done, onBackground = nav::back, onBack = nav::back,
                title = stringResource(if (isLibrary) R.string.kino_add else R.string.setup_add_playlist),
            )
        }
        is MobileRoute.Groups -> MobileGroups(route.playlist, route.name, route.section, nav::back)
        MobileRoute.Gestures -> MobileGestures(settings, nav::back)
        MobileRoute.Tags -> MobileTags(nav)
        MobileRoute.Guides -> MobileGuides(nav::back)
        MobileRoute.Recordings -> MobileRecordings(playback, nav::back)
        MobileRoute.Search -> MobileSearch(playback, nav)
        MobileRoute.Motion -> MobileMotionSettings(settings, nav::back)
        MobileRoute.Bar -> MobileBarSettings(visible, nav::back)
        MobileRoute.Rows -> MobileRowsSettings(settings, nav::back)
        MobileRoute.Subtitles -> MobileSubtitleSettings(settings, nav::back)
        MobileRoute.Backup -> MobileBackup(nav::back)
        MobileRoute.Versions -> MobileVersions(nav::back)
    }
}
