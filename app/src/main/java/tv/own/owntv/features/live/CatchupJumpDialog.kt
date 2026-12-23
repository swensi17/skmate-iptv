package tv.own.owntv.features.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.core.live.CatchupJumps
import tv.own.owntv.R
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.format.rememberBestDateFormatter

/**
 * "Go back to…" — pick a point in a live channel's catch-up archive and start there.
 *
 * Rows are wall-clock times rather than "3 hours ago" on purpose: the user is looking for the news
 * that aired at 19:00, so a clock spares them the arithmetic, and it is what the guide-less catch-up
 * pickers on other TV players show. A row that lands on an earlier day carries its weekday, because
 * "19:00" alone cannot distinguish today from yesterday.
 *
 * Used by the Live TV long-press Catch-up dialog, when the channel has no guide and so no programmes to list.
 */
@Composable
internal fun CatchupJumpRows(
    offsetsSec: List<Int>,
    firstFocus: FocusRequester,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    // Last row: leave the suggestions behind and type an exact day + time. Null hides it.
    onChooseExact: (() -> Unit)? = null,
) {
    // One "now" for the whole list: recomputing per row would let the clock tick between rows and
    // print two different times for the same offset.
    val nowMs = remember { System.currentTimeMillis() }
    val zone = remember { java.util.TimeZone.getDefault() }
    val timeOnly = rememberBestDateFormatter("Hm")
    val withDay = rememberBestDateFormatter("EEEHm")
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(2.mpx)) {
        items(offsetsSec, key = { it }) { offset ->
            val at = CatchupJumps.instantFor(offset, nowMs)
            tv.own.owntv.ui.stage.StagePopupOption(
                title = if (CatchupJumps.crossesDay(offset, nowMs, zone)) withDay(at) else timeOnly(at),
                onClick = { onPick(offset) },
                modifier = if (offset == offsetsSec.first()) Modifier.focusRequester(firstFocus) else Modifier,
                leading = { tv.own.owntv.ui.stage.StagePopupIcon(tv.own.owntv.ui.components.OwnTVIcon.CATCHUP) },
            )
        }
        if (onChooseExact != null) item(key = "exact") {
            tv.own.owntv.ui.stage.StagePopupOption(
                title = stringResource(R.string.content_catchup_jump_exact), onClick = onChooseExact, chosen = true,
                leading = { tv.own.owntv.ui.stage.StagePopupIcon(tv.own.owntv.ui.components.OwnTVIcon.CLOCK) },
            )
        }
    }
}
