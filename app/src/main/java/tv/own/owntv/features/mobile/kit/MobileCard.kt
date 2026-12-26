@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.theme.StageColors

private val Corner = 20.dp

/** Rows that belong together, on a ground of their own, with their name over it. */
@Composable
internal fun MobileCard(title: String? = null, modifier: Modifier = Modifier, rows: @Composable ColumnScope.() -> Unit) {
    val area = LocalRowsArea.current
    val ground = remember(area) { area?.let(::CardGround) }
    // 1 at rest, when the ground ends with the last whole row; 0 while the page moves and all of it is drawn.
    val rest by animateFloatAsState(if (area == null || area.moving) 0f else 1f, area?.hiding() ?: Snapped)
    Column(modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (title == null) 8.dp else 0.dp)) {
        if (title != null) Box(Modifier.graphicsLayer { if (ground?.empty(rest) == true) alpha = 1f - rest }) { MobileGroup(title) }
        CompositionLocalProvider(LocalCardGround provides ground) {
            Column(
                Modifier.fillMaxWidth()
                    .then(if (ground == null) Modifier.clip(RoundedCornerShape(Corner)) else Modifier.groundOf(ground) { rest })
                    .background(StageColors.Ink.copy(alpha = 0.04f)),
                content = rows,
            )
        }
    }
}

/**
 * The ground of a card in a page that scrolls. A row that does not fit is left out, see [RowsArea]; the ground
 * then ends with the row before it, round corners and all, instead of standing empty up to the edge.
 */
@Stable
internal class CardGround(private val area: RowsArea) {
    val rows = mutableStateListOf<RowPlace>()
    private var card by mutableStateOf<RowSpan?>(null)

    fun placed(coordinates: LayoutCoordinates) {
        card = area.spanOf(coordinates)
    }

    private fun whole(): RowSpan? = rows.mapNotNull { it.spans[area] }.wholeIn(area.window)

    fun empty(rest: Float): Boolean = rest > 0f && rows.isNotEmpty() && whole() == null

    /** From where to where the ground is drawn, in its own pixels; null for all of it. */
    fun edges(rest: Float, corner: Float): Pair<Float, Float>? {
        val own = card
        if (rest <= 0f || own == null || rows.isEmpty()) return null
        // Past the edges of the window by a corner: there the ground is cut straight while it moves.
        val top = maxOf(own.start, -corner)
        val bottom = maxOf(top, minOf(own.end, area.window + corner))
        val whole = whole() ?: RowSpan(top, 0f)
        return top + (whole.start - top) * rest - own.start to bottom + (whole.end - bottom) * rest - own.start
    }
}

internal val LocalCardGround = compositionLocalOf<CardGround?> { null }

private val Snapped = snap<Float>()

private fun Modifier.groundOf(ground: CardGround, rest: () -> Float) = onGloballyPositioned(ground::placed).graphicsLayer {
    val edges = ground.edges(rest(), Corner.toPx())
    shape = if (edges == null) RoundedCornerShape(Corner) else GroundShape(edges.first, edges.second)
    clip = true
}

private data class GroundShape(val top: Float, val bottom: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val corner = minOf(with(density) { Corner.toPx() }, (bottom - top) / 2f).coerceAtLeast(0f)
        return Outline.Rounded(RoundRect(0f, top, size.width, bottom, CornerRadius(corner)))
    }
}
