@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package tv.own.owntv.features.shell.components

import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.PartText
import tv.own.owntv.ui.stage.listScroll
import tv.own.owntv.ui.theme.legibleOn
import tv.own.owntv.ui.theme.mpxSp
import androidx.compose.runtime.derivedStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.features.live.LocalChosenRowHeight
import tv.own.owntv.features.live.LogoCell
import tv.own.owntv.features.live.channelRowHeight
import tv.own.owntv.features.live.channelRowScale
import tv.own.owntv.features.live.channelRowType
import tv.own.owntv.features.live.chosenRowHeight
import tv.own.owntv.features.live.rowMark
import tv.own.owntv.features.live.rowMarkPlace
import tv.own.owntv.features.live.scrollFor
import tv.own.owntv.features.live.tableRule
import tv.own.owntv.features.shell.ReadingSide
import tv.own.owntv.features.shell.awayFromMenu
import tv.own.owntv.features.shell.leftOf
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.features.shell.towardsMenu
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.GuideStatusText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.PagedList
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.focusMarquee
import tv.own.owntv.ui.components.firstAfter
import tv.own.owntv.ui.components.marqueeOverflow
import tv.own.owntv.ui.components.pageView
import tv.own.owntv.ui.components.withPoster
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.stage.roomFor
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/**
 * Where the picture sits while the player's channel panel is open: top right, beside the two columns.
 * In design pixels (1920 wide); the shell lays the video out here and the panel puts its card under it.
 */
private typealias PanelWidthLimits = tv.own.owntv.core.settings.PanelWidthLimits

object TvBoxDock {
    // The usual look puts the picture exactly where the channels screen has its preview: one layout for both.
    val Left: Dp get() = if (TvBoxPanels.threeColumns) COLUMNS_LEFT.mpx else (screenListWidth() + LIST_TO_PICTURE).mpx
    val Top: Dp = 36.mpx
    val Radius: Dp = 14.mpx

    /** The picture's width on a screen [screenWidth] wide: all the room right of the list (and of the
     *  categories, [inset], when they are open beside it). */
    // Never below zero: laid out for a frame at almost no width (a panel opening over the player), the
    // padding built from it went negative and Compose threw.
    fun width(screenWidth: Dp, inset: Dp = 0.mpx): Dp = (screenWidth - Left - inset - 36.mpx).coerceAtLeast(0.mpx)
    fun height(screenWidth: Dp, inset: Dp = 0.mpx): Dp = width(screenWidth, inset) * 9f / 16f
}

/**
 * How far the picture steps right of [TvBoxDock.Left], in design pixels. Three columns leave the programme its room.
 * With the categories open the programme is gone, and the picture takes what it left, right up to the list.
 */
internal fun panelPictureShift(threeColumns: Boolean, categoriesOpen: Boolean): Int = when {
    !threeColumns -> 0
    categoriesOpen -> CATEGORIES_WIDTH + COLUMNS_LIST + LIST_TO_PICTURE - COLUMNS_LEFT
    else -> COLUMNS_SHIFT
}

/**
 * The row to stand on when the focused channel is not in [new]. The same list less a channel keeps the
 * place; another list goes to the playing channel, else to its start: what was watched last does not move it.
 */
internal fun panelFallbackIndex(
    old: List<Long>,
    new: List<Long>,
    lastIndex: Int,
    playingId: Long?,
): Int {
    val sameList = old != new && kotlin.math.abs(old.size - new.size) <= 1 &&
        listOf(lastIndex + 1, lastIndex - 1).any { i -> old.getOrNull(i)?.let { it in new } == true }
    val target = playingId?.takeIf { it in new }
    val index = if (sameList) lastIndex else target?.let { new.indexOf(it) } ?: 0
    return index.coerceIn(0, maxOf(new.lastIndex, 0))
}

/** The playlists' names by their ids, said in the rows while the list holds channels of more than one. */
internal val LocalRowPlaylists = androidx.compose.runtime.compositionLocalOf<Map<Long, String>> { emptyMap() }

/** A remote's key with a job for the channel under the cursor; false where the panel has no such job. */
internal val LocalChannelRowAction =
    androidx.compose.runtime.staticCompositionLocalOf { { _: RemoteShortcutAction, _: ChannelEntity -> false } }

/**
 * The TV-box player's channel panel (◀ for the category, ▶ for history): dark glass columns over the
 * picture, which shrinks into [TvBoxDock]. Left, the channels with what is on; in the middle, the guide
 * of the focused channel; right, under the picture, what the playing channel is showing. OK watches.
 */
