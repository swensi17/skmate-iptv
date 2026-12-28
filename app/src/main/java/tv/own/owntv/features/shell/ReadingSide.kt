package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection

/** Whether the language on screen reads from the right; set with the language, read by the remote's side keys. */
internal object ReadingSide {
    @Volatile
    var fromRight = false
}

/**
 * The key as the screen lies: Left is the side the menu opens on, Right the way deeper. In Arabic the screen is
 * mirrored, and the key pointing at the menu opened the programme on the other side.
 */
internal val KeyEvent.sideKey: Key get() = sideKey(key, ReadingSide.fromRight)

/** The side key that leads to the menu was pressed. */
internal val KeyEvent.towardsMenu: Boolean get() = type == KeyEventType.KeyDown && sideKey == Key.DirectionLeft

/** The side key that leads away from the menu was pressed. */
internal val KeyEvent.awayFromMenu: Boolean get() = type == KeyEventType.KeyDown && sideKey == Key.DirectionRight

/** ▲ went down, the first time or held. */
internal val KeyEvent.isUpPress: Boolean get() = type == KeyEventType.KeyDown && key == Key.DirectionUp

internal fun sideKey(key: Key, fromRight: Boolean): Key = when {
    !fromRight -> key
    key == Key.DirectionLeft -> Key.DirectionRight
    key == Key.DirectionRight -> Key.DirectionLeft
    else -> key
}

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

/** Where from the left something [width] wide lies that starts [start] into the line of a screen [across] wide. */
internal fun LayoutDirection.leftOf(start: Float, width: Float, across: Float): Float =
    if (this == LayoutDirection.Rtl) across - start - width else start

/** Slides the content by [part] of its width out over the end of the line, where the settings sheet comes from. */
@Composable
internal fun Modifier.slidOverEnd(part: () -> Float): Modifier {
    val sign = LocalLayoutDirection.current.sign()
    return graphicsLayer { translationX = part() * size.width * sign }
}
