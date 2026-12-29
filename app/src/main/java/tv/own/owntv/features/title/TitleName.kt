package tv.own.owntv.features.title

import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.picks.LibraryTitle

/*
 * How a film or a show is named on screen: its year stands once, in the line under the name. The name kept in the
 * library, by which it is found, starred and looked up, stays as the playlist wrote it.
 */

private val YearAtEnd = Regex("""\s*[(\[](?:19|20)\d\d[)\]]\s*$""")

/** The name without the year at its end; a name that is nothing but a year stays. */
internal fun nameWithoutYear(name: String): String = name.replace(YearAtEnd, "").ifBlank { name }

/** The name as it stands over a line with [year]; whole when there is none to show. */
internal fun nameOver(name: String, year: Int?): String = if (year == null) name else nameWithoutYear(name)

internal val MovieEntity.shownYear: Int? get() = (year ?: parsedYear)?.takeIf { it > 0 }
internal val SeriesEntity.shownYear: Int? get() = (year ?: parsedYear)?.takeIf { it > 0 }
internal val MovieEntity.shownName: String get() = nameOver(name, shownYear)
internal val SeriesEntity.shownName: String get() = nameOver(name, shownYear)

internal val LibraryTitle.shownYear: Int? get() = when (this) {
    is LibraryTitle.Film -> film.shownYear
    is LibraryTitle.Show -> show.shownYear
}
internal val LibraryTitle.shownName: String get() = nameOver(name, shownYear)
internal val LibraryTitle.rating: Double? get() = when (this) {
    is LibraryTitle.Film -> film.rating
    is LibraryTitle.Show -> show.rating
}
