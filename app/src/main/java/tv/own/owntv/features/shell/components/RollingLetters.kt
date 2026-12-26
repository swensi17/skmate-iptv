package tv.own.owntv.features.shell.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.tv.material3.Text
import tv.own.owntv.ui.theme.MotionPrefs

/** [text] whose changed characters roll up into place, as the iPhone's counters do (the clock's digits). */
@Suppress("FunctionNaming")
@Composable
internal fun RollingText(text: String, style: TextStyle, color: Color) {
    if (!standsLetterByLetter(text)) {
        Letters(text, style, color)
        return
    }
    val time = MotionPrefs.dur(ROLL_MS)
    // The letters keep their order on a screen that is read from the right.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row {
            text.forEachIndexed { i, ch ->
                key(i) {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            val comes = slideInVertically(tween<IntOffset>(time)) { it } + fadeIn(tween(time))
                            val goes = slideOutVertically(tween<IntOffset>(time)) { -it } + fadeOut(tween(time))
                            comes togetherWith goes
                        },
                        label = "clockDigit",
                    ) { c -> Letters(c.toString(), style, color) }
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun Letters(text: String, style: TextStyle, color: Color) {
    Text(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/**
 * Whether [text] may be drawn letter by letter. Letters that join (Arabic, the scripts of India), signs that sit on the
 * letter before them, and text read from the right fall apart or turn round when each one is laid out on its own.
 */
internal fun standsLetterByLetter(text: String): Boolean = text.none { letter ->
    letter.code in FIRST_JOINING..LAST_JOINING || letter.isSurrogate() || Character.getType(letter) in MARKS
}

/** From Hebrew and Arabic to the end of the scripts of India and South-East Asia. */
private const val FIRST_JOINING = 0x0590
private const val LAST_JOINING = 0x109F

private val MARKS = setOf(
    Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt(),
)

private const val ROLL_MS = 420
