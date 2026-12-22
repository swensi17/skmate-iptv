package tv.own.owntv.features.home

import tv.own.owntv.core.model.HomeRow

/**
 * Where the page scrolls when its rows change: to the row focus comes back to, to the top while the remote is
 * elsewhere, and nowhere while the viewer is in the page: a guide or poster that arrived threw them back to the top.
 */
internal fun homeScrollTarget(returnTo: HomeRow?, rows: List<HomeRow>, pageHasFocus: Boolean): Int? = when {
    returnTo != null -> rows.indexOf(returnTo).coerceAtLeast(0)
    pageHasFocus -> null
    else -> 0
}
