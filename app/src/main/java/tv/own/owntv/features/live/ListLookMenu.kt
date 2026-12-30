@file:Suppress("FunctionNaming")

package tv.own.owntv.features.live

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.live.forLive
import tv.own.owntv.core.settings.LiveStageWidths
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.epg.GuideMenuHost
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.theme.ChannelViewPrefs
import tv.own.owntv.ui.theme.mpx

/** A page of the menu of how a channel list looks. */
internal enum class LookStep { MAIN, SORT, ROWS, WINDOW }

/** The part of the row the window beside the list takes, in percent; the widths of the panels set it finer. */
internal enum class PreviewSize(val share: Int, @StringRes val label: Int) {
    NORMAL(HALF, R.string.live_look_window_normal),
    LARGE(MORE_THAN_HALF, R.string.live_look_window_large),
    HUGE(MOST, R.string.live_look_window_huge),
    ;

    /** [saved] with the window this large; the categories keep their width. */
    fun into(saved: LiveStageWidths?): LiveStageWidths =
        (saved ?: LiveStageWidths.DEFAULT).copy(list = WHOLE - share, preview = share)

    companion object {
        private const val WHOLE = 100

        /** The one nearest to the widths in use; null: the design's own. */
        fun of(widths: LiveStageWidths?): PreviewSize {
            val share = widths?.preview?.takeIf { it > 0 } ?: NORMAL.share
            return entries.minBy { kotlin.math.abs(it.share - share) }
        }
    }
}

/** The order, the number of channels on screen and the window: kept once, for both lists. */
internal class ListLook(
    val sort: SortMode,
    val onSort: (SortMode) -> Unit,
    /** Null where the window's size is not the viewer's to set. */
    val window: PreviewSize?,
    val onWindow: (PreviewSize) -> Unit,
)

@Composable
internal fun rememberListLook(vm: LiveViewModel, hasWindow: Boolean): ListLook {
    val sort by vm.sortMode.collectAsStateWithLifecycle()
    val window by vm.previewSize.collectAsStateWithLifecycle()
    return remember(vm, sort, window, hasWindow) {
        ListLook(sort.forLive(), vm::setSort, window.takeIf { hasWindow }, vm::setPreviewSize)
    }
}

/** What a menu of either list says of its rows and its window: each with its value now. */
@Composable
internal fun lookItems(look: ListLook, modifier: Modifier, onStep: (LookStep) -> Unit) {
    StageMenuItem(
        text = stringResource(R.string.live_look_rows), icon = OwnTVIcon.LIST, value = rowsText(ChannelViewPrefs.rows),
        onClick = { onStep(LookStep.ROWS) }, modifier = modifier,
    )
    look.window?.let {
        StageMenuItem(
            text = stringResource(R.string.live_look_window), icon = OwnTVIcon.LIVE_TV,
            value = stringResource(it.label),
            onClick = { onStep(LookStep.WINDOW) },
        )
    }
}

/** The menu of a channel list, opened on the page [start]; a choice is seen at once and closes it, as Back does. */
@Composable
internal fun ListLookMenu(look: ListLook, start: LookStep, onDismiss: () -> Unit) {
    var step by remember { mutableStateOf(start) }
    val top = MENU_TOP.mpx
    when (step) {
        LookStep.SORT -> LiveSortMenu(look.sort, MENU_LEFT, top, look.onSort, onDismiss)
        LookStep.ROWS -> choices(
            R.string.live_look_rows, ChannelViewPrefs.rowChoices.toList(), ChannelViewPrefs.rows,
            { rowsText(it) },
            { ChannelViewPrefs.chooseRows(it) }, onDismiss,
        )
        LookStep.WINDOW -> choices(
            R.string.live_look_window, PreviewSize.entries, look.window,
            { stringResource(it.label) }, look.onWindow, onDismiss,
        )
        LookStep.MAIN -> {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            GuideMenuHost(x = MENU_LEFT, top = top, width = MENU_WIDTH.mpx, onDismiss = onDismiss) {
                StageMenuHeader(title = stringResource(R.string.live_look_title), subtitle = null)
                StageMenuItem(
                    text = stringResource(R.string.live_sort_title), icon = OwnTVIcon.SORT,
                    value = stringResource(liveSortName(look.sort)), onClick = { step = LookStep.SORT },
                    modifier = Modifier.focusRequester(focus),
                )
                lookItems(look, Modifier) { step = it }
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun <T> choices(
    @StringRes title: Int,
    all: List<T>,
    now: T?,
    text: @Composable (T) -> String,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    GuideMenuHost(x = MENU_LEFT, top = MENU_TOP.mpx, width = MENU_WIDTH.mpx, onDismiss = onDismiss) {
        StageMenuHeader(title = stringResource(title), subtitle = null)
        all.forEach { one ->
            StageMenuItem(
                text = text(one), checked = one == now,
                onClick = {
                    onPick(one)
                    onDismiss()
                },
                modifier = if (one == now) Modifier.focusRequester(focus) else Modifier,
            )
        }
    }
}

@Composable
private fun rowsText(rows: Int): String =
    if (rows == 0) stringResource(R.string.live_look_rows_auto) else rows.toString()

private const val HALF = 50
private const val MORE_THAN_HALF = 60
private const val MOST = 70
private const val MENU_LEFT = 420f
private const val MENU_TOP = 190
private const val MENU_WIDTH = 560
