package tv.own.owntv.ui.components

import androidx.annotation.RawRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import tv.own.owntv.ui.theme.MotionPrefs

/**
 * A drawing from [file] that stands at [stillAt], a part of its length. With [isMoving] it goes once round from there
 * and comes back to the same picture, only where everything moves ([MotionPrefs.active]). It never loops: each step
 * redraws the screen, also one that hides it.
 */
@Suppress("FunctionNaming")
@Composable
internal fun LottieStill(
    @RawRes file: Int,
    stillAt: Float,
    isMoving: Boolean,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(file))
    val round = remember { Animatable(0f) }
    val moves = isMoving && MotionPrefs.active
    LaunchedEffect(composition, moves) {
        round.snapTo(0f)
        val length = composition?.duration ?: return@LaunchedEffect
        if (moves) round.animateTo(1f, tween(length.toInt(), easing = LinearEasing))
    }
    LottieAnimation(
        composition = composition,
        progress = { (stillAt + round.value) % 1f },
        contentScale = contentScale,
        modifier = modifier,
    )
}
