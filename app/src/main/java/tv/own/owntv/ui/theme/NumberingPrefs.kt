package tv.own.owntv.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * How channels are numbered in a list: by the playlist (its own numbers, one run for every group) or from one
 * in each group. In the second mode the number on a row is its place in the list shown, and dialling a number
 * on the remote picks that place in the list being watched.
 */
object NumberingPrefs {
    var perCategory by mutableStateOf(false)
        private set

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        perCategory = p.getBoolean(KEY_PER_CATEGORY, false)
    }

    fun toggle() {
        perCategory = !perCategory
        prefs?.edit()?.putBoolean(KEY_PER_CATEGORY, perCategory)?.apply()
    }

    private const val FILE = "numbering"
    private const val KEY_PER_CATEGORY = "per_category"
}