@Composable
fun TvBoxChannelPanel(
    channels: List<ChannelEntity>,
    currentId: Long?,
    title: String,
    nowProgrammes: Map<Long, XtEpgEntry>,
    scheduleFor: suspend (ChannelEntity) -> EpgNowNext?,
    playingGuide: EpgNowNext?,
    onSelect: (ChannelEntity) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    watchedAt: Map<Long, Long>? = null,
    onOpenCategories: (() -> Unit)? = null,
    /** Focus resting on a channel: show it in the picture above the guide (the channel list, not history). */
    onPreview: ((ChannelEntity) -> Unit)? = null,
    /** Room on the left for the categories column; the panel moves right by it. */
    inset: Dp = 0.mpx,
    /** The categories column is open, or on its way: the picture takes the programme's room. */
    categoriesOpen: Boolean = false,
    /** Held OK on a channel: its menu, as on the channels screen. */
    onChannelMenu: ((ChannelEntity) -> Unit)? = null,
    /** The side menu's push: the panel is moved by it from outside; the picture's window narrows by it to stay
     *  on screen, as the picture does. */
    menuShift: Dp = 0.mpx,
    /** False while the categories beside it have focus: the panel shows, but takes no keys or focus. */
    active: Boolean = true,
    /** The picture is opening a channel: a spinner in the middle of the picture's window. */
    loading: Boolean = false,
    /** How far the picture has moved into its corner (0 = full screen, 1 = docked): the window follows it. */
    dockProgress: () -> Float = { 1f },
    /** A channel's aired programmes still in its archive, newest first; null where the panel offers none. */
    archiveFor: (suspend (ChannelEntity) -> List<tv.own.owntv.core.database.entity.EpgProgrammeEntity>)? = null,
    /** OK on an aired programme under the picture: play it from the archive. */
    onPlayArchive: ((ChannelEntity, tv.own.owntv.core.database.entity.EpgProgrammeEntity) -> Unit)? = null,
) {
    val formatTime = rememberSystemTimeFormatter()
    val c = tvBoxPanelColors()
    val Soft = c.soft
    val Faint = c.faint
    val playingIndex = remember(channels, currentId) { channels.indexOfFirst { it.id == currentId } }
    // Focus is kept by channel, not by row: previewing a channel can rebuild the list around it, and a
    // row number would then point at another channel.
    var focusedId by remember { mutableStateOf(currentId) }
    // A channel hidden or taken out of the list: the remote stays where it was, on the neighbour that moved up.
    // Another category's list starts on the playing channel, else at the top.
    var lastIndex by remember { mutableStateOf(0) }
    val shownList = remember { arrayOf(channels) }
    val focusedIndex = remember(channels, focusedId) {
        val found = channels.indexOfFirst { it.id == focusedId }
        if (found >= 0) {
            found
        } else {
            panelFallbackIndex(shownList[0].map { it.id }, channels.map { it.id }, lastIndex, currentId)
        }
    }
    androidx.compose.runtime.SideEffect { lastIndex = focusedIndex; shownList[0] = channels }
    // For the rows: each asks only whether it is this one. The number itself, taken into the list, had every row on
    // screen gone through again on every step.
    val focusedRow = androidx.compose.runtime.rememberUpdatedState(focusedIndex)
    val listState = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val prefs = org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val paging by prefs.chNavEnabled.collectAsStateWithLifecycle(true)
    val pageUp by prefs.chNavUpSkip.collectAsStateWithLifecycle(tv.own.owntv.core.settings.ChNavLimits.PAGE)
    val pageDown by prefs.chNavDownSkip.collectAsStateWithLifecycle(tv.own.owntv.core.settings.ChNavLimits.PAGE)
    val cyclic by remember { tv.own.owntv.features.settings.cyclicScrollFlow() }.collectAsStateWithLifecycle(false)
    var wrapTick by remember { mutableStateOf(0) }
    val rowAction = LocalChannelRowAction.current
    // Where a page key puts the list; -1 = the usual place above the row (the list's other end).
    val pagedTop = remember { intArrayOf(-1) }
    LaunchedEffect(wrapTick) {
        if (wrapTick == 0) return@LaunchedEffect
        val top = pagedTop[0].takeIf { it >= 0 } ?: (focusedIndex - WRAP_ROWS_ABOVE).coerceAtLeast(0)
        pagedTop[0] = -1
        runCatching { listState.scrollToItem(top) }
        delay(WRAP_SETTLE_MS)
        runCatching { firstFocus.requestFocus() }
    }
    // Back from the categories: the channel being watched again, not wherever the list was left.
    // Back from a channel's menu: that channel, wherever it stands now.
    val menuOpen = remember { booleanArrayOf(false) }
    LaunchedEffect(active) {
        if (active && !menuOpen[0] && channels.any { it.id == currentId }) focusedId = currentId
        if (active) menuOpen[0] = false
    }
    LaunchedEffect(channels, active) {
        // Only scroll when the focused row is off screen: the list re-emits as programmes load.
        // A list that no longer holds the focused channel is another one: its rows on screen say nothing.
        val visible = channels.any { it.id == focusedId } &&
            listState.layoutInfo.visibleItemsInfo.any { it.index == focusedIndex }
        if (!visible) runCatching { listState.scrollToItem((focusedIndex - 3).coerceAtLeast(0)) }
        if (!active) return@LaunchedEffect
        delay(16)
        runCatching { firstFocus.requestFocus() }
    }
    BackHandler(enabled = active) { onDismiss() }
    val focused = channels.getOrNull(focusedIndex)
    // The middle column follows focus once it rests, so holding ▼ does not read the guide for every row.
    // Kept with the channel it was read for: until the answer comes, the last one belongs to another channel.
    val guideComing = tv.own.owntv.ui.components.rememberGuideComing()
    val scheduleRead by produceState<Pair<Long, EpgNowNext?>?>(null, focused?.id) {
        val ch = focused ?: return@produceState
        delay(SCHEDULE_SETTLE_MS)
        // A guide still downloading: asked again until it has this channel.
        val arrival = tv.own.owntv.features.live.GuideArrival(guideComing)
        while (true) {
            val guide = scheduleFor(ch)
            value = ch.id to guide
            if (guide?.now != null) break
            arrival.next()
        }
    }
    // What the guide column found for a channel is kept for its row: the stored guide the rows read can be
    // empty where the provider's own answer is not, and the row said "no guide" beside a full column.
    val learned = remember { androidx.compose.runtime.mutableStateMapOf<Long, XtEpgEntry>() }
    LaunchedEffect(scheduleRead) {
        val (id, read) = scheduleRead ?: return@LaunchedEffect
        (read?.now ?: read?.next)?.let { learned[id] = it }
    }
    // The block under the picture follows focus once it rests, like the guide: a held ▼ would otherwise
    // load a logo and lay out a name for every row it passes.
    var shown by remember { mutableStateOf(focused) }
    LaunchedEffect(focused?.id) {
        if (shown != null) delay(HEADER_SETTLE_MS)
        shown = focused
    }
    // The guide of the channel the block names, never the one before it.
    val answered = scheduleRead?.takeIf { it.first == shown?.id }
    val schedule = answered?.second
    // Focus resting on another channel counts down 3, 2, 1 beside it, then shows it in the picture: the same rule
    // as the categories (see rememberDwellCountdown), only a shorter quiet moment.
    val countdown = tv.own.owntv.ui.components.rememberDwellCountdown(
        focusKey = focused?.id,
        armed = active && focused != null && focused.id != currentId && onPreview != null,
        paused = false,
        quietMs = tv.own.owntv.ui.components.DwellTiming.ChannelQuietMs,
        stepMs = tv.own.owntv.ui.components.DwellTiming.StepMs,
        onFire = { focused?.let { onPreview?.invoke(it) } },
    )
    // The clock the rows' progress bars read. A minute is the finest step they show; reading the time on
    // every recomposition instead handed each visible row a new value on every ▲/▼, and all of them
    // recomposed for a highlight that moved one row (a held key on a slow box stuttered on that).
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(NOW_TICK_MS - System.currentTimeMillis() % NOW_TICK_MS)
            value = System.currentTimeMillis()
            tv.own.owntv.features.live.LiveClock.now.longValue = value
        }
    }
    // The focused channel's guide, and the poster and description of a film or series on it (TMDB).
    val entries = remember(schedule) {
        schedule?.let { g -> listOfNotNull(g.previous, g.now) + listOfNotNull(g.next) + g.upcoming }
            ?.distinctBy { it.startMs }?.sortedBy { it.startMs }.orEmpty()
    }
    // The channel whose archive plays shows the programme and the time being watched, not what is on air now.
    val watched = tv.own.owntv.features.live.LocalWatchedArchive.current
    val onWatchLive = tv.own.owntv.features.live.LocalWatchLive.current ?: onSelect
    val seen = watched?.takeIf { it.channelId == shown?.id }
    val at = seen?.atMs ?: now
    val onAir = seen?.programme ?: entries.firstOrNull { at in it.startMs until it.stopMs }
    val art = tv.own.owntv.ui.components.rememberProgrammeArt(onAir?.title)
    // ▶ from the list steps onto the poster: OK shows it over the whole screen, ▲ ▼ move through the guide under it.
    val posterFocus = remember { FocusRequester() }
    // The archive of a channel that keeps one: its aired programmes above what is on, each one OK to watch.
    val archive by produceState(emptyList<tv.own.owntv.core.database.entity.EpgProgrammeEntity>(), focused?.id) {
        value = emptyList()
        val ch = focused?.takeIf { it.catchup } ?: return@produceState
        val read = archiveFor ?: return@produceState
        delay(SCHEDULE_SETTLE_MS)
        value = runCatching { read(ch) }.getOrDefault(emptyList())
    }
    val lines = remember(entries, archive, now) { scheduleLines(entries, archive, now) }
    // ▶ on a channel: its guide where the list is, the same panel as on the channels screen; ◀ brings the list back.
    var sideFor by remember { mutableStateOf<ChannelEntity?>(null) }
    val cardFocus = remember { FocusRequester() }
    // The remote is in the programme column (after ▶ or a held OK); otherwise the column only follows the list.
    var inSide by remember { mutableStateOf(false) }
    // The programme the remote rests on in the guide: the card under the picture shows it.
    var picked by remember { mutableStateOf<XtEpgEntry?>(null) }
    LaunchedEffect(sideFor?.id) { picked = null }
    // Settings › Player: the three columns, or the panel as it was (the guide only on ▶).
    val threeColumns by org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
        .playerPanelColumns.collectAsStateWithLifecycle(false)
    // The widths set for the channels screen hold here too: the same split of list and picture.
    val panelSettings = org.koin.compose.koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val widthsOn by panelSettings.panelWidthEnabled(tv.own.owntv.core.settings.PanelSection.LIVE)
        .collectAsStateWithLifecycle(false)
    val stageWidths by panelSettings.liveStageWidths.collectAsStateWithLifecycle(null)
    LaunchedEffect(widthsOn, stageWidths) {
        TvBoxPanels.listShare = stageWidths?.takeIf { widthsOn && it.isValid && it.preview > 0 }?.list
    }
    // Back from the categories beside the guide: focus into the guide again, after the list has taken it.
    var sideRefocus by remember { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        if (active && sideFor != null) {
            delay(SIDE_REFOCUS_MS)
            sideRefocus++
        }
    }
    // The picture beside steps right and narrows while the guide is open (the shell moves the video the same way).
    // Three columns keep the picture's size whatever the guide does: a resize blanked the video for a moment.
    val pictureShift = panelPictureShift(threeColumns, categoriesOpen).mpx
    LaunchedEffect(threeColumns, pictureShift) {
        TvBoxPanels.threeColumns = threeColumns
        TvBoxPanels.pictureShift = pictureShift
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { TvBoxPanels.pictureShift = 0.mpx } }
    val guideShift by androidx.compose.animation.core.animateDpAsState(
        pictureShift,
        androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.slideMs(tv.own.owntv.features.live.GUIDE_SLIDE_MS)),
        label = "panelGuideShift",
    )
    // As on the channels screen: with the remote in the programme the list steps back to its logos.
    val squeeze by androidx.compose.animation.core.animateDpAsState(
        if (threeColumns && inSide) (ListWidth - PANEL_LOGOS.mpx).coerceAtLeast(0.mpx) else 0.mpx,
        androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.slideMs(tv.own.owntv.features.live.GUIDE_SLIDE_MS)),
        label = "panelListSqueeze",
    )
    val onAirFocus = remember { FocusRequester() }
    var bigPoster by remember { mutableStateOf<tv.own.owntv.core.metadata.ProgrammeArt?>(null) }
    // Three columns, as the viewers asked: the programme of the channel under the cursor stands beside the list.
    // Categories open beside the list take the room: the programme column steps aside.
    val besideCategories = inset > 1.mpx
    LaunchedEffect(shown?.id, threeColumns, besideCategories) {
        when {
            threeColumns && besideCategories -> { sideFor = null; inSide = false }
            threeColumns && !inSide -> shown?.let { sideFor = it }
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
        val screenW = maxWidth
        // Dark over everything but the picture's corner, which stays a clear window onto the video.
        // The categories take their room from the list alone: the picture keeps its place and size.
        val listW = (ListWidth - squeeze).coerceAtMost(TvBoxDock.Left + guideShift - LIST_TO_PICTURE.mpx - inset)
            .coerceAtLeast(0.mpx)
        val dockW = TvBoxDock.width(screenW, menuShift + guideShift)
        Box(
            Modifier.fillMaxSize()
                // One shape with a hole, not a fill and a cleared window over it: no offscreen copy of the whole
                // screen on every frame the panel is up, which a weak box's GPU pays over playing video.
                .drawWithCache {
                    val shape = androidx.compose.ui.graphics.Path()
                    onDrawBehind {
                        // The clear window travels with the picture, from the whole screen into the corner,
                        // so the picture is seen shrinking, not jumping inside a fixed frame.
                        val t = dockProgress()
                        fun lerp(a: Float, b: Float) = a + (b - a) * t
                        val across = lerp(size.width, dockW.toPx())
                        val start = lerp(0f, (TvBoxDock.Left + guideShift).toPx())
                        val left = layoutDirection.leftOf(start, across, size.width)
                        val top = lerp(0f, TvBoxDock.Top.toPx())
                        // Softly rounded: the panel covers the picture's square corners.
                        val radius = CornerRadius(TvBoxDock.Radius.toPx() * t)
                        shape.reset()
                        shape.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                        shape.addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
                        val right = left + across
                        val bottom = top + lerp(size.height, (dockW * 9f / 16f).toPx())
                        shape.addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, right, bottom, radius))
                        // Opaque, the same grey as the guide column: one colour across the panel, no seam between.
                        drawPath(shape, c.fill.copy(alpha = t))
                    }
                },
        )
        if (loading) {
            Box(
                Modifier
                    .padding(start = (TvBoxDock.Left + guideShift).coerceAtLeast(0.mpx), top = TvBoxDock.Top)
                    .size(dockW, dockW * 9f / 16f),
                contentAlignment = Alignment.Center,
            ) { tv.own.owntv.ui.components.ChannelSpinner(currentId, sizeDp = 44) }
        }
        Row(Modifier.fillMaxHeight().padding(start = inset.coerceAtLeast(0.mpx))) {
            // Channels.
            Column(
                Modifier.width(listW).fillMaxHeight()
                    // The usual look: ▶ puts the programme where the channels were, so they step out of sight.
                    .graphicsLayer { alpha = if (!threeColumns && sideFor != null) 0f else 1f }
                    .chNavPaging(
                        enabled = paging,
                        upSkip = pageUp,
                        downSkip = pageDown,
                        list = PagedList(
                            isFocused = { active },
                            lastIndex = { channels.lastIndex },
                            current = { lastIndex },
                            view = { listState.pageView() },
                            onRowAction = { action, row ->
                                val ch = channels.getOrNull(row)
                                val guide = ch != null && action == RemoteShortcutAction.OPEN_CHANNEL_GUIDE
                                if (guide) { sideFor = ch; inSide = true; sideRefocus++ }
                                guide || (ch != null && rowAction(action, ch))
                            },
                            onJump = {
                                pagedTop[0] = listState.pageView().firstAfter(lastIndex, it)
                                focusedId = channels[it].id
                                wrapTick++
                            },
                        ),
                    )
                    .onPreviewKeyEvent { e ->
                        if (!active) false
                        else if (e.towardsMenu) {
                            if (onOpenCategories != null) onOpenCategories() else onDismiss()
                            true
                        } else if (e.type == KeyEventType.KeyDown && (
                                (e.key == Key.DirectionDown && focusedRow.value >= channels.lastIndex) ||
                                    (e.key == Key.DirectionUp && focusedRow.value <= 0)
                                )
                        ) {
                            // The list's ends are walls: never out of it into the programme or the picture.
                            // Looping lists: one press goes to the far end, a held key stops here.
                            if (cyclic && channels.size > 1 && e.nativeKeyEvent.repeatCount == 0) {
                                focusedId = channels[if (e.key == Key.DirectionDown) 0 else channels.lastIndex].id
                                wrapTick++
                            }
                            true
                        } else if (e.awayFromMenu) {
                            // A list still loading has no channel to show the guide of: the key waits.
                            channels.getOrNull(focusedRow.value)?.let { sideFor = it; inSide = true; sideRefocus++ }
                            true
                        } else {
                            // The list moves first and the cursor with it, in one frame: left to follow the cursor, the
                            // list moved frames later, and every row passed by a held key was drawn twice.
                            if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionDown || e.key == Key.DirectionUp)) {
                                val to = focusedRow.value + if (e.key == Key.DirectionDown) 1 else -1
                                listState.scrollFor(to).takeIf { it != 0f }?.let(listState::dispatchRawDelta)
                            }
                            false
                        }
                    }
                    .padding(top = 36.mpx),
            ) {
                Text(title, style = stageText(24, 700), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 28.mpx))
                @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
                androidx.compose.foundation.layout.BoxWithConstraints(
                    Modifier.fillMaxWidth().weight(1f).padding(top = 14.mpx),
                ) {
                // The number of channels on screen is one setting for this list and the channels screen.
                val chosen = chosenRowHeight(maxHeight, CHANNEL_ROW_GAP.mpx).takeUnless { threeColumns && inSide }
                val lineHeight = chosen ?: tv.own.owntv.features.live.usualRowHeight(maxHeight, CHANNEL_ROW_GAP.mpx)
                val follow = tv.own.owntv.features.live.edgeScrollSpec
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides follow,
                    LocalChosenRowHeight provides chosen,
                ) {
                ListColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                        .let { tv.own.owntv.ui.stage.wholeRows(it, lineHeight, CHANNEL_ROW_GAP.mpx) },
                    // The rows span the column from edge to edge, as every list does; their content keeps its place.
                    contentPadding = PaddingValues(bottom = 0.mpx),
                    verticalArrangement = Arrangement.spacedBy(CHANNEL_ROW_GAP.mpx),
                ) {
                    itemsIndexed(channels, key = { _, ch -> ch.id }, contentType = { _, _ -> "channel" }) { index, ch ->
                        // Each row reads only whether it is the focused or lit one: a step down the list redraws
                        // the two rows it changes, not every row on screen.
                        val isFocused by remember(ch.id) { derivedStateOf { focusedId == ch.id } }
                        val takesFocus by remember(index) { derivedStateOf { focusedRow.value == index } }
                        val isLit by remember(ch.id) { derivedStateOf { sideFor?.id == ch.id } }
                        val onFocus = remember(ch.id) { { focusedId = ch.id } }
                        ChannelLine(
                            channel = if (tv.own.owntv.ui.theme.NumberingPrefs.perCategory) {
                                ch.copy(number = index + 1)
                            } else {
                                ch
                            },
                            now = watched?.takeIf { it.channelId == ch.id }?.programme
                                ?: nowProgrammes[ch.id]?.takeIf { now in it.startMs until it.stopMs }
                                ?: learned[ch.id]?.takeIf { now < it.stopMs }?.let { found ->
                                    val upcoming = "${formatTime(found.startMs)} ${found.title}"
                                    if (found.startMs <= now) found else found.copy(title = upcoming)
                                },
                            playing = index == playingIndex,
                            trailing = watchedAt?.get(ch.id)?.let { if (index == playingIndex) null else formatTime(it) },
                            nowMs = watched?.takeIf { it.channelId == ch.id && it.programme != null }?.atMs ?: now,
                            countdown = if (isFocused) countdown else 0,
                            onFocus = onFocus,
                            onClick = { onSelect(ch) },
                            onLongClick = {
                                menuOpen[0] = onChannelMenu != null
                                onChannelMenu?.invoke(ch) ?: run { sideFor = ch; inSide = true; sideRefocus++ }
                            },
                            logosOnly = threeColumns && inSide,
                            lit = isLit,
                            modifier = (if (takesFocus) Modifier.focusRequester(firstFocus) else Modifier)
                                .tableRule(index < channels.lastIndex),
                        )
                    }
                }
                }
                }
            }
        }
        // Under the picture: the focused channel, the poster and the guide in one list, so going down the guide
        // carries the channel's name and the poster up out of the way and the programmes get the room.
        Box(
            Modifier.padding(
                start = (TvBoxDock.Left + guideShift).coerceAtLeast(0.mpx),
                top = TvBoxDock.Top + TvBoxDock.height(screenW, menuShift + guideShift) + 24.mpx,
            )
                .width(dockW).fillMaxHeight(),
        ) {
            val head = shown
            val numberedHead = head?.let { tv.own.owntv.ui.theme.NumberingPrefs.numbered(it, channels) ?: it }
            // The guide is open on the left: no second schedule here, only the channel, a larger poster with what it
            // is about, and what is on now.
            if (head != null && sideFor != null) {
                // ▶ from the guide comes here: ▼ ▲ read a long text, OK opens the poster, ◀ goes back to the guide.
                val cardP = picked ?: onAir
                val cardArt = tv.own.owntv.ui.components.rememberProgrammeArt(cardP?.title)
                val cardScroll = androidx.compose.foundation.rememberScrollState()
                Column(Modifier.fillMaxWidth().listScroll(cardScroll)) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalCardFocus provides CardFocus(
                            cardFocus,
                            onPoster = { cardArt.withPoster()?.let { bigPoster = it } },
                            onBack = { sideRefocus++ },
                        ),
                    ) {
                    if (threeColumns || picked != null) {
                        val other = tv.own.owntv.features.live.otherChannelName(head, currentId)
                        other?.let { tv.own.owntv.features.live.storyChannelLine(it, Soft) }
                        programmeCard(cardP, at, formatTime)
                    } else {
                        guideCompanion(numberedHead ?: head, art, onAir, at, formatTime)
                    }
                    }
                }
            } else if (head != null) {
                val scheduleState = rememberLazyListState()
                val onAirIndex = lines.indexOfFirst { at < it.stopMs }.coerceAtLeast(0)
                // The guide starts at the programme before what is on; ▲ at its top brings earlier ones
                // from the archive.
                var firstShown by remember(head.id, lines.size) {
                    androidx.compose.runtime.mutableIntStateOf((onAirIndex - 1).coerceAtLeast(0))
                }
                val topRowFocus = remember { FocusRequester() }
                var focusTopRow by remember { mutableStateOf(false) }
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                // Rows come after the name, the poster (when there is one) and a gap.
                val posterArt = art.withPoster()
                val rowsFrom = if (posterArt != null) ROWS_AFTER_ART else ROWS_AFTER_HEAD
                // The line just brought in above is laid out first, then focused: asked while it was still above the
                // list's edge, the request found nothing to focus.
                val shownLines = remember(lines, firstShown) { lines.drop(firstShown) }
                LaunchedEffect(firstShown) {
                    if (!focusTopRow) return@LaunchedEffect
                    runCatching { scheduleState.scrollToItem((rowsFrom - 1).coerceAtLeast(0)) }
                    androidx.compose.runtime.withFrameNanos { }
                    runCatching { topRowFocus.requestFocus() }
                    focusTopRow = false
                }
                val smooth = tv.own.owntv.ui.theme.MotionPrefs.smooth
                // A focused line goes to the top with one line above it, the name and poster sliding away; back on the
                // poster, the list returns to the top.
                val showFrom: (Int) -> Unit = { item ->
                    scope.launch {
                        runCatching {
                            if (smooth) scheduleState.animateScrollToItem(item.coerceAtLeast(0))
                            else scheduleState.scrollToItem(item.coerceAtLeast(0))
                        }
                    }
                }
                val pick: (ScheduleLine) -> Unit = { line ->
                    val aired = line.archive
                    if (aired != null) onPlayArchive?.invoke(head, aired)
                    else if (now in line.startMs until line.stopMs) onWatchLive(head)
                }
                ListColumn(Modifier.fillMaxSize(), state = scheduleState) {
                    item(key = "head") { panelHeader(numberedHead ?: head, c.text, Soft) }
                    posterArt?.let { a ->
                        item(key = "art") {
                            // Fades in and moves the guide down smoothly when the poster arrives, instead of a jump.
                            Box(if (smooth) Modifier.animateItem() else Modifier) {
                                panelProgrammeArt(a, c.text, Soft, posterFocus, onFocused = { showFrom(0) }) { key ->
                                    when (sideKey(key, ReadingSide.fromRight)) {
                                        Key.DirectionLeft -> { runCatching { firstFocus.requestFocus() }; true }
                                        // ▼ goes to the line right under the poster: what is on, or, once earlier
                                        // programmes were brought in above it, the first of them. The on-air line is
                                        // then far below and not laid out, and asking for it did nothing at all.
                                        Key.DirectionDown -> {
                                            val atStart = firstShown == (onAirIndex - 1).coerceAtLeast(0)
                                            runCatching { (if (atStart) onAirFocus else topRowFocus).requestFocus() }
                                            true
                                        }
                                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { bigPoster = a; true }
                                        Key.DirectionRight, Key.DirectionUp -> true
                                        else -> false
                                    }
                                }
                            }
                        }
                    }
                    if (lines.isEmpty()) {
                        // Nothing yet while the guide is being read; "no guide" only once it has answered so.
                        if (answered != null) item(key = "empty") {
                            GuideStatusText(
                                stringResource(R.string.content_no_guide_short), stageText(21, 500), Faint,
                                Modifier.padding(top = 22.mpx),
                            )
                        }
                    } else {
                        item(key = "gap") { androidx.compose.foundation.layout.Spacer(Modifier.height(12.mpx)) }
                        itemsIndexed(shownLines, key = { _, l -> l.startMs }) { i, line ->
                            val index = i + firstShown
                            scheduleLine(
                                line, at, formatTime, pick,
                                toList = { runCatching { firstFocus.requestFocus() } },
                                onUpAtTop = if (i == 0 && firstShown > 0) {
                                    { firstShown -= 1; focusTopRow = true }
                                } else {
                                    null
                                },
                                onFocused = { showFrom(rowsFrom + i - 1) },
                                modifier = (if (smooth) Modifier.animateItem() else Modifier)
                                    .then(if (index == onAirIndex) Modifier.focusRequester(onAirFocus) else Modifier)
                                    .then(if (i == 0) Modifier.focusRequester(topRowFocus) else Modifier),
                            )
                        }
                    }
                }
                // A soft edge where the list slides under the picture, instead of a hard cut.
                if (scheduleState.canScrollBackward) {
                    Box(
                        Modifier.fillMaxWidth().height(SCROLL_FADE.mpx)
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.fill, Color.Transparent)),
                            ),
                    )
                }
            }
        }
        // The focused channel's guide over the list, as on the channels screen; the picture stays in its window.
        // As on the channels screen: with the remote in the programme the logos step out and it takes their place.
        val cover by androidx.compose.animation.core.animateFloatAsState(
            if (threeColumns && inSide) 1f else 0f,
            androidx.compose.animation.core.tween(tv.own.owntv.ui.theme.MotionPrefs.slideMs(tv.own.owntv.features.live.GUIDE_SLIDE_MS)),
            label = "panelGuideCover",
        )
        val sideStart = (inset + TvBoxDock.Left - SIDE_GAP.mpx - squeeze).coerceAtLeast(0.mpx)
        val covered = (sideStart - inset).coerceAtLeast(0.mpx) * cover
        tv.own.owntv.features.live.LiveGuideSideHost(
            channel = sideFor,
            scheduleFor = scheduleFor,
            archiveFor = { ch -> archiveFor?.invoke(ch).orEmpty() },
            onWatch = { ch -> sideFor = null; onWatchLive(ch) },
            onPlayArchive = { ch, p -> sideFor = null; onPlayArchive?.invoke(ch, p) },
            // Back leaves the whole panel from any column, straight to the picture.
            onBack = onDismiss,
            onClose = {
                inSide = false
                if (!threeColumns) sideFor = null
                runCatching { firstFocus.requestFocus() }
            },
            onLeft = if (threeColumns) {
                { inSide = false; runCatching { firstFocus.requestFocus() } }
            } else {
                null
            },
            takeFocus = inSide || !threeColumns,
            onMenu = onChannelMenu?.let { open ->
                { ch ->
                    inSide = false
                    if (!threeColumns) sideFor = null
                    menuOpen[0] = true
                    open(ch)
                }
            },
            onFocusInside = { inside -> if (threeColumns) { if (inside) inSide = true else if (inSide) inSide = false } },
            // It goes at once: sliding out, it ran over the picture that takes its room.
            beside = threeColumns,
            // The column is narrow either way: what a programme is about goes to the card under the picture.
            stay = true,
            // The last programme the cursor was on stays on the card while the remote reads it.
            onLine = { if (it != null) picked = it },
            onRightEdge = { runCatching { cardFocus.requestFocus() } },
            refocus = sideRefocus,
            onShowPoster = { bigPoster = it },
            // Between the list and the picture, never over the list.
            modifier = if (threeColumns) {
                Modifier.padding(start = sideStart - covered).fillMaxHeight()
                    .width((guideShift - SIDE_GAP.mpx + squeeze).coerceAtLeast(0.mpx) + covered)
            } else {
                // In the channels' place; the picture beside keeps its size.
                Modifier.padding(start = inset.coerceAtLeast(0.mpx)).fillMaxHeight()
                    .width(ListWidth)
            },
        )
        // The poster over the whole screen, from OK on it; focus goes back to it when it closes.
        bigPoster?.let { a ->
            tv.own.owntv.ui.components.programmePosterViewer(a) {
                bigPoster = null
                // From the guide: back into it; from the poster under the picture: back onto that poster.
                if (sideFor != null) sideRefocus++ else runCatching { posterFocus.requestFocus() }
            }
        }
    }
}

