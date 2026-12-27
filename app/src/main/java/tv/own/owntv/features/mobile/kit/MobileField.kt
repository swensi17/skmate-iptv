@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.StageColors

@Composable
internal fun MobileField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    example: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    last: Boolean = false,
    problem: String? = null,
    /** The only field of its window: typing starts at once. */
    first: Boolean = false,
) {
    val focus = remember { FocusRequester() }
    if (first) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MobileType.Line, color = StageColors.Muted, modifier = Modifier.padding(bottom = 6.dp))
        SelectionColors {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MobileType.Row.copy(color = StageColors.Text),
                cursorBrush = SolidColor(mobileAccent),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = keyboard == KeyboardType.Text && !password,
                    keyboardType = if (password) KeyboardType.Password else keyboard,
                    imeAction = if (last) ImeAction.Done else ImeAction.Next,
                ),
                modifier = Modifier.focusRequester(focus),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                decorationBox = { field -> FieldBox(value.isEmpty(), example, field) },
            )
        }
        if (problem != null) {
            Text(problem, style = MobileType.Line, color = StageColors.Danger, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun FieldBox(empty: Boolean, example: String, field: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp))
            .background(StageColors.Ink.copy(alpha = 0.07f)).padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (empty) {
            MobileFitText(example, MobileType.Row, StageColors.Dim, least = HINT_LEAST)
        }
        field()
    }
}

private val HINT_LEAST = 10.sp

@Composable
internal fun MobileSearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String? = null) {
    val keyboard = LocalSoftwareKeyboardController.current
    SelectionColors {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MobileType.Row.copy(color = StageColors.Text),
            cursorBrush = SolidColor(mobileAccent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = modifier,
            decorationBox = { field ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
                        .background(StageColors.Ink.copy(alpha = 0.07f)).padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OwnTVIcon(OwnTVIcon.SEARCH, StageColors.Muted, Modifier.padding(end = 10.dp).size(20.dp))
                    Box(Modifier.weight(1f).padding(vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            MobileFitText(hint ?: stringResource(R.string.common_search_hint), MobileType.Row, StageColors.Dim, least = HINT_LEAST)
                        }
                        field()
                    }
                    if (value.isNotEmpty()) {
                        MobileIconButton(
                            OwnTVIcon.CLOSE, stringResource(R.string.common_clear), { onChange("") }, tint = StageColors.Muted,
                        )
                    } else {
                        Box(Modifier.size(16.dp))
                    }
                }
            },
        )
    }
}

/** Marked text and its handles in the app's own colour: the system's are blue. */
@Composable
private fun SelectionColors(field: @Composable () -> Unit) {
    val accent = mobileAccent
    val colors = remember(accent) { TextSelectionColors(handleColor = accent, backgroundColor = accent.copy(alpha = 0.3f)) }
    CompositionLocalProvider(LocalTextSelectionColors provides colors, content = field)
}
