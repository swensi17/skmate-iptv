package tv.own.owntv.features.touch

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx

/**
 * Back for a mouse on a page that takes the whole screen: there is nothing beside it to press. Seen only while the
 * mouse is in use, and never given the focus. A finger has its own buttons beside the screen ([TouchNavFrame]).
 */
@Suppress("FunctionNaming")
@Composable
internal fun CursorBack(modifier: Modifier = Modifier) {
    if (!TouchNav.cursor || TouchNav.buttons) return
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val label = stringResource(R.string.common_back)
    val touch = remember { MutableInteractionSource() }
    val over by touch.collectIsHoveredAsState()
    val pressed by touch.collectIsPressedAsState()
    val fill = when {
        pressed -> PRESSED_ALPHA
        over -> OVER_ALPHA
        else -> 0f
    }
    Box(
        modifier.size(SIZE.mpx).focusProperties { canFocus = false }.clip(RoundedCornerShape(RADIUS.mpx))
            .background(StageColors.Ink.copy(alpha = fill))
            .semantics { contentDescription = label }
            .clickable(touch, null, role = Role.Button) { back?.onBackPressed() },
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(OwnTVIcon.BACK, StageColors.Text, Modifier.size(ICON.mpx))
    }
}

private const val SIZE = 56
private const val ICON = 28
private const val RADIUS = 4
private const val OVER_ALPHA = 0.06f
private const val PRESSED_ALPHA = 0.12f
