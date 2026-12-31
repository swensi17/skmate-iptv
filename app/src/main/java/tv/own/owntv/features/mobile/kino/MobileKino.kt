@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kino

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.kino.KinoGoing
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoPick
import tv.own.owntv.features.kino.ClipsAhead
import tv.own.owntv.features.kino.KinoAsk
import tv.own.owntv.features.kino.KinoReelScreen
import tv.own.owntv.features.kino.KinoShow
import tv.own.owntv.features.kino.KinoView
import tv.own.owntv.features.kino.KinoViewModel
import tv.own.owntv.features.kino.KinoWatch
import tv.own.owntv.features.kino.isLong
import tv.own.owntv.features.kino.kinoChips
import tv.own.owntv.features.kino.kinoOptions
import tv.own.owntv.features.kino.kinoValues
import tv.own.owntv.features.mobile.MobileNav
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.MobileRoute
import tv.own.owntv.features.mobile.kit.MobileArt
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileCheckRow
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileEmpty
import tv.own.owntv.features.mobile.kit.MobileGrid
import tv.own.owntv.features.mobile.kit.MobileListSheet
import tv.own.owntv.features.mobile.kit.MobileLoading
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileSearchField
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.MobileTopBar
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.lowWindow
import tv.own.owntv.features.mobile.kit.posterColumns
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.DevicePerf

/** The film hall under a finger: the same rows and filters as on the TV. */
@Suppress("CyclomaticComplexMethod")
@Composable
internal fun MobileKino(playback: MobilePlayback, nav: MobileNav) {
    val vm: KinoViewModel = koinViewModel()
    val view by vm.view.collectAsStateWithLifecycle()
    KinoWatch(vm, nav.top == null && playback.mode != PlayerMode.FULLSCREEN)
    DisposableEffect(vm) {
        vm.hold(true)
        onDispose { vm.hold(false) }
    }
    val leave = { vm.choose(KinoPick.None) }
    BackHandler(enabled = view.pick.isInside && nav.top == null, onBack = leave)
    val setUp = { nav.open(MobileRoute.Playlists) }
    val openShow = { show: SeriesEntity -> nav.open(MobileRoute.Series(show)) }
    val open = { film: KinoItem ->
        // A film of a playlist has the page it always had.
        val channel = film.channelId
        when {
            channel != null -> playback.channelById(channel)
            film.own == null -> nav.open(MobileRoute.KinoFilm(film))
            else -> vm.find(film, { nav.open(MobileRoute.Movie(it)) }, openShow)
        }
    }
    var asked by remember { mutableStateOf<KinoAsk?>(null) }
    val shelf = rememberPhoneShelf()
    Column(Modifier.fillMaxSize()) {
        view.inside?.let { MobileTopBar(it, onBack = leave) }
        Tools(vm, view, onAsk = { asked = it }) { if (view.pick.isInside) leave() else vm.choose(KinoPick.None) }
        when (view.show) {
            KinoShow.Loading -> MobileLoading()
            KinoShow.Offline -> Note(R.string.kino_no_link, R.string.common_retry, vm::load)
            KinoShow.Empty -> Note(R.string.kino_empty, R.string.kino_set_up, setUp)
            is KinoShow.Ready -> {
                val grid = view.grid
                val clips = view.clips
                ClipsAhead(vm, view, vm.place.grid)
                when {
                    grid == null -> {
                        val goOn = { film: KinoGoing -> vm.goOn(film, playback::movie, openShow) }
                        if (DevicePerf.lite) PhoneGrid(vm, view.rows, shelf, open, goOn) else PhoneRows(vm, view.rows, open, goOn)
                    }
                    grid.isNotEmpty() -> Films(vm, view, grid, open)
                    clips == null -> Note(R.string.kino_none)
                    clips.isWaiting -> MobileLoading()
                    clips.hasFailed -> Note(R.string.kino_offline_clips, R.string.common_retry, vm::askAgain)
                    else -> Note(R.string.kino_none_clips)
                }
            }
        }
    }
    asked?.let { ask -> AskSheet(vm, ask, view, setUp) { asked = null } }
    // A phone has one decoder to give, and one voice.
    LaunchedEffect(vm.reel != null) { if (vm.reel != null && playback.mode != PlayerMode.NONE) playback.close() }
    KinoReelScreen(vm)
}

@Composable
private fun Note(@StringRes text: Int, @StringRes button: Int? = null, onPress: () -> Unit = {}) =
    MobileEmpty(stringResource(text), MobileArt.FILMS, action = button?.let { stringResource(it) }, onAction = onPress)

