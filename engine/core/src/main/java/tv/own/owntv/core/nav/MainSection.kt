package tv.own.owntv.core.nav

import androidx.annotation.StringRes
import tv.own.owntv.core.R

/**
 * The top-level destinations both apps navigate between.
 *
 * The TV app draws them as a sidebar rail, the mobile app as a bottom bar or navigation rail, but
 * *which* of them a given playlist shows is one rule, decided here — see [NavVisibility]. The names
 * are persisted (`navMenuHidden` stores `MainSection.name` values), so renaming a constant would
 * silently unhide a section the user hid.
 */
enum class MainSection(@param:StringRes val labelRes: Int) {
    SEARCH(R.string.common_nav_search),
    HOME(R.string.common_nav_home),
    LIVE_TV(R.string.common_nav_live_tv),

    SPORTS(R.string.sports_title),
    MOVIES(R.string.common_nav_movies),
    SERIES(R.string.common_nav_series),
    EPG(R.string.common_nav_guide),

    /** The film hall: films of studios and world classics, and the libraries of the viewer. */
    KINO(R.string.kino_nav),
    SETTINGS(R.string.common_nav_settings), // pinned, not part of the browse set

    /**
     * The hub that everything which is neither content nor a preference lives behind — Favourites,
     * History, Backup, Local sync, the error log, About, and Settings itself.
     *
     * Pinned like [SETTINGS] and deliberately outside [browseOrder], which is what makes it
     * un-hidable for free: the Nav menu settings page only ever offers the browse items, so nobody
     * can hide their way out of their own settings.
     */
    MORE(R.string.common_nav_more),

    /**
     * What was recorded and what is planned. A screen of its own, opened from Settings and from the menus
     * a recording is started in, never an item of the menu.
     */
    RECORDINGS(R.string.recording_title);

    /** Browse items are the ones the visibility rule applies to. Search lives in a top bar, not the nav. */
    val isBrowse: Boolean get() = this in browseOrder

    companion object {
        /** Fixed order of the browse items (Settings is pinned separately). */
        val browseOrder: List<MainSection> = listOf(HOME, LIVE_TV, SPORTS, MOVIES, SERIES, EPG, KINO)

        /** All browse items — the default value, so a cold start shows a full nav rather than
         *  flickering through an empty one before the first real emission lands. */
        val allBrowse: Set<MainSection> = browseOrder.toSet()

        /** STATIC-mode rule: every browse item minus the names the user hid. An unknown name is ignored,
         *  and a section added later (Sports) shows, because no older hidden set names it. */
        fun staticVisible(hidden: Set<String>): Set<MainSection> =
            allBrowse - named(hidden)

        /** The sections behind stored names; an unknown one is dropped. */
        fun named(names: Set<String>): Set<MainSection> =
            names.mapNotNull { name -> runCatching { valueOf(name) }.getOrNull() }.toSet()

        /** Films and Series: the hall has all that is in them. */
        val filmSections: Set<MainSection> = setOf(MOVIES, SERIES)

        /**
         * The menu has one item for all films, the hall. The viewer may have Films and Series beside it ([isApart]), and
         * with the hall hidden they stand by themselves.
         */
        fun underHall(visible: Set<MainSection>, isApart: Boolean): Set<MainSection> =
            if (isApart || KINO !in visible) visible else visible - filmSections

        /** Where the way to [section] leads: to the hall when the menu has it instead. */
        fun shownFor(section: MainSection, visible: Set<MainSection>): MainSection =
            if (section in filmSections && section !in visible && KINO in visible) KINO else section

        /**
         * DYNAMIC-mode rule: which browse items show, given the active playlist's content caps.
         * Home and Live always (on a television the channels are the first screen, the one Back leaves from);
         * the Guide when there are channels; Sports when one of them is about sport or a team is followed;
         * Movies/Series when their tables have rows; the hall always. With nothing at all yet (no playlist, or its
         * first import has just begun) every item shows: there is no content to judge by.
         */
        fun dynamicVisible(
            hasLive: Boolean,
            hasMovies: Boolean,
            hasSeries: Boolean,
            hasSports: Boolean = hasLive,
        ): Set<MainSection> = if (!hasLive && !hasMovies && !hasSeries) allBrowse else buildSet {
            add(HOME)
            add(LIVE_TV)
            if (hasSports) add(SPORTS)
            if (hasLive) add(EPG)
            if (hasMovies) add(MOVIES)
            if (hasSeries) add(SERIES)
            // It has films of its own.
            add(KINO)
        }
    }
}
