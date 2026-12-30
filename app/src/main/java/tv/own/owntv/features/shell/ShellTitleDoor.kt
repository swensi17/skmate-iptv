package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.picks.LibraryTitle
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.title.TitleDoor
import tv.own.owntv.features.title.rememberTitleDoor

/** The way to a title's page in its own section; [onSection] brings that section on screen. */
@Composable
internal fun shellTitleDoor(
    movies: MovieViewModel,
    series: SeriesViewModel,
    onSection: (MainSection) -> Unit,
): TitleDoor =
    rememberTitleDoor(movies.pickScope, series.pickScope) { title ->
        when (title) {
            is LibraryTitle.Film -> movies.showPage(title.film)
            is LibraryTitle.Show -> series.openSeries(title.show)
        }
        onSection(if (title is LibraryTitle.Film) MainSection.MOVIES else MainSection.SERIES)
    }
