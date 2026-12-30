@file:Suppress("FunctionNaming", "LongParameterList", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.title

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.launch
import tv.own.owntv.features.shell.TvBoxNav
import tv.own.owntv.features.shell.components.TvBoxMenuFill
import tv.own.owntv.features.touch.TouchBack
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.stage.ListColumn
import tv.own.owntv.ui.stage.LocalInkFocus
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.mpx

/** The width of the picture behind a title: no more pixels than the screen shows of it. */
internal val titleBackdropSize: String get() = if (DevicePerf.lite) "w780" else "w1280"

/** What lies under every section, for a page over all of them. */
internal val titlePageColor: Color
    @Composable get() = LocalStagePalette.current.let { if (TvBoxNav && !it.isLight) TvBoxMenuFill else it.page }

/**
 * The page of a film on the TV, over the posters it was opened from: they stay as they are, and Back shows them with the
 * cursor where it was. The picture and the poster, what the film is and what can be done with it fill the first screen,
 * the rest is under it.
 */
@Composable
internal fun TitlePage(
    ui: TitleUi,
    actions: TitleActions,
    trailerKey: String?,
    onExit: () -> Unit,
    more: MoreUi? = null,
    /** A strip right under the first screen, with the page's edge: the parts of a film. */
    parts: (@Composable (edge: Dp, modifier: Modifier) -> Unit)? = null,
) {
    // Null until it has been watched once: only then the cursor has a button to come back to.
    var trailer by remember { mutableStateOf<Boolean?>(null) }
    val play = remember { FocusRequester() }
    val trailerButton = remember { FocusRequester() }
    // Not over the film in the player: that one has the device's decoder.
    val clip = rememberFilmTrailer(trailerKey.takeIf { actions.goOn == null && ui.backdrop != null }, touch = false)
    TitleWindow(onExit) { pointer ->
        val page = titlePageColor
        val list = remember { more?.place?.list ?: LazyListState() }
        val moves = rememberScreenMoves(list, pointer)
        val isCovered = more?.place?.isCovered == true
        LaunchedEffect(isCovered) { if (!isCovered) landOn(more.cardLeft, play) }
        holdTrailer(clip) { trailer == true || list.isScrolled }
        WaitBreath(ui.waits) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val across = maxWidth
                val tall = maxHeight
                val small = if (DevicePerf.lite) SmallPicture(across) else null
                PageBehind(ui, page, list, across, small, clip)
                TitleList(list) {
                    item(key = "head") {
                        Head(ui, actions.watched == true, across, tall, small) {
                            // Back from the film the cursor is on the button, not on a poster it was on before.
                            val leave = { from: Long ->
                                more?.place?.at = null
                                actions.onPlay(from)
                            }
                            val shown = TitleActions(
                                actions.resumeMs, clip.before { leave(it) }, actions.favourite, actions.onFavourite, actions.watched, actions.onWatched,
                                onTrailer = trailerKey?.let { { clip.before { trailer = true }(0) } },
                                goOn = actions.goOn,
                            )
                            TitleButtons(shown, play, trailerButton, Modifier.onFocusChanged { if (it.hasFocus) moves.top() }, waits = ui.waits && actions.goOn == null)
                        }
                    }
                    if (parts != null) {
                        item(key = "parts") {
                            parts(across * EDGE, Modifier.padding(top = PARTS_OVER.mpx).onFocusChanged { if (it.hasFocus) moves.below() })
                        }
                    }
                    titleDetails(ui, across * EDGE, more, moves::below)
                }
            }
        }
        if (trailer == true && trailerKey != null) {
            TrailerPlayerScreen(trailerKey, ui.face, onExit = { trailer = false })
        }
        LaunchedEffect(trailer) { if (trailer == false) landOn(null, trailerButton) }
    }
}

/** The poster the page was left by, when it comes on screen again. */
private val MoreUi?.cardLeft: FocusRequester? get() = this?.place?.let { place -> place.card.takeIf { place.at != null } }

