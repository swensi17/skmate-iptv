package tv.own.owntv.features.live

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
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.live.HistoryLimit
import tv.own.owntv.features.epg.GuideMenuHost
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageConfirm
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.theme.mpx

/** [HistoryMenu] on the profile's own list, from the channels screen and from Settings alike. */
@Suppress("FunctionNaming")
@Composable
internal fun HistoryMenuHost(vm: LiveViewModel = koinViewModel(), onDismiss: () -> Unit) {
    val limit by vm.historyLimit.collectAsStateWithLifecycle()
    HistoryMenu(limit = limit, onLimit = vm::setHistoryLimit, onClear = vm::clearHistory, onDismiss = onDismiss)
}

/** How many channels "Recently watched" shows now, as its settings row says it. */
@Composable
internal fun historyLimitText(vm: LiveViewModel = koinViewModel()): String {
    val limit by vm.historyLimit.collectAsStateWithLifecycle()
    return limitText(limit)
}

@Composable
private fun limitText(limit: Int): String =
    if (limit > HistoryLimit.ALL) "$limit" else stringResource(R.string.settings_customize_filter_all)

/** "Recently watched": how many channels the list shows (each OK takes the next number), and emptying it. */
@Suppress("FunctionNaming")
@Composable
internal fun HistoryMenu(limit: Int, onLimit: (Int) -> Unit, onClear: () -> Unit, onDismiss: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    if (confirming) {
        StageConfirm(
            title = stringResource(R.string.live_recent_clear_title),
            body = stringResource(R.string.live_recent_clear_body),
            confirm = stringResource(R.string.settings_yes_clear),
            onConfirm = { onClear(); onDismiss() },
            onCancel = onDismiss,
            focusCancel = true,
        )
        return
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    GuideMenuHost(x = MENU_X, top = MENU_TOP.mpx, width = MENU_W.mpx, onDismiss = onDismiss) {
        StageMenuHeader(title = stringResource(R.string.content_category_recently_watched), subtitle = null)
        StageMenuItem(
            text = stringResource(R.string.live_recent_limit),
            icon = OwnTVIcon.LIST,
            value = limitText(limit),
            onClick = { onLimit(HistoryLimit.next(limit)) },
            modifier = Modifier.focusRequester(focus),
        )
        StageMenuItem(
            text = stringResource(R.string.live_recent_clear), icon = OwnTVIcon.TRASH, onClick = { confirming = true },
        )
    }
}

private const val MENU_X = 420f
private const val MENU_TOP = 190
private const val MENU_W = 760
