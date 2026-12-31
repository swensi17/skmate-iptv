@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs

/**
 * What a touched row or button shows: a soft light with round corners that comes and goes. Without one of its
 * own the interface gets the toolkit's grey square, which is meant for debugging.
 */
internal object MobilePress : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource)
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = javaClass.hashCode()
}

private const val LIGHT = 0.06f
private const val RESTING = 0.8f
private const val COMES_MS = 70
private const val GOES_MS = 120
private val Corner = 4.dp

private class PressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    /** Made at the first touch: a list makes this node for every row, and hardly any of them is ever touched. */
    private var light: Animatable<Float, AnimationVector1D>? = null
    private var moving: Job? = null

    /** Under a mouse or picked with a keyboard: lit a little for as long as it lasts. */
    private var resting = 0

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { touch ->
                when (touch) {
                    is PressInteraction.Press -> to(1f, COMES_MS)
                    is PressInteraction.Release -> rest(after = moving)
                    is PressInteraction.Cancel -> rest(after = null)
                    is FocusInteraction.Focus, is HoverInteraction.Enter -> { resting++; rest(after = null) }
                    is FocusInteraction.Unfocus, is HoverInteraction.Exit -> { resting--; rest(after = null) }
                }
            }
        }
    }

    override fun onDetach() {
        moving = null
        light = null
        resting = 0
    }

    /** A quick tap is seen too: the light first comes all the way. */
    private fun rest(after: Job?) = to(if (resting > 0) RESTING else 0f, GOES_MS, after)

    private fun to(value: Float, ms: Int, after: Job? = null) {
        val light = light ?: Animatable(0f).also {
            light = it
            invalidateDraw()
        }
        if (after == null) moving?.cancel()
        moving = coroutineScope.launch {
            after?.join()
            light.animateTo(value, tween(MotionPrefs.partMs(MotionPrefs.Part.PRESS, ms)))
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val lit = light?.value ?: 0f
        if (lit > 0f) {
            drawRoundRect(currentValueOf(LocalStagePalette).ink, alpha = LIGHT * lit, cornerRadius = CornerRadius(Corner.toPx()))
        }
    }
}
