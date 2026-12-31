@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.kino

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.kino.KinoGoing
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.shell.TvBoxNav
import tv.own.owntv.features.shell.components.VOD_TOOL_H
import tv.own.owntv.features.shell.components.VOD_TOOL_TEXT
import tv.own.owntv.features.shell.components.VodEmptyState
import tv.own.owntv.features.title.Pointer
import tv.own.owntv.features.title.pointed
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.ListGrid
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StageSearchField
import tv.own.owntv.ui.stage.StageTool
import tv.own.owntv.ui.stage.shownByList
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StagePalette
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText

/**
 * The film hall on the TV: rows of films, studios and collections, or with a filter or a search one grid. The same
 * page as the LG and Samsung app's. [onPlay] takes a film the app's own player plays, [onShow] a show of a playlist,
 * [onChannel] a cinema channel.
 */
@Composable
internal fun KinoScreen(
    movies: MovieViewModel,
    onPlay: (MovieEntity, Long) -> Unit,
    onShow: (SeriesEntity) -> Unit,
    onChannel: (Long) -> Unit,
    onSetUp: () -> Unit,
    onChildFocused: () -> Unit,
    isUnderPlayer: Boolean,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: KinoViewModel = koinViewModel()
    val view by vm.view.collectAsStateWithLifecycle()
    val place = vm.place
    val scope = rememberCoroutineScope()
    KinoWatch(vm, !isUnderPlayer)
    DisposableEffect(vm) {
        vm.hold(true)
        onDispose { vm.hold(false) }
    }
    val isReady = view.show != KinoShow.Loading
    DisposableEffect(isReady) {
        onEntryHook { isReady && scope.launch { place.land() }.let { true } }
        onDispose { onEntryHook(null) }
    }
    LaunchedEffect(restoreFocus, isReady) {
        if (!restoreFocus || !isReady) return@LaunchedEffect
        place.land()
        onRestored()
    }
    // Into a studio or out of it: once the other films are on screen.
    val sent = remember { place.sent }
    LaunchedEffect(place.sent) {
        if (place.sent == sent) return@LaunchedEffect
        vm.view.first { it.pick == vm.pick.value }
        repeat(2) { withFrameNanos { } }
        place.land()
    }
    val leave = {
        vm.choose(KinoPick.None)
        place.left()
    }
    BackHandler(enabled = view.pick.isInside && !isUnderPlayer, onBack = leave)
    var asked by remember { mutableStateOf<KinoAsk?>(null) }
    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val across = maxWidth
        val edges = remember(across) { (across * (KINO_EDGE / DESIGN)).let { KinoEdges(it, it) } }
        Text(
            view.inside ?: stringResource(R.string.kino_title), style = stageText(TITLE, HEAVY, (-1).mpxSp),
            color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = edges.start, top = if (TvBoxNav) TITLE_TOP_TV_BOX.mpx else TITLE_TOP.mpx)
                .width(across * (TITLE_WIDE / DESIGN)),
        )
        Column(Modifier.padding(top = TOOLS_TOP.mpx).fillMaxSize()) {
            KinoTools(vm, view, edges, onAsk = { asked = it }) {
                if (view.pick.isInside) leave() else vm.choose(KinoPick.None)
            }
            CompositionLocalProvider(LocalKinoLook provides rememberKinoLook(vm)) {
                KinoBody(vm, view, edges, onSetUp, onGoing = { vm.goOn(it, onPlay, onShow) }) { vm.open(it, onShow, onChannel) }
            }
        }
    }
    asked?.let { ask ->
        KinoMenu(vm, ask, view, onSetUp = { asked = null; onSetUp() }) { asked = null }
    }
    if (!isUnderPlayer) {
        KinoPages(vm, movies, onPlay, onShow)
        KinoReelScreen(vm)
    }
}