/**
 * The poster, title, year and what it is about of the film or series on air, beside one another; the text runs
 * down to the poster's foot. The poster takes focus (▶ from the list) with a white ring, and [onKey] decides
 * what each key does there.
 */
@Composable
private fun panelProgrammeArt(
    art: tv.own.owntv.core.metadata.ProgrammeArt,
    ink: Color,
    soft: Color,
    posterFocus: FocusRequester,
    onFocused: () -> Unit,
    onKey: (Key) -> Boolean,
) {
    var focused by remember { mutableStateOf(false) }
    val ring = RoundedCornerShape(ART_RING_RADIUS.mpx)
    val about = listOfNotNull(art.year?.toString(), art.overview).joinToString(stringResource(R.string.content_epg_bits_separator))
    aroundPoster(
        posterW = ART_POSTER_WIDTH + ART_RING * 2,
        title = art.title, fullAbout = about, ink = ink, soft = soft,
        modifier = Modifier.padding(top = 18.mpx),
    ) {
        Box(
            Modifier
                .focusRequester(posterFocus)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
                .onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && onKey(e.key) }
                .focusable()
                .then(if (focused) Modifier.border(ART_RING.mpx, Color.White, ring) else Modifier)
                .padding(ART_RING.mpx),
        ) { tv.own.owntv.ui.components.programmePoster(art.posterUrl, ART_POSTER_WIDTH.mpx) }
    }
}

