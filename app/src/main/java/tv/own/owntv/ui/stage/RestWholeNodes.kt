package tv.own.owntv.ui.stage

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import tv.own.owntv.features.setup.isPhone

/** A row, a heading or a card of a scrolling list, which is shown whole or not at all ([restWhole]). */
internal fun Modifier.wholePart(lines: TextLines? = null): Modifier = this then WholePartElement(lines)

private data class WholePartElement(val lines: TextLines?) : ModifierNodeElement<WholePartNode>() {
    override fun create() = WholePartNode(lines)

    override fun update(node: WholePartNode) {
        node.lines = lines
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "wholePart"
    }
}

private object PartKey

private class WholePartNode(var lines: TextLines?) : Modifier.Node(), TraversableNode, FocusEventModifierNode {
    override val traverseKey: Any = PartKey
    var focused by mutableStateOf(false)
        private set

    override fun onFocusEvent(focusState: FocusState) {
        focused = focusState.hasFocus
    }

    /** Where it stands in the list's window; a text gives one strip for each of its lines. */
    fun strips(list: LayoutCoordinates): List<Strip> {
        val own = requireLayoutCoordinates().takeIf { it.isAttached } ?: return emptyList()
        val box = list.localBoundingBoxOf(own, clipBounds = false)
        val text = lines?.layout
        return if (text == null) {
            listOf(Strip(box.top, box.bottom))
        } else {
            (0 until text.lineCount).map { Strip(box.top + text.getLineTop(it), box.top + text.getLineBottom(it)) }
        }
    }
}

/**
 * Draws the list's resting window with whole rows only ([wholeWindow]). [rows]: the list's own rows where it knows
 * them (a lazy one), null where they are its marked parts. While it [moves] everything is drawn, and so it is on a
 * phone, where a list is held by its rows.
 */
internal fun Modifier.restWhole(moves: () -> Boolean, rows: (() -> List<Strip>)?): Modifier =
    this then RestWholeElement(moves, rows)

private class RestWholeElement(
    val moves: () -> Boolean,
    val rows: (() -> List<Strip>)?,
) : ModifierNodeElement<RestWholeNode>() {
    override fun create() = RestWholeNode(moves, rows)

    override fun update(node: RestWholeNode) {
        node.moves = moves
        node.rows = rows
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "restWhole"
    }

    override fun equals(other: Any?): Boolean =
        other is RestWholeElement && other.moves === moves && other.rows === rows

    override fun hashCode(): Int = moves.hashCode()
}

private class RestWholeNode(var moves: () -> Boolean, var rows: (() -> List<Strip>)?) :
    Modifier.Node(),
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {

    private var phone = false

    override fun onAttach() {
        phone = currentValueOf(LocalContext).applicationContext.resources.configuration.isPhone()
    }

    override fun ContentDrawScope.draw() {
        if (moves() || phone) {
            drawContent()
            return
        }
        val parts = parts()
        val kept = parts.filter { it.focused }.flatMap { it.strips(requireLayoutCoordinates()) }
        val all = rows?.invoke() ?: parts.flatMap { it.strips(requireLayoutCoordinates()) }
        val window = wholeWindow(size.height, all, kept)
        if (window.top <= 0f && window.bottom >= size.height) {
            drawContent()
        } else {
            // To the sides nothing is cut: a focused card's ring and lift reach past the list there.
            clipRect(-size.width, window.top, size.width * 2, window.bottom) { this@draw.drawContent() }
        }
    }

    private fun parts(): List<WholePartNode> = buildList {
        traverseDescendants(PartKey) { part ->
            add(part as WholePartNode)
            TraverseDescendantsAction.SkipSubtreeAndContinueTraversal
        }
    }
}
