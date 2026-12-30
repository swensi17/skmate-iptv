package tv.own.owntv.features.shell

import android.content.Context
import tv.own.owntv.core.nav.MainSection

/** The menu's items as they were shown last, so a cold start draws them before the playlist is counted. */
internal object MenuMemory {
    private const val FILE = "menu_items"
    private const val KEY = "shown"

    /** Told that the hall is in the menu: a set kept before it came says nothing of it. */
    private const val KNOWS_KINO = "knows_kino"

    private var prefs: android.content.SharedPreferences? = null

    var last: Set<MainSection> = MainSection.underHall(MainSection.allBrowse, isApart = false)
        private set

    fun init(context: Context) {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        val kept = p.getStringSet(KEY, null)?.let(MainSection::named) ?: MainSection.allBrowse
        val isNew = !p.getBoolean(KNOWS_KINO, false)
        last = if (isNew) MainSection.underHall(kept + MainSection.KINO, isApart = false) else kept
    }

    fun remember(shown: Set<MainSection>) {
        if (shown == last && prefs?.contains(KNOWS_KINO) == true) return
        last = shown
        prefs?.edit()?.putStringSet(KEY, shown.map { it.name }.toSet())?.putBoolean(KNOWS_KINO, true)?.apply()
    }
}
