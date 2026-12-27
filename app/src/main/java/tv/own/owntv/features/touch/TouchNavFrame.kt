@file:Suppress("FunctionNaming")

package tv.own.owntv.features.touch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlin.math.abs
import kotlinx.coroutines.delay
import tv.own.owntv.MainActivity
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

private val StripWidth = 84.dp
private val ButtonSize = 68.dp
private const val DISPLAY_BASE_DPI = 160f

/** How long the buttons stay over a full-screen picture after the last touch. */
private const val OVER_PICTURE_MS = 4_000L

/** [content] with the finger's buttons beside it, or over it while the picture is [full] screen. */
@Composable
internal fun TouchNavFrame(full: Boolean, content: @Composable () -> Unit) {
    val on = TouchNav.finger && TouchNav.actions != null
    // The buttons are for a finger, whatever size the viewer gave the interface itself.
    val real = Density(LocalConfiguration.current.densityDpi / DISPLAY_BASE_DPI)
    val beside = with(LocalDensity.current) { with(real) { StripWidth.toPx() }.toDp() }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(start = if (on && !full) beside else 0.dp).sideSwipe(full)) { content() }
        CompositionLocalProvider(LocalDensity provides real) {
            when {
                !on -> Unit
                full -> OverPicture(Modifier.align(Alignment.TopCenter))
                else -> Column(
                    Modifier.align(Alignment.CenterStart).fillMaxHeight().width(StripWidth).background(StageColors.Ink.copy(alpha = 0.04f)),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { Buttons(LocalStagePalette.current.text) }
            }
        }
    }
}

@Composable
private fun OverPicture(modifier: Modifier) {
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(TouchNav.touches) {
        shown = true
        delay(OVER_PICTURE_MS)
        shown = false
    }
    if (!shown) return
    Row(
        modifier.padding(top = 20.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xCC16181A)).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { Buttons(Color.White) }
}

@Composable
private fun Buttons(ink: Color) {
    val activity = MainActivity.from(LocalContext.current)
    TouchButton(OwnTVIcon.MENU, stringResource(R.string.content_key_menu), ink) { TouchNav.actions?.menu?.invoke() }
    TouchButton(OwnTVIcon.BACK, stringResource(R.string.common_back), ink) { activity?.let(TouchNav::back) }
    TouchButton(OwnTVIcon.GEAR, stringResource(R.string.common_nav_settings), ink) { TouchNav.actions?.settings?.invoke() }
}

/** Never takes the focus: the screen beside it keeps its place for Back and for the remote. */
@Composable
private fun TouchButton(icon: OwnTVIcon, label: String, ink: Color, onClick: () -> Unit) {
    Column(
        Modifier.size(ButtonSize).focusProperties { canFocus = false }.clip(RoundedCornerShape(16.dp))
            .background(ink.copy(alpha = 0.08f))
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OwnTVIcon(icon, ink, Modifier.size(24.dp))
        Text(
            label, Modifier.padding(horizontal = 4.dp), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
        )
    }
}

/**
 * A swipe across the screen: away from the start side it opens the groups of the channel list, or the menu; back
 * towards it closes them. It may start anywhere, because the very edge belongs to the system.
 */
@Composable
private fun Modifier.sideSwipe(full: Boolean): Modifier {
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    return pointerInput(full, towardsEnd) {
        val far = 64.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (full || down.type != PointerType.Touch) return@awaitEachGesture
            var moved = Offset.Zero
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                // A list being scrolled, or a line being dragged, has the finger.
                if (!change.pressed || (change.isConsumed && moved != Offset.Zero)) break
                moved += change.positionChange()
                if (abs(moved.x) < far || abs(moved.x) < 2 * abs(moved.y)) continue
                change.consume()
                if (moved.x * towardsEnd > 0) (TouchNav.openGroups ?: TouchNav.actions?.menu)?.invoke()
                else TouchNav.actions?.closeSide?.invoke()
                break
            }
        }
    }
}