/**
 * A poster with its title and what it is about, the text flowing round it as in a magazine: beside the poster
 * down to its foot, then on under it the full width, always to its end — never cut with "…". One layout for
 * every poster card, so they never look apart.
 */
@Composable
internal fun aroundPoster(
    posterW: Int,
    title: String?,
    fullAbout: String,
    ink: Color,
    soft: Color,
    modifier: Modifier = Modifier,
    poster: @Composable () -> Unit,
) {
    // Even edges on both sides, long words split with a hyphen at the line's end.
    val aboutStyle = stageText(ART_TEXT, MEDIUM).copy(
        textAlign = androidx.compose.ui.text.style.TextAlign.Justify,
        hyphens = androidx.compose.ui.text.style.Hyphens.Auto,
        lineBreak = androidx.compose.ui.text.style.LineBreak.Paragraph,
    )
    val titleStyle = stageText(ART_TITLE_TEXT, BOLD)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The story beside the poster; the cast and crew under it, one role to a line.
    val (story, credits) = remember(fullAbout) { splitCredits(fullAbout) }
    val about = story
    val cf = LocalCardFocus.current
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        // Too narrow for a poster and text side by side (the categories open beside): text only, plainly set.
        if (maxWidth < AROUND_MIN_WIDTH.mpx) {
            Column(verticalArrangement = Arrangement.spacedBy(ART_TITLE_GAP.mpx)) {
                title?.let {
                    PartText(
                        it, style = titleStyle, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (story.isNotEmpty()) PartText(
                    story, style = stageText(ART_TEXT, MEDIUM), color = soft,
                    modifier = Modifier.cardStop(cf, first = true),
                )
            }
            return@BoxWithConstraints
        }
        val besideW = with(density) { (maxWidth - posterW.mpx - ART_GAP.mpx).roundToPx().coerceAtLeast(1) }
        val posterH = with(density) { (posterW * ART_POSTER_RATIO).mpx.roundToPx() }
        val gap = with(density) { ART_TITLE_GAP.mpx.roundToPx() }
        val split = remember(about, title, besideW, posterH) {
            if (about.isBlank()) return@remember 0
            val wide = androidx.compose.ui.unit.Constraints(maxWidth = besideW)
            val titleH = title?.let { measurer.measure(it, titleStyle, maxLines = 2, constraints = wide).size.height + gap } ?: 0
            val laid = measurer.measure(about, aboutStyle, constraints = wide)
            val fits = (0 until laid.lineCount).lastOrNull { laid.getLineBottom(it) <= posterH - titleH } ?: -1
            if (fits < 0) 0 else laid.getLineEnd(fits, visibleEnd = true)
        }
        val beside = about.substring(0, split).trimEnd()
        val below = about.substring(split).trimStart()
        Column(verticalArrangement = Arrangement.spacedBy(ART_TITLE_GAP.mpx)) {
            // The poster and the text beside it are one stop: the whole row lights up, OK opens the poster.
            Row(Modifier.cardStop(cf, first = true, onOk = cf?.onPoster), horizontalArrangement = Arrangement.spacedBy(ART_GAP.mpx)) {
                androidx.compose.foundation.layout.Box(Modifier.width(posterW.mpx)) { poster() }
                // Exactly the width the text was measured at: wider or narrower, a last word fell onto a line alone.
                Column(Modifier.width(with(density) { besideW.toDp() }), verticalArrangement = Arrangement.spacedBy(ART_TITLE_GAP.mpx)) {
                    title?.let {
                        PartText(
                            it, style = titleStyle, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (beside.isNotEmpty()) PartText(beside, style = aboutStyle, color = soft)
                }
            }
            if (below.isNotEmpty()) PartText(below, style = aboutStyle, color = soft, modifier = Modifier.cardStop(cf))
            val (ratings, roles) = remember(credits) { credits.partition { it.first in RatingSources } }
            if (ratings.isNotEmpty()) {
                // One line, as on the TVs: "Оценки: Кинопоиск 5,7  IMDb 6,1", each score in its colour.
                PartText(
                    androidx.compose.ui.text.buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = ink, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
                        append(androidx.compose.ui.res.stringResource(R.string.content_ratings_label))
                        pop()
                        ratings.forEach { (source, value) ->
                            append("  ")
                            append(source)
                            append(" ")
                            pushStyle(
                                androidx.compose.ui.text.SpanStyle(
                                    color = ratingColor(value.replace(',', '.').toFloatOrNull() ?: 0f),
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                ),
                            )
                            append(value)
                            pop()
                        }
                    },
                    style = aboutStyle, color = soft, modifier = Modifier.cardStop(cf),
                )
            }
            roles.forEach { (role, names) ->
                val score: Float? = null
                PartText(
                    androidx.compose.ui.text.buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = ink, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
                        append(role)
                        pop()
                        append(": ")
                        if (score != null) {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = ratingColor(score), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
                            append(names)
                            pop()
                        } else {
                            append(names)
                        }
                    },
                    style = aboutStyle, color = soft, modifier = Modifier.cardStop(cf),
                )
            }
        }
    }
}

/**
 * The remote reading a poster card (the channels screen's pane, the card under the player's picture): the poster and
 * each paragraph or credit line take the cursor in turn; OK on the poster opens it, ◀ goes back. Null: a card that
 * only shows.
 */
internal class CardFocus(val first: FocusRequester, val onPoster: () -> Unit, val onBack: () -> Unit)

internal val LocalCardFocus = androidx.compose.runtime.staticCompositionLocalOf<CardFocus?> { null }

/** One stop of the cursor in a poster card: a soft plate when it is there; ◀ leaves the card, ▶ goes nowhere. */
@Composable
internal fun Modifier.cardStop(cf: CardFocus?, first: Boolean = false, onOk: (() -> Unit)? = null): Modifier {
    if (cf == null) return this
    var on by remember { mutableStateOf(false) }
    return this
        .then(if (first) Modifier.focusRequester(cf.first) else Modifier)
        .onFocusChanged { on = it.isFocused }
        .onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.sideKey) {
                Key.DirectionLeft -> { cf.onBack(); true }
                Key.DirectionRight -> true
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onOk?.invoke(); onOk != null }
                else -> false
            }
        }
        .focusable()
        .background(if (on) Color.White.copy(alpha = CARD_STOP_TINT) else Color.Transparent, RoundedCornerShape(8.mpx))
}

