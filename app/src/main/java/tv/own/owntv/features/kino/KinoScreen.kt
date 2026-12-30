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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.shell.TvBoxNav
import tv.own.owntv.features.shell.components.VOD_TOOL_H
import tv.own.owntv.features.shell.components.VOD_TOOL_TEXT
import tv.own.owntv.features.shell.components.VodEmptyState
import tv.own.owntv.features.shell.overMiniPlayer
import tv.own.owntv.features.title.Pointer
import tv.own.owntv.features.title.pointed
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.ListGrid
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StageLazyMenu
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.stage.StageSearchField
import tv.own.owntv.ui.stage.StageTool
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
    androidx.compose.runtime.SideEffect { android.util.Log.w("KNLOG", "page ready=$isReady restore=$restoreFocus rows=${view.rows.map { it.key }}") }
    DisposableEffect(isReady) {
        onEntryHook { android.util.Log.w("KNLOG", "entry ready=$isReady"); isReady && scope.launch { place.land() }.let { true } }
        onDispose { onEntryHook(null) }
    }
    LaunchedEffect(restoreFocus, isReady) {
        if (!restoreFocus || !isReady) return@LaunchedEffect
        android.util.Log.w("KNLOG", "restore")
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
    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { android.util.Log.w("KNLOG", "page focus=${it.hasFocus}"); if (it.hasFocus) onChildFocused() }) {
        val across = maxWidth
        val edges = remember(across) { KinoEdges(across * (EDGE_L / DESIGN), across * (EDGE_R / DESIGN)) }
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
            KinoBody(vm, view, edges, onSetUp, onGoing = { vm.goOn(it, onPlay, onShow) }) { vm.open(it, onShow, onChannel) }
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
    BoxWithConstraints(Modifier.padding(start = edges.start - TOOLS_OUT.mpx, end = edges.end).fillMaxWidth()) {
        val most = maxWidth - (SEARCH_LEAST + TOOLS_GAP).mpx
        Row(horizontalArrangement = Arrangement.spacedBy(TOOLS_GAP.mpx), verticalAlignment = Alignment.CenterVertically) {
            StageSearchField(
                query = query, onQueryChange = vm::search, placeholder = stringResource(R.string.kino_search_hint),
                modifier = Modifier.weight(1f).focusRequester(vm.place.search),
                height = VOD_TOOL_H.mpx, textSize = VOD_TOOL_TEXT,
            )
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
                    val word = stringResource(R.string.kino_reset)
                    StageTool(
                        null, {
                            onReset()
                            // The button goes away from under the cursor.
                            if (!view.pick.isInside) scope.launch {
                                withFrameNanos { }
                                runCatching { from.requestFocus() }
                            }
                        },
                        icon = OwnTVIcon.CLOSE, boxed = true, height = VOD_TOOL_H.mpx, textSize = VOD_TOOL_TEXT,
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
    val touch = Modifier.onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown) vm.place.isTouched = true
        false
    }
    Box(touch.onFocusChanged { vm.place.isHeld = it.hasFocus }) {
        when (val show = view.show) {
            KinoShow.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { OwnTVSpinner() }
            KinoShow.Offline -> KinoNote(vm.place, R.string.kino_offline, R.string.common_retry, vm::load)
            KinoShow.Empty -> KinoNote(vm.place, R.string.kino_empty, R.string.kino_set_up, onSetUp)
            is KinoShow.Ready -> when {
                view.grid == null -> KinoHallRows(vm, view.rows, edges, onGoing, onFilm)
                view.grid.isEmpty() -> KinoNote(vm.place, R.string.kino_none)
                else -> KinoGrid(vm.place, view.grid, edges, onFilm)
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
        )
    }
    val head = if (going.isNotEmpty()) GOING else rows.firstOrNull()?.key
    LaunchedEffect(head) { place.headed(head, if (going.isNotEmpty()) going.first().item.key else rows.firstOrNull()?.firstCard()) }
    val pointer = remember { Pointer() }
    val density = LocalDensity.current
    val over = with(density) { (RowHead + LIST_TOP.mpx).toPx() }
    val foot by rememberFoot(place.list)
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(over, pointer) { RowOnTop(over, pointer) }) {
        ListColumn(
            Modifier.fillMaxSize().pointed(pointer), place.list,
            contentPadding = PaddingValues(top = LIST_TOP.mpx, bottom = with(density) { foot.toDp() }),
            verticalArrangement = Arrangement.spacedBy(ROWS_GAP.mpx), large = true,
        ) { kinoRows(going, rows, keys, edges) }
    }
}

/** See [footUnder]; till the last row is in sight nobody sees the foot. */
@Composable
private fun rememberFoot(list: LazyListState): State<Float> {
    val density = LocalDensity.current
    val lead = with(density) { LIST_TOP.mpx.toPx() }
    val least = with(density) { LIST_FOOT.mpx.toPx() }
    return remember(list, lead, least) {
        derivedStateOf {
            val info = list.layoutInfo
            val rows = info.visibleItemsInfo
            if (rows.lastOrNull()?.index != info.totalItemsCount - 1) {
                least
            } else {
                footUnder(rows.map { it.size.toFloat() }, info.mainAxisItemSpacing.toFloat(), lead, info.viewportSize.height.toFloat(), least)
            }
        }
    }
}

@Composable
private fun KinoGrid(place: KinoPlace, films: List<KinoItem>, edges: KinoEdges, onFilm: (KinoItem) -> Unit) = BoxWithConstraints {
    val gap = GAP.mpx
    val room = maxWidth - edges.start - edges.end
    val columns = ((room + gap) / (WIDTH.mpx + gap)).toInt().coerceAtLeast(2)
    val width: Dp = (room - gap * (columns - 1)) / columns
    ListGrid(
        GridCells.Fixed(columns), Modifier.fillMaxSize(), place.grid,
        contentPadding = PaddingValues(edges.start, LIST_TOP.mpx, edges.end, ListFoot),
        verticalArrangement = Arrangement.spacedBy(30.mpx), horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        itemsIndexed(films, key = { _, film -> film.key }, contentType = { _, _ -> KinoLook.POSTER }) { i, film ->
            KinoCard(film, KinoLook.POSTER, Modifier.known("$GRID|${film.key}", place, i == 0), width) { onFilm(film) }
        }
    }
}

/** The list of a filter over the page. */
@Composable
private fun KinoMenu(vm: KinoViewModel, ask: KinoAsk, view: KinoView, onSetUp: () -> Unit, onClose: () -> Unit) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val off by vm.off.collectAsStateWithLifecycle()
    var values by remember(ask) { mutableStateOf<List<Any>?>(null) }
    LaunchedEffect(ask) { values = vm.offered { kinoValues(ask, it, view.pick.from) } }
    val options = kinoOptions(ask, view, values ?: return, lists, off.orEmpty())
    val chosen = options.indexOfFirst { it.isChosen }.coerceAtLeast(0)
    // The heading is the list's first row; a few options stand above the chosen one.
    val rows = rememberLazyListState((chosen + 1 - MENU_ABOVE).coerceAtLeast(0))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The row is laid out a frame or two after the menu opens, and takes no focus before that.
        repeat(MENU_TRIES) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    OwnTVPopup(onDismissRequest = onClose, stageLayout = true) {
        BackHandler(onBack = onClose)
        Box(Modifier.fillMaxSize().overMiniPlayer().background(StageColors.Scrim), Alignment.Center) {
            StageLazyMenu(rows, Modifier.width(MENU_WIDE.mpx).trapAllFocusExit().focusGroup()) {
                item { StageMenuHeader(title = stringResource(ask.title), subtitle = null) }
                itemsIndexed(options) { i, option ->
                    StageMenuItem(
                        option.text, checked = option.isChosen,
                        modifier = if (i == chosen) Modifier.focusRequester(focus) else Modifier,
                        onClick = {
                            if (option.pick == null) onSetUp() else vm.choose(option.pick)
                            onClose()
                        },
                    )
                }
            }
        }
    }
}

internal const val GRID = "grid"

/** The design is 1920 wide; the edges and the line of tools are those of Films. */
private const val DESIGN = 1920f
private const val EDGE_L = 84f
private const val EDGE_R = 64f
private const val TITLE_WIDE = 900f
private const val TITLE = 46
private const val HEAVY = 800
private const val TITLE_TOP = 52
private const val TITLE_TOP_TV_BOX = 28
private const val TOOLS_TOP = 122
private const val TOOLS_OUT = 16
private const val TOOLS_GAP = 24
private const val CHIPS_GAP = 10
private const val CHIP_LONG = 22
private const val SEARCH_LEAST = 200
private const val CHIP_ROUND = 14
private const val LIST_TOP = 24
private const val LIST_FOOT = 60
private const val ROWS_GAP = 40
private const val MENU_WIDE = 560
private const val MENU_ABOVE = 3
private const val MENU_TRIES = 10
