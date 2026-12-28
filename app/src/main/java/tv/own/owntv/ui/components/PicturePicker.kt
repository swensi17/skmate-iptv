package tv.own.owntv.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import tv.own.owntv.core.storage.StorageAccess

/**
 * Asks for a picture with the system's own window. A television often has none, or a stub in its place: then
 * [onMissing] is called, and the app shows its own file explorer.
 */
@Composable
internal fun rememberPicturePicker(onMissing: () -> Unit, onPick: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    val missing by rememberUpdatedState(onMissing)
    val pick by rememberUpdatedState(onPick)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { pick(it) } }
    return {
        val asked = StorageAccess.hasSystemPicker(context) && runCatching { ask.launch(arrayOf("image/*")) }.isSuccess
        if (!asked) missing()
    }
}
