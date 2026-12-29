package tv.own.owntv.features.movies

import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.features.title.MorePlace

/** A film whose page is open, with its place there. */
internal class OpenFilm(val film: MovieEntity) {
    val place = MorePlace()
}
