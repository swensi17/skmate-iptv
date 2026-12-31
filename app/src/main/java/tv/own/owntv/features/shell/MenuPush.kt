package tv.own.owntv.features.shell

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.theme.MotionPrefs

/**
 * How far the open side menu has pushed the screen by now, on its way to [target]. Asked only while something is
 * placed or drawn: a step then moves layers, and nothing is composed anew.
 *
 * With animations off the screen moves in the same frame the menu appears; an animation of no length still landed a
 * frame late. A weak box moves it too, briefly.
 */
@Composable
internal fun rememberMenuPush(target: Dp): () -> Dp {
    val time = MotionPrefs.layerMs(MENU_PUSH_MS)
    val eased = animateDpAsState(target, tween(time, easing = FastOutSlowInEasing))
    val moves = time > 0
    val still = if (moves) 0.dp else target
    return remember(eased, moves, still) { { if (moves) eased.value else still } }
}

/** How long the side menu takes to move the screen aside. */
private const val MENU_PUSH_MS = 300
