package tv.own.owntv.features.update

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.em
import tv.own.owntv.R
import tv.own.owntv.core.update.NoteLine
import tv.own.owntv.core.update.ReleaseNotes
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.PartText as Text
import tv.own.owntv.ui.stage.listScroll
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText

@Suppress("FunctionNaming")
@Composable
internal fun ColumnScope.WhatsNew(notes: List<NoteLine>, scroll: ScrollState) {
    Text(
        stringResource(R.string.update_whats_new).uppercase(),
        style = stageText(SECTION_SIZE, SECTION_WEIGHT, 0.12.em), color = StageColors.Dim,
        modifier = Modifier.padding(top = 22.mpx, bottom = 10.mpx),
    )
    NotesText(notes, scroll)
}

/** What is new in a release ([ReleaseNotes]) as one text: headings and `**bold**` in bold, points with a bullet. */
internal fun renderReleaseNotes(notes: List<NoteLine>, headingColor: Color): AnnotatedString = buildAnnotatedString {
    notes.forEachIndexed { index, line ->
        if (index > 0) append("\n")
        when (line.kind) {
            NoteLine.Kind.HEADING -> withStyle(SpanStyle(color = headingColor, fontWeight = FontWeight.Bold)) {
                appendInline(line.text)
            }
            NoteLine.Kind.POINT -> { append("•  "); appendInline(line.text) }
            NoteLine.Kind.TEXT -> appendInline(line.text)
        }
    }
}

/**
 * The notes, which scroll while the buttons under them stay. A bar at the side and an arrow under the text tell that
 * there is more: a line cut by the edge alone did not.
 */
@Suppress("FunctionNaming")
@Composable
private fun ColumnScope.NotesText(notes: List<NoteLine>, scroll: ScrollState) {
    val ink = StageColors.Text
    Text(
        renderReleaseNotes(notes, headingColor = ink),
        style = stageText(NOTES_SIZE, NOTES_WEIGHT).copy(lineHeight = (NOTES_SIZE * NOTES_LINE).mpxSp),
        color = StageColors.Muted,
        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().scrollMark(scroll, ink)
            .padding(end = NOTES_END.mpx).listScroll(scroll),
    )
    if (scroll.maxValue in 1 until Int.MAX_VALUE) {
        Box(Modifier.fillMaxWidth().padding(top = 6.mpx), contentAlignment = Alignment.Center) {
            OwnTVIcon(
                OwnTVIcon.CHEVRON_DOWN, StageColors.Text,
                Modifier.size(ARROW_SIZE.mpx).graphicsLayer { alpha = if (scroll.canScrollForward) 1f else 0f },
            )
        }
    }
}

/** How far a scrolled text has come, as a thin bar at its end; nothing where all of it is in sight. */
private fun Modifier.scrollMark(scroll: ScrollState, ink: Color) = drawWithContent {
    drawContent()
    val most = scroll.maxValue
    if (most <= 0 || most == Int.MAX_VALUE) return@drawWithContent
    val wide = BAR_WIDTH.mpx.toPx()
    val tall = size.height * size.height / (size.height + most)
    val x = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - wide
    drawRect(ink.copy(alpha = 0.12f), Offset(x, 0f), Size(wide, size.height))
    drawRect(ink.copy(alpha = 0.6f), Offset(x, (size.height - tall) * scroll.value / most), Size(wide, tall))
}

private const val SECTION_SIZE = 14
private const val SECTION_WEIGHT = 800
private const val NOTES_SIZE = 17
private const val NOTES_WEIGHT = 400
private const val NOTES_LINE = 1.5f
private const val NOTES_END = 24
private const val ARROW_SIZE = 26
private const val BAR_WIDTH = 5

/** Appends [text], turning `**bold**` spans into actual bold runs (leaves other characters untouched). */
private fun AnnotatedString.Builder.appendInline(text: String) {
    val parts = text.split(BOLD)
    parts.forEachIndexed { i, part ->
        when {
            i % 2 == 0 -> append(part)
            // A mark with no other to close it is plain text.
            i == parts.lastIndex -> append(BOLD + part)
            else -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) }
        }
    }
}

private const val BOLD = "**"
