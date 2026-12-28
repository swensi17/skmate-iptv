@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlin.math.roundToInt
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

private const val STEPS = 10
private const val WHOLE = 100

/** Where along the line a finger is, 0..1 from its beginning. */
internal fun sliderShare(x: Float, width: Int, rtl: Boolean): Float {
    if (width <= 0) return 0f
    val share = (x / width).coerceIn(0f, 1f)
    return if (rtl) 1f - share else share
}

/** A level from 0 to 1 on a line of its own. [onMove] follows the finger, [onDone] comes when it lifts. */
@Composable
internal fun MobileSlider(icon: OwnTVIcon, label: String, value: Float, onMove: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val feel = rememberTouch()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val at by rememberUpdatedState(value)
    val move by rememberUpdatedState(onMove)
    val done by rememberUpdatedState(onDone)
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        OwnTVIcon(icon, StageColors.Text, Modifier.size(24.dp))
        val ink = StageColors.Ink.copy(alpha = 0.14f)
        val accent = mobileAccent
        Box(
            Modifier.weight(1f).padding(horizontal = 16.dp).height(48.dp)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                    setProgress { target -> move(target.coerceIn(0f, 1f)); done(); true }
                }
                .pointerInput(rtl) {
                    // A finger that only scrolls the page leaves the level alone.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val aim = { x: Float ->
                            val to = sliderShare(x, size.width, rtl)
                            if ((to * STEPS).roundToInt() != (at * STEPS).roundToInt()) feel(MobileHaptics.TICK)
                            move(to)
                        }
                        val taken = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume(); aim(change.position.x) }
                        if (taken != null) {
                            horizontalDrag(taken.id) { change -> change.consume(); aim(change.position.x) }
                            done()
                        } else if (currentEvent.changes.none { it.pressed || it.isConsumed }) {
                            aim(down.position.x)
                            done()
                        }
                    }
                }
                .drawBehind {
                    val thick = 6.dp.toPx()
                    val top = (size.height - thick) / 2
                    val end = size.width * value.coerceIn(0f, 1f)
                    drawRoundRect(ink, Offset(0f, top), Size(size.width, thick), CornerRadius(thick / 2))
                    drawRoundRect(accent, Offset(if (rtl) size.width - end else 0f, top), Size(end, thick), CornerRadius(thick / 2))
                    drawCircle(accent, 11.dp.toPx(), Offset(if (rtl) size.width - end else end, size.height / 2))
                },
        )
        Text(
            stringResource(R.string.common_percent, (value * WHOLE).roundToInt()), style = MobileType.Line, color = StageColors.Muted, textAlign = TextAlign.End, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.width(44.dp),
        )
    }
}