/** The filters run in a strip under the search, beside it in a low window. */
@Composable
private fun Tools(vm: KinoViewModel, view: KinoView, onAsk: (KinoAsk) -> Unit, onReset: () -> Unit) {
    val query by vm.query.collectAsStateWithLifecycle()
    val search: @Composable (Modifier) -> Unit = { modifier ->
        MobileSearchField(query, vm::search, modifier, stringResource(R.string.kino_search_hint))
    }
    if (lowWindow) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            search(Modifier.weight(SEARCH_SHARE).padding(start = Edge))
            Chips(vm, view, onAsk, onReset, Modifier.weight(1f))
        }
    } else {
        search(Modifier.fillMaxWidth().padding(horizontal = Edge))
        Chips(vm, view, onAsk, onReset, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp))
    }
}

@Composable
private fun Chips(vm: KinoViewModel, view: KinoView, onAsk: (KinoAsk) -> Unit, onReset: () -> Unit, modifier: Modifier) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val chips = kinoChips(view, lists)
    // A channel has none, and the arrow over the page leads out of it.
    if (chips.isEmpty()) return
    MobileStrip(modifier, contentPadding = PaddingValues(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(chips.size, key = { chips[it].ask }) { i ->
            val chip = chips[i]
            MobileChip(chip.text, chip.isOn, { focus.clearFocus(); onAsk(chip.ask) }, isMenu = true)
        }
        if (view.pick.isPicked) item(key = "reset") { MobileChip(stringResource(R.string.kino_reset), false, onReset) }
    }
}

@Composable
private fun Films(
    vm: KinoViewModel,
    view: KinoView,
    films: List<KinoItem>,
    onOpen: (KinoItem) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    LaunchedEffect(view.pick, view.query) { vm.place.shows(view.pick to view.query) }
    val columns = if (view.isWide) clipsAcross(maxWidth) else postersAcross(maxWidth, maxHeight)
    val state = vm.place.films.shown()
    val edges = PaddingValues(Edge, if (view.isLong) UnderJumps else 8.dp, Edge, Edge)
    MobileGrid(columns, Modifier.fillMaxSize(), state, edges, Gap, Edge) {
        items(films, key = { it.key }) { film ->
            if (view.isWide) WideCard(film, Modifier) { onOpen(film) } else PhonePoster(film, Modifier) { onOpen(film) }
        }
        if (view.clips?.hasFailed == true) {
            item(key = "again", span = { GridItemSpan(maxLineSpan) }) {
                MobileButton(stringResource(R.string.common_retry), vm::askAgain, filled = false)
            }
        }
    }
    if (view.isLong) PhoneJumps(vm, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = Edge))
}

@Composable
private fun AskSheet(vm: KinoViewModel, ask: KinoAsk, view: KinoView, onSetUp: () -> Unit, onDismiss: () -> Unit) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val off by vm.off.collectAsStateWithLifecycle()
    var values by remember(ask) { mutableStateOf<List<Any>?>(null) }
    LaunchedEffect(ask) { values = vm.offered { kinoValues(ask, it, view.pick.from) } }
    val options = kinoOptions(ask, view, values ?: return, lists, off.orEmpty())
    MobileListSheet(stringResource(ask.title), onDismiss) { close ->
        items(options.size) { i ->
            val option = options[i]
            if (option.pick == null) {
                MobileRow(option.text, { close(onSetUp) }, icon = OwnTVIcon.SETTINGS)
            } else {
                MobileCheckRow(option.text, option.isChosen) { close { vm.choose(option.pick) } }
            }
        }
    }
}

/** How many posters stand side by side on a page of this size. */
@Composable
internal fun postersAcross(width: Dp, height: Dp): Int {
    val text = with(LocalDensity.current) { (MobileType.Line.lineHeight.toDp() * 2 + MobileType.Label.lineHeight.toDp()).value }
    return posterColumns(width.value - Edge.value * 2, height.value - Edge.value, text + CAPTION, Gap.value)
}

/** The same for the wide cards of clips. */
internal fun clipsAcross(width: Dp): Int = ((width - Edge * 2 + Gap) / (ClipLeast + Gap)).toInt().coerceAtLeast(1)

/** The free edge of a phone's page, and the room between two cards. */
internal val Edge = 16.dp
internal val Gap = 10.dp

/** The narrowest card of a clip in the grid of a channel. */
private val ClipLeast = 156.dp
private const val CAPTION = 12f
private const val SEARCH_SHARE = 0.8f
