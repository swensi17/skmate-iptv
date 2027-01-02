package tv.own.owntv.features.live

import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.listScroll
import tv.own.owntv.ui.stage.shownByList
import tv.own.owntv.features.shell.MenuFollowsCursor
import tv.own.owntv.features.shell.MiniPlayerKeepsClear
import tv.own.owntv.features.shell.PanelFollowsCursor
import tv.own.owntv.features.shell.categoriesShown
import tv.own.owntv.features.shell.categoriesWidth
import tv.own.owntv.features.shell.components.TvBoxMenuWidth
import tv.own.owntv.features.shell.components.TvBoxPanels
import tv.own.owntv.features.shell.panelCursor
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.features.sdui.sduiZone
import kotlinx.coroutines.flow.distinctUntilChangedBy
import tv.own.owntv.core.epg.displayLogoUrl
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import tv.own.owntv.core.live.forLive
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.focus.FocusRequester as RowFocus
import tv.own.owntv.ui.components.pageTo
import tv.own.owntv.ui.components.pageView
import tv.own.owntv.ui.components.peekRow
import tv.own.owntv.ui.components.rested
import tv.own.owntv.ui.components.rowAt
import tv.own.owntv.ui.components.rowKey
import tv.own.owntv.ui.components.rowType
import tv.own.owntv.ui.theme.mpx
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import androidx.tv.material3.Text
import tv.own.owntv.R
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import tv.own.owntv.core.customize.categoryRestoreSummary
import tv.own.owntv.core.customize.CategoryRestorePlan
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.features.customize.MoveToCategoryDialog
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.core.settings.PanelSection
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.features.settings.data.computePanelWidths
import tv.own.owntv.features.settings.rememberPanelShares
import tv.own.owntv.features.shell.components.CategoryContextMenu
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.PagedList
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.components.withPoster
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.arranged
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.gridFocusTarget
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.features.shell.awayFromMenu
import tv.own.owntv.features.shell.isUpPress
import tv.own.owntv.features.shell.towardsMenu
import tv.own.owntv.features.touch.TouchNav

