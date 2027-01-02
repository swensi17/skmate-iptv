package tv.own.owntv.features.mobile

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.title.MorePlace

/** A page opened over the sections. */
internal sealed interface MobileRoute {
    data class Movie(val movie: MovieEntity) : MobileRoute {
        /** How far the page was read, for the way back from one opened over it. */
        val place = MorePlace()
    }
    data class Series(val show: SeriesEntity) : MobileRoute {
        val place = MorePlace()
    }

    /** A film of the hall; one of a library opens as [Movie]. */
    data class KinoFilm(val film: KinoItem) : MobileRoute {
        val place = MorePlace()
    }
    data object Playlists : MobileRoute
    data object AddPlaylist : MobileRoute
    data object AddLibrary : MobileRoute
    data class EditPlaylist(val source: SourceEntity) : MobileRoute
    data object Gestures : MobileRoute
    data object Tags : MobileRoute

    /** The groups of one playlist, or with [playlist] null of those on screen. */
    data class Groups(val section: MediaType, val playlist: Long? = null, val name: String? = null) : MobileRoute
    data object Guides : MobileRoute
    data object Recordings : MobileRoute
    data object Search : MobileRoute
    data object Motion : MobileRoute
    data object Bar : MobileRoute
    data object Rows : MobileRoute
    data object Subtitles : MobileRoute
    data object Backup : MobileRoute
    data object Versions : MobileRoute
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

    /** Where Back leads from a section, with no page opened over it. */
    var home: () -> Unit = {}

    fun back() {
        if (pages.isEmpty()) home()
        fresh = null
        pages.removeLastOrNull()
    }

    fun clear() = pages.clear()

    // A plain function: removeLast() of the list itself is missing from Android before 15.
    private fun MutableList<MobileRoute>.removeLastOrNull() {
        if (isNotEmpty()) removeAt(lastIndex)
    }
}
