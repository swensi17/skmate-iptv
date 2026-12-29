package tv.own.owntv.features.shell.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.features.shell.awayFromMenu
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageTool
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** The button over the player's channel list that opens the menu of how the list looks. */
@Stable
internal class PanelLook {
    val button = FocusRequester()
    var isOpen by mutableStateOf(false)
    var isFocused by mutableStateOf(false)

    /** The remote is over the list, not in it. */
    val isHere: Boolean get() = isOpen || isFocused

    /** ▼ goes back to the channel; there is nothing above the button or beside it. True: the key is taken. */
    fun take(e: KeyEvent, toList: () -> Unit): Boolean {
        val isDown = e.key == Key.DirectionDown
        if (isDown && e.type == KeyEventType.KeyDown) toList()
        return isDown || e.key == Key.DirectionUp || e.awayFromMenu
    }
}

/** Null over a list with no look of its own: the recently watched. */
internal val LocalPanelLook = compositionLocalOf<PanelLook?> { null }

/** The list's name and, at the end of its line, the button of [look]. */
@Composable
internal fun panelTitle(title: String, look: PanelLook?) = Row(
    Modifier.padding(start = INSET.mpx, end = END.mpx),
    horizontalArrangement = Arrangement.spacedBy(END.mpx),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        title, Modifier.weight(1f), style = stageText(TITLE, BOLD), color = tvBoxPanelColors().text, maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (look != null) {
        // Taken off the screen with the cursor on it, it is not told that the cursor went.
        DisposableEffect(look) { onDispose { look.isFocused = false } }
        StageTool(
            text = null, icon = OwnTVIcon.MORE, boxed = true, onClick = { look.isOpen = true }, height = TOOL.mpx,
            modifier = Modifier.focusRequester(look.button).onFocusChanged { look.isFocused = it.hasFocus },
        )
    }
}

private const val INSET = 28
private const val END = 16
private const val TOOL = 44
private const val TITLE = 24
private const val BOLD = 700
