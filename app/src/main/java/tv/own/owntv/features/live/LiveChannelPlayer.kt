package tv.own.owntv.features.live

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.theme.mpx

/** How a channel's own live player reads in its menu. */
internal fun channelPlayerLabel(choice: tv.own.owntv.player.LivePlayerChoice): Int = when (choice) {
    tv.own.owntv.player.LivePlayerChoice.AUTO -> R.string.settings_auto
    tv.own.owntv.player.LivePlayerChoice.VLC -> R.string.settings_live_player_vlc
    tv.own.owntv.player.LivePlayerChoice.SYSTEM -> R.string.settings_live_player_system
}

/** The same, and how much of VLC has come while the app still fetches it: the system player stands in. */
@Composable
internal fun livePlayerText(choice: tv.own.owntv.player.LivePlayerChoice): String {
    val name = stringResource(channelPlayerLabel(choice))
    val percent by tv.own.owntv.player.engine.VlcEngine.percent.collectAsStateWithLifecycle()
    return if (choice == tv.own.owntv.player.LivePlayerChoice.VLC && percent != null) "$name · $percent%" else name
}

/** Every choice in its order, for a list to pick from. */
@Composable
internal fun livePlayerTexts(): List<String> = tv.own.owntv.player.LivePlayerChoice.entries.map { livePlayerText(it) }

/** Auto, VLC or the system player for one channel, in the menu's place. */
@Suppress("FunctionNaming")
@Composable
internal fun ChannelPlayerPicker(
    current: tv.own.owntv.player.LivePlayerChoice,
    onPick: (tv.own.owntv.player.LivePlayerChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.activity.compose.BackHandler { onDismiss() }
    tv.own.owntv.ui.components.OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true) {
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().background(tv.own.owntv.ui.theme.StageColors.Scrim),
            contentAlignment = Alignment.Center,
        ) {
            tv.own.owntv.ui.stage.StageMenu(Modifier.width(PLAYER_PICKER_WIDTH.mpx).trapAllFocusExit().focusGroup()) {
                tv.own.owntv.ui.stage.StageMenuHeader(
                    title = stringResource(R.string.settings_live_player_choice),
                    subtitle = stringResource(R.string.menu_line_player),
                )
                tv.own.owntv.player.LivePlayerChoice.entries.forEach { choice ->
                    tv.own.owntv.ui.stage.StageMenuItem(
                        text = livePlayerText(choice),
                        checked = choice == current,
                        onClick = { onPick(choice) },
                        modifier = if (choice == current) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}

private const val PLAYER_PICKER_WIDTH = 560

/** The row next to [at] that stays after hiding a channel called [name]: its copies under the same name go too. */
internal fun hiddenNeighbour(rows: List<ChannelEntity>, at: Int, name: String): ChannelEntity? =
    if (at < 0) {
        null
    } else {
        ((at + 1 until rows.size).asSequence() + (at - 1 downTo 0).asSequence())
            .map { rows[it] }
            .firstOrNull { it.name != name }
    }
