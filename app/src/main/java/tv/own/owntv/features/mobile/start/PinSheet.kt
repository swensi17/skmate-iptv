@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.start

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileField
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSheet

internal const val PIN_MIN = 4
private const val PIN_MAX = 6

/** Only what a PIN may hold gets through the field. */
internal fun pinDigits(typed: String): String = typed.filter { it in '0'..'9' }.take(PIN_MAX)

@Composable
internal fun PinSheet(title: String, problem: String?, onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    MobileSheet(title, onDismiss) {
        MobileScroll(Modifier.weight(1f, fill = false)) {
            MobileField(
                stringResource(R.string.profiles_pin), pin, { pin = pinDigits(it) }, Modifier.padding(horizontal = 16.dp),
                keyboard = KeyboardType.NumberPassword, password = true, last = true, problem = problem, first = true,
            )
        }
        MobileButton(stringResource(R.string.common_ok), { onSubmit(pin) }, Modifier.fillMaxWidth().padding(16.dp), enabled = pin.length >= PIN_MIN)
    }
}