/** Live TV: the channel list, the stage beside it and the categories as a sheet or a column. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LiveScreen(
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    previewEnabled: Boolean = true,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    modifier: Modifier = Modifier,
    /**
     * Pins the list to one folder and takes the category rail away — how More → Favourites and
     * More → History show channels without a second copy of this list existing.
     */
    lockedKey: LiveKey? = null,
    /** Hands the shell what leaving the menu does here: back into the open categories, if any. */
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    menuOpen: Boolean = false,
    onMenuLeft: () -> Unit = {},
) {
    val vm: LiveViewModel = koinViewModel()
    // Locking and unlocking are one pair: the pin belongs to this screen's lifetime, not to the view
    // model's. On the television that view model is a single instance shared with the browse section,
    // so a pin left behind froze its category rail. `DisposableEffect` (not `LaunchedEffect`) also
    // means the pin is in place before the first frame, so the list never flashes the wrong folder.
    if (lockedKey != null) {
        val pinned = lockedKey
        DisposableEffect(pinned) {
            vm.lock(pinned)
            onDispose { vm.unlock() }
        }
    }
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val providerNames by vm.providerNames.collectAsStateWithLifecycle()
    val railFocus = remember { FocusRequester() }
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val count by vm.count.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val showChannelNumbers by vm.showChannelNumbers.collectAsStateWithLifecycle()
    val perCategoryNumbers = tv.own.owntv.ui.theme.NumberingPrefs.byPlace(selectedKey)
    val catchupPlayer by vm.catchupPlayer.collectAsStateWithLifecycle()
    val previewChannel by vm.previewChannel.collectAsStateWithLifecycle()
    // The channels watched before, for the history mark at each row's corner; read again when a channel is tuned.
    val watchedIds by androidx.compose.runtime.produceState(emptySet<Long>(), previewChannel?.id) {
        // Focus moving down the list changes the preview at every step: read once it rests, not per row.
        delay(WATCHED_SETTLE_MS)
        value = runCatching { vm.historyChannels(WATCHED_MARK_LIMIT).map { it.channel.id }.toSet() }.getOrDefault(emptySet())
    }
    val previewCategoryName by vm.previewCategoryName.collectAsStateWithLifecycle()
    val previewArmed by vm.previewArmed.collectAsStateWithLifecycle()
    val previewBlockedSingleSession by vm.previewBlockedSingleSession.collectAsStateWithLifecycle()
    val liveGuide by vm.zapGuide.collectAsStateWithLifecycle()
    // The archive left full screen goes on in the pane: its programme there, and the guide opens on it.
    val archiveInPane by vm.archiveInPane.collectAsStateWithLifecycle()
    val archiveGuide by vm.archiveNowNext.collectAsStateWithLifecycle()
    val watchedArchive by vm.watchedArchive.collectAsStateWithLifecycle()
    val nowNext = if (archiveInPane) archiveGuide else liveGuide
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()

    /** The search field's keyboard is open — ◀ then moves the text cursor, not to Categories. */
    var searchEditing by remember { mutableStateOf(false) }
    val sortMode by vm.sortMode.collectAsStateWithLifecycle()
    val livePreviewSetting by vm.livePreviewEnabled.collectAsStateWithLifecycle()
    val channels = vm.channels.collectAsLazyPagingItems()
    val anyMove by vm.moveState.collectAsStateWithLifecycle()
    val moveState = anyMove?.takeUnless { it.overPlayer }
    val categoryMoveState by vm.categoryMoveState.collectAsStateWithLifecycle()

    // What is on now for each loaded channel, against the stored guide. A channel with no guide is absent and
    // its row shows no second line.
    //
    // An appended page asks only about the channels it added; the view model keeps the rest. This
    // used to re-query every loaded channel on every append and again every 60 seconds, which deep
    // in a large category was a dozen chunked queries a minute to learn nothing new.
    // Read outside composition: copying every loaded channel on each recomposition cost a lot in big groups.
    LaunchedEffect(channels) {
        androidx.compose.runtime.snapshotFlow { channels.itemSnapshotList.items.filterNotNull() }
            .distinctUntilChangedBy { Triple(it.size, it.firstOrNull()?.id, it.lastOrNull()?.id) }
            .collect { vm.ensureNowPlaying(it) }
    }
    // Turnover happens on the minute, so wait for the next one rather than 60s from mount — otherwise
    // rows change late and at different instants from each other.
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            kotlinx.coroutines.delay(60_000 - (now % 60_000))
            LiveClock.now.longValue = System.currentTimeMillis()
            vm.refreshNowPlaying(channels.itemSnapshotList.items.filterNotNull())
        }
    }
    // Preview runs only when the player isn't busy (previewEnabled) AND the user hasn't turned it off.
    val effectivePreview = previewEnabled && livePreviewSetting

    // NOTE: do NOT stop the player when LiveScreen leaves composition — going fullscreen disposes
    // this screen, and stopping here would abort the stream that was just started. Playback is
    // stopped on fullscreen exit (shell BackHandler) instead.

    // TV-box look: the preview (picture and programme) stays on the channel being watched while focus only
    // passes over rows — on the way up to the search or the sort, say. It moves to a row focus rests on.
    // Not composition state: each focus step writes it, and a state read here rebuilt the whole screen
    // (list, panels, preview) on every key press, which a weak TV felt on each step.
    val pendingPreview = remember { kotlinx.coroutines.flow.MutableStateFlow<ChannelEntity?>(null) }
    // Settings › Auto-switch in the list, the same switch as the list over the picture: off, the channel under the
    // cursor is not tuned as you scroll; the first OK shows it in the pane, the second opens it full screen.
    val autoSwitch by org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
        .playerPanelDwell.collectAsStateWithLifecycle(false)
    val tuneOnFocus = !tv.own.owntv.features.shell.TvBoxNav || autoSwitch
    LaunchedEffect(Unit) {
        pendingPreview.collectLatest { ch ->
            if (ch == null) return@collectLatest
            delay(PREVIEW_DWELL_MS)
            vm.onChannelFocused(ch)
            pendingPreview.value = null
        }
    }

    // Leaving the app: where the cursor is goes to disk at once. Waiting for the preview's rest and the save's
    // own delay, a viewer who moved and left straight away came back to the old place.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        vm.rememberCursor(pendingPreview.value)
    }

    // TV-box look: back from full screen the preview takes the channel again at once, wherever focus lands —
    // into the menu, say, where no row focus would ask for it and the pane stayed black.
    LaunchedEffect(effectivePreview) {
        if (!tv.own.owntv.features.shell.TvBoxNav || !effectivePreview) return@LaunchedEffect
        delay(RETURN_PREVIEW_MS)
        previewChannel?.let { vm.playPanePreview(it) }
    }

    // ExoPlayer could not open the pane's channel: the same channel on mpv, as full screen does.
    val previewState by vm.previewEngine.state.collectAsStateWithLifecycle()
    val previewOnMpv by vm.previewOnMpv.collectAsStateWithLifecycle()
    LaunchedEffect(previewState, previewChannel?.id, effectivePreview) {
        if (!effectivePreview || previewState != tv.own.owntv.player.LivePreviewEngine.State.ERROR) return@LaunchedEffect
        previewChannel?.let { vm.previewFallback(it) }
    }

    // In-pane preview: play the focused channel after the focus settles (700ms). Disabled while the
    // fullscreen/mini player owns the surface (previewEnabled=false) to avoid two surfaces fighting.
    LaunchedEffect(previewChannel?.id, effectivePreview, previewArmed) {
        // previewArmed gates the case where the last channel was restored on startup — we don't auto-preview
        // it until the user actually focuses a channel (then it plays normally).
        if (!effectivePreview || !previewArmed) return@LaunchedEffect
        val ch = previewChannel ?: return@LaunchedEffect
        // In the TV-box look the dwell above has already waited.
        delay(if (tv.own.owntv.features.shell.TvBoxNav) 0L else 700L)
        vm.playPanePreview(ch)
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val selFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    // Right from the rail on an empty list: the list's search box, so a search with no results can be cleared.
    val listSearchFocus = remember { FocusRequester() }

    // CH+- key paging: shared settings + a hoisted rail state so the same modifier can page both the
    // category rail and this channel list. Channel-list pane focus is tracked separately from rail
    // focus so chNavPaging only consumes the keys for whichever pane is active.
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    val rememberLive by settingsVm.rememberLastLive.collectAsStateWithLifecycle()

    // "Remember last item per category": ON → each category keeps its own scroll position via a per-category
    // state map (so A→B→A lands back where you were in A). OFF → reset the shared state to the top whenever
    // the category changes (fixes the cross-category scroll-leak bug).
    val perCategoryStates = remember { mutableStateMapOf<LiveKey, androidx.compose.foundation.lazy.LazyListState>() }
    val perCategoryChannelIds = remember { mutableStateMapOf<LiveKey, Long>() }
    val effectiveListState =
        if (rememberLive) perCategoryStates.getOrPut(selectedKey) { androidx.compose.foundation.lazy.LazyListState() }
        else listState
    LaunchedEffect(selectedKey, rememberLive) {
        if (!rememberLive) runCatching { listState.scrollToItem(0) }
    }
    val catListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val categoryQuery by vm.categoryQuery.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var channelPaneFocused by remember { mutableStateOf(false) }
    var railPaneFocused by remember { mutableStateOf(false) }
    // Anywhere on the screen but the categories over it: the list, the buttons, the programme, the picture.
    var listSideFocused by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ChannelEntity?>(null) }
    var changingLogo by remember { mutableStateOf<ChannelEntity?>(null) }
    var matchingEpg by remember { mutableStateOf<ChannelEntity?>(null) }
    var offsettingEpg by remember { mutableStateOf<ChannelEntity?>(null) }
    var catchupChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    // The channel the "Schedule recording…" dialog is open for (#2).
    var schedulingChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    // Programme picked in the catch-up dialog, awaiting the "Watch from start / Watch channel" choice.
    // The Live picker used to start the archive straight from the pick, so the same programme opened
    // from the Guide (which asks) and from here behaved differently — this makes the two match.
    var catchupDetail by remember {
        mutableStateOf<Pair<ChannelEntity, tv.own.owntv.core.database.entity.EpgProgrammeEntity>?>(null)
    }
    var contextChannel by remember { mutableStateOf<ChannelEntity?>(null) } // long-press quick menu
    // Multiview: whether the menu offers it at all, how many tiles the grid has, and the confirmation
    // after a channel is kept (null = nothing to say).
    val liveSettings = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    // The setting the player's panel already had: off brings back the programme on ▶, here as there.
    val programmeBeside by vm.programmeBeside.collectAsStateWithLifecycle()
    val multiviewEnabled by liveSettings.multiviewEnabled.collectAsStateWithLifecycle(false)
    val multiviewTiles by liveSettings.multiviewTiles.collectAsStateWithLifecycle(
        tv.own.owntv.core.live.DEFAULT_MULTIVIEW_TILES,
    )
    // Also says where a scheduled recording landed ("Will record Sat 21:00").
    val multiviewToast = tv.own.owntv.ui.components.rememberInAppToast()
    val recordingChannelIds by vm.recordingChannelIds.collectAsStateWithLifecycle()
    // Resolved through resources rather than stringResource: the count is only known inside the click.
    val multiviewRes = androidx.compose.ui.platform.LocalContext.current.resources
    var contextCategory by remember { mutableStateOf<LiveRailItem?>(null) }
    // The rail row a category menu was opened from, kept after the menu closes so the cursor can go
    // back to that exact row. Held as a key, not an index: a Move changes the row's position.
    var contextCategoryKey by remember { mutableStateOf<LiveKey?>(null) }
    var hidingCategory by remember { mutableStateOf<LiveKey?>(null) }
    var railFocusRow by remember { mutableStateOf<Int?>(null) }
    // The channel the "Move to category…" flow is moving, with the origin captured at
    // menu-open time (the rail can't change under the modal, but capturing is still safer).
    var moveItem by remember { mutableStateOf<ChannelEntity?>(null) }
    var moveOriginKey by remember { mutableStateOf<String?>(null) }
    var moveOriginName by remember { mutableStateOf<String?>(null) }
    var creatingCategory by remember { mutableStateOf(false) }
    // When the long-press menu closes (Cancel, Favourite, Hide) WITHOUT opening another dialog, return focus
    // to the channel it was opened from — otherwise focus falls back to the nav panel.
    var contextMenuOpen by remember { mutableStateOf(false) }
    // Id of the channel the context menu was opened on, plus a dedicated requester bound to that row.
    // The previous restore was racy (delay(60) + selFocus bound to the *previewed* channel): when the
    // menu scrim disposed the focused menu button, Compose auto-restored focus and the category rail's
    // entry-redirect pinned it to the rail before selFocus.requestFocus() ran. Tracking the long-press
    // target by id and binding a dedicated requester makes the restore deterministic.
    var contextChannelId by remember { mutableStateOf<Long?>(null) }
    val contextFocus = remember { FocusRequester() }
    // The row focus really rests on: a requester can report success and still leave focus where it was
    // (a row carries several), so landing is checked here, not trusted.
    val focusedRowId = remember { longArrayOf(-1L) }
    // A channel just hidden from the menu and the row it stood on: the list drops it a moment later.
    var hidingId by remember { mutableStateOf<Long?>(null) }
    var hidingRow by remember { mutableStateOf(-1) }
    var enteringMoveMode by remember { mutableStateOf(false) }
    LaunchedEffect(moveState) { if (moveState != null) enteringMoveMode = false }
    // The list's item a channel is drawn in: with tiles one item is a whole row of them.
    fun itemOf(channelIndex: Int): Int = channelIndex / tv.own.owntv.ui.theme.ChannelViewPrefs.perItem
    fun channelAt(item: Int): Int = item * tv.own.owntv.ui.theme.ChannelViewPrefs.perItem

    // Bring row [idx] on screen only when it is not already fully there: returning focus to a row
    // that is visible must not yank the list so that row jumps to the top.
    suspend fun revealRow(idx: Int) {
        val info = effectiveListState.layoutInfo
        val item = itemOf(idx)
        val row = info.visibleItemsInfo.firstOrNull { it.index == item }
        val fullyVisible = row != null && row.offset >= info.viewportStartOffset && row.offset + row.size <= info.viewportEndOffset
        if (!fullyVisible) runCatching { effectiveListState.scrollToItem(item) }
    }
    // One requester per row position, for ▲/▼ stepping. Only composed rows are attached.
    val rowRequesters = remember { HashMap<Int, RowFocus>() }
    fun rowFocus(i: Int): RowFocus = rowRequesters.getOrPut(i) { RowFocus() }
    // Move to row [i]: scroll just enough to show it with one row of room (the edge-scroll rule), wait for
    // it to be laid out, then focus it. Works for a held key: nothing depends on focus search.
    // The row a burst of presses is heading for: every press counts from there, not from the row that
    // still has focus, and the newest press cancels the step still in flight.
    var stepTarget by remember { mutableStateOf<Int?>(null) }
    var stepJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val stepsMade = remember { intArrayOf(0) }
    // Coming into the channels from outside leads to a row of their choice. This is the place asked for by name.
    val goingTo = remember { arrayOfNulls<FocusRequester>(1) }
    fun goTo(place: FocusRequester): Boolean {
        goingTo[0] = place
        return runCatching { place.requestFocus() }.getOrDefault(false).also { goingTo[0] = null }
    }
    fun stepTo(i: Int) {
        stepsMade[0]++
        stepTarget = i
        stepJob?.cancel()
        stepJob = scope.launch {
            val info = effectiveListState.layoutInfo
            val row = info.visibleItemsInfo.firstOrNull { it.index == i }
            val step = ((info.visibleItemsInfo.firstOrNull()?.size ?: 0) + info.mainAxisItemSpacing).toFloat()
            val delta = when {
                row == null -> if (i > (info.visibleItemsInfo.lastOrNull()?.index ?: 0)) step else -step
                row.offset - step < info.viewportStartOffset -> row.offset - step - info.viewportStartOffset
                row.offset + row.size + step > info.viewportEndOffset -> row.offset + row.size + step - info.viewportEndOffset
                else -> 0f
            }
            if (delta != 0f) runCatching { effectiveListState.scrollBy(delta) }
            if (effectiveListState.layoutInfo.visibleItemsInfo.none { it.index == i }) runCatching { effectiveListState.scrollToItem(i) }
            // A jump to the far end of a long list lands on rows not read yet: nothing to focus until they are.
            kotlinx.coroutines.withTimeoutOrNull(STEP_LOAD_WAIT_MS) {
                val read = { i >= channels.itemCount || channels.peekRow(i) != null }
                androidx.compose.runtime.snapshotFlow(read).first { it }
            }
            withFrameNanos { }
            // Rows read meanwhile may have moved the one asked for off the screen.
            if (effectiveListState.layoutInfo.visibleItemsInfo.none { it.index == i }) {
                runCatching { effectiveListState.scrollToItem(i) }
                withFrameNanos { }
            }
            goTo(rowFocus(i))
            stepTarget = null
        }
    }
    val cyclic by remember {
        tv.own.owntv.features.settings.cyclicScrollFlow()
    }.collectAsStateWithLifecycle(false)

    /** The cursor onto row [idx], asked for until the row is drawn and has it. */
    suspend fun landOn(idx: Int, id: Long?) {
        repeat(LAND_TRIES) {
            withFrameNanos { }
            val isTaken = runCatching { rowFocus(idx).requestFocus() }.getOrDefault(false)
            if (isTaken && focusedRowId[0] == id) return
        }
    }

    /** What the viewer pressed while the look was changing. Not in an effect: landing ends the effect it ran in. */
    fun keysOn() {
        scope.launch { KeysAhead.shared.landed { withFrameNanos { } } }
    }

    /** ▲ or ▼ on the row at [index]. False leaves the key to the focus search, which goes up to the buttons. */
    fun stepList(e: androidx.compose.ui.input.key.KeyEvent, index: Int, up: Boolean): Boolean {
        val held = e.nativeKeyEvent.repeatCount > 0
        val step = listStep(stepTarget ?: index, channels.itemCount, up, cyclic, held)
        if (step is ListStep.Row) stepTo(step.index)
        return step is ListStep.Row
    }

    /** ▲ on the buttons over a looping list: its last channel. Tiles never looped. */
    fun closeCircle(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        val tiles = tv.own.owntv.ui.theme.ChannelViewPrefs.mode == tv.own.owntv.ui.theme.ChannelViewPrefs.TILES
        val last = overTools(channels.itemCount, cyclic, held = e.nativeKeyEvent.repeatCount > 0)
        if (last == null || tiles) return false
        stepTo(last)
        return true
    }

    // Land focus back on the long-pressed channel's row (or a sensible fallback if it's gone).
    suspend fun restoreToContextRow() {
        val targetId = contextChannelId
        if (targetId == null) { runCatching { selFocus.requestFocus() }; return }

        val idx = channels.itemSnapshotList.indexOfFirst { it?.id == targetId }
        if (idx >= 0) {
            revealRow(idx)
            withFrameNanos { } // wait one frame so the row is laid out and contextFocus is attached
            runCatching { contextFocus.requestFocus() }
        } else {
            // Row is gone (e.g. "Hide channel" removed it) — clear the anchor and land on the first row.
            contextChannelId = null
            runCatching { firstItemFocus.requestFocus() }
        }
    }
    LaunchedEffect(contextChannel) {
        val opened = contextChannel != null
        if (opened) { contextMenuOpen = true; return@LaunchedEffect }
        if (!contextMenuOpen) return@LaunchedEffect
        contextMenuOpen = false
        // A follow-up dialog (rename / match EPG / catch-up / move) grabs focus itself — only restore
        // for plain closes (Cancel, Favourite, Hide, Close). Those dialogs restore on their own close.
        if (renaming != null || changingLogo != null || matchingEpg != null || offsettingEpg != null || catchupChannel != null || schedulingChannel != null || enteringMoveMode ||
            moveItem != null || creatingCategory
        ) return@LaunchedEffect
        restoreToContextRow()
    }
    // The hidden channel leaves the list only after the menu has closed. If the row the cursor stood on went
    // with it, the cursor lands on the row that took its place instead of nowhere.
    LaunchedEffect(hidingId) {
        val gone = hidingId ?: return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull(HIDE_SETTLE_MS) {
            while (channels.itemSnapshotList.items.any { it.id == gone }) delay(HIDE_POLL_MS)
        }
        withFrameNanos { }
        hidingId = null
        val rows = channels.itemSnapshotList
        if (contextChannel != null || rows.isEmpty() || rows.any { it?.id == focusedRowId[0] }) return@LaunchedEffect
        val idx = rows.indexOfFirst { it?.id == contextChannelId }.takeIf { it >= 0 }
            ?: hidingRow.coerceIn(0, rows.lastIndex)
        revealRow(idx)
        withFrameNanos { }
        runCatching { rowFocus(idx).requestFocus() }
    }
    // The context menu closes before the shared Move-to-category dialog opens. Treat both the move
    // picker and its nested New-category prompt as one focus-owning flow, then restore the original
    // row only after the whole flow closes. Otherwise the menu-close effect can steal focus behind
    // the new dialog.
    var moveCategoryWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(moveItem, creatingCategory) {
        if (moveItem != null || creatingCategory) {
            moveCategoryWasOpen = true
        } else if (moveCategoryWasOpen) {
            moveCategoryWasOpen = false
            restoreToContextRow()
        }
    }
    // Rename restoration: re-assert row focus after dialog closes.
    var renameWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(renaming, changingLogo) {
        if (renaming != null || changingLogo != null) { renameWasOpen = true; return@LaunchedEffect }
        if (!renameWasOpen) return@LaunchedEffect
        renameWasOpen = false
        repeat(5) {
            delay(200)
            restoreToContextRow()
        }
    }
    // Catch-up restoration.
    var catchupWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(catchupChannel, catchupDetail) {
        if (catchupChannel != null || catchupDetail != null) { catchupWasOpen = true; return@LaunchedEffect }
        if (!catchupWasOpen) return@LaunchedEffect
        catchupWasOpen = false
        restoreToContextRow()
    }
    // Schedule-recording restoration.
    var schedulingWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(schedulingChannel) {
        if (schedulingChannel != null) { schedulingWasOpen = true; return@LaunchedEffect }
        if (!schedulingWasOpen) return@LaunchedEffect
        schedulingWasOpen = false
        restoreToContextRow()
    }
    // Channel reorder restoration.
    var reorderWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(moveState) {
        if (moveState != null) { reorderWasOpen = true; return@LaunchedEffect }
        if (!reorderWasOpen) return@LaunchedEffect
        reorderWasOpen = false
        restoreToContextRow()
    }
    // The Match EPG dialog grabbed focus while open — when it closes (pick/clear/dismiss), put focus
    // back on the channel it was opened for instead of letting it fall to the nav panel.
    var matchEpgWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(matchingEpg) {
        if (matchingEpg != null) { matchEpgWasOpen = true; return@LaunchedEffect }
        if (!matchEpgWasOpen) return@LaunchedEffect
        matchEpgWasOpen = false
        restoreToContextRow()
        // Picking a match rewrites customizations, which recreates the pager on its own schedule —
        // the rebuilt rows land a moment later and yank focus off the row we just restored, and the
        // exact timing varies with list size. Re-assert the target row briefly instead of racing a
        // single load-state transition.
        repeat(5) {
            delay(200)
            restoreToContextRow()
        }
    }
    // Same for the EPG-offset dialog: it owns focus while open, so hand it back to the channel row.
    var epgOffsetWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(offsettingEpg) {
        if (offsettingEpg != null) { epgOffsetWasOpen = true; return@LaunchedEffect }
        if (!epgOffsetWasOpen) return@LaunchedEffect
        epgOffsetWasOpen = false
        restoreToContextRow()
    }
    // Category rail focus restoration.
    var contextCategoryWasOpen by remember { mutableStateOf(false) }
    var categoryMoveWasOpen by remember { mutableStateOf(false) }

    // Land on the row the menu was opened from; fall back to the column if that row is gone (Hide).
    fun restoreToContextCategory() {
        val row = contextCategoryKey?.let { k -> railItems.indexOfFirst { it.key == k } }?.takeIf { it >= 0 }
        contextCategoryKey = null
        if (row != null) railFocusRow = row else runCatching { railFocus.requestFocus() }
    }
    LaunchedEffect(contextCategory, categoryMoveState) {
        if (contextCategory != null) contextCategoryWasOpen = true
        if (categoryMoveState != null) categoryMoveWasOpen = true

        if (contextCategory == null && contextCategoryWasOpen && categoryMoveState == null) {
            if (!categoryMoveWasOpen) {
                kotlinx.coroutines.delay(60)
                awaitLeft(hidingCategory) { railItems }
                hidingCategory = null
                restoreToContextCategory()
            }
            // Only now: until the cursor is on its way back, the categories wait for it open.
            contextCategoryWasOpen = false
        }
        if (categoryMoveState == null && categoryMoveWasOpen) {
            kotlinx.coroutines.delay(60)
            restoreToContextCategory()
            categoryMoveWasOpen = false
        }
    }
    // Returning from fullscreen: scroll to and focus the channel you were watching (waits for the list to load).
    // Also used by "Startup → Live · Favorites": there's no remembered channel yet, so land on the first row
    // (not the nav panel).
    LaunchedEffect(restoreFocus, channels.itemCount) {
        if (!restoreFocus || channels.itemCount == 0) return@LaunchedEffect
        val ch = previewChannel
        // The screen stays composed under full screen, so the row it remembers is the one the player was opened
        // from: the channel zapped to since is the one to land on.
        if (ch != null) perCategoryChannelIds[selectedKey] = ch.id
        val idx = if (ch != null) channels.itemSnapshotList.indexOfFirst { it?.id == ch.id } else -1
        if (idx >= 0) {
            revealRow(idx)
            // After a look was picked the keys already wait for the cursor.
            if (!KeysAhead.shared.isWaiting) delay(60)
            landOn(idx, channels.peekRow(idx)?.id)
        } else {
            delay(60)
            runCatching { firstItemFocus.requestFocus() }
            // Watched from another list, or too far down for the rows read so far: the list goes to it.
            if (ch == null) {
                vm.returnToWatched()
            } else {
                vm.returnChannel()?.takeIf { it.id == ch.id }?.let { vm.revealChannel(it) }
            }
        }
        if (vm.reveal.value == null) keysOn()
        onRestored()
    }
    // Opened from the menu: leaving the section stopped the channel, and with it went the row to land on.
    LaunchedEffect(Unit) {
        val landing = restoreFocus || previewChannel != null || vm.reveal.value != null
        if (tv.own.owntv.features.shell.TvBoxNav && !landing) {
            vm.returnToWatched()?.let { perCategoryChannelIds[selectedKey] = it }
        }
    }
    // Search's "Go to channel": scroll to where the channel sits so that part of the list loads, find
    // its row by id and focus it. The list can still be the old category's for a moment, so focus is
    // re-asserted for a short while; nothing found after ~5 s lands on the first row.
    val reveal by vm.reveal.collectAsStateWithLifecycle()
    LaunchedEffect(reveal, selectedKey) {
        val r = reveal ?: return@LaunchedEffect
        if (selectedKey != r.key) return@LaunchedEffect
        if (rememberLive) perCategoryChannelIds[selectedKey] = r.id
        var found = false
        // Once the viewer goes on from here, the cursor is theirs.
        val stepsBefore = stepsMade[0]
        for (attempt in generateSequence(0) { it + 1 }.take(50).takeWhile { stepsMade[0] == stepsBefore }) {
            if (channels.itemCount > 0) {
                val idx = channels.itemSnapshotList.indexOfFirst { it?.id == r.id }
                if (idx >= 0) {
                    revealRow(idx)
                    withFrameNanos { }
                    // By row number, as ▲/▼ and the jump do: the selected-row requester said yes and
                    // left focus on the first row when the list opened far from it.
                    // Once: focus may be in the search or the tools, with this row the last one it was on.
                    if (r.once || focusedRowId[0] != r.id) runCatching { rowFocus(idx).requestFocus() }
                    withFrameNanos { }
                    found = focusedRowId[0] == r.id
                    if (found) keysOn()
                    if (found && (r.once || attempt >= 8)) break
                } else {
                    val last = channels.itemCount - 1
                    runCatching { effectiveListState.scrollToItem(itemOf(r.position.coerceAtMost(last))) }
                }
            }
            delay(100)
        }
        if (!found && stepsMade[0] == stepsBefore) runCatching { firstItemFocus.requestFocus() }
        keysOn()
        vm.revealDone()
    }

    val selectedIndex = railItems.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val selectedItem = railItems.getOrNull(selectedIndex)
    val selectedLabel = selectedItem?.displayLabel() ?: stringResource(R.string.content_category_all_channels)

    val liveLayout by vm.liveLayout.collectAsStateWithLifecycle()
    val nowProgrammes by vm.nowProgrammes.collectAsStateWithLifecycle()
    val playlistMarks by vm.playlistMarks.collectAsStateWithLifecycle()
    val manyPlaylists by vm.manyPlaylists.collectAsStateWithLifecycle()
    // Separate panels keeps the categories on screen; the Stage layout opens them as a sheet on Left.
    val separate = liveLayout == tv.own.owntv.core.settings.SettingsRepository.LiveLayout.SEPARATE && lockedKey == null
    var categoriesOpen by remember { mutableStateOf(false) }
    // The side menu over the channels brings the categories with it and takes them along when it leaves.
    val categoriesUp = categoriesShown(categoriesOpen, menuOpen, hasPanel = !separate && lockedKey == null)
    var sortOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var historyOpen by remember { mutableStateOf(false) }
    // Adult categories behind the PIN: the More menu's row opens this, a right PIN opens them for the run.
    var adultPinOpen by remember { mutableStateOf(false) }
    val adultLocked by tv.own.owntv.core.content.AdultLock.locked.collectAsStateWithLifecycle()
    val moreToolFocus = remember { FocusRequester() }
    val historyToolFocus = remember { FocusRequester() }
    // The "Recently watched" menu was opened by its own button over that list, not from the tools' "More".
    var historyFromTool by remember { mutableStateOf(false) }
    val fixingGuide by vm.fixingGuide.collectAsStateWithLifecycle()
    val pickState by vm.pick.collectAsStateWithLifecycle()
    val duplicates by vm.duplicates.collectAsStateWithLifecycle()
    val hasLiveSources by vm.hasLiveSources.collectAsStateWithLifecycle()
    val sortToolFocus = remember { FocusRequester() }
    var sheetHadFocus by remember { mutableStateOf(false) }

    // The row the remote was on, by its number: the shared requesters could answer yes and leave the remote in
    // the programme column, with ◀ and Back doing nothing. A row off screen is brought into view first.
    // Without it, the requesters: after a long-press that row carries contextFocus instead of selFocus.
    fun focusCurrentRow(): Boolean {
        val idx = channels.itemSnapshotList.indexOfFirst { it?.id == focusedRowId[0] }
        if (idx < 0) {
            return runCatching { selFocus.requestFocus() }.getOrDefault(false) ||
                runCatching { contextFocus.requestFocus() }.getOrDefault(false) ||
                runCatching { firstItemFocus.requestFocus() }.getOrDefault(false)
        }
        val landed = effectiveListState.layoutInfo.visibleItemsInfo.any { it.index == itemOf(idx) } &&
            runCatching { rowFocus(idx).requestFocus() }.getOrDefault(false)
        if (!landed) {
            scope.launch {
                revealRow(idx)
                withFrameNanos { }
                runCatching { rowFocus(idx).requestFocus() }
            }
        }
        return true
    }
    // A look picked: the cursor goes on to the channel it was on, as soon as the new look has its row.
    var lookPicked by remember { mutableStateOf(0) }
    val looksFocused = remember { booleanArrayOf(false) }
    LaunchedEffect(lookPicked) {
        if (lookPicked == 0) return@LaunchedEffect
        for (attempt in generateSequence(0) { it + 1 }.take(LOOK_TRIES)) {
            withFrameNanos { }
            if (!looksFocused[0]) break
            focusCurrentRow()
        }
        keysOn()
    }
    // ▲ over the categories goes to the buttons over the channels, where the pane would put the cursor on a channel.
    fun focusTools() {
        goTo(listSearchFocus)
    }
    // The switch stands apart, over the picture: ▲ from the buttons and ▶ from the last one go to the look in use,
    // ▼ comes back to the button it was left from.
    val looksEntry = remember { FocusRequester() }
    val lastTool = remember { arrayOf(moreToolFocus) }
    fun toLooks(): Boolean = lockedKey == null && runCatching { looksEntry.requestFocus() }.getOrDefault(false)
    val lookKeys = LookKeys(
        looksEntry,
        before = { goTo(moreToolFocus) },
        below = { goTo(lastTool[0]) },
        // The top of a looping list: ▲ goes on to its last channel.
        above = { closeCircle(it) },
    )
    val categoriesVisible = lockedKey == null && (separate || categoriesOpen)
    val railCounts by (if (categoriesVisible) vm.railCounts else remember { kotlinx.coroutines.flow.MutableStateFlow(emptyMap<LiveKey, Int>()) })
        .collectAsStateWithLifecycle()
    val scheduleFocus = remember { FocusRequester() }
    val stageInfoFocus = remember { FocusRequester() }
    // TV-box look: ▶ on a channel puts its guide in the list's place; ◀ brings the list back.
    var guideChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    // The guide is a column beside the list: this says which of the two has the remote.
    var inGuide by remember { mutableStateOf(false) }
    // Read by the list's keys, written by the layout: whether the programme column stands beside the list.
    var threeColumnsNow by remember { mutableStateOf(false) }
    // The programme stands in the channels' place (the usual look after ▶): the list is hidden meanwhile.
    var guideInListPlace by remember { mutableStateOf(false) }
    // The programme under the cursor in the programme column: the stage beside tells about it.
    var guidePicked by remember { mutableStateOf<PickedProgramme?>(null) }
    LaunchedEffect(guideChannel?.id) { guidePicked = null }
    // The programme beside follows the list once the cursor rests: a held key read the guide and the archive of every
    // channel it passed, and drew the whole screen again on every row.
    val underCursor = remember {
        MutableSharedFlow<ChannelEntity>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    }
    LaunchedEffect(underCursor) {
        underCursor.rested().collect { ch ->
            val here = ch.id == focusedRowId[0] && !inGuide
            if (here && (guideChannel != null || threeColumnsNow)) guideChannel = ch
        }
    }
    var guideRefocus by remember { mutableIntStateOf(0) }
    var guidePoster by remember { mutableStateOf<tv.own.owntv.core.metadata.ProgrammeArt?>(null) }
    // The categories closed beside the guide: focus back into it. Another category picked: its list, not the guide.
    // A column of its own beside the list keeps what it shows until the cursor stands on another channel.
    LaunchedEffect(selectedKey) { if (!threeColumnsNow) guideChannel = null }
    // The guide in the list's place closes for the categories; the ▶ that closed them does not also open it.
    var categoriesClosedAt by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    LaunchedEffect(categoriesOpen) {
        when {
            !categoriesOpen -> categoriesClosedAt = android.os.SystemClock.uptimeMillis()
            !threeColumnsNow -> guideChannel = null
        }
    }
    var openProgramme by remember { mutableStateOf<Pair<ChannelEntity, tv.own.owntv.core.parser.XtEpgEntry>?>(null) }
    // Back closes the sheet: one level out.
    // Wherever the cursor is, except on the menu beside them: Back there closes the menu first.
    androidx.activity.compose.BackHandler(
        enabled = categoriesOpen && (railPaneFocused || !menuOpen),
    ) { categoriesOpen = false; focusCurrentRow() }
    // However the sheet closed (Back, a pick, ◀ to the rail), the next one starts fresh.
    LaunchedEffect(categoriesOpen) { if (!categoriesOpen) sheetHadFocus = false }
    val isByHand = { TouchNav.finger || TouchNav.cursor }
    PanelFollowsCursor(
        isOpen = categoriesOpen,
        cursor = {
            val isInWindow = contextCategory != null || categoryMoveState != null ||
                contextCategoryWasOpen || categoryMoveWasOpen
            panelCursor(railPaneFocused && !listSideFocused, menuOpen, isInWindow, isByHand())
        },
        onEnter = { runCatching { railFocus.requestFocus() } },
        onLeft = {
            categoriesOpen = false
            // Nowhere at all, not in another part of the screen: back to the channel.
            if (previewEnabled && !listSideFocused) focusCurrentRow()
        },
    )
    MenuFollowsCursor(
        menuOpen,
        isInList = { listSideFocused && !isByHand() },
        onLeft = {
            onChildFocused()
            onMenuLeft()
        },
    )

    // Opened while the list was still loading, focus has nowhere to land but the search field, and the first OK
    // then pops a keyboard. When the first rows arrive and focus is still sitting there untouched, move it to the list.
    var searchHasFocus by remember { mutableStateOf(false) }
    var landedOnList by remember { mutableStateOf(false) }

    // Focus from the categories to the channel list: the remembered channel, else the first row.
    fun focusChannelList() {
        // TV-box style: back to the channel on screen now (the preview), whatever was remembered before.
        val targetId = when {
            tv.own.owntv.features.shell.TvBoxNav -> previewChannel?.id ?: perCategoryChannelIds[selectedKey]
            rememberLive -> perCategoryChannelIds[selectedKey] ?: previewChannel?.id
            else -> previewChannel?.id
        }
        scope.launch {
            if (channels.itemCount > 0) {
                val rows = channels.itemSnapshotList
                val foundIdx = if (targetId != null) rows.indexOfFirst { it?.id == targetId } else -1
                val targetIdx = foundIdx.coerceAtLeast(0)
                revealRow(targetIdx)
                withFrameNanos { }
                repeat(3) {
                    // Onto the target row itself: the row focus rested on last (at startup the top one, taken while
                    // the preview was still loading) is not the channel on screen.
                    if (foundIdx >= 0) {
                        runCatching { rowFocus(foundIdx).requestFocus() }
                        withFrameNanos { }
                        if (focusedRowId[0] == targetId) return@launch
                    }
                    if (targetId != null && focusCurrentRow()) return@launch
                    if (runCatching { firstItemFocus.requestFocus() }.getOrDefault(false)) return@launch
                    withFrameNanos { }
                }
            } else {
                runCatching { listSearchFocus.requestFocus() }
            }
        }
    }

    LaunchedEffect(channels.itemCount > 0) {
        if (landedOnList || channels.itemCount == 0) return@LaunchedEffect
        landedOnList = true
        if (searchHasFocus && !searchEditing && searchQuery.isBlank() && lockedKey == null) focusChannelList()
    }

    // OK on the menu's open screen closes the categories too (see TvBoxPanels).
    LaunchedEffect(categoriesOpen) { tv.own.owntv.features.shell.components.TvBoxPanels.besideOpen = categoriesOpen }
    DisposableEffect(Unit) { onDispose { tv.own.owntv.features.shell.components.TvBoxPanels.besideOpen = false } }
    val closeBeside = tv.own.owntv.features.shell.components.TvBoxPanels.closeBeside
    val closeBesideAtStart = remember { closeBeside }
    LaunchedEffect(closeBeside) {
        if (closeBeside != closeBesideAtStart && categoriesOpen) { categoriesOpen = false; focusCurrentRow() }
    }
    // A finger has no ◀: its swipe opens the categories, and Back closes them wherever the focus was left.
    DisposableEffect(TouchNav.finger, separate, categoriesOpen) {
        val open = { categoriesOpen = true }
        TouchNav.openGroups = open.takeIf { !separate && !categoriesOpen && lockedKey == null }
        onDispose { TouchNav.openGroups = null }
    }
    // From the menu (▶ or Back): the categories when they are open beside it, else the shell's default.
    DisposableEffect(onEntryHook) {
        // Into the categories when they are open; otherwise onto the channel row, never the search above it.
        onEntryHook?.invoke {
            if (categoriesOpen) runCatching { railFocus.requestFocus() }.getOrDefault(false)
            // An empty list has the search field, not the panel that is on its way out.
            else tv.own.owntv.features.shell.TvBoxNav &&
                (focusCurrentRow() || (menuOpen && runCatching { listSearchFocus.requestFocus() }.getOrDefault(false)))
        }
        onDispose { onEntryHook?.invoke(null) }
    }
    val (categoryEntries, groupsHeading) = liveCategoryEntries(railItems, railCounts)
    val headerLabel = if (selectedItem?.key is LiveKey.Folder || selectedItem?.key is LiveKey.Custom) ProviderTags.parse(selectedLabel).name else selectedLabel

    // CH± in the categories moves the highlight only; OK picks.
    var catFocusIndex by remember { mutableStateOf<Int?>(null) }
    val categoriesModifier = Modifier
        .onFocusChanged {
            railPaneFocused = it.hasFocus
            // TV-box style the preview keeps playing beside the open categories, so coming back does not restart it.
            if (it.hasFocus && previewEnabled && !tv.own.owntv.features.shell.TvBoxNav) vm.stopPreview()
            // The sheet closes when focus leaves it (◀ to the rail) — not while its own menus are open,
            // and not on the "unfocused" report every node gets when it first attaches.
            if (it.hasFocus) sheetHadFocus = true
            // TV-box style the menu opens beside the categories (◀ again), so they stay; the list taking
            // focus closes them instead (see the list's focus below).
            else if (!tv.own.owntv.features.shell.TvBoxNav && sheetHadFocus && categoriesOpen && contextCategory == null && categoryMoveState == null) {
                sheetHadFocus = false
                categoriesOpen = false
            }
        }
        .chNavPaging(
            enabled = chNavEnabled,
            upSkip = chNavUpSkip,
            downSkip = chNavDownSkip,
            list = PagedList(
                isFocused = { railPaneFocused },
                lastIndex = { railItems.size - 1 },
                current = { catFocusIndex ?: selectedIndex },
                view = { catListState.pageView() },
                onJump = { idx ->
                    scope.launch {
                        catListState.pageTo(catFocusIndex ?: selectedIndex, idx)
                        catFocusIndex = idx
                        railFocusRow = idx
                    }
                },
            ),
        )
    val onCategorySelect: (Int) -> Unit = { idx ->
        railItems.getOrNull(idx)?.let { vm.select(it.key) }
        // Picked by a finger or a mouse beside the open menu: the menu leaves with them.
        if (categoriesUp) {
            categoriesOpen = false
            if (menuOpen) onMenuLeft()
            focusChannelList()
        }
    }
    val onCategoryLongSelect: (Int) -> Unit = { idx ->
        railItems.getOrNull(idx)?.let { item ->
            if (item.key is LiveKey.Folder || item.key is LiveKey.Custom || item.key == LiveKey.History) {
                contextCategory = item
                contextCategoryKey = item.key
            }
        }
    }

    // Manual panel widths (Settings → Layout → Panel widths), mapped onto Stage: Category = the sheet
    // (Stage) or the column (Separate), List and Preview split the rest; Preview 0% = full-width list.
    val panelShares = rememberPanelShares(PanelSection.LIVE, settingsVm)
    // The Stage layout has its own set: the sheet on its own scale, list + preview = 100.
    val panelOn by settingsVm.panelWidthEnabled.getValue(PanelSection.LIVE).collectAsStateWithLifecycle()
    val stageSaved by settingsVm.liveStageWidths.collectAsStateWithLifecycle()
    val stageWidths = stageSaved.takeIf { panelOn && !separate }
    // TV-box look: focus on this screen is the white card with soft corners, as in the categories.
    tv.own.owntv.features.sdui.SduiHostBox(
        id = "live",
        values = mapOf(
            "channel.name" to previewChannel?.let { ProviderTags.parse(it.name).name }.orEmpty(),
            "channel.number" to previewChannel?.number?.toString().orEmpty(),
            "channel.logo" to previewChannel?.displayLogoUrl.orEmpty(),
            "list.count" to count,
            "category.name" to headerLabel,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
    androidx.compose.runtime.CompositionLocalProvider(tv.own.owntv.ui.stage.LocalWhiteFocus provides tv.own.owntv.features.shell.TvBoxNav) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onFocusChanged { if (it.hasFocus) onChildFocused() },
    ) {
        // Horizontal geometry is a fraction of the 1920 design width, so every zoom reflows.
        val screenW = maxWidth
        fun fx(px: Int) = screenW * (px / 1920f)
        // TV-box look: the list sits closer to the screen's edge, using the room the old rail left.
        val margin = if (tv.own.owntv.features.shell.TvBoxNav) fx(28) else fx(64)
        val row = screenW - margin * 2
        val previewShown = if (separate) panelShares?.preview != 0 else stageWidths?.preview != 0
        val liveHints = listOf(
            stringResource(R.string.common_ok) to stringResource(R.string.content_key_watch),
            "◀" to stringResource(R.string.content_category_browser_title),
            "▶" to stringResource(R.string.content_key_schedule),
            stringResource(R.string.content_key_hold_ok) to stringResource(R.string.content_key_options),
        )
        val gapCat = fx(26)
        val gapStage = if (separate) fx(30) else fx(34)
        val colW: Dp
        var listW: Dp
        var stageW: Dp
        val sheetW: Dp
        if (separate && panelShares != null) {
            val p = computePanelWidths(panelShares, row, gapCat + if (previewShown) gapStage else 0.dp)
            colW = p.category; listW = p.list; stageW = p.preview; sheetW = 0.dp
        } else if (!separate && stageWidths != null) {
            // The sheet is a share of the screen; the row between the margins is list + preview.
            val rest = (row - if (previewShown) gapStage else 0.dp).coerceAtLeast(1.dp)
            colW = 0.dp
            sheetW = screenW * (stageWidths.sheet / 100f)
            listW = rest * (stageWidths.list / 100f)
            stageW = rest - listW
        } else {
            // The design's geometry.
            colW = fx(350); sheetW = fx(450)
            stageW = if (separate) fx(766) else fx(912)
            // TV-box look: the list runs right up to the preview, no empty band between them.
            listW = if (separate) fx(620) else if (tv.own.owntv.features.shell.TvBoxNav) row - stageW - gapStage else fx(846)
        }
        // TV-box look, the shared list: three columns — channels, the focused channel's programme and archive, and the
        // picture with what is on. The programme is always there, so the archive is found without knowing a key.
        val threeColumns = tv.own.owntv.features.shell.TvBoxNav && programmeBeside && !separate &&
            previewShown && lockedKey == null
        val guideW = if (threeColumns) fx(GUIDE_COLUMN) else 0.dp
        SideEffect { threeColumnsNow = threeColumns }
        LaunchedEffect(threeColumns, previewChannel?.id) {
            if (threeColumns && guideChannel == null) guideChannel = previewChannel
        }
        // The column put away: its programme must not come to stand in the list's place.
        LaunchedEffect(threeColumns) {
            if (!threeColumns) {
                guideChannel = null
                inGuide = false
            }
        }
        if (threeColumns) {
            stageW = fx(STAGE_COLUMN)
            listW = row - stageW - guideW - gapStage * 2
        }
        // With the remote in the programme the list steps back to its logos and the programme takes the room.
        val listSqueeze by androidx.compose.animation.core.animateDpAsState(
            if (threeColumns && inGuide && !categoriesUp) (listW - fx(LIST_LOGOS)).coerceAtLeast(0.dp) else 0.dp,
            androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.slideMs(GUIDE_SLIDE_MS)),
            label = "liveListSqueeze",
        )
        val tvBox = tv.own.owntv.features.shell.TvBoxNav
        val listX = if (separate) margin + colW + gapCat else margin
        val fullListWidth = if (previewShown) listW else row - (listX - margin)
        val listWidth = fullListWidth - listSqueeze
        // TV-box style the categories cover the list to its last pixel, whatever widths are set for the two.
        val panelW = if (tvBox) LocalDensity.current.categoriesWidth(listX, fullListWidth) else sheetW
        val rowParts = rowPartsFor(listW)
        SideEffect { guideInListPlace = !threeColumns && !categoriesOpen && guideChannel != null }
        // The menu lies over the panel's start and is counted by itself.
        MiniPlayerKeepsClear(tvBox && categoriesUp, if (menuOpen) panelW - TvBoxMenuWidth else panelW)
        DisposableEffect(categoriesUp, panelW) {
            TvBoxPanels.besideWidth = if (tvBox && categoriesUp) panelW else 0.dp
            onDispose { TvBoxPanels.besideWidth = 0.dp }
        }

        if (separate) {
            LiveCategories(
                onPlaylist = { vm.select(LiveKey.All) },
                entries = categoryEntries,
                selectedIndex = selectedIndex,
                groupsHeading = groupsHeading,
                sheet = false,
                listState = catListState,
                onSelect = onCategorySelect,
                onLongSelect = onCategoryLongSelect,
                paused = contextCategory != null || categoryMoveState != null,
                onNavigateRight = { focusChannelList() },
                onNavigateUp = ::focusTools,
                focusRequester = railFocus,
                focusRowIndex = railFocusRow,
                onRowFocused = { railFocusRow = null },
                onRowFocus = { catFocusIndex = it },
                searchQuery = categoryQuery,
                onSearchQueryChange = vm::setCategoryQuery,
                modifier = categoriesModifier
                    .padding(start = margin, top = 128.mpx, bottom = 24.mpx)
                    .width(colW)
                    .fillMaxHeight(),
            )
        }

        // The same choice as focusChannelList: TV-box style the channel on screen, else the remembered row.
        val targetChannelIdState = remember {
            androidx.compose.runtime.derivedStateOf {
                when {
                    tv.own.owntv.features.shell.TvBoxNav -> previewChannel?.id ?: perCategoryChannelIds[selectedKey]
                    rememberLive -> perCategoryChannelIds[selectedKey] ?: previewChannel?.id
                    else -> previewChannel?.id
                }
            }
        }
        val targetChannelId by targetChannelIdState

        // The row under the cursor; the channel in the pane may be another one.
        val cursorRow: () -> Int = {
            val rows = channels.itemSnapshotList
            listOfNotNull(focusedRowId[0], previewChannel?.id)
                .map { id -> rows.indexOfFirst { it?.id == id } }
                .firstOrNull { it >= 0 }
                ?: channelAt(effectiveListState.firstVisibleItemIndex)
        }
        Box(
            Modifier
                .fillMaxSize()
                .onFocusChanged {
                    listSideFocused = it.hasFocus
                    if (tvBox && it.hasFocus && categoriesOpen) categoriesOpen = false
                }
                // ▶ before the cursor has reached the open categories closes them, from any look.
                .onPreviewKeyEvent { e ->
                    val isRight = e.sideKey == androidx.compose.ui.input.key.Key.DirectionRight
                    val closes = tvBox && categoriesOpen && isRight
                    if (closes && e.type == KeyEventType.KeyDown) categoriesOpen = false
                    closes
                }
                .then(
                    // The categories lie over the list: TV-box style it stays as it is, elsewhere it is dimmed.
                    if (categoriesOpen && !tvBox) Modifier.graphicsLayer { alpha = 0.4f } else Modifier,
                ),
        ) {
            // Header tools + channel list: one focus group.
            Column(
                modifier = Modifier
                    .sduiZone("list")
                    .padding(start = listX, top = 118.mpx)
                    .width(listWidth)
                    .fillMaxHeight()
                    // The usual look: ▶ puts the programme where the channels were, so they step out of sight.
                    .graphicsLayer { alpha = if (guideInListPlace) 0f else 1f }
                    .onFocusChanged { channelPaneFocused = it.hasFocus; if (!it.hasFocus) pendingPreview.value = null }
                    .chNavPaging(
                        enabled = chNavEnabled,
                        upSkip = chNavUpSkip,
                        downSkip = chNavDownSkip,
                        list = PagedList(
                            isFocused = { channelPaneFocused },
                            jumps = { selectedKey != LiveKey.All },
                            lastIndex = { channels.itemCount - 1 },
                            current = cursorRow,
                            view = { effectiveListState.pageView(channelAt(1)) },
                            onRowAction = { action, row ->
                                val channel = channels.peekRow(row)
                                when {
                                    channel == null -> false
                                    action == RemoteShortcutAction.TOGGLE_FAVORITE -> {
                                        vm.toggleFavorite(channel)
                                        true
                                    }
                                    action == RemoteShortcutAction.OPEN_CHANNEL_GUIDE && tvBox -> {
                                        guideChannel = channel
                                        inGuide = true
                                        guideRefocus++
                                        true
                                    }
                                    else -> false
                                }
                            },
                            onJump = { idx ->
                                val from = itemOf(cursorRow())
                                scope.launch {
                                    effectiveListState.pageTo(from, itemOf(idx))
                                    // Paging fast through a long list lands on rows not read yet: they come soon.
                                    kotlinx.coroutines.withTimeoutOrNull(STEP_LOAD_WAIT_MS) {
                                        val read = { idx >= channels.itemCount || channels.peekRow(idx) != null }
                                        androidx.compose.runtime.snapshotFlow(read).first { it }
                                    }
                                    val target = channels.itemSnapshotList.getOrNull(idx)?.id
                                    withFrameNanos { }
                                    if (target != null) {
                                        val item = channels.itemSnapshotList.items.firstOrNull { it.id == target }
                                        if (item != null) {
                                            // The remembered channel is the focus target, so it moves with the jump;
                                            // focus by row number, which holds whatever the row's other requesters are.
                                            if (tuneOnFocus) vm.onChannelFocused(item)
                                            if (rememberLive) perCategoryChannelIds[selectedKey] = item.id
                                            withFrameNanos { }
                                            runCatching { rowFocus(idx).requestFocus() }
                                        }
                                    } else {
                                        runCatching { firstItemFocus.requestFocus() }
                                    }
                                }
                            },
                        ),
                    )
                    // Entering this pane lands on a channel row, never the search field, unless ▲ asked for it.
                    .focusProperties {
                        onEnter = {
                            val place = goingTo[0]
                            // From the switch: the row the cursor was on, whatever plays.
                            val isNew = targetChannelId == null && !looksFocused[0]
                            if (place != null) {
                                runCatching { place.requestFocus() }
                            } else if (isNew || !focusCurrentRow()) {
                                runCatching { firstItemFocus.requestFocus() }
                            }
                        }
                    }
                    // Held Up/Down never escape the list; pinned (More) keeps Up for its tabs.
                    .focusProperties {
                        onExit = {
                            when (requestedFocusDirection) {
                                // The rows handle ◀ and ▶ themselves; from the tool row neither leaves the pane.
                                FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                                FocusDirection.Up, FocusDirection.Down -> if (lockedKey == null) cancelFocusChange()
                                else -> Unit
                            }
                        }
                    }
                    .focusGroup(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.mpx),
                    // TV-box look: the search and the two tools take the list's whole width.
                    modifier = Modifier.sduiZone("tools").padding(start = 4.mpx)
                        // The list squeezed to logos beside the programme: the search and tools step out of sight.
                        .graphicsLayer { alpha = if (threeColumnsNow && inGuide) 0f else 1f }
                        .then(if (tv.own.owntv.features.shell.TvBoxNav) Modifier.fillMaxWidth().padding(end = 4.mpx) else Modifier)
                        // Up to the tools: a row focus only passed over does not take the preview.
                        .onFocusChanged { if (it.hasFocus) pendingPreview.value = null }
                        // A held ▲ stops here: it ran up the list and not for the switch.
                        .onKeyEvent { e ->
                            val isUp = e.isUpPress && !searchEditing && lockedKey == null
                            isUp && (e.nativeKeyEvent.repeatCount > 0 || toLooks())
                        }
                        .focusGroup(),
                ) {
                    tv.own.owntv.ui.stage.StageSearchField(
                        query = searchQuery,
                        onQueryChange = vm::setSearchQuery,
                        onEditingChange = { searchEditing = it },
                        placeholder = if (separate) stringResource(R.string.common_search) else stringResource(R.string.content_search_in, headerLabel),
                        // The design's share of the list width, but never more than the two tools leave:
                        // a narrow custom list shrinks the field, not "Guide view".
                        modifier = Modifier
                            .then(
                                if (tv.own.owntv.features.shell.TvBoxNav) Modifier.weight(1f)
                                else Modifier.weight(1f, fill = false).width(if (separate) listWidth * (230f / 620f) else listWidth * (456f / 846f)),
                            )
                            .focusRequester(listSearchFocus)
                            .onFocusChanged {
                                searchHasFocus = it.isFocused
                                if (it.hasFocus) lastTool[0] = listSearchFocus
                            }
                            // TV-box look: the preview keeps playing while the search is used.
                            .onFocusChanged { if (it.hasFocus && previewEnabled && !tv.own.owntv.features.shell.TvBoxNav) vm.stopPreview() }
                            // ◀ Categories from the search field too, as from the rows (not while typing — a search that found nothing here may be in another category).
                            .onPreviewKeyEvent { e ->
                                if (e.towardsMenu && !searchEditing && lockedKey == null) {
                                    if (separate) runCatching { railFocus.requestFocus() } else categoriesOpen = true
                                    true
                                } else false
                            },
                    )
                    LiveSortTool(
                        mode = sortMode.forLive(),
                        boxed = tv.own.owntv.features.shell.TvBoxNav,
                        modifier = Modifier.focusRequester(sortToolFocus)
                            .onFocusChanged { if (it.hasFocus) lastTool[0] = sortToolFocus },
                        // As an icon: the search needs the room of its name.
                        iconOnly = true,
                        onClick = { sortOpen = true },
                    )
                    LiveMoreTool(
                        boxed = tv.own.owntv.features.shell.TvBoxNav,
                        modifier = Modifier.focusRequester(moreToolFocus)
                            .onFocusChanged { if (it.hasFocus) lastTool[0] = moreToolFocus }
                            .onPreviewKeyEvent { e -> e.awayFromMenu && toLooks() },
                        onClick = { moreOpen = true },
                    )
                }
                // "Recently watched" says itself how to shorten and empty it: a held OK on the category is not found.
                if (selectedKey == LiveKey.History) {
                    tv.own.owntv.ui.stage.StageTool(
                        text = stringResource(R.string.live_recent_hint),
                        icon = OwnTVIcon.HISTORY,
                        onClick = { historyFromTool = true; historyOpen = true },
                        boxed = tv.own.owntv.features.shell.TvBoxNav,
                        modifier = Modifier.padding(start = 4.mpx, top = 10.mpx)
                            .graphicsLayer { alpha = if (threeColumnsNow && inGuide) 0f else 1f }
                            .focusRequester(historyToolFocus)
                            .onFocusChanged { if (it.hasFocus) pendingPreview.value = null },
                    )
                }
                Spacer(Modifier.height(20.mpx))
                // An empty list right after opening is still loading: rows of skeleton for a moment first.
                var listSettled by remember { mutableStateOf(false) }
                LaunchedEffect(selectedKey) { listSettled = false; delay(2500); listSettled = true }
                // TV-box look: a group's rows rise softly into place when they arrive, instead of cutting in.
                val listFade = remember(selectedKey) { androidx.compose.animation.core.Animatable(if (tv.own.owntv.features.shell.TvBoxNav) 0f else 1f) }
                val hasRows = channels.itemCount > 0
                LaunchedEffect(selectedKey, hasRows) {
                    if (hasRows) {
                        val fadeMs = tv.own.owntv.ui.theme.MotionPrefs.dur(LIST_FADE_MS)
                        val easing = androidx.compose.animation.core.FastOutSlowInEasing
                        listFade.animateTo(1f, androidx.compose.animation.core.tween(fadeMs, easing = easing))
                    }
                }
                if (channels.itemCount == 0) {
                    val emptyText = if (searchQuery.isNotBlank()) stringResource(R.string.content_no_channels_found, searchQuery.trim()) else if (!hasLiveSources) stringResource(R.string.live_no_playlist) else stringResource(R.string.content_no_channels_here)
                    if (tv.own.owntv.features.shell.TvBoxNav && !listSettled && searchQuery.isBlank()) {
                        ChannelListSkeleton(Modifier.fillMaxWidth().weight(1f))
                    } else Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        if (tv.own.owntv.features.shell.TvBoxNav) NoChannelsNote(emptyText)
                        else Text(
                            emptyText,
                            style = tv.own.owntv.ui.theme.stageText(20, 500),
                            color = tv.own.owntv.ui.theme.StageColors.Muted,
                        )
                    }
                } else {
                    // The list clips whatever is drawn outside it, which cut the focused row's 44 px glow.
                    // It is laid out [glowRoom] wider at each side and padded back by the same amount,
                    // so the rows sit exactly where they did and the glow has room to show.
                    val glowRoom = 24.mpx
                    // Scroll only as far as the focused row needs to be on screen, as Home does: the TV
                    // default pins focus a third of the way down, so each ▼ moved the highlight a row
                    // and then slid the whole list back under it — a double step.
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                    val rowGap = 8.mpx
                    val baseRow = usualRowHeight(maxHeight, rowGap)
                    val viewMode = tv.own.owntv.ui.theme.ChannelViewPrefs.mode
                    // A set number of channels on screen sets the row's height; "auto" keeps the usual row.
                    val listRowH = chosenRowHeight(maxHeight, rowGap)
                    // Logos alone keep the usual row: the list is cut to whole rows by the height they really have.
                    val shownRowH = listRowH.takeUnless { threeColumnsNow && inGuide }
                    if (viewMode == tv.own.owntv.ui.theme.ChannelViewPrefs.TILES) {
                        val shown = tv.own.owntv.ui.theme.ChannelViewPrefs.shownTiles
                        val cols = tv.own.owntv.ui.theme.ChannelViewPrefs.perItem
                        val tileRows = (shown + cols - 1) / cols
                        LiveTileGrid(
                            state = effectiveListState,
                            set = TileSet(
                                items = channels, columns = cols, tileHeight = (maxHeight + 10.mpx) / tileRows - 10.mpx,
                                programmes = nowProgrammes, showNumber = showChannelNumbers, perCategoryNumbers = perCategoryNumbers,
                                playingId = if (effectivePreview) previewChannel?.id else null, favoriteIds = favoriteIds,
                            ),
                            actions = TileActions(
                                modifierFor = { index, channel ->
                                    Modifier.gridFocusTarget(
                                        itemId = channel.id, index = index,
                                        contextId = contextChannelId, contextFocus = contextFocus,
                                        selectedId = if (targetChannelIdState.value == channel.id) channel.id else null, selectedFocus = selFocus,
                                        firstItemFocus = firstItemFocus,
                                    ).focusRequester(rowFocus(index)).onPreviewKeyEvent { e ->
                                        // The tiles step by the focus search: counted here, as stepTo counts the rows.
                                        if (e.type == KeyEventType.KeyDown) stepsMade[0]++
                                        false
                                    }
                                },
                                onFocus = { channel ->
                                    focusedRowId[0] = channel.id
                                    inGuide = false
                                    guidePicked = null
                                    if (guideChannel != null || threeColumnsNow) underCursor.tryEmit(channel)
                                    if (tv.own.owntv.features.shell.TvBoxNav) {
                                        if (tuneOnFocus) pendingPreview.value = channel
                                        if (!tuneOnFocus) vm.onChannelHovered(channel)
                                    } else {
                                        vm.onChannelFocused(channel)
                                    }
                                    if (rememberLive) perCategoryChannelIds[selectedKey] = channel.id
                                },
                                onClick = { channel ->
                                    if (!tuneOnFocus && effectivePreview && previewChannel?.id != channel.id) {
                                        vm.onChannelFocused(channel)
                                    } else {
                                        guideChannel = null
                                        vm.openFromList(channel, channels.itemSnapshotList.items.filterNotNull())
                                        if (vm.opensHere(channel)) onFullscreen()
                                    }
                                },
                                onLongClick = { channel -> contextChannel = channel; contextChannelId = channel.id },
                                onLeftEdge = {
                                    when {
                                        guideChannel != null && !threeColumnsNow -> { guideChannel = null; true }
                                        lockedKey != null -> false
                                        separate -> { runCatching { railFocus.requestFocus() }; true }
                                        else -> { categoriesOpen = true; true }
                                    }
                                },
                                onRightEdge = { channel ->
                                    if (tv.own.owntv.features.shell.TvBoxNav) {
                                        val settled = android.os.SystemClock.uptimeMillis() - categoriesClosedAt > GUIDE_AFTER_SHEET_MS
                                        if (!categoriesOpen && settled) {
                                            guideChannel = channel
                                            inGuide = true
                                            guideRefocus++
                                        }
                                    } else {
                                        runCatching { scheduleFocus.requestFocus() }
                                    }
                                    true
                                },
                            ),
                        )
                    } else
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides edgeScrollSpec,
                        LocalRowParts provides rowParts,
                    ) {
                    ListColumn(
                        state = effectiveListState,
                        verticalArrangement = Arrangement.spacedBy(8.mpx),
                        modifier = Modifier.fillMaxSize().shownByList().let { tv.own.owntv.ui.stage.wholeRows(it, shownRowH ?: baseRow, rowGap) }
                            .graphicsLayer { alpha = listFade.value; translationY = (1f - listFade.value) * LIST_RISE_PX * density }
                            .layout { measurable, constraints ->
                            val extra = glowRoom.roundToPx()
                            val placeable = measurable.measure(
                                constraints.copy(
                                    minWidth = constraints.minWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2,
                                ),
                            )
                            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-extra, 0) }
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = glowRoom, end = glowRoom, bottom = 0.mpx),
                    ) {
                        items(
                            count = channels.itemCount,
                            key = channels.rowKey { it.id },
                            contentType = channels.rowType("channel"),
                        ) { index ->
                            val channel = channels.rowAt(index)
                            if (channel != null) {
                                val isPreviewed by remember(channel.id) {
                                    androidx.compose.runtime.derivedStateOf { previewChannel?.id == channel.id }
                                }
                                val isTarget by remember(channel.id) {
                                    androidx.compose.runtime.derivedStateOf { targetChannelIdState.value == channel.id }
                                }
                                val parsed = remember(channel.name) { ProviderTags.parse(channel.name) }
                                LiveStageRow(
                                    channel = if (perCategoryNumbers) channel.copy(number = index + 1) else channel,
                                    name = parsed,
                                    // The channel under the cursor answers from the preview itself, so the row
                                    // and the stage beside it can never disagree.
                                    now = liveGuide?.now?.takeIf { isPreviewed } ?: nowProgrammes[channel.id],
                                    isFavorite = favoriteIds.contains(channel.id),
                                    showNumber = showChannelNumbers,
                                    mark = playlistMarks[channel.sourceId]?.takeIf { manyPlaylists },
                                    playing = isPreviewed && effectivePreview,
                                    watched = channel.id in watchedIds,
                                    logosOnly = threeColumnsNow && inGuide,
                                    // Asked only where it shows: read in every row, a step down the list drew them all.
                                    lit = threeColumnsNow && inGuide && channel.id == guideChannel?.id,
                                    rowHeight = shownRowH,
                                    modifier = Modifier.gridFocusTarget(
                                        itemId = channel.id, index = index,
                                        contextId = contextChannelId, contextFocus = contextFocus,
                                        selectedId = if (isTarget) channel.id else null, selectedFocus = selFocus,
                                        firstItemFocus = firstItemFocus,
                                    ).focusRequester(rowFocus(index)).onPreviewKeyEvent { e ->
                                        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        // Holding OK opens the menu on the remote's own auto-repeat,
                                        // not on a timer a busy TV can miss; later repeats are swallowed.
                                        if (isOkKey(e.key) && e.nativeKeyEvent.repeatCount > 0) {
                                            if (e.nativeKeyEvent.repeatCount == 1) {
                                                contextChannel = channel
                                                contextChannelId = channel.id
                                            }
                                            return@onPreviewKeyEvent true
                                        }
                                        when (e.sideKey) {
                                            // The remote's Menu key opens the same menu as holding OK.
                                            androidx.compose.ui.input.key.Key.Menu -> { contextChannel = channel; contextChannelId = channel.id; true }
                                            // ◀ Categories: the sheet (Stage) or the column (Separate); pinned lists have none.
                                            androidx.compose.ui.input.key.Key.DirectionLeft -> when {
                                                // The guide is over the list: ◀ takes it away, back onto this channel.
                                                guideChannel != null && !threeColumnsNow -> { guideChannel = null; true }
                                                lockedKey != null -> false
                                                separate -> { runCatching { railFocus.requestFocus() }; true }
                                                else -> { categoriesOpen = true; true }
                                            }
                                            // ▶ Schedule: next / later under the stage; nothing else to the right.
                                            androidx.compose.ui.input.key.Key.DirectionRight -> {
                                                if (tv.own.owntv.features.shell.TvBoxNav) {
                                                    val settled = android.os.SystemClock.uptimeMillis() - categoriesClosedAt > GUIDE_AFTER_SHEET_MS
                                                    if (!categoriesOpen && settled) {
                                                        // Into the column: opened if it was not there yet.
                                                        guideChannel = channel
                                                        inGuide = true
                                                        guideRefocus++
                                                    }
                                                } else {
                                                    runCatching { scheduleFocus.requestFocus() }
                                                }
                                                true
                                            }
                                            // ▲/▼ step by row number, not by focus search: a held key outran the
                                            // lazy list at the edge or a page boundary and stopped.
                                            Key.DirectionDown -> stepList(e, index, up = false)
                                            Key.DirectionUp -> stepList(e, index, up = true)
                                            else -> false
                                        }
                                    },
                                    onFocus = {
                                        focusedRowId[0] = channel.id
                                        // The column follows the list while the list has the remote, and the card
                                        // tells about the channel again, not the programme picked in the column.
                                        inGuide = false
                                        guidePicked = null
                                        if (guideChannel != null || threeColumnsNow) underCursor.tryEmit(channel)
                                        if (tv.own.owntv.features.shell.TvBoxNav) {
                                            if (tuneOnFocus) pendingPreview.value = channel
                                            if (!tuneOnFocus) vm.onChannelHovered(channel)
                                        } else {
                                            vm.onChannelFocused(channel)
                                        }
                                        if (rememberLive) perCategoryChannelIds[selectedKey] = channel.id
                                    },
                                    onClick = click@{
                                        // Without auto-switch the first OK puts the channel in the pane; OK on the
                                        // channel already there opens it full screen.
                                        if (!tuneOnFocus && effectivePreview && previewChannel?.id != channel.id) {
                                            vm.onChannelFocused(channel)
                                            return@click
                                        }
                                        guideChannel = null
                                        vm.openFromList(channel, channels.itemSnapshotList.items.filterNotNull())
                                        if (vm.opensHere(channel)) onFullscreen()
                                    },
                                    onLongClick = { contextChannel = channel; contextChannelId = channel.id },
                                )
                            } else {
                                // Not read yet: it takes a row's room, or a jump to the end slid back to the rows read.
                                Spacer(Modifier.fillMaxWidth().height(shownRowH ?: baseRow))
                            }
                        }
                    }
                    }
                    }
                }
                // With the preview off the hints stay under the list, where there is nothing else to hold them.
                if (lockedKey == null && !previewShown) {
                    tv.own.owntv.ui.stage.StageKeyHints(
                        liveHints,
                        // A clear gap under the list, and 40 from the bottom rather than the design's 26:
                        // TV panels overscan the very edge away.
                        modifier = Modifier.padding(start = 16.mpx, top = 22.mpx, bottom = 40.mpx),
                    )
                }
            }

            // Under the preview, bottom right, so the list runs down to the bottom edge.
            if (lockedKey == null && previewShown && guideChannel == null) {
                tv.own.owntv.ui.stage.StageKeyHints(
                    liveHints,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = margin, bottom = 40.mpx),
                )
            }

            // After the channels, so that the screen still opens on them.
            val headX = fx(48)
            val canSplit = !separate && previewShown && lockedKey == null
            LookHead(
                // The squeezed list leaves the switch where it was.
                at = listX + listWidth + listSqueeze + gapStage - headX,
                // Level with the clock on the right, clear of the search field below.
                modifier = Modifier.padding(start = headX, top = 28.mpx).fillMaxWidth(),
                looks = {
                    LookTools(
                        now = channelsLook(
                            tv.own.owntv.core.settings.SettingsRepository.LiveView.LIST,
                            programmeBeside && canSplit, tv.own.owntv.ui.theme.ChannelViewPrefs.mode,
                        ),
                        looks = ChannelsLook.entries.filter { canSplit || it != ChannelsLook.COLUMNS },
                        onPick = { look ->
                            vm.lookAt(look)
                            if (look != ChannelsLook.GRID && !TouchNav.finger) lookPicked++
                        },
                        modifier = Modifier
                            .entersLooks(looksEntry) { if (!focusCurrentRow()) goTo(listSearchFocus) }
                            .onFocusChanged { looksFocused[0] = it.hasFocus },
                        keys = lookKeys,
                    )
                },
            ) {
                LiveHeader(
                    category = headerLabel,
                    count = count,
                    showChevron = !separate && lockedKey == null,
                    modifier = Modifier.sduiZone("header"),
                )
            }

            // The guide of the focused channel as a third column, over the preview; the list stays beside it.
            // With the remote in the programme the channels' logos step out: the programme takes their place.
            val guideCover by androidx.compose.animation.core.animateFloatAsState(
                if (threeColumns && inGuide) 1f else 0f,
                androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.slideMs(GUIDE_SLIDE_MS)),
                label = "guideCover",
            )
            val covered = (listWidth + gapStage) * guideCover
            androidx.compose.runtime.CompositionLocalProvider(LocalWatchedArchive provides watchedArchive) {
            LiveGuideSideHost(
                // Gone in the same frame the categories open: a frame later it stood in the channels' place.
                channel = guideChannel.takeUnless { categoriesOpen && !threeColumns },
                beside = threeColumns,
                scheduleFor = vm::scheduleFor,
                archiveFor = vm::catchupProgrammes,
                onWatch = { target ->
                    guideChannel = null
                    vm.watchFullscreen(target, channels.itemSnapshotList.items.filterNotNull())
                    if (vm.opensHere(target)) onFullscreen()
                },
                onPlayArchive = { target, p ->
                    guideChannel = null
                    vm.playCatchupProgramme(target, p)
                    onFullscreen()
                },
                onClose = { if (!threeColumns) guideChannel = null; inGuide = false; focusCurrentRow() },
                // The usual look: the programme stands in the list's place, so one ◀ puts the list back.
                onLeft = { if (!threeColumns) guideChannel = null; inGuide = false; focusCurrentRow() },
                takeFocus = inGuide,
                // Over the list, as from a row: the programme steps back, so closing the menu lands on the channel.
                onMenu = { target ->
                    if (!threeColumns) guideChannel = null
                    inGuide = false
                    contextChannel = target
                    contextChannelId = target.id
                },
                onLine = { p -> if (p != null) guideChannel?.let { guidePicked = PickedProgramme(it, p) } },
                // Only beside the list: in the list's place there is no card to step to, and the remote stayed on
                // the hidden list under a programme that has nothing in it.
                onRightEdge = if (threeColumns) {
                    { runCatching { stageInfoFocus.requestFocus() }; Unit }
                } else {
                    null
                },
                onFocusInside = { inside -> if (inside) inGuide = true else if (inGuide) inGuide = false },
                refocus = guideRefocus,
                onShowPoster = { guidePoster = it },
                modifier = if (threeColumns) {
                    Modifier
                        .padding(start = listX + listWidth + gapStage - covered, top = 112.mpx, bottom = ListFoot)
                        .fillMaxHeight()
                        .width(guideW + listSqueeze + covered)
                        .sduiZone("programme")
                } else {
                    // In the channels' place, the picture beside it stays as it is.
                    Modifier
                        .zIndex(1f)
                        .padding(start = listX, top = 112.mpx, bottom = ListFoot)
                        .fillMaxHeight()
                        .width(listWidth)
                        // It slides in from the picture's side: never over the picture.
                        .clipToBounds()
                        .sduiZone("programme")
                },
                // What a programme is about lives in the pane beside, never twice under the line too.
                stay = true,
            )
            }

            if (previewShown) {
                val story = stageStory(guidePicked, guideChannel?.id, previewChannel?.id, nowNext)
                val stageArt = tv.own.owntv.ui.components.rememberProgrammeArt(story.guide?.now?.title)
                // Counted again only when the list or the channel changes, not on every step through the list.
                val stagePlace by remember(channels, previewChannel?.id) {
                    androidx.compose.runtime.derivedStateOf {
                        channels.itemSnapshotList.indexOfFirst { it?.id == previewChannel?.id }
                    }
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalWatchedArchive provides watchedArchive.takeIf { archiveInPane },
                    LocalStoryChannel provides story.otherChannel,
                ) {
                LiveStagePane(
                    // With numbering by group on, the picture shows the place in the list, like the row beside it.
                    channel = if (perCategoryNumbers) {
                        previewChannel?.let { pc ->
                            if (stagePlace >= 0) pc.copy(number = stagePlace + 1) else pc
                        }
                    } else {
                        previewChannel
                    },
                    channelName = previewChannel?.let { ProviderTags.parse(it.name).name },
                    nowNext = story.guide,
                    previewEngine = vm.previewEngine,
                    mpvPlayer = vm.player.takeIf { previewChannel?.id != null && previewOnMpv == previewChannel?.id },
                    // The channel remembered from the last time waits to be opened: nothing is loading yet.
                    showVideo = effectivePreview &&
                        (previewArmed || previewState != tv.own.owntv.player.LivePreviewEngine.State.IDLE),
                    singleSessionBlocked = previewBlockedSingleSession,
                    scheduleFocus = scheduleFocus,
                    infoFocus = stageInfoFocus.takeIf { guideChannel != null },
                    onInfoLeft = { guideRefocus++ },
                    onInfoOk = { stageArt.withPoster()?.let { guidePoster = it } },
                    onOpenProgramme = { p -> previewChannel?.let { openProgramme = it to p } },
                    onBackToList = { focusCurrentRow() },
                    besideGuide = threeColumns,
                    modifier = Modifier
                        // Never below zero: laid out at no width for a frame (a panel opening over it), it threw.
                        .padding(start = (screenW - margin - stageW).coerceAtLeast(0.mpx), top = 120.mpx)
                        .width(stageW.coerceAtLeast(0.mpx))
                        .sduiZone("preview"),
                )
                }
            }
        }

        if (tvBox && categoriesOpen) {
            tv.own.owntv.features.shell.TapBeside { categoriesOpen = false; focusCurrentRow() }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = categoriesUp,
            enter = sheetComes(),
            exit = sheetGoes(),
        ) {
            // Taken off the screen with the cursor on them, they do not say that it has left.
            DisposableEffect(Unit) { onDispose { railPaneFocused = false } }
            LiveCategories(
                onPlaylist = { vm.select(LiveKey.All) },
                entries = categoryEntries,
                selectedIndex = selectedIndex,
                groupsHeading = groupsHeading,
                sheet = true,
                listState = catListState,
                onSelect = onCategorySelect,
                onLongSelect = onCategoryLongSelect,
                paused = contextCategory != null || categoryMoveState != null,
                onFollow = if (tv.own.owntv.features.shell.TvBoxNav) {
                    { idx -> railItems.getOrNull(idx)?.let { vm.select(it.key) } }
                } else {
                    null
                },
                onNavigateRight = { categoriesOpen = false; focusChannelList() },
                onNavigateUp = { categoriesOpen = false; focusTools() },
                focusRequester = railFocus,
                focusRowIndex = railFocusRow,
                onRowFocused = { railFocusRow = null },
                onRowFocus = { catFocusIndex = it },
                searchQuery = categoryQuery,
                onSearchQueryChange = vm::setCategoryQuery,
                contentStart = TvBoxMenuWidth,
                landing = categoriesOpen,
                modifier = categoriesModifier
                    // Up with the menu alone, they are to look at and to tap: the remote is in the menu.
                    .focusProperties { onEnter = { if (!categoriesOpen) cancelFocusChange() } }
                    .focusGroup()
                    .then(if (tv.own.owntv.features.shell.TvBoxNav) Modifier else Modifier.padding(start = fx(24), top = 24.mpx, bottom = 24.mpx))
                    .width(panelW)
                    .fillMaxHeight(),
            )
        }

        // Last, so the flakes pass over the screen; they are faint and take no focus.
        val festive by org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
            .festiveDecor.collectAsStateWithLifecycle(false)
        tv.own.owntv.ui.components.FestiveSnow(festive)
    }
    }
    }

    // The side guide's poster over the whole screen (held OK on a programme); focus goes back into the guide.
    guidePoster?.let { art ->
        tv.own.owntv.ui.components.programmePosterViewer(art) { guidePoster = null; guideRefocus++ }
    }

    // A next / later programme opened from the schedule under the stage (▶ Schedule): the TV Guide's
    // programme menu, acting through the guide's view model so both screens do the same thing.
    openProgramme?.let { (ch, xt) ->
        val epgVm: tv.own.owntv.features.epg.EpgViewModel = koinViewModel()
        val leadMinutes by epgVm.reminderLeadMinutes.collectAsStateWithLifecycle()
        val p = remember(ch.id, xt.startMs) {
            tv.own.owntv.core.database.entity.EpgProgrammeEntity(
                sourceId = ch.sourceId, epgChannelId = ch.epgChannelId.orEmpty(),
                startMs = xt.startMs, stopMs = xt.stopMs, title = xt.title, description = xt.description,
            )
        }
        val formatTime = rememberSystemTimeFormatter()
        tv.own.owntv.features.epg.GuideProgrammeMenu(
            title = p.title,
            subtitle = listOf(
                stringResource(R.string.content_live_time_range_plain, formatTime(p.startMs), formatTime(p.stopMs)),
                listOfNotNull(ch.number?.toString(), ProviderTags.parse(ch.name).name).joinToString(" "),
            ).joinToString(" · "),
            actions = tv.own.owntv.features.epg.guideProgrammeActions(
                epgVm, ch, p, System.currentTimeMillis(),
                onWatch = { vm.watchFullscreen(ch, emptyList()); if (vm.opensHere(ch)) onFullscreen() },
                onPlayFromStart = { vm.playCatchupProgramme(ch, p); onFullscreen() },
                onPickEpg = { contextChannelId = ch.id; matchingEpg = ch },
                onEpgOffset = { contextChannelId = ch.id; offsettingEpg = ch },
                autoMatch = false,
            ),
            leadMinutes = leadMinutes,
            onDismiss = { openProgramme = null; runCatching { scheduleFocus.requestFocus() } },
        )
    }
    catchupChannel?.let { ch ->
        CatchupDialog(
            channelName = ch.name,
            loadProgrammes = { vm.catchupProgrammes(ch) },
            onPick = { prog -> catchupChannel = null; catchupDetail = ch to prog },
            jumpOffsetsSec = remember(ch.id) { vm.catchupJumpOptions(ch) },
            jumpWindowSec = remember(ch.id) { vm.catchupWindowOf(ch) },
            onJump = { offset ->
                catchupChannel = null
                vm.playCatchupAt(ch, offset)
                onFullscreen()
            },
            onDismiss = { catchupChannel = null },
        )
    }

    // Same dialog the Guide shows for a programme, so both routes offer the identical choice:
    // replay from the start, tune the channel live, favourite it, or back out.
    catchupDetail?.let { (ch, prog) ->
        tv.own.owntv.features.epg.ProgrammeDetailDialog(
            channelName = ch.name,
            programme = prog,
            loadDescription = { vm.programmeDescription(it) },
            canCatchup = true, // only reachable from the catch-up picker, which already gated on this
            isFavorite = favoriteIds.contains(ch.id),
            onToggleFavorite = { vm.toggleFavorite(ch) },
            onWatch = {
                catchupDetail = null
                vm.watchFullscreen(ch, emptyList())
                if (vm.opensHere(ch)) onFullscreen()
            },
            onPlayCatchup = { catchupDetail = null; vm.playCatchupProgramme(ch, prog); onFullscreen() },
            // External: the archive went to another app, so don't mount the fullscreen player over it.
            onPlayCatchupExternal = { catchupDetail = null; vm.playCatchupExternal(ch, prog) },
            catchupPlayer = catchupPlayer,
            onDismiss = { catchupDetail = null },
            compact = true,
        )
    }

    renaming?.let { ch ->
        TextInputDialog(
            title = stringResource(R.string.content_rename_channel),
            initial = ch.name,
            hint = stringResource(R.string.content_rename_hint),
            onConfirm = { vm.renameChannel(ch, it.takeIf { t -> t.isNotBlank() }); renaming = null },
            onDismiss = { renaming = null },
        )
    }

    changingLogo?.let { ch ->
        ChannelLogoDialog(vm, ch, onDismiss = { changingLogo = null })
    }

    matchingEpg?.let { ch ->
        EpgMatchDialog(
            channelName = ch.name,
            currentMatch = vm.currentEpgMatch(ch),
            loadChannels = { q -> vm.availableEpgChannels(ch, q) },
            onPick = { epgId -> vm.setEpgMatch(ch, epgId); matchingEpg = null },
            onClear = { vm.setEpgMatch(ch, null); matchingEpg = null },
            onDismiss = { matchingEpg = null },
        )
    }

    offsettingEpg?.let { ch ->
        EpgOffsetDialog(
            channelName = ch.name,
            currentMinutes = vm.currentEpgShift(ch),
            globalMinutes = vm.globalEpgShift(ch),
            onSet = { vm.setEpgShift(ch, it) },
            onDismiss = { offsettingEpg = null },
        )
    }

    // Long-press a channel → quick actions.
    contextChannel?.let { ch ->
        ChannelContextMenu(
            channel = ch,
            title = ch.name,
            subtitle = listOfNotNull(headerLabel, vm.sourceNameOf(ch.sourceId)).joinToString(" · "),
            isFavorite = favoriteIds.contains(ch.id),
            epgMatchManual = vm.currentEpgMatch(ch) != null,
            epgShiftMinutes = vm.currentEpgShift(ch),
            canMove = selectedKey.keepsOwnOrder(),
            canCopy = selectedKey.leadsToCategory(),
            isHistory = selectedKey == LiveKey.History,
            onWatch = {
                contextChannel = null
                vm.openFromList(ch, channels.itemSnapshotList.items.filterNotNull())
                if (vm.opensHere(ch)) onFullscreen()
            },
            onToggleFavorite = { vm.toggleFavorite(ch); contextChannel = null },
            onRename = { renaming = ch; contextChannel = null },
            onChangeLogo = { changingLogo = ch; contextChannel = null },
            onHide = {
                // The neighbour takes the cursor, not the top of a list of thousands. Copies of the channel
                // under the same name go with it, so the cursor skips them: sorted A–Z they sit next to it,
                // and the cursor left with them and the remote held nothing.
                val rows = channels.itemSnapshotList.items
                val at = rows.indexOfFirst { it.id == ch.id }
                hiddenNeighbour(rows, at, ch.name)?.let { contextChannelId = it.id }
                hidingRow = channels.itemSnapshotList.indexOfFirst { it?.id == ch.id }
                hidingId = ch.id
                vm.hideChannel(ch)
                contextChannel = null
            },
            isAdult = vm.isAdultChannel(ch),
            onToggleAdult = { vm.setAdultChannel(ch, !vm.isAdultChannel(ch)); contextChannel = null },
            onMatchEpg = { matchingEpg = ch; contextChannel = null },
            onEpgOffset = { offsettingEpg = ch; contextChannel = null },
            onCatchup = { catchupChannel = ch; contextChannel = null },
            isRecording = ch.id in recordingChannelIds,
            onRecord = { if (ch.id in recordingChannelIds) vm.stopRecordingOn(ch) else vm.recordNow(ch); contextChannel = null },
            onScheduleRecord = { schedulingChannel = ch; contextChannel = null },
            onPlayExternal = { vm.playExternal(ch); contextChannel = null },
            onPlayer = { vm.setChannelPlayer(ch, it); contextChannel = null },
            // Only offered once Multiview is switched on. Adding is silent apart from the toast: the
            // grid opens when the user plays a channel, which is the gesture that says "now".
            onAddToMultiview = if (multiviewEnabled) {
                {
                    vm.addToMultiview(ch, multiviewTiles)
                    multiviewToast.show(
                        multiviewRes.getString(
                            R.string.multiview_added,
                            vm.multiviewSelection.value.size,
                            multiviewTiles,
                        ),
                    )
                    contextChannel = null
                }
            } else {
                null
            },
            onMove = { contextChannel = null; enteringMoveMode = true; vm.enterMoveMode(ch, selectedKey) },
            onMoveToCategory = {
                moveOriginKey = when (val k = selectedKey) {
                    is LiveKey.Folder -> vm.folderKey(k.id)
                    is LiveKey.Custom -> k.id
                    LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT
                    else -> null
                }
                moveOriginName = railItems.firstOrNull { it.key == selectedKey }?.title
                moveItem = ch
                contextChannel = null
            },
            onRemoveFromHistory = { vm.removeFromHistory(ch.id); contextChannel = null },
            onRemoveFromCategory = (selectedKey as? LiveKey.Custom)?.let { k -> { vm.removeFromCustomCategory(ch, k); contextChannel = null } },
            onDismiss = { contextChannel = null },
        )
    }

    val scheduledDay = tv.own.owntv.ui.format.rememberBestDateFormatter("EEEMMMd")
    val scheduledTime = tv.own.owntv.ui.format.rememberSystemTimeFormatter()
    schedulingChannel?.let { ch ->
        ScheduleRecordingDialog(
            channelName = ch.name,
            clashesFor = { start, stop -> vm.recordingClashes(ch, start, stop) },
            onSchedule = { start, stop ->
                schedulingChannel = null
                vm.scheduleRecording(ch, start, stop) { at ->
                    multiviewToast.show(multiviewRes.getString(R.string.recording_scheduled_for, scheduledDay(at) + " " + scheduledTime(at)))
                }
            },
            onDismiss = { schedulingChannel = null },
        )
    }

    tv.own.owntv.ui.components.InAppToast(multiviewToast)

    // Move to… a combined category, incl. the "＋ New category…" name prompt.
    val moveTargets by vm.moveTargets.collectAsStateWithLifecycle()
    if (creatingCategory) {
        TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.settings_customize_new_category_description),
            confirmLabel = stringResource(R.string.common_create),
            allowBlank = false,
            onConfirm = { vm.createCustomCategory(it); creatingCategory = false },
            onDismiss = { creatingCategory = false },
        )
    } else {
        moveItem?.let { ch ->
            // From all channels there is no group to take it out of: it is added to the chosen one.
            val originKey = moveOriginKey
            if (originKey != null || selectedKey == LiveKey.All) {
                MoveToCategoryDialog(
                    moveTargets = moveTargets.filterNot { it.id == originKey },
                    originName = moveOriginName ?: stringResource(R.string.settings_customize_this_category),
                    onNewCategory = { creatingCategory = true },
                    onMove = { targetId, keepInOrigin ->
                        val keep = keepInOrigin || originKey == null
                        vm.moveToCategory(CustomizeKeys.channel(ch), ch.id, originKey, targetId, keep)
                        moveItem = null
                    },
                    onDismiss = { moveItem = null },
                )
            }
        }
    }

    if (sortOpen) {
        LiveSortMenu(
            current = sortMode.forLive(), x = 420f, top = 190.mpx,
            onPick = vm::setSort,
            onDismiss = { sortOpen = false; runCatching { sortToolFocus.requestFocus() } },
        )
    }

    var lookStep by remember { mutableStateOf<LookStep?>(null) }
    // Three columns and the separate panels have widths of their own.
    val look = rememberListLook(vm, hasWindow = !threeColumnsNow && !separate)
    if (moreOpen) {
        LiveMoreMenu(
            x = 760f, top = 190.mpx, fixing = fixingGuide,
            onFixGuide = {
                multiviewToast.show(multiviewRes.getString(R.string.live_fix_guide_running))
                vm.fixGuide { n ->
                    multiviewToast.show(
                        if (n > 0) multiviewRes.getQuantityString(R.plurals.live_fix_guide_done, n, n)
                        else multiviewRes.getString(R.string.live_fix_guide_none),
                        durationMs = 5_000L,
                    )
                }
            },
            onPick = vm::loadPick,
            onCleanup = vm::checkDuplicates,
            onDismiss = { moreOpen = false; runCatching { moreToolFocus.requestFocus() } },
            adultLocked = adultLocked.takeIf { tv.own.owntv.core.content.AdultLock.isEnabled },
            onAdult = { if (adultLocked) adultPinOpen = true else vm.lockAdult() },
            onHistory = { historyFromTool = false; historyOpen = true },
            look = look, onLook = { lookStep = it; moreOpen = false },
        )
    }
    lookStep?.let { step ->
        ListLookMenu(look, step) { lookStep = null; runCatching { moreToolFocus.requestFocus() } }
    }
    if (historyOpen || contextCategory?.key == LiveKey.History) {
        HistoryMenuHost(
            vm = vm,
            onDismiss = {
                val opener = if (historyFromTool) historyToolFocus else moreToolFocus
                if (historyOpen) runCatching { opener.requestFocus() }
                historyOpen = false
                contextCategory = null
            },
        )
    }
    if (adultPinOpen) {
        tv.own.owntv.features.profiles.PinDialog(
            title = stringResource(R.string.live_adult_pin_title),
            onSubmit = { pin ->
                vm.unlockAdult(pin) { ok ->
                    if (ok) adultPinOpen = false
                    else multiviewToast.show(multiviewRes.getString(R.string.live_adult_pin_wrong))
                }
            },
            onDismiss = { adultPinOpen = false },
            compact = true,
        )
    }
    duplicates?.let { dupes ->
        if (dupes.isEmpty()) {
            LaunchedEffect(Unit) { multiviewToast.show(multiviewRes.getString(R.string.live_cleanup_none)); vm.dismissDuplicates() }
        } else {
            tv.own.owntv.ui.stage.StageConfirm(
                title = stringResource(R.string.live_cleanup_title, dupes.size),
                body = stringResource(R.string.live_cleanup_body),
                confirm = stringResource(R.string.live_cleanup_confirm),
                onConfirm = vm::hideDuplicates,
                onCancel = vm::dismissDuplicates,
                focusCancel = true,
            )
        }
    }
    pickState?.let { ps ->
        LivePickMenu(
            state = ps, x = 560f, top = 190.mpx,
            onWatch = { ch -> vm.watchFullscreen(ch, emptyList()); if (vm.opensHere(ch)) onFullscreen() },
            onDismiss = { vm.closePick(); runCatching { moreToolFocus.requestFocus() } },
        )
    }

    // Move mode overlay — intercepts D-pad Up/Down/OK/Back while reordering.
    moveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_reorder_channel),
            itemNames = ms.items.map { it.name },
            activeIndex = ms.activeIndex,
            onMove = vm::move,
            onCommit = { vm.commitMove() },
            onCancel = vm::cancelMove,
        )
    }

    // Category Move mode overlay — intercepts D-pad Up/Down/OK/Back while reordering.
    categoryMoveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_move),
            itemNames = ms.items,
            activeIndex = ms.activeIndex,
            onMove = vm::moveCategory,
            onCommit = vm::commitCategoryMove,
            onCancel = vm::cancelCategoryMove,
        )
    }

    // Gone in the same frame the move list opens, so two popups never hold focus at once.
    LaunchedEffect(categoryMoveState != null) { if (categoryMoveState != null) contextCategory = null }
    contextCategory?.takeIf { categoryMoveState == null && it.key != LiveKey.History }?.let { item ->
        val restorePlan by produceState<CategoryRestorePlan?>(null, item.key) { value = vm.categoryRestorePlan(item.key) }
        CategoryContextMenu(
            categoryName = item.displayLabel(),
            canHide = item.key is LiveKey.Folder || item.key is LiveKey.Custom,
            canMove = item.key is LiveKey.Folder || item.key is LiveKey.Custom,
            onHide = {
                contextCategoryKey = railItems.beside(item.key)
                hidingCategory = item.key
                vm.hideCategory(item.key)
                contextCategory = null
            },
            // The menu stays up until the move list is loaded, then hands over to it.
            onMove = { vm.enterCategoryMoveMode(item.key) },
            // Always offered: the plan is read in the background and only fills in the confirmation.
            resetLabel = stringResource(if (item.key is LiveKey.Custom) R.string.content_category_restore_custom else R.string.content_category_restore_playlist),
            resetLines = restorePlan?.let { categoryRestoreSummary(it, androidx.compose.ui.platform.LocalContext.current.resources) },
            onReset = { vm.restoreCategory(item.key); contextCategory = null },
            onDismiss = { contextCategory = null }
        )
    }
}

