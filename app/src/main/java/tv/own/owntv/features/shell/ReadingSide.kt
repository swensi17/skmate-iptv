package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/** 1 where the screen reads from the left, -1 where it reads from the right: what a sideways shift is multiplied by. */
internal fun LayoutDirection.sign(): Float = if (this == LayoutDirection.Rtl) -1f else 1f

/**
 * Moves the content [by] so much away from the side the menu opens on. A plain shift always went right, and in Arabic,
 * where the menu is on the right, the screen slid under it. Read in the layer, so a step only redraws.
 */
@Composable
internal fun Modifier.pushedFromStart(by: () -> Dp): Modifier {
    val sign = LocalLayoutDirection.current.sign()
    return graphicsLayer { translationX = by().toPx() * sign }
}
