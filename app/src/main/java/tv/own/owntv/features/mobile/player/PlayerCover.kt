@file:Suppress("FunctionNaming", "LongParameterList")

package tv.own.owntv.features.mobile.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import tv.own.owntv.ui.theme.MotionPrefs

/** Under what is read over a picture: white words are clear on it whatever is shown. */
internal val PlayerShade = Color.Black.copy(alpha = 0.6f)

/** The second line of a title: a little back, and still clear on [PlayerShade] over a white picture. */
internal val PlayerQuiet = Color.White.copy(alpha = 0.85f)

/** The ground of a button in the middle, where the picture is left as it is. */
internal val RoundShade = Modifier.background(PlayerShade, CircleShape)

/**
 * The buttons over a picture. Only the strips at the [top] and the [bottom] are darkened, out to the edges of the
 * glass; the [middle] has nothing under it but the buttons' own grounds. The strips come in from their edges, so no
 * layer lies over the whole picture. With [hasFailed] there is no picture to see and all of it is dark.
 */
@Composable
internal fun PlayerCover(
    isShown: Boolean,
    insets: WindowInsets,
    top: @Composable (Modifier) -> Unit,
    middle: @Composable (Modifier) -> Unit,
    bottom: @Composable (Modifier) -> Unit,
    hasFailed: Boolean = false,
) {
    AnimatedVisibility(isShown, enter = EnterTransition.None, exit = ExitTransition.None) {
        val shown = transition.animateFloat(
            { tween(MotionPrefs.partMs(MotionPrefs.Part.PLAYER, COMES_MS)) }, label = "buttons",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val whole = if (hasFailed) Modifier.background(PlayerShade) else Modifier
        val strip = if (hasFailed) Modifier else Modifier.background(PlayerShade)
        Box(Modifier.fillMaxSize().clipToBounds().then(whole)) {
            val over = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
            val under = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            val fromTop = Modifier.graphicsLayer { translationY = (shown.value - 1f) * size.height }
            val fromFoot = Modifier.graphicsLayer { translationY = (1f - shown.value) * size.height }
            val melts = Modifier.graphicsLayer { alpha = shown.value }
            top(Modifier.align(Alignment.TopCenter).then(fromTop).then(strip).windowInsetsPadding(over))
            if (!hasFailed) middle(Modifier.align(Alignment.Center).then(melts).windowInsetsPadding(insets))
            bottom(Modifier.align(Alignment.BottomCenter).then(fromFoot).then(strip).windowInsetsPadding(under))
        }
    }
}

private const val COMES_MS = 150
