package tv.own.owntv.features.update

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.update.ReleaseNotes
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.stage.PartText as Text
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText

/**
 * The in-app update dialog (used both from Settings → Check for updates and the automatic prompt).
 * Binds to [UpdateManager]'s state machine: checking → up-to-date / available → downloading.
 * [checkOnOpen] makes opening the dialog trigger a fresh check (the Settings path). [onVersions]: the way to the older
 * versions, for a place that has one.
 */
@Suppress("FunctionNaming")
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
        if (!state.isBusy()) runCatching { focus.requestFocus() }
    }
    val buttons: @Composable RowScope.() -> Unit = {
        if (state is UpdateManager.State.Available || state is UpdateManager.State.UpToDate) OtherVersions(onVersions)
        UpdateButtons(state, manager, focus, onDismiss)
    }
    StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.update_title),
        width = WINDOW_WIDTH.mpx,
        scroll = false,
        // Focus stays on the buttons, so Up and Down scroll the notes.
        modifier = Modifier.onPreviewKeyEvent { e ->
            val way = when (e.key) {
                Key.DirectionDown -> if (notesScroll.canScrollForward) 1 else 0
                Key.DirectionUp -> if (notesScroll.canScrollBackward) -1 else 0
                else -> 0
            }
            if (e.type != KeyEventType.KeyDown || way == 0) return@onPreviewKeyEvent false
            scope.launch { notesScroll.animateScrollBy(way * NOTES_STEP) }
            true
        },
        buttons = if (state.isBusy()) null else buttons,
    ) {
        UpdateBody(state, manager.currentVersion, notesScroll)
    }
}

private fun UpdateManager.State.isBusy(): Boolean = when (this) {
    UpdateManager.State.Idle, UpdateManager.State.Checking -> true
    is UpdateManager.State.Downloading, is UpdateManager.State.Installing -> true
    else -> false
}

/** What can be done now; the last one is the one meant, and [focus] starts on it. */
@Suppress("FunctionNaming")
@Composable
private fun UpdateButtons(
    state: UpdateManager.State,
    manager: UpdateManager,
    focus: FocusRequester,
    onDismiss: () -> Unit,
) {
    val close = stringResource(R.string.settings_close)
    val later = stringResource(R.string.update_later)
    val first = Modifier.focusRequester(focus)
    when (state) {
        UpdateManager.State.UpToDate -> WindowButton(close, onDismiss, first)
        is UpdateManager.State.Available -> {
            WindowButton(later, onDismiss)
            WindowButton(stringResource(R.string.update_now), manager::downloadAndInstall, first, OwnTVIcon.DOWNLOADS)
        }
        is UpdateManager.State.Ready -> {
            WindowButton(later, onDismiss)
            WindowButton(stringResource(R.string.update_install), manager::installReady, first, OwnTVIcon.DOWNLOADS)
        }
        is UpdateManager.State.Failed -> {
            WindowButton(close, onDismiss)
            WindowButton(stringResource(R.string.update_try_again), manager::retry, first)
        }
        else -> Unit
    }
}

@Suppress("FunctionNaming")
@Composable
private fun WindowButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: OwnTVIcon? = null) =
    StageButton(text, onClick, modifier, icon, height = BUTTON_HEIGHT.mpx, textSize = BUTTON_TEXT)

@Suppress("FunctionNaming")
@Composable
private fun ColumnScope.UpdateBody(state: UpdateManager.State, current: String, notesScroll: ScrollState) {
    val body = stageText(BODY_SIZE, 400).copy(lineHeight = (BODY_SIZE * BODY_LINE).mpxSp)
    val head = stageText(HEAD_SIZE, 600)
    when (state) {
        UpdateManager.State.Idle, UpdateManager.State.Checking ->
            Working(stringResource(R.string.update_checking), body.copy(color = StageColors.Muted))
        UpdateManager.State.UpToDate ->
            Text(stringResource(R.string.update_latest, current), style = body, color = StageColors.Muted)
        is UpdateManager.State.Available -> {
            val offered = stringResource(R.string.update_available_version, state.info.version, current)
            Text(offered, style = head, color = StageColors.Text)
            val notes = remember(state.info.notes) { ReleaseNotes.read(state.info.notes) }
            if (notes.isNotEmpty()) WhatsNew(notes, notesScroll)
        }
        is UpdateManager.State.Downloading -> {
            Working(stringResource(R.string.update_downloading, state.percent), body.copy(color = StageColors.Text))
            Text(
                stringResource(R.string.update_installer), style = body, color = StageColors.Muted,
                modifier = Modifier.padding(top = 10.mpx),
            )
        }
        is UpdateManager.State.Ready ->
            Text(
                stringResource(R.string.update_ready, state.info.version, current),
                style = head, color = StageColors.Text,
            )
        is UpdateManager.State.Installing ->
            Working(stringResource(R.string.update_preparing, state.percent), body.copy(color = StageColors.Text))
        is UpdateManager.State.Failed -> Text(updateFailureText(state.failure), style = body, color = StageColors.Muted)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun Working(text: String, style: TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OwnTVSpinner(sizeDp = 28)
        Spacer(Modifier.width(16.mpx))
        Text(text, style = style, color = style.color)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun OtherVersions(open: (() -> Unit)?) {
    if (open == null) return
    WindowButton(stringResource(R.string.versions_title), open)
}

private const val WINDOW_WIDTH = 900
private const val BUTTON_HEIGHT = 56
private const val BUTTON_TEXT = 19
private const val BODY_SIZE = 18
private const val BODY_LINE = 1.45f
private const val HEAD_SIZE = 19

/** One press of Up or Down in the notes, in pixels. */
private const val NOTES_STEP = 200f
