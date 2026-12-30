package tv.own.owntv.ui.stage

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.relocation.BringIntoViewModifierNode

/**
 * Around a list that fills its place on screen and scrolls to the focused row itself.
 *
 * Every focused row asks to be shown. The list answers and passes the request on, and with nobody above it the request
 * goes out of the app to the window manager, which has nothing to add. That call waits for an answer on the main
 * thread at each step of the cursor. Here it ends. Not for a list with text fields: there the window moves the field
 * clear of the keyboard.
 */
internal fun Modifier.shownByList(): Modifier = this then ShownByListElement

private data object ShownByListElement : ModifierNodeElement<ShownByListNode>() {
    override fun create() = ShownByListNode()

    override fun update(node: ShownByListNode) = Unit
}

private class ShownByListNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) = Unit
}
