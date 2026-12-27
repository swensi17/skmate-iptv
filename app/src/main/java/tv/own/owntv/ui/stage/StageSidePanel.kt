package tv.own.owntv.ui.stage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.first
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/**
 * Android TV's system-style side panel: full height on the right, sliding in from the edge over a
 * dimmed screen and back out to it. Back or a tap beside it closes it. For short single-choice lists
 * (language); [content] is the list and gets `close`, which slides the panel out and then calls
 * [onDismiss] (call it instead of [onDismiss] after a choice, so every way out looks the same).
 */
@Composable
fun StageSidePanel(
    onDismiss: () -> Unit,
    title: String,
    subtitle: String? = null,
    width: Dp = 620.mpx,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    var closing by remember { mutableStateOf(false) }
    val dismiss by rememberUpdatedState(onDismiss)
    val close: () -> Unit = { if (!closing) { closing = true; shown.targetState = false } }
    LaunchedEffect(closing) {
        if (closing) {
            snapshotFlow { shown.isIdle && !shown.currentState }.first { it }
            dismiss()
        }
    }
    OwnTVPopup(onDismissRequest = close, dismissOnBackPress = true, stageLayout = true) {
        // The panel animates itself; the dialog window's own animation (a rise and fade) would fight it.
        val view = LocalView.current
        SideEffect {
            var parent = view.parent
            while (parent != null && parent !is DialogWindowProvider) parent = parent.parent
            (parent as? DialogWindowProvider)?.window?.setWindowAnimations(0)
        }
        val scrim by animateFloatAsState(if (shown.targetState) 1f else 0f, tween(tv.own.owntv.ui.theme.MotionPrefs.layerMs(PanelMs)), label = "panelScrim")
        Box(
            Modifier
                .fillMaxSize()
                // One flat fill: its alpha goes on the fill itself, no offscreen copy of the screen while it fades.
                .graphicsLayer {
                    alpha = scrim
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                }
                .background(PanelScrim),
        )
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { close() } }
                .trapAllFocusExit()
                .focusGroup(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            AnimatedVisibility(
                visibleState = shown,
                enter = slideInHorizontally(tween(tv.own.owntv.ui.theme.MotionPrefs.layerMs(PanelMs))) { it } + fadeIn(tween(tv.own.owntv.ui.theme.MotionPrefs.layerMs(PanelMs))),
                exit = slideOutHorizontally(tween(tv.own.owntv.ui.theme.MotionPrefs.layerMs(PanelMs))) { it } + fadeOut(tween(tv.own.owntv.ui.theme.MotionPrefs.layerMs(PanelMs))),
            ) {
                Column(
                    Modifier
                        .width(width)
                        .fillMaxHeight()
                        .background(if (tv.own.owntv.ui.theme.LocalStagePalette.current.isLight) Color.White else PanelFill)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(top = 48.mpx, bottom = ListFoot),
                ) {
                    // As the settings sheet: rows from edge to edge with its focus bar, text and title on one line.
                    sidePanelHeader(title, subtitle)
                    androidx.compose.runtime.CompositionLocalProvider(
                        tv.own.owntv.ui.theme.LocalInSettingsSheet provides true,
                    ) { content(close) }
                }
            }
        }
    }
}

/** The panel's title and the line under it, where its rows' text starts. */
@Composable
private fun sidePanelHeader(title: String, subtitle: String?) {
    Text(
        title, style = stageText(34, 800), color = StageColors.Text,
        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = SIDE_PANEL_INSET.mpx)
            .padding(bottom = if (subtitle == null) 24.mpx else 8.mpx),
    )
    if (subtitle != null) {
        Text(
            subtitle, style = stageText(17, 500), color = StageColors.Muted,
            maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = SIDE_PANEL_INSET.mpx).padding(bottom = 28.mpx),
        )
    }
}

private const val PanelMs = 240

/** Where text starts in a side panel, title and rows alike: the settings sheet's inset. */
const val SIDE_PANEL_INSET = 30
private val PanelFill get() = tv.own.owntv.ui.theme.DarkGround.fill(Color(0xFF1E2228))
private val PanelScrim = Color(0x8C000000)

/**
 * One choice in a [StageSidePanel]: icon, title and a line under it, the settings sheet's focus bar from edge to
 * edge; [danger] colours the title and icon red (Remove).
 */
@Composable
fun StageSidePanelOption(
    icon: tv.own.owntv.ui.components.OwnTVIcon,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    danger: Boolean = false,
) {
    StageSurface(
        onClick = onClick,
        radius = 0.mpx,
        focusStyle = StageFocus.FX,
        modifier = modifier.fillMaxWidth().heightIn(min = 76.mpx),
    ) {
        val tint = if (danger) StageColors.Danger else StageColors.Text
        Row(
            Modifier.fillMaxWidth().padding(horizontal = SIDE_PANEL_INSET.mpx, vertical = 12.mpx),
            horizontalArrangement = Arrangement.spacedBy(18.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tv.own.owntv.ui.components.OwnTVIcon(icon, tint, Modifier.size(textIcon(30.mpx)))
            Column(Modifier.weight(1f)) {
                Text(title, style = stageText(22, 700), color = tint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = stageText(15, 500), color = StageColors.Muted, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}
