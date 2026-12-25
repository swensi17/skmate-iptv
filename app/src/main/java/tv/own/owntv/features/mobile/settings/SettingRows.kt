@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.features.mobile.kit.MobileChevron
import tv.own.owntv.features.mobile.kit.MobileChoiceSheet
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileSwitch
import tv.own.owntv.ui.components.OwnTVIcon

/** A setting that is on or off. */
@Composable
internal fun SwitchRow(icon: OwnTVIcon, title: String, on: Boolean, line: String? = null, onChange: (Boolean) -> Unit) =
    MobileRow(title, { onChange(!on) }, line = line, icon = icon, touch = if (on) MobileHaptics.OFF else MobileHaptics.ON) { MobileSwitch(on) }

@Composable
internal fun SwitchRow(icon: OwnTVIcon, title: String, value: StateFlow<Boolean>, line: String? = null, onChange: (Boolean) -> Unit) {
    val on by value.collectAsStateWithLifecycle()
    SwitchRow(icon, title, on, line, onChange)
}

/** A setting picked from a list; the row says what is picked now. */
@Composable
internal fun <T> PickRow(
    icon: OwnTVIcon,
    title: String,
    value: T,
    options: List<T>,
    label: @Composable (T) -> String,
    mark: (@Composable (T) -> Unit)? = null,
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    MobileRow(title, { open = true }, line = label(value), icon = icon) {
        mark?.invoke(value)
        MobileChevron()
    }
    if (open) MobileChoiceSheet(title, options.map { it to label(it) }, value, onPick, { open = false }, mark)
}

@Composable
internal fun <T> ChoiceRow(
    icon: OwnTVIcon,
    title: String,
    value: StateFlow<T>,
    options: List<T>,
    label: @Composable (T) -> String,
    mark: (@Composable (T) -> Unit)? = null,
    onPick: (T) -> Unit,
) {
    val now by value.collectAsStateWithLifecycle()
    PickRow(icon, title, now, options, label, mark, onPick)
}
