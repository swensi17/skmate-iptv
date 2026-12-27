package tv.own.owntv.features.mobile

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.nav.MainSection

/** A page opened over the sections. */
internal sealed interface MobileRoute {
    data class Movie(val movie: MovieEntity) : MobileRoute
    data class Series(val show: SeriesEntity) : MobileRoute
    data object Playlists : MobileRoute
    data object AddPlaylist : MobileRoute
    data class EditPlaylist(val source: SourceEntity) : MobileRoute
    data object Gestures : MobileRoute
    data object Tags : MobileRoute

    /** The groups of one playlist, or with [playlist] null of those on screen. */
    data class Groups(val section: MediaType, val playlist: Long? = null, val name: String? = null) : MobileRoute
    data object Guides : MobileRoute
    data object Recordings : MobileRoute
    data object Search : MobileRoute
}

/** The pages opened one over another; Back takes the last one off. */
@Stable
internal class MobileNav {
    private val pages = mutableStateListOf<MobileRoute>()
    val top: MobileRoute? get() = pages.lastOrNull()

    /** The page on top and the one under it, which shows while the top one is swiped away. */
    val shown: List<MobileRoute> get() = pages.takeLast(2)

    /** The page opened last, until Back: it slides in, one that was only covered does not. */
    var fresh: MobileRoute? = null
        private set

    fun open(route: MobileRoute) {
        if (top == route) return
        pages.add(route)
        fresh = route
    }

    fun back() {
        fresh = null
        pages.removeLastOrNull()
    }

    fun clear() = pages.clear()

    // A plain function: removeLast() of the list itself is missing from Android before 15.
    private fun MutableList<MobileRoute>.removeLastOrNull() {
        if (isNotEmpty()) removeAt(lastIndex)
    }
}

/**
 * The tabs at the bottom, by what the profile shows; Settings is always the last and always there. With nothing
 * to show yet the channels stay: their page is the one that offers to add a playlist.
 */
internal fun mobileTabs(visible: Set<MainSection>): List<MainSection> =
    listOf(MainSection.LIVE_TV, MainSection.MOVIES, MainSection.SERIES).filter { it in visible }
        .ifEmpty { listOf(MainSection.LIVE_TV) } + MainSection.SETTINGS

/** The tab for a section the app was left on, which may have no tab of its own here. */
internal fun List<MainSection>.tabFor(section: MainSection): MainSection = if (section in this) section else first()
