@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.title

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx

/** One slow breath for all the empty places of a page. */
private val LocalWaitBreath = compositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }

/**
 * The places of what is still being asked for are kept from the first frame, so nothing moves when it comes. They are
 * drawn a moment later: a title asked for before answers at once, and nothing should blink then.
 */
@Composable
internal fun WaitBreath(waits: Boolean, content: @Composable () -> Unit) {
    val breath = remember { Animatable(0f) }
    LaunchedEffect(waits) {
        if (!waits) return@LaunchedEffect
        delay(QUIET_MS)
        breath.snapTo(1f)
        if (MotionPrefs.active && !DevicePerf.lite) {
            breath.animateTo(BREATH_LOW, infiniteRepeatable(tween(BREATH_MS, easing = FastOutSlowInEasing), RepeatMode.Reverse))
        }
    }
    CompositionLocalProvider(LocalWaitBreath provides breath.asState(), content = content)
}

/** An empty place, sized by [modifier] as what comes into it. */
@Composable
internal fun WaitBlock(modifier: Modifier, shape: Shape = RoundedCornerShape(4.mpx)) {
    val breath = LocalWaitBreath.current
    Box(modifier.graphicsLayer { alpha = breath.value }.background(StageColors.Ink.copy(alpha = BLOCK), shape))
}

/** How wide the marks to come are drawn: the first of them, the rating, may be [known] already. */
internal fun waitingMarks(known: Boolean): List<Int> = if (known) listOf(76, 150) else listOf(150, 76, 150)

/** No word about the title [id] yet; [answered] is the one the last word was about, and one is enough for good. */
@Composable
internal fun rememberWaits(id: Long, answered: Long?, asks: Boolean): Boolean {
    val told = remember(id) { booleanArrayOf(false) }
    if (answered == id) told[0] = true
    return asks && !told[0]
}

/** The lines of the plot to come. */
@Composable
internal fun WaitingPlot(line: Dp, gap: Dp, modifier: Modifier = Modifier) =
    Column(modifier.widthIn(max = 1240.mpx), Arrangement.spacedBy(gap)) {
        PLOT_WIDTHS.forEach { WaitBlock(Modifier.fillMaxWidth(it).height(line)) }
    }

/** The buttons of the lists to come. */
@Composable
internal fun WaitingLists() = Row(horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
    listOf(232, 268, 190).forEach { WaitBlock(Modifier.width(it.mpx).height(68.mpx), RoundedCornerShape(StageRadii.Button)) }
}

/** The faces to come, each [face] wide in a place of [place]. */
@Composable
internal fun WaitingCast(face: Dp, place: Dp, gap: Dp, name: Dp, modifier: Modifier = Modifier) =
    Row(
        modifier.fillMaxWidth().clipToBounds().wrapContentWidth(Alignment.Start, unbounded = true),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        repeat(FACES) {
            Column(Modifier.width(place), Arrangement.spacedBy(name), Alignment.CenterHorizontally) {
                WaitBlock(Modifier.size(face), CircleShape)
                WaitBlock(Modifier.width(face * NAME_SHARE).height(name))
            }
        }
    }

/** Under the first screen of a page on the TV. */
@Composable
internal fun WaitingPeople(edge: Dp) =
    WaitingCast(120.mpx, 176.mpx, 12.mpx, 18.mpx, Modifier.padding(start = edge - 12.mpx, top = 48.mpx, bottom = 56.mpx))

private val PLOT_WIDTHS = listOf(1f, 0.94f, 0.58f)
private const val BLOCK = 0.13f
private const val QUIET_MS = 120L
private const val BREATH_MS = 1100
private const val BREATH_LOW = 0.5f
private const val FACES = 7
private const val NAME_SHARE = 0.83f