/** What is known of a show, on a page of its own over its episodes. */
@Composable
internal fun TitleDetailsPage(ui: TitleUi, more: MoreUi?, onExit: () -> Unit) = TitleWindow(onExit) { _ ->
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { landOn(more.cardLeft, first) }
    BoxWithConstraints(Modifier.fillMaxSize().focusRequester(first).focusGroup()) {
        val edge = maxWidth * EDGE
        TitleList(remember { more?.place?.list ?: LazyListState() }) { titleDetails(ui, edge, more) {} }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TitleWindow(onExit: () -> Unit, content: @Composable BoxScope.(Pointer) -> Unit) =
    OwnTVPopup(onDismissRequest = onExit, stageLayout = true, stageScaled = false) {
        val back = remember(onExit) { BackKey(onExit) }
        val pointer = remember { Pointer() }
        val sight = remember(pointer) { StillUnderPointer(pointer) }
        CompositionLocalProvider(LocalInkFocus provides true, LocalBringIntoViewSpec provides sight) {
            Box(
                Modifier.fillMaxSize().background(titlePageColor).pointed(pointer).onPreviewKeyEvent(back::take)
                    .trapAllFocusExit(),
            ) {
                content(pointer)
                TouchBack(Modifier.align(Alignment.TopStart), onExit)
            }
        }
    }

/** Back taken whole, down and up: the end of a press begun in the player that has just closed is not one. */
private class BackKey(private val onBack: () -> Unit) {
    private var down = false

    fun take(event: KeyEvent): Boolean {
        if (event.key != Key.Back) return false
        when (event.type) {
            KeyEventType.KeyDown -> down = true
            KeyEventType.KeyUp -> if (down) onBack()
        }
        return true
    }
}

@Composable
private fun TitleList(state: LazyListState, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) =
    ListColumn(Modifier.fillMaxSize(), state, large = true, content = content)

/** At the top end of the page, [across] wide, and up with it as it scrolls. */
@Suppress("LongParameterList")
@Composable
internal fun BoxScope.BackdropBehind(
    url: String?,
    page: Color,
    list: LazyListState,
    across: Dp,
    shade: Shade = Shade.Wide,
    clip: FilmTrailer? = null,
) = TitleBackdrop(
    url, page, shade,
    Modifier.align(Alignment.TopEnd).width(across).aspectRatio(PICTURE_RATIO).goesWith(list),
    clip,
)

/** What a film's page has behind it or, in the light look, in its corner. */
@Composable
private fun BoxScope.PageBehind(
    ui: TitleUi,
    page: Color,
    list: LazyListState,
    across: Dp,
    small: SmallPicture?,
    clip: FilmTrailer?,
) = if (small != null) {
    TitlePicture(ui, series = false, small, Modifier.goesWith(list), clip)
} else {
    BackdropBehind(ui.backdrop, page, list, across * PICTURE_WIDTH, clip = clip)
}

/** Up with the head of the page as it scrolls, and not drawn at all once the head is gone. */
private fun Modifier.goesWith(list: LazyListState) = graphicsLayer {
    val isNear = list.firstVisibleItemIndex == 0
    alpha = if (isNear) 1f else 0f
    translationY = if (isNear) -list.firstVisibleItemScrollOffset.toFloat() else 0f
}

/**
 * The poster and beside it the buttons at its foot with the words right over them: what comes later grows upwards. With
 * a [small] picture in the corner the words end before it, and the poster is left out.
 */
@Composable
private fun Head(ui: TitleUi, watched: Boolean, across: Dp, tall: Dp, small: SmallPicture?, buttons: @Composable () -> Unit) {
    val poster = min(POSTER.mpx, min(across * POSTER_ACROSS, tall * POSTER_HIGH / POSTER_TALL))
    Row(
        Modifier.fillMaxWidth().padding(start = across * EDGE, end = across * EDGE, top = tall * HEAD_TOP),
        horizontalArrangement = Arrangement.spacedBy(across * GAP),
    ) {
        if (!ui.isClip && small == null) TitlePoster(ui.poster, series = false, poster)
        val room = if (small == null) Modifier else Modifier.widthIn(max = small.words - across * EDGE)
        Column(Modifier.weight(1f).widthIn(max = 1160.mpx).heightIn(min = poster * POSTER_TALL), Arrangement.Bottom) {
            Column(room) {
                TitleOrigin(ui, Modifier.padding(bottom = 8.mpx))
                TitleName(ui.title, NAME)
                TitleLines(ui, Modifier.padding(top = 14.mpx, bottom = BUTTONS_UNDER.mpx), watched = watched)
            }
            buttons()
        }
    }
}

/** The page goes by screens: the first with the buttons, the second from the plot on. */
private class ScreenMoves(
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val list: LazyListState,
    private val pointer: Pointer,
) {
    fun top() = to(0)

    /** The first screen leaves whole: no strip of the poster over what is being read. */
    fun below() {
        if (list.firstVisibleItemIndex == 0) to(1)
    }

    private fun to(item: Int) {
        if (pointer.isOn) return
        scope.launch {
            // After the scroll of the focus itself: this one is the last word.
            withFrameNanos { }
            if (MotionPrefs.active) list.animateScrollToItem(item) else list.scrollToItem(item)
        }
    }
}

@Composable
private fun rememberScreenMoves(list: LazyListState, pointer: Pointer): ScreenMoves {
    val scope = rememberCoroutineScope()
    return remember(list, scope, pointer) { ScreenMoves(scope, list, pointer) }
}

/** The window has the keys a frame or two after it is on screen. */
private suspend fun landOn(first: FocusRequester?, other: FocusRequester) {
    if (first != null && takes(first)) return
    takes(other)
}

private suspend fun takes(target: FocusRequester): Boolean {
    repeat(LAND_TRIES) {
        withFrameNanos { }
        if (runCatching { target.requestFocus() }.getOrDefault(false)) return true
    }
    return false
}

private const val EDGE = 84f / 1920
internal const val BUTTONS_UNDER = 36
private const val GAP = 68f / 1920
private const val NAME = 84
private const val POSTER = 388
private const val POSTER_ACROSS = 0.21f
private const val POSTER_HIGH = 0.54f
private const val HEAD_TOP = 170f / 1080
internal const val PICTURE_WIDTH = 1400f / 1920
internal const val PICTURE_RATIO = 16f / 9
private const val PARTS_OVER = 44
private const val LAND_TRIES = 12
