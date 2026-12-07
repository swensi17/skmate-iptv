package tv.own.owntv.features.sdui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject
import org.koin.compose.koinInject
import tv.own.owntv.core.uispec.UiSpecStore

/** The screen [id] an assistant drew, or null while the app's own is in use. */
@Composable
fun rememberSduiScreen(id: String): JSONObject? {
    val spec by koinInject<UiSpecStore>().spec.collectAsStateWithLifecycle()
    return spec.screens[id]
}
