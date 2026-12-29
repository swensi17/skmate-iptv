@file:Suppress("MaxLineLength", "MatchingDeclarationName")

package tv.own.owntv.features.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * A button of the bottom bar. Several may open the same [section]: the favourites and the history are categories
 * of the channels. The names are stored: add, never rename.
 */
internal enum class MobileTab(val section: MainSection, @param:StringRes val label: Int, val icon: OwnTVIcon) {
    CHANNELS(MainSection.LIVE_TV, R.string.search_channels, OwnTVIcon.LIVE_TV),
    FAVOURITES(MainSection.LIVE_TV, R.string.content_category_favorites, OwnTVIcon.FAVORITE),
    MOVIES(MainSection.MOVIES, R.string.common_nav_movies, OwnTVIcon.MOVIES),
    SERIES(MainSection.SERIES, R.string.common_nav_series, OwnTVIcon.SERIES),
    RECORDINGS(MainSection.RECORDINGS, R.string.recording_title, OwnTVIcon.REC),
    SEARCH(MainSection.SEARCH, R.string.common_nav_search, OwnTVIcon.SEARCH),
    KINO(MainSection.KINO, R.string.kino_nav, OwnTVIcon.KINO),
    HISTORY(MainSection.LIVE_TV, R.string.content_category_history, OwnTVIcon.HISTORY),
    SETTINGS(MainSection.SETTINGS, R.string.common_nav_settings, OwnTVIcon.SETTINGS),
    ;

    /** A page of its own with its own top bar, not a list under the shared one. */
    val ownBar: Boolean get() = this == RECORDINGS || this == SEARCH

    /** The category of channels it opens. */
    val key: LiveKey? get() = when (this) {
        FAVOURITES -> LiveKey.Favorites
        HISTORY -> LiveKey.History
        else -> null
    }
}

/** What may stand on the bar, and what does. Kept apart from the drawing so it can be tested. */
internal object BarRules {
    const val LEAST = 3
    const val MOST = 5
    private val Films = setOf(MobileTab.MOVIES, MobileTab.SERIES)
    private val Usual = listOf(MobileTab.CHANNELS, MobileTab.FAVOURITES, MobileTab.RECORDINGS, MobileTab.SEARCH, MobileTab.SETTINGS)
    private val UsualWithFilms = listOf(MobileTab.CHANNELS, MobileTab.MOVIES, MobileTab.SERIES, MobileTab.FAVOURITES, MobileTab.SETTINGS)

    /** The hall takes the place of what is a touch away without a button: the recordings, the favourites. */
    private val UsualWithKino = listOf(MobileTab.CHANNELS, MobileTab.KINO, MobileTab.FAVOURITES, MobileTab.SEARCH, MobileTab.SETTINGS)
    private val UsualWithAll = listOf(MobileTab.CHANNELS, MobileTab.MOVIES, MobileTab.SERIES, MobileTab.KINO, MobileTab.SETTINGS)

    /** With nothing to show yet the channels stay: their page is the one that offers to add a playlist. */
    fun possible(visible: Set<MainSection>): List<MobileTab> {
        val none = visible.none { it == MainSection.LIVE_TV || it == MainSection.KINO || it in MainSection.filmSections }
        return MobileTab.entries.filter {
            when (it.section) {
                MainSection.LIVE_TV -> none || it.section in visible
                MainSection.MOVIES, MainSection.SERIES, MainSection.KINO -> it.section in visible
                else -> true
            }
        }
    }

    /** The bar for what the profile shows: the viewer's [chosen] one, or the usual. Settings are always there. */
    fun shown(visible: Set<MainSection>, chosen: List<MobileTab>?): List<MobileTab> {
        val possible = possible(visible)
        val hasFilms = possible.any { it in Films }
        val wanted = chosen ?: when {
            MobileTab.KINO in possible -> if (hasFilms) UsualWithAll else UsualWithKino
            else -> if (hasFilms) UsualWithFilms else Usual
        }
        val list = withHall(wanted, possible).filter { it in possible }
        val full = if (MobileTab.SETTINGS in list) list else list + MobileTab.SETTINGS
        return if (full.size > 1) full else listOf(possible.first()) + full
    }

