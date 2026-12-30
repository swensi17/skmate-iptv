@file:Suppress("FunctionNaming", "LongParameterList")

package tv.own.owntv.features.mobile.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.graphics.Color
import tv.own.owntv.ui.theme.DevicePerf

/** Under what is read over a picture: white words are clear on it whatever is shown. */
internal val PlayerShade = Color.Black.copy(alpha = 0.6f)

/** The second line of a title: a little back, and still clear on [PlayerShade] over a white picture. */
internal val PlayerQuiet = Color.White.copy(alpha = 0.85f)

/** The ground of a button in the middle, where the picture is left as it is. */
internal val RoundShade = Modifier.background(PlayerShade, CircleShape)

/**
 * The buttons over a picture. Only the strips at the [top] and the [bottom] are darkened, out to the edges of the
 * glass; the [middle] has nothing under it but the buttons' own grounds. With [hasFailed] there is no picture to see
 * and all of it is dark. In the light look the buttons are there at once.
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
    val isLight = DevicePerf.lite
    AnimatedVisibility(
        isShown,
        enter = if (isLight) EnterTransition.None else fadeIn(),
        exit = if (isLight) ExitTransition.None else fadeOut(),
    ) {
        val whole = if (hasFailed) Modifier.background(PlayerShade) else Modifier
        val strip = if (hasFailed) Modifier else Modifier.background(PlayerShade)
        Box(Modifier.fillMaxSize().then(whole)) {
            val over = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
            val under = insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            top(Modifier.align(Alignment.TopCenter).then(strip).windowInsetsPadding(over))
            if (!hasFailed) middle(Modifier.align(Alignment.Center).windowInsetsPadding(insets))
            bottom(Modifier.align(Alignment.BottomCenter).then(strip).windowInsetsPadding(under))
        }
    }
}
