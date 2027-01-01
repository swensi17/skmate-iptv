package tv.own.owntv.features.mobile.live

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.features.live.ChannelsLook

/** How tall a channel's row is, with its logo. The names are stored: add, never rename. */
internal enum class RowSize(val height: Dp, val logoWidth: Dp, val logoHeight: Dp) {
    SMALL(56.dp, 52.dp, 39.dp),
    NORMAL(68.dp, 64.dp, 48.dp),
    LARGE(84.dp, 84.dp, 63.dp),
}

/** How the lists of channels look on this phone, and what a double tap does there. */
internal object ListPrefs {
    private const val FILE = "phone_lists"
    private const val KEY_SIZE = "size"
    private const val KEY_PROGRAMME = "programme"
    private const val KEY_DOUBLE = "double_tap"
    private const val KEY_LOOK = "look"
    private var prefs: SharedPreferences? = null

    var size by mutableStateOf(RowSize.NORMAL)
        private set
    var programme by mutableStateOf(true)
        private set

    /** Two taps on a channel make it a favourite. One tap then waits a moment for the second. */
    var doubleTap by mutableStateOf(true)
        private set

    /** Which way the channels are shown. */
    var look by mutableStateOf(ChannelsLook.LIST)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val file = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        size = RowSize.entries.firstOrNull { it.name == file.getString(KEY_SIZE, null) } ?: RowSize.NORMAL
        look = ChannelsLook.entries.firstOrNull { it.name == file.getString(KEY_LOOK, null) } ?: ChannelsLook.LIST
        programme = file.getBoolean(KEY_PROGRAMME, true)
        doubleTap = file.getBoolean(KEY_DOUBLE, true)
    }

    fun resize(value: RowSize) {
        size = value
        prefs?.edit()?.putString(KEY_SIZE, value.name)?.apply()
    }

    fun lookAt(value: ChannelsLook) {
        look = value
        prefs?.edit()?.putString(KEY_LOOK, value.name)?.apply()
    }

    fun showProgramme(on: Boolean) {
        programme = on
        prefs?.edit()?.putBoolean(KEY_PROGRAMME, on)?.apply()
    }

    fun useDoubleTap(on: Boolean) {
        doubleTap = on
        prefs?.edit()?.putBoolean(KEY_DOUBLE, on)?.apply()
    }
}