    /** Films or Series the bar no longer has: the hall that has them stands in the place of the first. */
    private fun withHall(wanted: List<MobileTab>, possible: List<MobileTab>): List<MobileTab> {
        if (MobileTab.KINO in wanted || MobileTab.KINO !in possible || possible.any { it in Films }) return wanted
        val at = wanted.indexOfFirst { it in Films }
        return if (at < 0) wanted else wanted.toMutableList().apply { set(at, MobileTab.KINO) }
    }

    /** The hall alone wears the films' own mark; [beside] Films or Series, that of a hall. */
    fun icon(tab: MobileTab, beside: List<MobileTab>): OwnTVIcon =
        if (tab == MobileTab.KINO && beside.none { it in Films }) MobileTab.MOVIES.icon else tab.icon

    fun canTurn(shown: List<MobileTab>, tab: MobileTab): Boolean =
        if (tab in shown) tab != MobileTab.SETTINGS && shown.size > LEAST else shown.size < MOST

    /** [tab] taken off, or put before the settings where they are the last. */
    fun turned(shown: List<MobileTab>, tab: MobileTab): List<MobileTab> = when {
        !canTurn(shown, tab) -> shown
        tab in shown -> shown - tab
        shown.last() == MobileTab.SETTINGS -> shown.dropLast(1) + tab + MobileTab.SETTINGS
        else -> shown + tab
    }

    fun moved(shown: List<MobileTab>, tab: MobileTab, step: Int): List<MobileTab> {
        val from = shown.indexOf(tab)
        val to = from + step
        if (from < 0 || to !in shown.indices) return shown
        return shown.toMutableList().apply { add(to, removeAt(from)) }
    }

    /**
     * The button that is lit while [section] is open with the channels' category [key]. A section without a button
     * opens the first one; a category without one belongs to whichever button shows the channels.
     */
    fun lit(tabs: List<MobileTab>, section: MainSection, key: LiveKey): MobileTab {
        val open = if (tabs.any { it.section == section }) section else tabs.first().section
        val same = tabs.filter { it.section == open }
        return same.firstOrNull { it.key == key } ?: same.firstOrNull { it.key == null } ?: same.first()
    }

    /** The nearest button [step] away that opens another page: buttons of one page are not a swipe apart. */
    fun beside(tabs: List<MobileTab>, tab: MobileTab, step: Int): MobileTab? {
        var at = tabs.indexOf(tab) + step
        while (at in tabs.indices && tabs[at].section == tab.section) at += step
        return tabs.getOrNull(at)
    }
}

/** The viewer's own bottom bar. */
internal object BarPrefs {
    private const val FILE = "phone_bar"
    private const val KEY_TABS = "tabs"
    private const val KEY_LABELS = "labels"
    private var prefs: SharedPreferences? = null

    /** Null while the usual bar stands. */
    var chosen by mutableStateOf<List<MobileTab>?>(null)
        private set
    var labels by mutableStateOf(true)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val file = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        chosen = file.getString(KEY_TABS, null)?.split(',')?.mapNotNull { name -> MobileTab.entries.firstOrNull { it.name == name } }?.distinct()?.takeIf { it.isNotEmpty() }
        labels = file.getBoolean(KEY_LABELS, true)
    }

    fun choose(tabs: List<MobileTab>) {
        chosen = tabs
        prefs?.edit()?.putString(KEY_TABS, tabs.joinToString(",") { it.name })?.apply()
    }

    fun showLabels(on: Boolean) {
        labels = on
        prefs?.edit()?.putBoolean(KEY_LABELS, on)?.apply()
    }

    fun reset() {
        chosen = null
        labels = true
        prefs?.edit()?.clear()?.apply()
    }
}
