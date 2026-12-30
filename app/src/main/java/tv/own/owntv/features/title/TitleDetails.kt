@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.title

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.TextLines
import tv.own.owntv.ui.stage.chosenFocusRing
import tv.own.owntv.ui.stage.roomFor
import tv.own.owntv.ui.stage.wholePart
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/**
 * What else is known, from [edge] on: the plot, the facts, the lists and the people. The last are a row of their own, so
 * that their photos are asked for only when it comes on screen. [onEnter]: the cursor came down here.
 */
internal fun LazyListScope.titleDetails(ui: TitleUi, edge: Dp, more: MoreUi?, onEnter: () -> Unit) {
    if (ui.hasDetails || ui.waits) known(ui, edge, more, onEnter)
    if (more != null) moreStrips(more, edge, Modifier.onEnter(onEnter))
}

private fun LazyListScope.known(ui: TitleUi, edge: Dp, more: MoreUi?, onEnter: () -> Unit) {
    item(key = "about") {
        Column(Modifier.onEnter(onEnter).padding(start = edge, end = edge, top = 44.mpx)) {
            Text(stringResource(R.string.title_details), Modifier.wholePart(), style = stageText(36, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val plot = ui.fullPlot
            if (plot != null) {
                Plot(plot)
            } else if (ui.waits) {
                WaitingPlot(24.mpx, 18.mpx, Modifier.padding(vertical = 18.mpx))
            }
        }
    }
    if (ui.waits || ui.facts.isNotEmpty() || ui.lists.isNotEmpty()) {
        item(key = "facts") {
            Column(Modifier.onEnter(onEnter).padding(start = edge, end = edge, top = 14.mpx), verticalArrangement = Arrangement.spacedBy(28.mpx)) {
                if (ui.waits) {
                    WaitingLists()
                } else {
                    Facts(ui.facts)
                    Lists(ui.lists)
                }
            }
        }
    }
    if (ui.cast.isEmpty() && ui.waits) item(key = CAST) { WaitingPeople(edge) }
    if (ui.cast.isNotEmpty()) item(key = CAST) { Cast(ui.cast, edge, more?.takeIf { it.hasActors }, Modifier.onEnter(onEnter)) }
}

private fun Modifier.onEnter(action: () -> Unit): Modifier = onFocusChanged { if (it.hasFocus) action() }

/** As wide as the page. A plot longer than the room it has unfolds with OK. */
@Composable
private fun Plot(text: String) {
    var open by remember(text) { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    val lines = remember { TextLines() }
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    Text(
        text,
        Modifier.offset(x = -PLOT_EDGE.mpx).fillMaxWidth()
            .background(if (focused) StageColors.Ink.copy(alpha = HELD) else StageColors.Ink.copy(alpha = 0f), RoundedCornerShape(4.mpx))
            .chosenFocusRing(focused, 4.mpx)
            .clickable(touch, indication = null) { if (cut) open = !open }
            .padding(horizontal = PLOT_EDGE.mpx, vertical = 12.mpx).wholePart(lines),
        style = stageText(24, 400).copy(lineHeight = 1.5.em), color = StageColors.Body,
        maxLines = if (open) Int.MAX_VALUE else PLOT_LINES, overflow = TextOverflow.Ellipsis,
        onTextLayout = { lines.take(it); if (!open) cut = it.hasVisualOverflow },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(facts: List<Pair<Int, String>>) {
    if (facts.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(88.mpx), verticalArrangement = Arrangement.spacedBy(20.mpx)) {
        facts.forEach { (name, value) ->
            Column(Modifier.wholePart().widthIn(max = 640.mpx), verticalArrangement = Arrangement.spacedBy(6.mpx)) {
                Text(stringResource(name), style = stageText(20, 600), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = stageText(24, 700), color = StageColors.Text)
            }
        }
    }
}

/** The name and, on a plate of its own, how many are in it. */
@Composable
private fun ListButton(name: String, count: Int, modifier: Modifier, onClick: () -> Unit) = StageSurface(
    onClick, StageRadii.Button, modifier.height(roomFor(68.mpx, 24.mpxSp)), StageFocus.PRIMARY,
    idle = Modifier.background(StageColors.ControlFill, RoundedCornerShape(StageRadii.Button)),
) { focused ->
    val ink = if (focused) stageAccent.onAccent else StageColors.Text
    Row(
        Modifier.padding(start = 26.mpx, end = 8.mpx),
        horizontalArrangement = Arrangement.spacedBy(20.mpx), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = stageText(24, 600), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(
            Modifier.defaultMinSize(minWidth = 52.mpx, minHeight = 52.mpx)
                .background(if (focused) ink.copy(alpha = 0.12f) else ink, RoundedCornerShape(4.mpx)).padding(horizontal = 10.mpx),
            contentAlignment = Alignment.Center,
        ) { Text(count.toString(), style = stageText(24, 800), color = if (focused) ink else titlePageColor, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/**
 * A button for each list; OK unfolds it under the row, OK again folds it. One is open at a time. The cursor does not go
 * into what unfolds, so the page moves up to it by itself: at the foot of the screen it opened out of sight.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun Lists(lists: List<Pair<Int, List<String>>>) {
    if (lists.isEmpty()) return
    var open by remember { mutableStateOf<Int?>(null) }
    val inView = remember { BringIntoViewRequester() }
    val first = remember { FocusRequester() }
    LaunchedEffect(open) {
        if (open == null) return@LaunchedEffect
        withFrameNanos { }
        runCatching { inView.bringIntoView() }
    }
    Column(Modifier.bringIntoViewRequester(inView), verticalArrangement = Arrangement.spacedBy(20.mpx)) {
        // The words above are as wide as the page: from their middle the cursor went past the first button.
        FlowRow(
            Modifier.focusProperties { onEnter = { runCatching { first.requestFocus() } } }.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalArrangement = Arrangement.spacedBy(12.mpx),
        ) {
            lists.forEachIndexed { at, (name, all) ->
                ListButton(stringResource(name), all.size, if (at == 0) Modifier.focusRequester(first) else Modifier) { open = if (open == name) null else name }
            }
        }
        lists.firstOrNull { it.first == open }?.let { (_, all) ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                all.forEach {
                    Text(
                        it, style = stageText(20, 600), color = StageColors.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.background(StageColors.Ink.copy(alpha = CHIP), RoundedCornerShape(4.mpx)).padding(horizontal = 16.mpx, vertical = 9.mpx),
                    )
                }
            }
        }
    }
}

/** The highlight reaches this far past the words, which stand under the heading. */
private const val PLOT_EDGE = 16
private const val PLOT_LINES = 7
internal const val HELD = 0.12f
private const val CHIP = 0.08f
