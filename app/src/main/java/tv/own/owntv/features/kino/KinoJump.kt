@file:Suppress("FunctionNaming")

package tv.own.owntv.features.kino

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.R
import tv.own.owntv.features.shell.TvBoxNav
import tv.own.owntv.features.shell.components.VOD_TOOL_H
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.FocusBarShape
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent

/** Where a long list is jumped to. */
internal enum class KinoJump(val icon: OwnTVIcon, @get:StringRes val title: Int) {
    START(OwnTVIcon.TO_START, R.string.kino_to_start),
    MIDDLE(OwnTVIcon.TO_MIDDLE, R.string.kino_to_middle),
    END(OwnTVIcon.TO_END, R.string.kino_to_end),
    ;

    /** The card of [all] it leads to. */
    fun of(all: Int): Int = when (this) {
        START -> 0
        MIDDLE -> all / 2
        END -> (all - 1).coerceAtLeast(0)
    }
}

/** The list is long enough to be jumped through. */
internal val KinoView.isLong: Boolean get() = (grid?.size ?: 0) > LONG

/** Goes there; a channel is read whole for its middle and its end first. False: it did not come. */
internal suspend fun KinoViewModel.jump(to: KinoJump): Boolean {
    val all = grid(isWhole = to != KinoJump.START)?.size ?: return false
    // The page may not have the clips yet that have just come.
    withTimeoutOrNull(DRAWN_MS) { snapshotFlow { place.grid.layoutInfo.totalItemsCount }.first { it >= all } }
    place.grid.scrollToItem(to.of(all))
    return true
}

/** The cursor goes along: on the last card at the end, else on the first of the upper row. */
private suspend fun KinoPlace.stand(to: KinoJump) {
    withFrameNanos { }
    val seen = grid.layoutInfo.visibleItemsInfo
    val card = if (to == KinoJump.END) seen.lastOrNull { it.key != AGAIN } else seen.firstOrNull { it.offset.y >= 0 }
    at = "$GRID|${card?.key ?: return}"
    land()
}

/** To the beginning, the middle and the end of a long list: one key of three parts. */
@Composable
internal fun KinoJumps(vm: KinoViewModel, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val shape = remember { if (TvBoxNav) FocusBarShape else RoundedCornerShape(StageRadii.Tool) }
    Row(modifier.background(StageColors.ControlFill, shape).focusGroup()) {
        KinoJump.entries.forEach { to ->
            val word = stringResource(to.title)
            StageSurface(
                { scope.launch { if (vm.jump(to)) vm.place.stand(to) } }, StageRadii.Tool,
                Modifier.size(JUMP_WIDE.mpx, VOD_TOOL_H.mpx).semantics { contentDescription = word },
                contentAlignment = Alignment.Center,
            ) { focused ->
                // On the grey of the key its focus is a shade lighter, as that of the tools beside it.
                if (focused && TvBoxNav) {
                    Box(Modifier.matchParentSize().background(StageColors.Text.copy(alpha = 0.09f), FocusBarShape))
                }
                OwnTVIcon(to.icon, if (focused) stageAccent.onAccent else StageColors.Text, Modifier.size(24.mpx))
            }
        }
    }
}

/** The button under a channel whose next page did not come. */
internal const val AGAIN = "again"
private const val LONG = 40
private const val JUMP_WIDE = 56
internal const val JUMPS_WIDE = JUMP_WIDE * 3
private const val DRAWN_MS = 1_000L
