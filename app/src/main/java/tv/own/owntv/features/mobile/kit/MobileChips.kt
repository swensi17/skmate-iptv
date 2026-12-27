@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

private const val CHIP_MS = 160
private const val FADE_MS = 140
private val FadeWidth = 28.dp

/** [onHold]: what a long touch opens, if anything. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null) {
    val fill by animateColorAsState(if (selected) mobileAccent else StageColors.Ink.copy(alpha = 0.07f), tween(MotionPrefs.dur(CHIP_MS)), label = "chip")
    val ink by animateColorAsState(if (selected) onMobileAccent else StageColors.ItemText, tween(MotionPrefs.dur(CHIP_MS)), label = "chip ink")
    Box(
        modifier.wholeRow().heightIn(min = 40.dp).widthIn(max = 200.dp).clip(RoundedCornerShape(20.dp)).background(fill)
            .combinedClickable(role = Role.Tab, onLongClick = onHold, onClick = felt(action = onClick)).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MobileType.Line, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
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
    key: (T) -> Any,
) {
    val row = rememberLazyListState((chosen - 1).coerceAtLeast(0))
    LaunchedEffect(chosen) {
        // Again when the width changes: a turned phone must not leave the chosen one out of sight.
        snapshotFlow { row.layoutInfo.viewportSize.width }.distinctUntilChanged().filter { it > 0 && chosen >= 0 }.collectLatest { row.bringToMiddle(chosen) }
    }
    LazyRow(modifier.fadesAtEdges(row), row, contentPadding, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(items, key = { _, item -> key(item) }) { at, item -> MobileChip(label(item), at == chosen, { onPick(item) }, onHold = onHold?.let { { it(item) } }) }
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
