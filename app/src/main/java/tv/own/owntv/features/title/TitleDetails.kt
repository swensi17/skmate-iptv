@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.title

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.TextLines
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
internal fun LazyListScope.titleDetails(ui: TitleUi, edge: Dp, onEnter: () -> Unit) {
    if (!ui.hasDetails) return
    item(key = "about") {
        Column(Modifier.onEnter(onEnter).padding(start = edge, end = edge, top = 44.mpx)) {
            Text(stringResource(R.string.title_details), Modifier.wholePart(), style = stageText(36, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ui.plot?.takeIf { it.isNotBlank() }?.let { Plot(it) }
        }
    }
    if (ui.facts.isNotEmpty() || ui.lists.isNotEmpty()) {
        item(key = "facts") {
            Column(Modifier.onEnter(onEnter).padding(start = edge, end = edge, top = 14.mpx), verticalArrangement = Arrangement.spacedBy(28.mpx)) {
                Facts(ui.facts)
                Lists(ui.lists)
            }
        }
    }
    if (ui.cast.isNotEmpty()) item(key = "cast") { Cast(ui.cast, edge, Modifier.onEnter(onEnter)) }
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
            .background(if (focused) StageColors.Ink.copy(alpha = HELD) else StageColors.Ink.copy(alpha = 0f), RoundedCornerShape(12.mpx))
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
                .background(if (focused) ink.copy(alpha = 0.12f) else ink, RoundedCornerShape(12.mpx)).padding(horizontal = 10.mpx),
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
                        modifier = Modifier.background(StageColors.Ink.copy(alpha = CHIP), RoundedCornerShape(8.mpx)).padding(horizontal = 16.mpx, vertical = 9.mpx),
                    )
                }
            }
        }
    }
}

@Composable
private fun Cast(cast: List<CastMember>, edge: Dp, modifier: Modifier) {
    Column(modifier.padding(top = 36.mpx, bottom = 56.mpx), verticalArrangement = Arrangement.spacedBy(20.mpx)) {
        Text(
            stringResource(R.string.content_media_cast), Modifier.padding(start = edge),
            style = stageText(28, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.mpx), contentPadding = PaddingValues(horizontal = edge - 12.mpx)) {
            itemsIndexed(cast, key = { i, _ -> i }) { _, member -> Person(member) }
        }
    }
}

/** The cursor goes over the people only to bring the far ones in sight. */
@Composable
private fun Person(member: CastMember) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    Column(
        Modifier.width(176.mpx).background(if (focused) StageColors.Ink.copy(alpha = HELD) else StageColors.Ink.copy(alpha = 0f), RoundedCornerShape(12.mpx))
            .focusable(interactionSource = touch).padding(12.mpx),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.mpx),
    ) {
        PersonPhoto(member.name, MetadataImages.profile(member.profilePath), 120.mpx, stageText(30, 800))
        Text(
            member.name, style = stageText(18, 600), color = if (focused) stageAccent.accent else StageColors.Body,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A round photo, or the first letters of the name. */
@Composable
internal fun PersonPhoto(name: String, url: String?, size: Dp, letters: TextStyle) {
    Box(Modifier.size(size).clip(CircleShape).background(StageColors.ControlFill), contentAlignment = Alignment.Center) {
        if (url == null) {
            Text(initials(name), style = letters, color = StageColors.Muted)
        } else {
            AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

internal fun initials(name: String): String = name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString("").uppercase()

/** The highlight reaches this far past the words, which stand under the heading. */
private const val PLOT_EDGE = 16
private const val PLOT_LINES = 7
private const val HELD = 0.12f
private const val CHIP = 0.08f