/** The search takes the room that is left, the filters stand at the right edge and go sideways when they do not fit. */
@Composable
private fun KinoTools(vm: KinoViewModel, view: KinoView, edges: KinoEdges, onAsk: (KinoAsk) -> Unit, onReset: () -> Unit) {
    val query by vm.query.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val from = remember { FocusRequester() }
    BoxWithConstraints(Modifier.padding(start = edges.start, end = edges.end).fillMaxWidth()) {
        val jumps = if (view.isLong) JUMPS_WIDE + TOOLS_GAP else 0
        val most = maxWidth - (SEARCH_LEAST + TOOLS_GAP + jumps).mpx
        Row(horizontalArrangement = Arrangement.spacedBy(TOOLS_GAP.mpx), verticalAlignment = Alignment.CenterVertically) {
            StageSearchField(
                query = query, onQueryChange = vm::search, placeholder = stringResource(R.string.kino_search_hint),
                modifier = Modifier.weight(1f).focusRequester(vm.place.search),
                height = VOD_TOOL_H.mpx, textSize = VOD_TOOL_TEXT,
            )
            if (view.isLong) KinoJumps(vm)
            Row(
                Modifier.widthIn(max = most).horizontalScroll(rememberScrollState()).focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(CHIPS_GAP.mpx),
            ) {
                kinoChips(view, lists).forEachIndexed { i, chip ->
                    key(chip.ask) {
                        ChipTool(chip.text, chip.isOn, if (i == 0) Modifier.focusRequester(from) else Modifier) { onAsk(chip.ask) }
                    }
                }
                if (view.pick.isPicked) {
                    val isClips = view.pick.tube != null
                    val word = stringResource(if (isClips) R.string.content_close else R.string.kino_reset)
                    StageTool(
                        null, {
                            onReset()
                            // The button goes away from under the cursor.
                            if (!view.pick.isInside) scope.launch {
                                withFrameNanos { }
                                runCatching { from.requestFocus() }
                            }
                        },
                        value = word.takeIf { isClips }, icon = OwnTVIcon.CLOSE, boxed = true, height = VOD_TOOL_H.mpx, textSize = VOD_TOOL_TEXT,
                        modifier = Modifier.semantics { contentDescription = word },
                    )
                }
            }
        }
    }
}

/** A filter; one that holds films back is drawn in the text's own colour. */
@Composable
private fun ChipTool(text: String, isOn: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalStagePalette.current
    var isHeld by remember { mutableStateOf(false) }
    val isDark = isOn && !isHeld
    CompositionLocalProvider(
        LocalStagePalette provides if (isDark) { if (palette.isLight) StagePalette.Dark else StagePalette.Light } else palette,
    ) {
        StageTool(
            text = null, value = short(text), onClick = onClick, trailingIcon = OwnTVIcon.CHEVRON_DOWN, boxed = !isOn,
            height = VOD_TOOL_H.mpx, textSize = VOD_TOOL_TEXT,
            modifier = modifier.onFocusChanged { isHeld = it.hasFocus }
                .then(if (isDark) Modifier.background(palette.text, RoundedCornerShape(CHIP_ROUND.mpx)) else Modifier),
        )
    }
}

/** A provider's category may be a whole sentence. */
private fun short(text: String): String = if (text.length > CHIP_LONG) text.take(CHIP_LONG - 1).trimEnd() + Typography.ellipsis else text

@Composable
private fun KinoBody(
    vm: KinoViewModel,
    view: KinoView,
    edges: KinoEdges,
    onSetUp: () -> Unit,
    onGoing: (KinoGoing) -> Unit,
    onFilm: (KinoItem) -> Unit,
) {
    KeepCursor(vm, view)
    ClipsAhead(vm, view, vm.place.grid)
    val touch = Modifier.onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown) vm.place.isTouched = true
        false
    }
    Box(touch.onFocusChanged { vm.place.isHeld = it.hasFocus }) {
        when (val show = view.show) {
            KinoShow.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { OwnTVSpinner() }
            KinoShow.Offline -> KinoNote(vm.place, R.string.kino_no_link, R.string.common_retry, vm::load)
            KinoShow.Empty -> KinoNote(vm.place, R.string.kino_empty, R.string.kino_set_up, onSetUp)
            is KinoShow.Ready -> when {
                view.grid == null -> KinoHallRows(vm, view.rows, edges, onGoing, onFilm)
                view.grid.isNotEmpty() -> KinoGrid(vm.place, view, view.grid, edges, vm::askAgain, onFilm)
                view.clips == null -> KinoNote(vm.place, R.string.kino_none)
                view.clips.isWaiting -> Box(Modifier.fillMaxSize(), Alignment.Center) { OwnTVSpinner() }
                view.clips.hasFailed -> KinoNote(vm.place, R.string.kino_offline_clips, R.string.common_retry, vm::askAgain)
                else -> KinoNote(vm.place, R.string.kino_none_clips)
            }
        }
    }
}

