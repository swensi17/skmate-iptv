package tv.own.owntv.features.update

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.core.update.NoteLine
import tv.own.owntv.core.update.ReleaseNotes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import androidx.compose.ui.unit.em
import tv.own.owntv.ui.stage.PartText as Text
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.listScroll
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.launch

/**
 * The in-app update dialog (used both from Settings → Check for updates and the automatic prompt).
 * Binds to [UpdateManager]'s state machine: checking → up-to-date / available → downloading.
 * [checkOnOpen] makes opening the dialog trigger a fresh check (the Settings path). [onVersions]: the way to the older
 * versions, for a place that has one.
 */
@Composable
fun UpdateDialog(onDismiss: () -> Unit, checkOnOpen: Boolean = false, onVersions: (() -> Unit)? = null) {
    val manager: UpdateManager = koinInject()
    val state by manager.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val notesScroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (checkOnOpen) manager.check()
    }
    LaunchedEffect(state) {
        if (state is UpdateManager.State.Available || state is UpdateManager.State.Ready || state is UpdateManager.State.UpToDate || state is UpdateManager.State.Failed) {
            runCatching { focus.requestFocus() }
        }
    }
    val busy = state is UpdateManager.State.Idle || state is UpdateManager.State.Checking ||
        state is UpdateManager.State.Downloading || state is UpdateManager.State.Installing
    tv.own.owntv.ui.stage.StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.update_title),
        width = 900.mpx,
        scroll = false,
        // Focus stays on the buttons, so Up and Down scroll the notes.
        modifier = Modifier.onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val step = when (e.key) {
                Key.DirectionDown -> if (notesScroll.canScrollForward) 200f else return@onPreviewKeyEvent false
                Key.DirectionUp -> if (notesScroll.canScrollBackward) -200f else return@onPreviewKeyEvent false
                else -> return@onPreviewKeyEvent false
            }
            scope.launch { notesScroll.animateScrollBy(step) }
            true
        },
        buttons = if (busy) null else ({
            when (val s = state) {
                UpdateManager.State.UpToDate -> {
                    OtherVersions(onVersions)
                    StageButton(stringResource(R.string.settings_close), onClick = onDismiss, height = 56.mpx, textSize = 19, tinted = true, modifier = Modifier.focusRequester(focus))
                }
                is UpdateManager.State.Available -> {
                    OtherVersions(onVersions)
                    StageButton(stringResource(R.string.update_later), onClick = onDismiss, height = 56.mpx, textSize = 19)
                    StageButton(stringResource(R.string.update_now), onClick = { manager.downloadAndInstall() }, icon = OwnTVIcon.DOWNLOADS, height = 56.mpx, textSize = 19, tinted = true, modifier = Modifier.focusRequester(focus))
                }
                is UpdateManager.State.Ready -> {
                    StageButton(stringResource(R.string.update_later), onClick = onDismiss, height = 56.mpx, textSize = 19)
                    StageButton(stringResource(R.string.update_install), onClick = { manager.installReady() }, icon = OwnTVIcon.DOWNLOADS, height = 56.mpx, textSize = 19, tinted = true, modifier = Modifier.focusRequester(focus))
                }
                is UpdateManager.State.Failed -> {
                    StageButton(stringResource(R.string.settings_close), onClick = onDismiss, height = 56.mpx, textSize = 19)
                    StageButton(stringResource(R.string.update_try_again), onClick = { manager.retry() }, height = 56.mpx, textSize = 19, tinted = true, modifier = Modifier.focusRequester(focus))
                }
                else -> Unit
            }
        }),
    ) {
        val body = stageText(18, 400).copy(lineHeight = (18 * 1.45f).mpxSp)
        when (val s = state) {
            UpdateManager.State.Idle, UpdateManager.State.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                OwnTVSpinner(sizeDp = 28)
                Spacer(Modifier.width(16.mpx))
                Text(stringResource(R.string.update_checking), style = body, color = StageColors.Muted)
            }
            UpdateManager.State.UpToDate -> Text(stringResource(R.string.update_latest, manager.currentVersion), style = body, color = StageColors.Muted)
            is UpdateManager.State.Available -> {
                Text(stringResource(R.string.update_available_version, s.info.version, manager.currentVersion), style = stageText(19, 600), color = StageColors.Text)
                val notes = remember(s.info.notes) { ReleaseNotes.read(s.info.notes) }
                if (notes.isNotEmpty()) {
                    Text(
                        stringResource(R.string.update_whats_new).uppercase(),
                        style = stageText(14, 800, 0.12.em), color = StageColors.Dim,
                        modifier = Modifier.padding(top = 22.mpx, bottom = 10.mpx),
                    )
                    NotesText(notes, notesScroll)
                }
            }
            is UpdateManager.State.Downloading -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OwnTVSpinner(sizeDp = 28)
                    Spacer(Modifier.width(16.mpx))
                    Text(stringResource(R.string.update_downloading, s.percent), style = body, color = StageColors.Text)
                }
                Text(stringResource(R.string.update_installer), style = body, color = StageColors.Muted, modifier = Modifier.padding(top = 10.mpx))
            }
            is UpdateManager.State.Ready -> Text(stringResource(R.string.update_ready, s.info.version, manager.currentVersion), style = stageText(19, 600), color = StageColors.Text)
            is UpdateManager.State.Installing -> Row(verticalAlignment = Alignment.CenterVertically) {
                OwnTVSpinner(sizeDp = 28)
                Spacer(Modifier.width(16.mpx))
                Text(stringResource(R.string.update_preparing, s.percent), style = body, color = StageColors.Text)
            }
            is UpdateManager.State.Failed -> Text(updateFailureText(s.failure), style = body, color = StageColors.Muted)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun OtherVersions(open: (() -> Unit)?) {
    if (open == null) return
    StageButton(stringResource(R.string.versions_title), onClick = open, height = 56.mpx, textSize = 19)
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
        style = stageText(NOTES_SIZE, 400).copy(lineHeight = (NOTES_SIZE * NOTES_LINE).mpxSp),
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

private const val NOTES_SIZE = 17
private const val NOTES_LINE = 1.5f
private const val NOTES_END = 24
private const val ARROW_SIZE = 26
private const val BAR_WIDTH = 5

/** Appends [text], turning `**bold**` spans into actual bold runs (leaves other characters untouched). */
private fun AnnotatedString.Builder.appendInline(text: String) {
    var i = 0
    while (i < text.length) {
        val start = text.indexOf("**", i)
        if (start < 0) { append(text.substring(i)); break }
        val end = text.indexOf("**", start + 2)
        if (end < 0) { append(text.substring(i)); break }
        append(text.substring(i, start))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(start + 2, end)) }
        i = end + 2
    }
}
