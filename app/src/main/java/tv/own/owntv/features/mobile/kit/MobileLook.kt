package tv.own.owntv.features.mobile.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.MotionPrefs

/** A line along the top edge or, with [atTop] off, the bottom one: it parts a plate from what is behind it. */
@Composable
internal fun Modifier.edgeLine(atTop: Boolean): Modifier {
    val ink = edgeInk
    return drawWithContent {
        drawContent()
        val thick = 1.dp.toPx()
        drawRect(ink, Offset(0f, if (atTop) 0f else size.height - thick), Size(size.width, thick))
    }
}

internal val edgeInk: Color @Composable get() = LocalStagePalette.current.ink.copy(alpha = EDGE_LINE)

private const val EDGE_LINE = 0.16f

/** What lies over a page, and whether it hides all of it: then the page under it is not drawn. */
@Stable
internal class PageCover {
    private var rests by mutableStateOf<(() -> Boolean)?>(null)

    /** Asked while drawing, so the page is back in the very frame the cover begins to move. */
    val isWhole: Boolean by derivedStateOf { rests?.invoke() == true }

    fun lies(isStill: () -> Boolean) {
        rests = isStill
    }

    fun gone() {
        rests = null
    }
}

/** Not drawn while [isHidden]; it stays where it is, with its list as it was read. */
internal fun Modifier.drawnUnless(isHidden: () -> Boolean): Modifier =
    drawWithContent { if (!isHidden()) drawContent() }

/**
 * A share that goes to [target] in [ms], to be read while drawing. The time is asked for only when it starts to move:
 * the watch over dropped frames takes every such question for a motion.
 */
@Composable
internal fun movingShare(target: Float, part: MotionPrefs.Part, ms: Int): State<Float> {
    val share = remember { Animatable(target) }
    LaunchedEffect(target) { if (share.value != target) share.animateTo(target, tween(MotionPrefs.partMs(part, ms))) }
    return share.asState()
}
