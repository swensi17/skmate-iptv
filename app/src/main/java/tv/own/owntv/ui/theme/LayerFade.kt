package tv.own.owntv.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

/** A large panel fades beside its slide only where everything moves: in the light look it only slides. */
internal fun panelFadeIn(baseMs: Int): EnterTransition =
    if (MotionPrefs.active) fadeIn(tween(MotionPrefs.ms(baseMs))) else EnterTransition.None

internal fun panelFadeOut(baseMs: Int): ExitTransition =
    if (MotionPrefs.active) fadeOut(tween(MotionPrefs.ms(baseMs))) else ExitTransition.None
