@file:Suppress("FunctionNaming")

package tv.own.owntv.features.touch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.device.Device
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.theme.mpx

private const val ANSWER_TEXT = 26
private const val FOCUS_AFTER_MS = 60L

/** Asked once, at the first touch of a device that looks like a TV box: which of the two interfaces to show. */
@Composable
internal fun TouchQuestion() {
    if (!Device.asking) return
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(FOCUS_AFTER_MS); runCatching { first.requestFocus() } }
    StagePopup(
        onDismiss = { Device.answer(context, touch = false) },
        title = stringResource(R.string.touch_question),
        body = stringResource(R.string.touch_question_line),
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 20.mpx), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val wide = Modifier.fillMaxWidth()
            val height = maxOf(56.dp, 64.mpx)
            StageButton(
                stringResource(R.string.touch_question_finger), { Device.answer(context, touch = true) },
                wide.focusRequester(first), height = height, textSize = ANSWER_TEXT,
            )
            StageButton(
                stringResource(R.string.touch_question_remote), { Device.answer(context, touch = false) },
                wide, height = height, textSize = ANSWER_TEXT,
            )
        }
    }
}
