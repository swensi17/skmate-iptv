package tv.own.owntv.ui.stage

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import tv.own.owntv.ui.theme.MotionPrefs

/**
 * How a row of cards goes one step along: a short glide of what is already laid out, a press on the way sends it on
 * from where it is. At once while a key is held and where nothing moves. A spring, for the list asks this for its next
 * place at every frame anew, from where it stands.
 */
internal fun stepMove(): AnimationSpec<Float> =
    if (MotionPrefs.layerMs(STEP_MS) > 0) spring(stiffness = STEP_STIFF) else snap()

/** Most of the way in 60 ms, all of it in 150. */
private const val STEP_STIFF = 4_000f
private const val STEP_MS = 120