/**
 * ☰ Channel options: the Stage options menu, 540 wide over the stage, above the scrim. Header
 * = the logo plate, "256 · Sky Cinema Premieren" and "category · playlist"; the actions in the groups
 * WATCH · CHANNEL · GUIDE DATA · ORGANISE with their values (Catch-up "7 days", Match EPG "Auto",
 * EPG time offset "Global"). The order and visibility are the user's (Settings › Long-press menus ›
 * Live TV); a group label is drawn wherever the group changes.
 */
@Composable
private fun ChannelContextMenu(
    channel: ChannelEntity,
    title: String,
    subtitle: String?,
    isFavorite: Boolean,
    canMove: Boolean,
    canCopy: Boolean,
    isHistory: Boolean,
    epgMatchManual: Boolean,
    epgShiftMinutes: Int?,
    onWatch: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onChangeLogo: () -> Unit,
    onHide: () -> Unit,
    isAdult: Boolean,
    onToggleAdult: () -> Unit,
    onMatchEpg: () -> Unit,
    onEpgOffset: () -> Unit,
    onCatchup: () -> Unit,
    // A recording of this channel is running: Record becomes Stop recording.
    isRecording: Boolean,
    onRecord: () -> Unit,
    onScheduleRecord: () -> Unit,
    onPlayExternal: () -> Unit,
    // Null unless Multiview is switched on: keep this channel for the grid.
    onAddToMultiview: (() -> Unit)?,
    // The channel's own live player (Auto follows the one in the player settings).
    onPlayer: (tv.own.owntv.player.LivePlayerChoice) -> Unit,
    onMove: () -> Unit,
    // "Move to category…": send this channel into a user's combined category.
    onMoveToCategory: () -> Unit,
    onRemoveFromHistory: () -> Unit,
    // Only inside a custom category: take the channel out of that category alone.
    onRemoveFromCategory: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ownPlayer = remember(channel.streamUrl) {
        tv.own.owntv.player.LivePlayerChoice.forChannel(context, channel.streamUrl)
            ?: tv.own.owntv.player.LivePlayerChoice.AUTO
    }
    var pickingPlayer by remember { mutableStateOf(false) }
    if (pickingPlayer) {
        ChannelPlayerPicker(current = ownPlayer, onPick = onPlayer, onDismiss = { pickingPlayer = false })
        return
    }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler { onDismiss() }
    val catchupValue = channel.catchupDays.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.settings_epg_guide_days_value, it, it) }
    // Matched by name in the background or by hand, it is the same saved link: "Manual" on one nobody touched misled.
    val matchValue = stringResource(if (epgMatchManual) R.string.content_epg_match_linked else R.string.settings_auto)
    val offsetValue = epgShiftMinutes?.let { liveEpgShiftLabel(it) } ?: stringResource(R.string.content_epg_offset_global_short)
    val recordings = tv.own.owntv.features.recordings.LocalRecordingsDoor.current
    val recordingsLabel = stringResource(R.string.recording_title)
    val miniDoor = tv.own.owntv.features.shell.LocalMiniPlayerDoor.current
    val miniLabel = stringResource(R.string.settings_mini_player)
    // Group ids = the four groups, in their order.
    val organise = 0; val watch = 1; val chan = 2; val guide = 3
    // Always on top and under the cursor, whatever the viewer's order: an OK too many plays the channel, where it
    // used to take it out of the favourites.
    val watchLabel = stringResource(R.string.content_key_watch)
    val play = MenuAction("watch", watchLabel, OwnTVIcon.PLAY, group = NO_GROUP, onClick = onWatch)
    val actions = buildList {
        // Favourites next: the action people come to this menu for.
        val favLabel = stringResource(
            if (isFavorite) R.string.content_remove_favourite else R.string.content_add_favourite,
        )
        add(MenuAction("favourite", favLabel, OwnTVIcon.FAVORITE, group = organise, onClick = onToggleFavorite))
        // Beside it: at the foot of a menu of twenty lines nobody found how to move a channel (#5211).
        if (canMove) {
            add(MenuAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE, group = organise, onClick = onMove))
        }
        if (canCopy) {
            add(MenuAction("move_to_category", stringResource(R.string.content_move_to_category), OwnTVIcon.FOLDER, group = organise, onClick = onMoveToCategory))
        }
        if (onRemoveFromCategory != null) {
            add(MenuAction("remove_from_category", stringResource(R.string.content_remove_from_category), OwnTVIcon.CLOSE, group = organise, onClick = onRemoveFromCategory))
        }
        miniDoor?.let { door ->
            add(MenuAction("mini_player", miniLabel, OwnTVIcon.PIP, group = watch) { onDismiss(); door.open(channel) })
        }
        if (channel.catchup) add(MenuAction("catchup", stringResource(R.string.content_catchup), OwnTVIcon.REWIND, group = watch, onClick = onCatchup))
        // Record this channel from now. The guide's Record needs a programme, so a channel
        // the provider publishes no guide for can only be recorded from here. While it records, the
        // same row stops it — pressing Record again would start a second copy on another connection.
        add(MenuAction("record", stringResource(if (isRecording) R.string.recording_stop else R.string.recording_record), OwnTVIcon.REC, group = watch, onClick = onRecord))
        add(MenuAction("schedule_record", stringResource(R.string.recording_schedule), OwnTVIcon.CLOCK, group = watch, onClick = onScheduleRecord))
        // Where a recording started here ends up.
        recordings?.let { door ->
            add(MenuAction("recordings", recordingsLabel, OwnTVIcon.FOLDER, group = watch) { onDismiss(); door.open() })
        }
        if (onAddToMultiview != null) {
            add(MenuAction("add_to_multiview", stringResource(R.string.multiview_add_to), OwnTVIcon.MULTIVIEW, group = watch, onClick = onAddToMultiview))
        }
        // Always offered, regardless of the Live TV external-player default — this is the per-channel
        // escape hatch for a stream neither in-app engine can open (same as Movies/Series).
        add(MenuAction("play_external", stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL, group = watch, onClick = onPlayExternal))
        val playerLabel = stringResource(R.string.settings_live_player_choice)
        add(MenuAction("player", playerLabel, OwnTVIcon.LIVE_TV, group = watch) { pickingPlayer = true })
        add(MenuAction("rename", stringResource(R.string.content_rename), OwnTVIcon.PENCIL, group = chan, onClick = onRename))
        val logoLabel = stringResource(R.string.content_channel_logo)
        add(MenuAction("logo", logoLabel, OwnTVIcon.IMAGE, group = chan, onClick = onChangeLogo))
        add(MenuAction("hide", stringResource(R.string.content_hide_channel), OwnTVIcon.EYE_OFF, group = chan, onClick = onHide))
        val adultLabel = stringResource(if (isAdult) R.string.content_adult_unmark else R.string.content_adult_mark)
        add(MenuAction("adult_mark", adultLabel, OwnTVIcon.EYE_OFF, group = chan, onClick = onToggleAdult))
        if (isHistory) add(MenuAction("remove_history", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = chan, onClick = onRemoveFromHistory))
        add(MenuAction("match_epg", stringResource(R.string.content_match_epg), OwnTVIcon.EPG, group = guide, onClick = onMatchEpg))
        add(MenuAction("epg_offset", stringResource(R.string.content_epg_time_offset), OwnTVIcon.CLOCK, group = guide, onClick = onEpgOffset))
    }
    val values = mapOf(
        "catchup" to catchupValue, "match_epg" to matchValue, "epg_offset" to offsetValue,
        "player" to livePlayerText(ownPlayer),
    )
    val groupLabels = listOf(
        stringResource(R.string.content_menu_group_organise),
        stringResource(R.string.content_menu_group_watch),
        stringResource(R.string.content_menu_group_channel),
        stringResource(R.string.content_menu_group_guide_data),
    ).map { it.uppercase(androidx.compose.ui.text.intl.Locale.current.platformLocale) }
    tv.own.owntv.ui.components.OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true) {
        // In the middle of the screen, like every other popup.
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().background(tv.own.owntv.ui.theme.StageColors.Scrim).longPressMenuGuard(),
            contentAlignment = Alignment.Center,
        ) {
            tv.own.owntv.ui.stage.StageMenu(
                Modifier
                    .padding(vertical = 40.mpx)
                    .width(640.mpx)
                    .listScroll(rememberScrollState())
                    .trapAllFocusExit()
                    .focusGroup(),
            ) {
                tv.own.owntv.ui.stage.StageMenuHeader(
                    title = listOfNotNull(channel.number?.toString(), ProviderTags.parse(channel.name).name).joinToString(" · "),
                    subtitle = subtitle,
                    leading = {
                        LivePlate(channel.displayLogoUrl, 70.mpx, 50.mpx)
                    },
                )
                var previousGroup: Int? = null
                (listOf(play) + arranged(ContentMenu.LIVE, actions)).forEachIndexed { index, action ->
                    val label = groupLabels.getOrNull(action.group).takeIf { action.group != previousGroup }
                    label?.let { tv.own.owntv.ui.stage.StageGroupLabel(it) }
                    previousGroup = action.group
                    tv.own.owntv.ui.stage.StageMenuItem(
                        text = action.label,
                        icon = action.icon,
                        iconFilled = action.icon == OwnTVIcon.REC,
                        value = values[action.key],
                        onClick = action.onClick,
                        modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun formatCatchupTime(
    startMs: Long,
    stopMs: Long,
    formatTime: (Long) -> String,
): String {
    val formatDay = rememberBestDateFormatter("EEE")
    val day = formatDay(startMs)
    return stringResource(R.string.content_live_day_time_range, day, formatTime(startMs), formatTime(stopMs))
}

/** Live TV catch-up: pick a recent (already-aired) programme on a catch-up channel to replay from start. */
@Composable
private fun CatchupDialog(
    channelName: String,
    loadProgrammes: suspend () -> List<tv.own.owntv.core.database.entity.EpgProgrammeEntity>,
    onPick: (tv.own.owntv.core.database.entity.EpgProgrammeEntity) -> Unit,
    // Fallback for a channel with an archive but no guide: there are no programmes to name, but the
    // archive is still there, so offer times instead of a dead-end "go match your EPG" message.
    jumpOffsetsSec: List<Int>,
    jumpWindowSec: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val formatTime = rememberSystemTimeFormatter()
    val list by androidx.compose.runtime.produceState<List<tv.own.owntv.core.database.entity.EpgProgrammeEntity>?>(initialValue = null) {
        value = runCatching { loadProgrammes() }.getOrDefault(emptyList())
    }
    // "Choose exact time…" opens on top of this dialog, same as the player's route into it.
    var manualTime by remember { mutableStateOf(false) }
    if (manualTime) {
        CatchupManualTimeDialog(
            windowSec = jumpWindowSec,
            onPick = { manualTime = false; onJump(it) },
            onDismiss = { manualTime = false },
        )
    }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(list) {
        // Still loading, or nothing focusable at all (no programmes AND no archive to jump into).
        if (list == null || (list!!.isEmpty() && jumpOffsetsSec.isEmpty())) return@LaunchedEffect
        kotlinx.coroutines.delay(60); runCatching { firstFocus.requestFocus() }
    }
    val noGuide = list?.isEmpty() == true && jumpOffsetsSec.isNotEmpty()
    // A Stage popup: its own window, so nothing behind can take focus (as EpgMatchDialog / the menus).
    tv.own.owntv.ui.stage.StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_catchup_title, channelName),
        body = stringResource(if (noGuide) R.string.content_catchup_jump_prompt else R.string.content_catchup_prompt),
        eyebrow = null,
        scroll = false,
        buttons = { tv.own.owntv.ui.stage.StageButton(stringResource(R.string.content_close), onClick = onDismiss, height = 56.mpx, textSize = 19) },
    ) {
        when (val progs = list) {
            null -> Box(Modifier.fillMaxWidth().height(100.mpx), contentAlignment = Alignment.Center) { OwnTVSpinner(sizeDp = 28) }
            else -> if (progs.isEmpty()) {
                // No guide for this channel. The archive still exists, so offer times to jump to; only
                // fall back to the "match your EPG" note when there is no archive window either.
                if (jumpOffsetsSec.isNotEmpty()) {
                    CatchupJumpRows(
                        offsetsSec = jumpOffsetsSec,
                        firstFocus = firstFocus,
                        onPick = onJump,
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        onChooseExact = { manualTime = true },
                    )
                } else {
                    Text(stringResource(R.string.content_catchup_empty), style = tv.own.owntv.ui.theme.stageText(18, 500), color = tv.own.owntv.ui.theme.StageColors.Muted)
                }
            } else {
                ListColumn(
                    Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.mpx),
                ) {
                    // The guide often covers fewer days than the archive: any moment of it by day and time.
                    if (jumpWindowSec > 0) item(key = "exact") { ExactTimeOption { manualTime = true } }
                    items(progs, key = { it.id }) { p ->
                        tv.own.owntv.ui.stage.StagePopupOption(
                            title = p.title, subtitle = formatCatchupTime(p.startMs, p.stopMs, formatTime), onClick = { onPick(p) },
                            modifier = if (p == progs.first()) Modifier.focusRequester(firstFocus) else Modifier,
                            leading = { tv.own.owntv.ui.stage.StagePopupIcon(tv.own.owntv.ui.components.OwnTVIcon.CATCHUP) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Per-channel EPG time offset. Providers often hang both the East and the West stream of a network
 * off ONE guide, so one of them runs hours out; this moves that channel's guide only. Shared with the
 * Guide screen (long-press a channel → EPG offset). The change is written on "Done", so stepping
 * through a few hours is a single edit.
 */
@Composable
internal fun EpgOffsetDialog(
    channelName: String,
    currentMinutes: Int?,
    globalMinutes: Int,
    onSet: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutes by remember { mutableStateOf(currentMinutes ?: globalMinutes) }
    val valueFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { valueFocus.requestFocus() } }
    tv.own.owntv.ui.stage.StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_epg_time_offset),
        body = stringResource(R.string.content_epg_offset_channel_description, channelName),
        eyebrow = null,
        width = 760.mpx,
        buttons = {
            if (currentMinutes != null) tv.own.owntv.ui.stage.StageButton(stringResource(R.string.content_epg_offset_use_global), onClick = { onSet(null); onDismiss() }, height = 56.mpx, textSize = 19)
            tv.own.owntv.ui.stage.StageButton(stringResource(R.string.common_cancel), onClick = onDismiss, height = 56.mpx, textSize = 19)
            tv.own.owntv.ui.stage.StageButton(stringResource(R.string.common_done), onClick = { onSet(minutes); onDismiss() }, height = 56.mpx, textSize = 19, tinted = true)
        },
    ) {
        // ◀ ▶ shift by half an hour, -12 h … +14 h; Done keeps it.
        tv.own.owntv.ui.stage.StageSurface(
            onClick = { onSet(minutes); onDismiss() },
            radius = 4.mpx,
            focusStyle = tv.own.owntv.ui.stage.StageFocus.FX,
            modifier = Modifier.fillMaxWidth().height(tv.own.owntv.ui.stage.roomFor(84.mpx, 36.mpxSp)).focusRequester(valueFocus).onPreviewKeyEvent { e ->
                val d = when (e.sideKey) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                if (d != 0 && e.type == KeyEventType.KeyDown) minutes = (minutes + d * 30).coerceIn(-12 * 60, 14 * 60)
                d != 0
            },
            contentAlignment = Alignment.Center,
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.mpx), verticalAlignment = Alignment.CenterVertically) {
                tv.own.owntv.ui.components.OwnTVIcon(tv.own.owntv.ui.components.OwnTVIcon.CHEVRON, tv.own.owntv.ui.theme.StageColors.Muted, Modifier.size(26.mpx).graphicsLayer { rotationZ = 180f })
                Text(liveEpgShiftLabel(minutes), style = tv.own.owntv.ui.theme.stageText(36, 800), color = tv.own.owntv.ui.theme.stageAccent.accent, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
                tv.own.owntv.ui.components.OwnTVIcon(tv.own.owntv.ui.components.OwnTVIcon.CHEVRON, tv.own.owntv.ui.theme.StageColors.Muted, Modifier.size(26.mpx))
            }
        }
        Text(
            stringResource(if (currentMinutes == null) R.string.content_epg_offset_following_global else R.string.content_epg_offset_channel_only, liveEpgShiftLabel(globalMinutes)),
            style = tv.own.owntv.ui.theme.stageText(15, 500), color = tv.own.owntv.ui.theme.StageColors.Muted, modifier = Modifier.padding(top = 12.mpx),
        )
    }
}

/** Remind me's value: "5 min before", or "At the start" when the reminder comes at the start. */
@Composable
internal fun reminderLeadText(minutes: Int): String =
    if (minutes == 0) stringResource(R.string.settings_reminder_at_start)
    else stringResource(R.string.content_remind_before, stringResource(R.string.player_duration_minutes, minutes))

@Composable
internal fun liveEpgShiftLabel(minutes: Int): String {
    if (minutes == 0) return stringResource(R.string.common_off)
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0] ?: java.util.Locale.US
    val number = java.text.NumberFormat.getIntegerInstance(locale)
    val sign = if (minutes < 0) "−" else "+"
    val absolute = kotlin.math.abs(minutes)
    val hours = absolute / 60
    val remainder = absolute % 60
    return when {
        hours == 0 -> stringResource(R.string.content_epg_shift_minutes, sign, number.format(remainder))
        remainder == 0 -> stringResource(R.string.content_epg_shift_hours, sign, number.format(hours))
        else -> stringResource(
            R.string.content_epg_shift_hours_minutes,
            sign,
            number.format(hours),
            number.format(remainder),
        )
    }
}

/** How long focus rests on a channel row before the preview switches to it (TV-box look). */
private const val PREVIEW_DWELL_MS = 1000L

/** A group's rows fading in, and how far (dp) they rise while they do. */
private const val LIST_FADE_MS = 240
private const val LIST_RISE_PX = 14f

/** After full screen: how long the picture has to shrink back before the preview takes the channel. */
private const val RETURN_PREVIEW_MS = 350L

/** How long a step waits for the row it goes to. */
private const val STEP_LOAD_WAIT_MS = 3_000L

/** Frames a new look is given to lay out the row the cursor goes to. */
private const val LOOK_TRIES = 90
private const val LAND_TRIES = 40

/** The three-column TV-box list: the programme column and the picture column, in design pixels. */
private const val GUIDE_COLUMN = 619

/** The channel list squeezed to its logos while the programme has the remote. */
private const val LIST_LOGOS = 150
private const val STAGE_COLUMN = 540

private fun isOkKey(key: androidx.compose.ui.input.key.Key) =
    key == androidx.compose.ui.input.key.Key.DirectionCenter ||
        key == androidx.compose.ui.input.key.Key.Enter ||
        key == androidx.compose.ui.input.key.Key.NumPadEnter

/** The channel menu's first line stands above the groups. */
private const val NO_GROUP = -1

/** How many recently watched channels carry the history mark in the list. */
private const val WATCHED_MARK_LIMIT = 200

/** How long the list is given to drop a channel just hidden before the cursor is put back by hand. */
private const val HIDE_SETTLE_MS = 5_000L
private const val HIDE_POLL_MS = 50L

/** How long the preview must rest before the history marks are read again. */
private const val WATCHED_SETTLE_MS = 1_500L

/** After the categories close, a ▶ this soon is the one that closed them, not a request for the guide. */
private const val GUIDE_AFTER_SHEET_MS = 350L

/**
 * The held-OK menu of a channel in the player's channel panel: the same menu and the same dialogs as on the
 * channels screen, putting the channel elsewhere in its list included.
 */
@Suppress("FunctionNaming", "LongMethod")
@Composable
internal fun PlayerChannelMenu(
    vm: LiveViewModel,
    channel: ChannelEntity,
    categoryKey: LiveKey?,
    categoryTitle: String,
    /** The channel or its archive is on: the panel the menu was opened in closes. */
    onPlaying: () -> Unit,
    onDone: () -> Unit,
) {
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val recordingIds by vm.recordingChannelIds.collectAsStateWithLifecycle()
    val moveTargets by vm.moveTargets.collectAsStateWithLifecycle()
    val settings = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val multiviewEnabled by settings.multiviewEnabled.collectAsStateWithLifecycle(false)
    val tiles by settings.multiviewTiles.collectAsStateWithLifecycle(tv.own.owntv.core.live.DEFAULT_MULTIVIEW_TILES)
    val toast = tv.own.owntv.ui.components.rememberInAppToast()
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val day = tv.own.owntv.ui.format.rememberBestDateFormatter("EEEMMMd")
    val time = tv.own.owntv.ui.format.rememberSystemTimeFormatter()
    // The menu first; an item that needs more opens its own dialog in the menu's place.
    var step by remember { mutableStateOf(PlayerMenuStep.MENU) }
    var creatingCategory by remember { mutableStateOf(false) }
    val originKey = when (categoryKey) {
        is LiveKey.Folder -> vm.folderKey(categoryKey.id)
        is LiveKey.Custom -> categoryKey.id
        LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT
        else -> null
    }
    tv.own.owntv.ui.components.InAppToast(toast)
    fun then(action: () -> Unit) {
        action()
        onDone()
    }
    when (step) {
        PlayerMenuStep.MENU -> ChannelContextMenu(
            channel = channel,
            title = channel.name,
            subtitle = listOfNotNull(categoryTitle, vm.sourceNameOf(channel.sourceId)).joinToString(" · "),
            isFavorite = channel.id in favoriteIds,
            epgMatchManual = vm.currentEpgMatch(channel) != null,
            epgShiftMinutes = vm.currentEpgShift(channel),
            canMove = categoryKey.keepsOwnOrder(),
            canCopy = categoryKey.leadsToCategory(),
            isHistory = categoryKey == LiveKey.History,
            onWatch = { vm.returnTo(channel); onPlaying() },
            onToggleFavorite = { then { vm.toggleFavorite(channel) } },
            onRename = { step = PlayerMenuStep.RENAME },
            onChangeLogo = { step = PlayerMenuStep.LOGO },
            onHide = { then { vm.hideChannel(channel) } },
            isAdult = vm.isAdultChannel(channel),
            onToggleAdult = { then { vm.setAdultChannel(channel, !vm.isAdultChannel(channel)) } },
            onMatchEpg = { step = PlayerMenuStep.MATCH },
            onEpgOffset = { step = PlayerMenuStep.OFFSET },
            onCatchup = { step = PlayerMenuStep.CATCHUP },
            isRecording = channel.id in recordingIds,
            onRecord = {
                then { if (channel.id in recordingIds) vm.stopRecordingOn(channel) else vm.recordNow(channel) }
            },
            onScheduleRecord = { step = PlayerMenuStep.SCHEDULE },
            onPlayExternal = { then { vm.playExternal(channel) } },
            onPlayer = { then { vm.setChannelPlayer(channel, it) } },
            onAddToMultiview = if (multiviewEnabled) {
                {
                    vm.addToMultiview(channel, tiles)
                    toast.show(resources.getString(R.string.multiview_added, vm.multiviewSelection.value.size, tiles))
                    onDone()
                }
            } else {
                null
            },
            onMove = { step = PlayerMenuStep.ORDER },
            onMoveToCategory = { step = PlayerMenuStep.MOVE },
            onRemoveFromHistory = { then { vm.removeFromHistory(channel.id) } },
            onRemoveFromCategory = (categoryKey as? LiveKey.Custom)?.let { k ->
                { then { vm.removeFromCustomCategory(channel, k) } }
            },
            onDismiss = onDone,
        )
        PlayerMenuStep.RENAME -> TextInputDialog(
            title = stringResource(R.string.content_rename_channel),
            initial = channel.name,
            hint = stringResource(R.string.content_rename_hint),
            onConfirm = { then { vm.renameChannel(channel, it.takeIf { t -> t.isNotBlank() }) } },
            onDismiss = onDone,
        )
        PlayerMenuStep.LOGO -> ChannelLogoDialog(vm, channel, onDismiss = onDone)
        PlayerMenuStep.MATCH -> EpgMatchDialog(
            channelName = channel.name,
            currentMatch = vm.currentEpgMatch(channel),
            loadChannels = { q -> vm.availableEpgChannels(channel, q) },
            onPick = { epgId -> then { vm.setEpgMatch(channel, epgId) } },
            onClear = { then { vm.setEpgMatch(channel, null) } },
            onDismiss = onDone,
        )
        PlayerMenuStep.OFFSET -> EpgOffsetDialog(
            channelName = channel.name,
            currentMinutes = vm.currentEpgShift(channel),
            globalMinutes = vm.globalEpgShift(channel),
            onSet = { vm.setEpgShift(channel, it) },
            onDismiss = onDone,
        )
        PlayerMenuStep.CATCHUP -> CatchupDialog(
            channelName = channel.name,
            loadProgrammes = { vm.catchupProgrammes(channel) },
            onPick = { prog -> vm.playCatchupProgramme(channel, prog); onPlaying() },
            jumpOffsetsSec = remember(channel.id) { vm.catchupJumpOptions(channel) },
            jumpWindowSec = remember(channel.id) { vm.catchupWindowOf(channel) },
            onJump = { offset -> vm.playCatchupAt(channel, offset); onPlaying() },
            onDismiss = onDone,
        )
        PlayerMenuStep.SCHEDULE -> ScheduleRecordingDialog(
            channelName = channel.name,
            clashesFor = { start, stop -> vm.recordingClashes(channel, start, stop) },
            onSchedule = { start, stop ->
                vm.scheduleRecording(channel, start, stop) { at ->
                    toast.show(resources.getString(R.string.recording_scheduled_for, day(at) + " " + time(at)))
                }
                onDone()
            },
            onDismiss = onDone,
        )
        PlayerMenuStep.ORDER -> PlayerChannelOrder(vm, channel, categoryKey, onDone)
        PlayerMenuStep.MOVE -> if (creatingCategory) {
            TextInputDialog(
                title = stringResource(R.string.settings_customize_new_category_title),
                hint = stringResource(R.string.settings_customize_new_category_description),
                confirmLabel = stringResource(R.string.common_create),
                allowBlank = false,
                onConfirm = { vm.createCustomCategory(it); creatingCategory = false },
                onDismiss = { creatingCategory = false },
            )
        } else {
            MoveToCategoryDialog(
                moveTargets = moveTargets.filterNot { it.id == originKey },
                originName = categoryTitle,
                onNewCategory = { creatingCategory = true },
                onMove = { targetId, keepInOrigin ->
                    val key = CustomizeKeys.channel(channel)
                    then { vm.moveToCategory(key, channel.id, originKey, targetId, keepInOrigin || originKey == null) }
                },
                onDismiss = onDone,
            )
        }
    }
}

/** What [PlayerChannelMenu] shows: the menu itself, or the dialog one of its items opened. */
private enum class PlayerMenuStep { MENU, RENAME, LOGO, MATCH, OFFSET, CATCHUP, SCHEDULE, ORDER, MOVE }