private const val CARD_STOP_TINT = 0.12f

/** A score in a guide's text: "Кинопоиск: [7.1/10]", "IMDb 6.5/10", with or without brackets. */
private val MultiSpace = Regex("\\s{2,}")
private val RatingMark = Regex("(Кинопоиск|КиноПоиск|IMDb|IMDB)\\s*:?\\s*\\[?\\s*(\\d{1,2}(?:[.,]\\d)?)(?![\\d.,]*\\d)\\s*(?:/\\s*10)?\\s*\\]?\\.?")
private val RatingSources = setOf("Кинопоиск", "IMDb")

/** Green from 7, yellow from 5, red below: as the film sites colour their scores. */
private fun ratingColor(score: Float): Color = when {
    score >= RATING_GOOD -> Color(0xFF3BB33B)
    score >= RATING_FAIR -> Color(0xFFE0A100)
    else -> Color(0xFFE0453A)
}
private const val RATING_GOOD = 7f
private const val RATING_FAIR = 5f

/** Where a guide's text turns to its credits: these roles start one, each on a line of its own. */
private val CreditRole = Regex(
    "(В ролях|Реж\\.|Режисс[её]ры?|Продюсеры?|Авторы сценария|Сценари[йс]ты?|Сценарий|Композиторы?|Операторы?|Художники?|Монтаж)\\s*:",
)