@Composable
private fun KinoNote(place: KinoPlace, @StringRes text: Int, @StringRes button: Int? = null, onPress: () -> Unit = {}) =
    Box(Modifier.fillMaxSize().padding(bottom = (TOOLS_TOP + VOD_TOOL_H).mpx), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            VodEmptyState(OwnTVIcon.KINO, stringResource(text), null)
            if (button != null) {
                StageButton(stringResource(button), onPress, Modifier.padding(top = 28.mpx).focusRequester(place.first))
            }
        }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KinoHallRows(
    vm: KinoViewModel,
    rows: List<KinoRow>,
    edges: KinoEdges,
    onGoing: (KinoGoing) -> Unit,
    onFilm: (KinoItem) -> Unit,
) {
    val going by vm.going.collectAsStateWithLifecycle()
    val place = vm.place
    val keys = remember(vm, onFilm, onGoing) {
        KinoKeys(
            place,
            onFilm = onFilm,
            onTile = { tile, key ->
                vm.choose(if (tile.isStudio) KinoPick(studio = tile.id) else KinoPick(set = tile.id))
                place.entered(key)
            },
            onGoing = onGoing,
            onTube = { tube, key ->
                vm.choose(KinoPick(tube = tube.id))
                place.entered(key)
            },
        )
    }
    val head = if (going.isNotEmpty()) GOING else rows.firstOrNull()?.key
    val headCard = if (going.isNotEmpty()) going.first().item.key else rows.firstOrNull()?.firstCard()
    LaunchedEffect(head, headCard) { place.headed(head, headCard) }
    val pointer = remember { Pointer() }
    val density = LocalDensity.current
    val over = with(density) { (RowHead + LIST_TOP.mpx).toPx() }
    val list = place.hall.shown()
    val foot by rememberFoot(list, place)
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(over, pointer) { RowOnTop(over, pointer) }) {
        ListColumn(
            Modifier.fillMaxSize().shownByList().pointed(pointer), list,
            contentPadding = PaddingValues(top = LIST_TOP.mpx, bottom = with(density) { foot.toDp() }),
            verticalArrangement = Arrangement.spacedBy(ROWS_GAP.mpx), large = true,
        ) { kinoRows(going, rows, keys, edges) }
    }
}

/** See [footUnder]; till the last row is in sight nobody sees the foot. */
@Composable
private fun rememberFoot(list: LazyListState, place: KinoPlace): State<Float> {
    val density = LocalDensity.current
    val lead = with(density) { LIST_TOP.mpx.toPx() }
    val least = with(density) { LIST_FOOT.mpx.toPx() }
    val foot = remember(list, lead, least) {
        derivedStateOf {
            val info = list.layoutInfo
            val rows = info.visibleItemsInfo
            if (info.totalItemsCount == 0) {
                place.foot ?: least
            } else if (rows.lastOrNull()?.index != info.totalItemsCount - 1) {
                least
            } else {
                footUnder(rows.map { it.size.toFloat() }, info.mainAxisItemSpacing.toFloat(), lead, info.viewportSize.height.toFloat(), least)
            }
        }
    }
    DisposableEffect(foot) { onDispose { place.foot = foot.value } }
    return foot
}

/** The films of a filter or a search, going by whole rows as those of a playlist do. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun KinoGrid(
    place: KinoPlace,
    view: KinoView,
    films: List<KinoItem>,
    edges: KinoEdges,
    onAgain: () -> Unit,
    onFilm: (KinoItem) -> Unit,
) = BoxWithConstraints {
    LaunchedEffect(view.pick, view.query) { place.shows(view.pick to view.query) }
    val scope = rememberCoroutineScope()
    val gap = GAP.mpx
    val room = maxWidth - edges.start - edges.end
    val look = if (view.isWide) KinoLook.WIDE else KinoLook.POSTER
    val columns = ((room + gap) / ((if (view.isWide) CLIP_LEAST else WIDTH).mpx + gap)).toInt().coerceAtLeast(2)
    val width: Dp = (room - gap * (columns - 1)) / columns
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
        ListGrid(
            GridCells.Fixed(columns), Modifier.fillMaxSize().shownByList(), place.films.shown(),
            contentPadding = PaddingValues(edges.start, LIST_TOP.mpx, edges.end, ListFoot),
            verticalArrangement = Arrangement.spacedBy(30.mpx), horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            itemsIndexed(films, key = { _, film -> film.key }, contentType = { _, _ -> look }) { i, film ->
                KinoCard(film, look, Modifier.known("$GRID|${film.key}", place, i == 0), width) { onFilm(film) }
            }
            if (view.clips?.hasFailed == true) {
                item(key = AGAIN, span = { GridItemSpan(maxLineSpan) }) {
                    Box(contentAlignment = Alignment.Center) {
                        StageButton(stringResource(R.string.common_retry), {
                            // The button goes away from under the cursor: that stays on the last clip.
                            scope.launch {
                                place.at = "$GRID|${films.last().key}"
                                place.land()
                                onAgain()
                            }
                        })
                    }
                }
            }
        }
    }
}

internal const val GRID = "grid"

/** The posters take the whole width: only this much is free on either side, the rows go on over it. */
internal const val KINO_EDGE = 36

/** The design is 1920 wide; the line of tools is that of Films. */
private const val DESIGN = 1920f
private const val TITLE_WIDE = 900f
private const val TITLE = 46
private const val HEAVY = 800
private const val TITLE_TOP = 52
private const val TITLE_TOP_TV_BOX = 28
private const val TOOLS_TOP = 122
private const val TOOLS_GAP = 24
private const val CHIPS_GAP = 10
private const val CHIP_LONG = 22
private const val SEARCH_LEAST = 200
private const val CHIP_ROUND = 4
private const val LIST_TOP = 24
private const val LIST_FOOT = 60
private const val ROWS_GAP = 40
private const val CLIP_LEAST = 360
