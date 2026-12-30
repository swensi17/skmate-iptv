@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

private const val CHIP_MS = 160
private const val FADE_MS = 140
private val FadeWidth = 28.dp

/** The names are stored: add, never rename. */
internal enum class ChipSize { SMALL, NORMAL, LARGE }

/** How the chips of a strip are drawn; what a page says nothing about is [Usual]. */
@Immutable
internal data class ChipLook(
    val size: ChipSize = ChipSize.NORMAL,
    val round: Boolean = false,
    val filled: Boolean = true,
    /** The ground of the chosen one, or null for the app's accent. */
    val chosen: Color? = null,
) {
    companion object {
        val Usual = ChipLook()
    }
}

/** What one chip has of its own: a colour and an icon before its name. */
internal class ChipMark(val color: Color? = null, val icon: OwnTVIcon? = null)

private const val TINT = 0.24f
private const val LINE_TINT = 0.55f

/** [onHold]: what a long touch opens, if anything. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHold: (() -> Unit)? = null,
    look: ChipLook = ChipLook.Usual,
    mark: ChipMark? = null,
    /** It opens a list: an arrow after the name says so. */
    isMenu: Boolean = false,
) {
    val paint = chipPaint(selected, look, mark?.color)
    val fill by animateColorAsState(paint.fill, tween(MotionPrefs.dur(CHIP_MS)), label = "chip")
    val ink by animateColorAsState(paint.ink, tween(MotionPrefs.dur(CHIP_MS)), label = "chip ink")
    val (height, sides) = when (look.size) {
        ChipSize.SMALL -> 34.dp to 12.dp
        ChipSize.NORMAL -> 40.dp to 14.dp
        ChipSize.LARGE -> 48.dp to 18.dp
    }
    val style = if (look.size == ChipSize.LARGE) MobileType.Body else MobileType.Line
    val shape = RoundedCornerShape(if (look.round) height / 2 else MobileCorner)
    Row(
        modifier.heightIn(min = height).widthIn(max = if (look.size == ChipSize.LARGE) 240.dp else 200.dp).clip(shape).background(fill)
            .then(if (paint.line == null) Modifier else Modifier.border(1.5.dp, paint.line, shape))
            .combinedClickable(role = Role.Tab, onLongClick = onHold, onClick = felt(action = onClick)).padding(horizontal = sides, vertical = if (look.size == ChipSize.SMALL) 6.dp else 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        mark?.icon?.let { OwnTVIcon(it, ink, Modifier.padding(end = 6.dp).size(if (look.size == ChipSize.LARGE) 20.dp else 16.dp), filled = selected) }
        Text(label, Modifier.weight(1f, fill = false), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
        if (isMenu) OwnTVIcon(OwnTVIcon.CHEVRON_DOWN, ink, Modifier.padding(start = 4.dp).size(16.dp))
    }
}

/** The colours of one chip. [line] is its edge, null for none. */
private class ChipPaint(val fill: Color, val ink: Color, val line: Color?)

/** The chosen chip stands on its colour, the others only carry a shade of it; an outlined one has it at its edge. */
@Composable
private fun chipPaint(selected: Boolean, look: ChipLook, own: Color?): ChipPaint {
    val page = LocalStagePalette.current.page
    val ground = own ?: look.chosen ?: mobileAccent
    return when {
        look.filled && selected -> ChipPaint(ground, if (own == null && look.chosen == null) onMobileAccent else inkOn(ground), null)
        look.filled && own == null -> ChipPaint(StageColors.Ink.copy(alpha = 0.07f), StageColors.ItemText, null)
        look.filled -> {
            val shade = ground.copy(alpha = TINT).compositeOver(page)
            ChipPaint(shade, readableOn(shade, StageColors.ItemText), null)
        }
        selected -> {
            val shade = ground.copy(alpha = TINT / 2).compositeOver(page)
            ChipPaint(shade, readableOn(shade, ground), ground)
        }
        else -> ChipPaint(Color.Transparent, readableOn(page, StageColors.ItemText), own?.copy(alpha = LINE_TINT) ?: StageColors.Ink.copy(alpha = 0.2f))
    }
}

/**
 * Chips that run under the finger: they fade out at an edge there is more behind, and the chosen one comes to the
 * middle, so the ones beside it are always in reach.
 */
@Composable
internal fun <T> MobileChipStrip(
    items: List<T>,
    chosen: Int,
    label: @Composable (T) -> String,
    onPick: (T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    onHold: ((T) -> Unit)? = null,
    look: ChipLook = ChipLook.Usual,
    mark: (T) -> ChipMark? = { null },
    key: (T) -> Any,
) {
    val row = rememberLazyListState((chosen - 1).coerceAtLeast(0))
    LaunchedEffect(chosen) {
        // Again when the width changes: a turned phone must not leave the chosen one out of sight.
        snapshotFlow { row.layoutInfo.viewportSize.width }.distinctUntilChanged().filter { it > 0 && chosen >= 0 }.collectLatest { row.bringToMiddle(chosen) }
    }
    LazyRow(modifier.fadesAtEdges(row), row, contentPadding, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(items, key = { _, item -> key(item) }) { at, item ->
            MobileChip(label(item), at == chosen, { onPick(item) }, onHold = onHold?.let { { it(item) } }, look = look, mark = mark(item))
        }
    }
}

private suspend fun LazyListState.bringToMiddle(index: Int) {
    val smooth = MotionPrefs.active
    fun place() = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (place() == null) { if (smooth) animateScrollToItem(index) else scrollToItem(index) }
    val chip = place() ?: return
    val by = chip.offset + chip.size / 2f - (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f
    if (smooth) animateScrollBy(by) else scrollBy(by)
}

@Composable
private fun Modifier.fadesAtEdges(row: LazyListState): Modifier {
    val before by animateFloatAsState(if (row.canScrollBackward) 1f else 0f, tween(MotionPrefs.dur(FADE_MS)), label = "fade before")
    val after by animateFloatAsState(if (row.canScrollForward) 1f else 0f, tween(MotionPrefs.dur(FADE_MS)), label = "fade after")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return graphicsLayer { compositingStrategy = if (before > 0f || after > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
        drawContent()
        fade(if (rtl) after else before, left = true)
        fade(if (rtl) before else after, left = false)
    }
}

/** Takes the picture away towards an edge; whatever lies behind the strip shows there. */
private fun ContentDrawScope.fade(strength: Float, left: Boolean) {
    if (strength <= 0f) return
    val width = FadeWidth.toPx()
    val edge = if (left) 0f else size.width
    val inner = if (left) width else size.width - width
    drawRect(
        Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - strength), Color.Black), startX = edge, endX = inner),
        Offset(if (left) 0f else size.width - width, 0f), Size(width, size.height), blendMode = BlendMode.DstIn,
    )
}
