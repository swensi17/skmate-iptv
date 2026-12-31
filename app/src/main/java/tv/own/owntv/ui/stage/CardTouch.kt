package tv.own.owntv.ui.stage

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx

/**
 * What a card shows of a mouse over it and of a press: a thin frame round it, and the picture a little darker. The
 * cursor's own frame is the louder one, so a card that has it gets no second.
 */
@Composable
internal fun Modifier.cardTouch(touch: InteractionSource, radius: Dp): Modifier =
    indication(touch, CardTouch(StageColors.Ink.copy(alpha = HOVER_INK), radius))

private data class CardTouch(private val ink: Color, private val radius: Dp) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        CardTouchNode(interactionSource, ink, radius)
}

private class CardTouchNode(
    private val touch: InteractionSource,
    private val ink: Color,
    private val radius: Dp,
) : Modifier.Node(), DrawModifierNode {
    private var hovers = 0
    private var presses = 0
    private var holds = 0

    override fun onAttach() {
        hovers = 0
        presses = 0
        holds = 0
        coroutineScope.launch {
            touch.interactions.collect {
                if (tell(it)) invalidateDraw()
            }
        }
    }

    private fun tell(what: Interaction): Boolean {
        when (what) {
            is HoverInteraction.Enter -> hovers++
            is HoverInteraction.Exit -> hovers--
            is PressInteraction.Press -> presses++
            is PressInteraction.Release, is PressInteraction.Cancel -> presses--
            is FocusInteraction.Focus -> holds++
            is FocusInteraction.Unfocus -> holds--
            else -> return false
        }
        return true
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (presses > 0) drawRoundRect(Pressed, cornerRadius = CornerRadius(radius.toPx()))
        if (hovers > 0 && holds <= 0) drawOuterRing(ink, HOVER_WIDE.mpx.toPx(), radius.toPx())
    }
}

private val Pressed = Color.Black.copy(alpha = 0.12f)
private const val HOVER_INK = 0.4f
private const val HOVER_WIDE = 2
