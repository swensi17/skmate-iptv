package tv.own.owntv.features.shell

import android.content.Context
import tv.own.owntv.core.nav.MainSection

/** The menu's items as they were shown last, so a cold start draws them before the playlist is counted. */
internal object MenuMemory {
    private const val FILE = "menu_items"
    private const val KEY = "shown"

    private var prefs: android.content.SharedPreferences? = null

    var last: Set<MainSection> = MainSection.allBrowse
        private set

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        last = p.getStringSet(KEY, null)?.let(MainSection::named) ?: MainSection.allBrowse
    }

    fun remember(shown: Set<MainSection>) {
        if (shown == last && prefs?.contains(KEY) == true) return
        last = shown
        prefs?.edit()?.putStringSet(KEY, shown.map { it.name }.toSet())?.apply()
    }
}
