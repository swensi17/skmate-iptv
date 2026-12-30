@file:Suppress("FunctionNaming")

package tv.own.owntv.features.kino

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import tv.own.owntv.features.shell.overMiniPlayer
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.stage.LocalSheetEditorInset
import tv.own.owntv.ui.stage.StageLazyMenu
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx

/** The list of a filter over the page. */
@Composable
internal fun KinoMenu(vm: KinoViewModel, ask: KinoAsk, view: KinoView, onSetUp: () -> Unit, onClose: () -> Unit) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val off by vm.off.collectAsStateWithLifecycle()
    var values by remember(ask) { mutableStateOf<List<Any>?>(null) }
    LaunchedEffect(ask) { values = vm.offered { kinoValues(ask, it, view.pick.from) } }
    val options = kinoOptions(ask, view, values ?: return, lists, off.orEmpty())
    val chosen = options.indexOfFirst { it.isChosen }.coerceAtLeast(0)
    val across = menuColumns(options.size)
    // The heading is the list's first row; a few options stand above the chosen one.
    val rows = rememberLazyListState((chosen / across + 1 - MENU_ABOVE).coerceAtLeast(0))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The row is laid out a frame or two after the menu opens, and takes no focus before that.
        repeat(MENU_TRIES) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    OwnTVPopup(onDismissRequest = onClose, stageLayout = true) {
        BackHandler(onBack = onClose)
        Box(Modifier.fillMaxSize().overMiniPlayer().background(StageColors.Scrim), Alignment.Center) {
            val line: @Composable (Int, Modifier) -> Unit = { i, modifier ->
                val option = options[i]
                StageMenuItem(
                    option.text, checked = option.isChosen,
                    modifier = if (i == chosen) modifier.focusRequester(focus) else modifier,
                    onClick = {
                        if (option.pick == null) onSetUp() else vm.choose(option.pick)
                        onClose()
                    },
                )
            }
            val wide = if (across > 1) MENU_TWO else MENU_WIDE
            StageLazyMenu(rows, Modifier.width(wide.mpx).trapAllFocusExit().focusGroup()) {
                item { StageMenuHeader(title = stringResource(ask.title), subtitle = null) }
                if (across == 1) items(options.size) { line(it, Modifier) } else menuPairs(options.size, line)
            }
        }
    }
}

/** Two lines beside each other: they end inside the card, not at its edges. */
private fun LazyListScope.menuPairs(count: Int, line: @Composable (Int, Modifier) -> Unit) {
    items((count + 1) / 2) { row ->
        CompositionLocalProvider(LocalSheetEditorInset provides 0.mpx) {
            Row(horizontalArrangement = Arrangement.spacedBy(MENU_GAP.mpx)) {
                line(row * 2, Modifier.weight(1f))
                if (row * 2 + 1 < count) line(row * 2 + 1, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            }
        }
    }
    item { Spacer(Modifier.height(MENU_FOOT.mpx)) }
}

/** A long list stands in two columns: it is seen whole, and the last line is not far. */
internal fun menuColumns(options: Int): Int = if (options > MENU_ONE) 2 else 1

private const val MENU_WIDE = 560
private const val MENU_TWO = 860
private const val MENU_ONE = 7
private const val MENU_GAP = 10
private const val MENU_FOOT = 16
private const val MENU_ABOVE = 3
private const val MENU_TRIES = 10
