package tv.own.owntv.ui.stage

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import tv.own.owntv.ui.theme.MotionPrefs

/** The frame of the card under the cursor: [wide] wide, [gap] of the [page] colour off the picture. */
internal fun Modifier.cardFrame(ring: Color, page: Color, radius: Dp, gap: Dp, wide: Dp): Modifier =
    this then CardFrame(ring, page, radius, gap, wide)

private data class CardFrame(val ring: Color, val page: Color, val radius: Dp, val gap: Dp, val wide: Dp) :
    ModifierNodeElement<CardFrameNode>() {
    override fun create() = CardFrameNode(this)

    override fun update(node: CardFrameNode) {
        node.look = this
        node.invalidateDraw()
    }
}

/**
 * The frame is there with the first picture after a press and in a tenth of a second comes off the edge of the card to
 * its place. Only the frame is drawn anew meanwhile: nothing is measured or composed.
 */
private class CardFrameNode(var look: CardFrame) : Modifier.Node(), DrawModifierNode {
    private var share = 1f

    override fun onAttach() {
        val time = MotionPrefs.layerMs(FRAME_MS)
        share = if (time > 0) 0f else 1f
        if (time <= 0) return
        coroutineScope.launch {
            animate(0f, 1f, animationSpec = tween(time, easing = LinearOutSlowInEasing)) { now, _ ->
                share = now
                invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val gap = look.gap.toPx()
        val r = look.radius.toPx()
        if (gap > 0f) drawOuterRing(look.page, gap, r)
        val ring = look.ring.copy(alpha = look.ring.alpha * (FAINT + (1f - FAINT) * share))
        drawOuterRing(ring, look.wide.toPx(), r, inset = gap * share)
        drawContent()
    }
}

/** The time of the frame at the usual speed of what moves. */
internal const val FRAME_MS = 110

/** Even the first of it is seen from the sofa. */
private const val FAINT = 0.45f