/** The story and its credits ("В ролях: …", "Режиссёр: …"), taken apart; a text without credits is all story. */
internal fun splitCredits(raw: String): Pair<String, List<Pair<String, String>>> {
    // "Кинопоиск: [7.1/10]", "IMDb: 6.5/10": the score alone, as "7,1", on a line of its own.
    val ratings = RatingMark.findAll(raw).map { m ->
        val source = if (m.groupValues[1].startsWith("I", ignoreCase = true)) "IMDb" else "Кинопоиск"
        source to m.groupValues[2].replace('.', ',')
    }.toList()
    val text = raw.replace(RatingMark, " ").replace(MultiSpace, " ").replace(" .", ".").trim()
    val (story, credits) = splitRoles(text)
    return story to (credits + ratings)
}

private fun splitRoles(text: String): Pair<String, List<Pair<String, String>>> {
    val hits = CreditRole.findAll(text).toList()
    if (hits.isEmpty()) return text to emptyList()
    val story = text.substring(0, hits.first().range.first).trim().trimEnd('.', ',', ';').let { if (it.isNotEmpty()) "$it." else it }
    val credits = hits.mapIndexed { i, m ->
        val end = hits.getOrNull(i + 1)?.range?.first ?: text.length
        m.groupValues[1] to text.substring(m.range.last + 1, end).trim().trimEnd('.', ',', ';')
    }.filter { it.second.isNotEmpty() }
    return story to credits
}

private const val ART_POSTER_WIDTH = 96
private const val ART_POSTER_RATIO = 1.5f
private const val ART_RING = 3
private const val ART_RING_RADIUS = 13
private const val ART_TITLE_TEXT = 22
private const val ART_TEXT = 20
private const val ART_GAP = 16
private const val AROUND_MIN_WIDTH = 420
private const val ART_TITLE_GAP = 6
private const val BOLD = 700
private const val MEDIUM = 500

/** One line of the guide under the picture; [archive] is set on an aired programme that can be watched again. */
private data class ScheduleLine(
    val startMs: Long,
    val stopMs: Long,
    val title: String,
    val archive: tv.own.owntv.core.database.entity.EpgProgrammeEntity?,
    /** What the programme is about, from the guide; shown under the line while it has focus. */
    val description: String? = null,
)

/** The archive's last aired programmes, then what is on and what comes, in time order. */
private fun scheduleLines(
    entries: List<XtEpgEntry>,
    archive: List<tv.own.owntv.core.database.entity.EpgProgrammeEntity>,
    now: Long,
): List<ScheduleLine> {
    val aired = archive.filter { it.stopMs <= now }.sortedBy { it.startMs }.takeLast(AIRED_LINES)
        .map { ScheduleLine(it.startMs, it.stopMs, it.title, it, it.description) }
    val rest = entries.filter { aired.isEmpty() || it.stopMs > now }
        .map { ScheduleLine(it.startMs, it.stopMs, it.title, null, it.description) }
    return (aired + rest).distinctBy { it.startMs }.sortedBy { it.startMs }
}

