package tv.own.owntv.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.theme.mpx

/**
 * One text to type (a new profile, a rename, a category): a page as adding a playlist is, its mark, title and
 * [hint] on the left, the field and Cancel / Save at the top of the right side, where the TV's keyboard leaves
 * them seen. [onConfirm] receives the trimmed text — possibly empty, which callers treat as "reset to
 * original". [onDelete] adds a Delete button (the custom-category rename deletes the category with it).
 */
@Composable
fun TextInputDialog(
    title: String,
    initial: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    label: String? = null,
    confirmLabel: String? = null,
    hint: String? = null,
    onDelete: (() -> Unit)? = null,
    allowBlank: Boolean = true,
) {
    val resolvedLabel = label ?: stringResource(R.string.common_name)
    val resolvedConfirmLabel = confirmLabel ?: stringResource(R.string.common_save)
    var value by remember { mutableStateOf(initial) }
    val fieldFocus = remember { FocusRequester() }
    // Its own platform window: a hard focus boundary from the screen or popup it was opened from, so a
    // nested editor (Rule builder -> Rule value) can always reach its field. Focus waits for the window.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(80)
        runCatching { fieldFocus.requestFocus() }
    }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        tv.own.owntv.features.settings.StageFormPage(
            parents = emptyList(),
            title = title,
            onBack = onDismiss,
            icon = OwnTVIcon.PENCIL,
            description = hint,
            rowsAtTop = true,
        ) {
            tv.own.owntv.features.settings.StageFieldRow(
                icon = OwnTVIcon.PENCIL,
                label = resolvedLabel,
                value = value,
                onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus),
            )
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(top = 18.mpx),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.mpx, androidx.compose.ui.Alignment.End),
            ) {
                if (onDelete != null) {
                    tv.own.owntv.ui.stage.StageButton(stringResource(R.string.common_delete), onClick = onDelete, height = 56.mpx, textSize = 19)
                }
                tv.own.owntv.ui.stage.StageButton(stringResource(R.string.common_cancel), onClick = onDismiss, height = 56.mpx, textSize = 19)
                tv.own.owntv.ui.stage.StageButton(
                    resolvedConfirmLabel, onClick = { if (allowBlank || value.isNotBlank()) onConfirm(value.trim()) },
                    height = 56.mpx, textSize = 19, tinted = true,
                )
            }
        }
    }
}
