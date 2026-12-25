package tv.own.owntv.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * What Home does to a channel on full screen: by default it stops, as on a television; with the switch on it
 * shrinks into a corner of the screen (Picture-in-Picture) and plays on. On a phone it does so from the start.
 */
object HomePrefs {
    var corner by mutableStateOf(false)
        private set

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        corner = p.getBoolean(KEY_CORNER, tv.own.owntv.device.Device.mobile)
    }

    fun toggle() {
        corner = !corner
        prefs?.edit()?.putBoolean(KEY_CORNER, corner)?.apply()
    }

    private const val FILE = "home_button"
    private const val KEY_CORNER = "corner"
}