/** Under the picture while the guide is open: the channel, its programme's poster and story, and what is on now. */
@Composable
private fun guideCompanion(
    head: ChannelEntity,
    art: tv.own.owntv.core.metadata.ProgrammeArt?,
    onAir: XtEpgEntry?,
    now: Long,
    formatTime: (Long) -> String,
) {
    val c = tvBoxPanelColors()
    Column(verticalArrangement = Arrangement.spacedBy(18.mpx)) {
        panelHeader(head, c.text, c.soft)
        if (onAir != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.content_live_time_range_plain, formatTime(onAir.startMs), formatTime(onAir.stopMs)),
                    style = stageText(SCHEDULE_TEXT, SEMI), color = tv.own.owntv.ui.theme.liveAccent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    onAir.title, style = stageText(SCHEDULE_TEXT, BOLD), color = c.text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                val done = ((now - onAir.startMs).toFloat() / (onAir.stopMs - onAir.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                Bar(done, COMPANION_BAR.mpx, base = c.text)
                Text(durationLeft(onAir.stopMs - now), style = stageText(LEFT_TEXT, SEMI), color = c.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val about = listOfNotNull(art?.year?.toString(), art?.overview ?: onAir?.description)
            .joinToString(stringResource(R.string.content_epg_bits_separator))
        if (art?.posterUrl != null) {
            aroundPoster(posterW = COMPANION_POSTER, title = art.title, fullAbout = about, ink = c.text, soft = c.soft) {
                tv.own.owntv.ui.components.programmePoster(art.posterUrl, COMPANION_POSTER.mpx)
            }
        } else if (about.isNotBlank()) {
            Text(about, style = stageText(COMPANION_TEXT, MEDIUM), color = c.soft)
        }
    }
}

/**
 * Under the picture in the three-column panel: the programme the remote rests on in the guide (what is on otherwise),
 * on a card — its title, its time with how much is left, and what it is about.
 */
@Composable
private fun programmeCard(p: XtEpgEntry?, now: Long, formatTime: (Long) -> String) {
    val c = tvBoxPanelColors()
    // No guide for the channel: the card says so, as the channels screen does, rather than standing empty.
    if (p == null) {
        // The same quiet note and skeleton lines as the channels screen, never a block in a block.
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(horizontal = 6.mpx, vertical = 8.mpx)) { tv.own.owntv.features.live.NoGuideCard() }
        return
    }
    val art = tv.own.owntv.ui.components.rememberProgrammeArt(p.title)
    val about = p.description?.takeIf { it.isNotBlank() } ?: art?.overview
    Column(
        Modifier.fillMaxWidth()
            .background(Color.White.copy(alpha = CARD_TINT), RoundedCornerShape(CARD_RADIUS.mpx))
            .padding(horizontal = 26.mpx, vertical = 22.mpx),
        verticalArrangement = Arrangement.spacedBy(12.mpx),
    ) {
        Text(p.title, style = stageText(CARD_TITLE, BOLD), color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.content_live_time_range_plain, formatTime(p.startMs), formatTime(p.stopMs)),
                style = stageText(SCHEDULE_TEXT, SEMI), color = c.soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (now in p.startMs until p.stopMs) {
                val done = ((now - p.startMs).toFloat() / (p.stopMs - p.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                Bar(done, COMPANION_BAR.mpx, base = c.text)
                Text(durationLeft(p.stopMs - now), style = stageText(LEFT_TEXT, SEMI), color = c.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // The poster and the text round it, as every poster card: never cut with "…".
        if (art?.posterUrl != null) {
            aroundPoster(posterW = CARD_POSTER, title = null, fullAbout = about.orEmpty(), ink = c.text, soft = c.soft) {
                tv.own.owntv.ui.components.programmePoster(art.posterUrl, CARD_POSTER.mpx)
            }
        } else {
            about?.let { Text(it, style = stageText(ART_TEXT, MEDIUM), color = c.soft) }
        }
    }
}

private const val CARD_TINT = 0.06f
private const val CARD_RADIUS = 18
private const val CARD_TITLE = 26
internal const val ROW_LOGO_W = 100
internal const val ROW_LOGO_H = 66
private const val CARD_POSTER = 130
private const val COMPANION_POSTER = 170
private const val COMPANION_TEXT = 19
private const val COMPANION_BAR = 140

/** The focused channel's logo, number and name, over its poster and guide. */
@Composable
private fun panelHeader(head: ChannelEntity, ink: Color, soft: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
        Logo(head, 68.mpx, 48.mpx)
        head.number?.let {
            Text(
                it.toString(), style = stageText(HEADER_TEXT, BOLD), color = soft,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            head.name, style = stageText(HEADER_TEXT, BOLD), color = ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One guide line: times, title, the archive mark on an aired one; on air, the bar and the time left. */
@Composable
private fun scheduleLine(
    line: ScheduleLine,
    now: Long,
    formatTime: (Long) -> String,
    onPick: (ScheduleLine) -> Unit,
    toList: () -> Unit,
    /** ▲ on the top line while earlier programmes wait in the archive: show the one before. */
    onUpAtTop: (() -> Unit)?,
    onFocused: () -> Unit,
    modifier: Modifier,
) {
    val c = tvBoxPanelColors()
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState().value
    val onAir = now in line.startMs until line.stopMs
    val past = line.stopMs <= now
    val ink = when {
        focused -> c.focusInk
        onAir -> tv.own.owntv.ui.theme.liveAccent
        past -> c.faint
        else -> c.text
    }
    val rested = tv.own.owntv.ui.components.rememberFocusRested(focused)
    val about = line.description?.trim()?.takeIf { rested && it.isNotEmpty() }
    // The text opens under the line after the list has scrolled to it: at the bottom it fell below the edge.
    val inView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    LaunchedEffect(about != null) {
        if (about == null) return@LaunchedEffect
        kotlinx.coroutines.delay(OPEN_MS)
        runCatching { inView.bringIntoView() }
    }
    Column(
        modifier.fillMaxWidth().bringIntoViewRequester(inView)
            .background(if (focused) c.focus else Color.Transparent, tv.own.owntv.ui.stage.FocusBarShape)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.sideKey) {
                    Key.DirectionLeft -> { toList(); true }
                    Key.DirectionRight -> true
                    Key.DirectionUp -> onUpAtTop?.let { it(); true } ?: false
                    else -> false
                }
            }
            .clickable(interactionSource = interaction, indication = null) { onPick(line) }
            .padding(horizontal = SCHEDULE_INSET.mpx)
            .then(if (tv.own.owntv.ui.theme.MotionPrefs.smooth) Modifier.animateContentSize() else Modifier),
    ) {
    Row(
        Modifier.fillMaxWidth().height(roomFor(SCHEDULE_LINE.mpx, SCHEDULE_TEXT.mpxSp)),
        horizontalArrangement = Arrangement.spacedBy(20.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.content_live_time_range_plain, formatTime(line.startMs), formatTime(line.stopMs)),
            style = stageText(SCHEDULE_TEXT, SEMI), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (line.archive != null) OwnTVIcon(OwnTVIcon.REWIND, ink, Modifier.size(textIcon(ARCHIVE_MARK.mpx)))
        Text(
            line.title, style = stageText(SCHEDULE_TEXT, if (onAir) BOLD else MEDIUM), color = ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (onAir) {
            val done = ((now - line.startMs).toFloat() / (line.stopMs - line.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
            Bar(done, ON_AIR_BAR.mpx, thick = true, base = ink)
            Text(
                stringResource(R.string.home_time_left, durationLeft(line.stopMs - now)),
                style = stageText(LEFT_TEXT, SEMI), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    // The focused programme tells what it is about, as a guide does: a few lines, the rest cut off.
    if (about != null) {
        Text(
            about, style = stageText(ABOUT_TEXT, MEDIUM), color = c.focusInk.copy(alpha = ABOUT_ALPHA),
            maxLines = ABOUT_LINES, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = ABOUT_BOTTOM.mpx),
        )
    }
    }
}

/** The focused line has opened by then (its size runs for about this long). */
private const val OPEN_MS = 350L
private const val ABOUT_TEXT = 18
private const val ABOUT_ALPHA = 0.78f
private const val ABOUT_LINES = 4
private const val ABOUT_BOTTOM = 14

private const val AIRED_LINES = 3000
private const val SCROLL_FADE = 28

/** Where the guide's rows start in the list under the picture: after the name and gap, and the poster when shown. */
private const val ROWS_AFTER_HEAD = 2
private const val ROWS_AFTER_ART = 3
private const val HEADER_TEXT = 24
private const val SCHEDULE_LINE = 50
private const val SCHEDULE_INSET = 12
private const val SCHEDULE_TEXT = 21
private const val LEFT_TEXT = 19
private const val SEMI = 600
private const val ARCHIVE_MARK = 18
private const val ON_AIR_BAR = 200

/** One channel: logo, number and name, what is on with a short bar; white when focused, a blue mark when playing. */
@Composable
private fun ChannelLine(
    channel: ChannelEntity,
    now: XtEpgEntry?,
    playing: Boolean,
    trailing: String?,
    nowMs: Long,
    countdown: Int,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    logosOnly: Boolean = false,
    lit: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState().value
    val c = tvBoxPanelColors()
    val ink = if (focused) c.focusInk else c.text
    val soft = if (focused) c.focusInk.copy(alpha = 0.62f) else c.faint
    val rowHeight = LocalChosenRowHeight.current
    val tagDays = channel.catchupDays.takeIf { channel.catchup }
    val corner = rowMark(rowHeight, playing = true, days = tagDays)
    val fit = channelRowScale(rowHeight)
    val programmeFirst = tv.own.owntv.ui.theme.ChannelViewPrefs.programmeFirst
    val type = channelRowType(programmeFirst, withProgramme = fit.programme && now != null)
    val nameStyle = stageText((type.name * fit.text).toInt(), type.nameWeight)
    val programmeStyle = stageText((type.programme * fit.text).toInt(), type.programmeWeight)
    // On the light bar the line, the countdown and the mark of a missing logo take the light theme's ink.
    val palette = tv.own.owntv.ui.theme.LocalStagePalette.current
    val live = tv.own.owntv.ui.theme.liveAccent
    val liveHere = if (focused) playingInk(c.focus) else live
    androidx.compose.runtime.CompositionLocalProvider(
        tv.own.owntv.ui.theme.LocalStagePalette provides
            if (focused) tv.own.owntv.ui.theme.StagePalette.Light else palette,
        tv.own.owntv.ui.theme.LocalLiveAccent provides liveHere,
    ) {
    // The archive as on the channels screen: the blue tag in the row's top-right corner, the name stopping short of it.
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth()) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(rowHeight ?: tv.own.owntv.ui.stage.fittedRow(channelRowHeight()))
            .background(if (focused) c.focus else Color.Transparent, tv.own.owntv.ui.stage.FocusBarShape)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = CHANNEL_LINE_INSET.mpx),
        horizontalArrangement = Arrangement.spacedBy(16.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (logosOnly) {
            val mark = lit && !focused
            androidx.compose.foundation.layout.Box(
                Modifier.weight(1f).fillMaxHeight()
                    .background(if (mark) tv.own.owntv.features.live.litFill() else Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(10.mpx))
                    .then(if (mark) Modifier.border(2.mpx, tv.own.owntv.ui.theme.liveAccent, androidx.compose.foundation.shape.RoundedCornerShape(10.mpx)) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                val progress = now?.let { ((nowMs - it.startMs).toFloat() / (it.stopMs - it.startMs).coerceAtLeast(1)).coerceIn(0f, 1f) }
                LogoCell(channel.number, progress) {
                    Logo(channel, tv.own.owntv.features.live.LOGO_ONLY_W.mpx, tv.own.owntv.features.live.LOGO_ONLY_H.mpx)
                }
            }
            return@Row
        }
        // Larger logos, the same on the channels screen: the row has the room (#976).
        val logoScale = TvBoxPanels.logoScale * fit.content
        Logo(channel, ROW_LOGO_W.mpx * logoScale, ROW_LOGO_H.mpx * logoScale)
        // The pause mark of the channel on air has its own room at the row's end: the programme and its line stop
        // short of it, so it never lies over a word or the progress line.
        val markRoom = if (playing && countdown <= 0) PLAYING_MARK_ROOM.mpx else 0.mpx
        Column(Modifier.weight(1f).padding(end = markRoom), verticalArrangement = Arrangement.spacedBy((LINE_GAP * fit.text).mpx)) {
            val nameEnd = CHANNEL_LINE_INSET + if (playing && countdown <= 0) PLAYING_MARK_ROOM - corner.nameRoom else 0
            val tagRoom =
                if (channel.catchup) tv.own.owntv.features.live.archiveTagRoom(channel.catchupDays, nameEnd) else 0.mpx
            Row(
                Modifier.padding(end = tagRoom),
                horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically,
            ) {
                channel.number?.let {
                    Text(
                        it.toString(), style = nameStyle, color = soft,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                // The channel being watched: its name in brand blue, nothing else.
                Text(
                    channel.name, style = nameStyle, color = if (playing) playingInk(if (focused) c.focus else c.fill) else ink,
                    maxLines = 1, overflow = marqueeOverflow(focused),
                    modifier = Modifier.weight(1f, fill = false).focusMarquee(focused),
                )
                LocalRowPlaylists.current[channel.sourceId]?.let {
                    tv.own.owntv.features.live.rowPlaylistName(it, fit.text, soft)
                }
            }
            if (!fit.programme) {
                // A short row has room for the name alone.
            } else if (now != null) {
                Text(
                    now.title, style = programmeStyle, color = soft,
                    maxLines = 1, overflow = marqueeOverflow(focused), modifier = Modifier.focusMarquee(focused),
                )
                // The same thin line as the channels list: blue, the whole width, running out as the programme does.
                tv.own.owntv.ui.stage.StageProgress(((nowMs - now.startMs).toFloat() / (now.stopMs - now.startMs).coerceAtLeast(1)).coerceIn(0f, 1f), Modifier.fillMaxWidth(), flat = true)
            } else {
                GuideStatusText(
                    stringResource(R.string.content_no_guide_short), programmeStyle, soft,
                )
            }
        }
        if (countdown > 0) tv.own.owntv.ui.components.CountdownRing(countdown, tv.own.owntv.ui.components.DwellTiming.CategoryTotalMs, diameter = 32.mpx)
        else if (trailing != null && !playing) Text(trailing, style = stageText(15, 500), color = soft, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
    if (channel.catchup) {
        tv.own.owntv.features.live.ArchiveCornerTag(
            channel.catchupDays, Modifier.align(Alignment.TopEnd), small = logosOnly,
        )
    }
    // The channel on air: its pause mark at the row's end, centred, in the room the text leaves it, and in the
    // focus ink on the lit row, where the blue would sink into the highlight.
    if (playing && countdown <= 0 && !logosOnly) {
        tv.own.owntv.ui.components.PlayingMark(
            Modifier.align(Alignment.TopEnd).rowMarkPlace(corner, CHANNEL_LINE_INSET, tagDays),
            tint = if (focused) c.focusInk else tv.own.owntv.ui.theme.liveAccent,
        )
    }
    }
    }
}

/** The live colour as it reads on [ground]: the lit row's bar or the panel itself. */
@Composable
private fun playingInk(ground: Color): Color {
    val live = tv.own.owntv.ui.theme.liveAccent
    return remember(live, ground) { live.legibleOn(ground) }
}

/** Minutes left, as the rest of the app says it. */
@Composable
private fun durationLeft(ms: Long): String =
    stringResource(R.string.player_duration_minutes, (ms / 60_000L).toInt().coerceAtLeast(0))

@Composable
private fun Logo(channel: ChannelEntity, w: Dp, h: Dp) {
    ChannelLogoTile(
        logoUrl = channel.displayLogoUrl,
        modifier = Modifier.size(w, h),
        fill = Color.Transparent,
    ) { OwnTVIcon(OwnTVIcon.LIVE_TV, tvBoxPanelColors().faint, Modifier.size(minOf(w, h) * PLACEHOLDER_ICON_SHARE)) }
}

/** How much of the tile the TV mark fills when a channel has no logo: big enough to read as a channel. */
private const val PLACEHOLDER_ICON_SHARE = 0.8f

@Composable
private fun Bar(progress: Float, width: Dp, base: Color, thick: Boolean = false) {
    Box(
        Modifier.width(width).height(if (thick) 6.mpx else 4.mpx).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(base.copy(alpha = 0.22f), cornerRadius = r)
            drawRoundRect(base, size = Size(size.width * progress, size.height), cornerRadius = r)
        },
    )
}

private val ListWidth: Dp get() = if (TvBoxPanels.threeColumns) COLUMNS_LIST.mpx else screenListWidth().mpx

/**
 * The channels screen's list width in design pixels: the panel matches it, the widths the viewer set
 * for that screen included (its row between the 28 px margins, less the gap to the preview, split by share).
 */
internal fun screenListWidth(): Int =
    TvBoxPanels.listShare?.let { SCREEN_SPLIT_ROW * it / PanelWidthLimits.TOTAL } ?: SCREEN_LIST_WIDTH

/** The channels screen's list width and preview start, in design pixels: the panel matches them. */
private const val SCREEN_LIST_WIDTH = 918
private const val SCREEN_PREVIEW_LEFT = 980
private const val LIST_TO_PICTURE = SCREEN_PREVIEW_LEFT - SCREEN_LIST_WIDTH

/** The panel in three columns, in design pixels: its list, where the picture starts, and the programme's room. */
private const val COLUMNS_LIST = 500
private const val COLUMNS_LEFT = 540
private const val COLUMNS_SHIFT = 644
internal const val CATEGORIES_WIDTH = 440
private const val SCREEN_SPLIT_ROW = 1920 - 28 * 2 - 34

/** The player panels' colours: dark glass in the dark theme, light glass in the light one. */
internal data class TvBoxPanelColors(val fill: Color, val text: Color, val soft: Color, val faint: Color, val focus: Color, val focusInk: Color, val line: Color)

@Composable
internal fun tvBoxPanelColors(): TvBoxPanelColors =
    if (tv.own.owntv.ui.theme.LocalStagePalette.current.isLight) {
        TvBoxPanelColors(Color(0xF2EEF1F4), Color(0xFF16181D), Color(0xCC16181D), Color(0x8C16181D), Color(0xFFDDE0E4), Color(0xFF16181D), Color(0x1A000000))
    } else {
        // Dark: the side menu's grey (TvBoxMenuFill), the focus the same light bar as in the channels list.
        TvBoxPanelColors(
            fill = tv.own.owntv.ui.theme.DarkGround.fill(Color(0xF2232629)),
            text = Color.White, soft = Color.White.copy(alpha = 0.8f), faint = Color.White.copy(alpha = 0.55f),
            focus = tv.own.owntv.ui.stage.SheetFocusFill, focusInk = tv.own.owntv.ui.theme.StagePalette.Light.text,
            line = Color(0x1FFFFFFF),
        )
    }

private const val SCHEDULE_SETTLE_MS = 250L
private const val SIDE_GAP = 24
private const val SIDE_REFOCUS_MS = 40L
private const val HEADER_SETTLE_MS = 120L
private const val NOW_TICK_MS = 30_000L

/** Where a channel row's content starts: on the panel title's line, the row itself reaching the edges. */
private const val PANEL_LOGOS = 170
private const val CHANNEL_LINE_INSET = 28

/** Between the name, the programme and its line. */
private const val LINE_GAP = 5
private const val CHANNEL_ROW_GAP = 4

private const val WRAP_ROWS_ABOVE = 3
private const val WRAP_SETTLE_MS = 32L

private const val PLAYING_MARK_ROOM = 46
