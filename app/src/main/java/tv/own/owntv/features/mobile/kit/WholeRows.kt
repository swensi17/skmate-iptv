@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val HIDE_MS = 90

/**
 * The window of something that scrolls. At rest it shows whole rows only: it settles on the edge of a row, and
 * a row that does not fit at the far end is left out until it is scrolled to. While a finger moves the list,
 * everything is drawn as it goes by.
 */
@Stable
internal class RowsArea(val vertical: Boolean, val rtl: Boolean, val parent: RowsArea?, private val state: ScrollableState) {
    private val places = mutableListOf<RowPlace>()
    private var at: LayoutCoordinates? = null
    var window by mutableFloatStateOf(0f)
        private set
    val moving: Boolean get() = state.isScrollInProgress

    /** Not scrolled yet: what does not fit is left out at once, a page that opens must not show it going. */
    var fresh by mutableStateOf(true)
        private set

    /** The keyboard is up: what little is left of the window shows the field, whole or not. */
    var typing by mutableStateOf(false)

    fun scrolled() { fresh = false }

    fun <T> hiding(): FiniteAnimationSpec<T> = if (fresh) snap() else tween(HIDE_MS)

    fun placed(coordinates: LayoutCoordinates) {
        at = coordinates
        window = (if (vertical) coordinates.size.height else coordinates.size.width).toFloat()
    }

    fun spanOf(row: LayoutCoordinates): RowSpan? {
        val own = at?.takeIf { it.isAttached && row.isAttached } ?: return null
        val corner = own.localPositionOf(row, Offset.Zero)
        val size = (if (vertical) row.size.height else row.size.width).toFloat()
        val start = when {
            vertical -> corner.y
            rtl -> window - corner.x - size
            else -> corner.x
        }
        return RowSpan(start, size)
    }

    fun add(row: RowPlace) { places += row }

    fun remove(row: RowPlace) { places -= row }

    suspend fun settle() {
        withFrameNanos { }
        val by = places.mapNotNull { it.spans[this] }.restBy(window, end = !state.canScrollForward)
        if (by > 0f || (by < 0f && state.canScrollBackward)) state.animateScrollBy(by)
    }
}

/** One row (or a text), in every area it stands in: a poster lies in its strip and in the page the strip is on. */
@Stable
internal class RowPlace(area: RowsArea) {
    val areas = generateSequence(area) { it.parent }.toList()
    val spans = mutableStateMapOf<RowsArea, RowSpan>()

    fun placed(coordinates: LayoutCoordinates) = areas.forEach { area ->
        val span = area.spanOf(coordinates)
        if (span != null && spans[area] != span) spans[area] = span
    }

    val cut: Boolean get() = areas.any { area -> !area.moving && !area.typing && spans[area]?.isCut(area.window) == true }
}

internal val LocalRowsArea = compositionLocalOf<RowsArea?> { null }

/** Marks a row of the list around it, see [RowsArea]. Outside of one it does nothing. */
@Composable
internal fun Modifier.wholeRow(): Modifier {
    val area = LocalRowsArea.current ?: return this
    val place = rememberRowPlace(area)
    val cut by remember(place) { derivedStateOf { place.cut } }
    val shown by animateFloatAsState(if (cut) 0f else 1f, area.hiding())
    // The first picture of a page is drawn before [shown] hears of its rows, so there the place itself decides.
    return onGloballyPositioned(place::placed).graphicsLayer { alpha = shown }.drawWithContent { if (!(area.fresh && cut)) drawContent() }.then(if (cut) Modifier.pointerInput(Unit) { ignoreTaps() } else Modifier)
}

@Composable
internal fun rememberRowPlace(area: RowsArea): RowPlace {
    val place = remember(area) { RowPlace(area) }
    DisposableEffect(place) {
        place.areas.forEach { it.add(place) }
        onDispose { place.areas.forEach { it.remove(place) } }
    }
    return place
}

/** What is not drawn must not open; a drag that begins on it still scrolls. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.ignoreTaps() = awaitPointerEventScope {
    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (it.changedToUp()) it.consume() }
}

@Composable
internal fun WholeRows(state: ScrollableState, modifier: Modifier = Modifier, vertical: Boolean = true, content: @Composable () -> Unit) {
    val parent = LocalRowsArea.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val area = remember(state, parent, rtl) { RowsArea(vertical, rtl, parent, state) }
    // While something is typed the field decides where the page stands.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    SideEffect { area.typing = typing }
    LaunchedEffect(area, typing) {
        if (typing) return@LaunchedEffect
        // Also when the window itself changes: a turned phone leaves the list wherever it stood.
        snapshotFlow { area.moving to area.window }.collect { (moving, _) -> if (moving) area.scrolled() else launch { area.settle() } }
    }
    Box(modifier.onPlaced(area::placed), propagateMinConstraints = true) {
        CompositionLocalProvider(LocalRowsArea provides area, content = content)
    }
}

/** A list of rows. */
@Composable
internal fun MobileList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: LazyListScope.() -> Unit,
) = WholeRows(state, modifier) {
    LazyColumn(state = state, contentPadding = contentPadding, horizontalAlignment = horizontalAlignment, content = content)
}

/** A strip of chips or posters. */
@Composable
internal fun MobileStrip(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: LazyListScope.() -> Unit,
) = WholeRows(state, modifier, vertical = false) {
    LazyRow(state = state, contentPadding = contentPadding, horizontalArrangement = horizontalArrangement, content = content)
}

/** A page that scrolls as one. */
@Composable
internal fun MobileScroll(
    modifier: Modifier = Modifier,
    inner: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) = WholeRows(state, modifier) {
    Column(Modifier.verticalScroll(state).then(inner), verticalArrangement, horizontalAlignment, content)
}
