package tv.own.owntv.features.movies

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.picks.LibraryTitle
import tv.own.owntv.features.title.LocalTitleDoor

/**
 * The page of [first] and those opened one from another over it: each stays under the next, so Back shows it at once
 * with the cursor on the poster it was left by. A film played from here comes back to the same pages.
 */
@Composable
internal fun moviePages(
    first: MovieEntity,
    vm: MovieViewModel,
    onPlay: (MovieEntity, Long) -> Unit,
    onExit: () -> Unit,
) {
    val open = remember(first.id) {
        val kept = vm.openFilms.takeIf { it.lastOrNull()?.film?.id == first.id } ?: listOf(OpenFilm(first))
        mutableStateListOf<OpenFilm>().apply { addAll(kept) }
    }
    LaunchedEffect(open) { vm.openFilms = emptyList() }
    val door = LocalTitleDoor.current
    open.forEach { page ->
        key(page) {
            MoviePage(
                page.film, vm,
                onPlay = { at ->
                    onPlay(page.film, at)
                    vm.openFilms = open.toList()
                },
                onExit = { if (open.size > 1) open.remove(page) else onExit() },
                place = page.place,
                isCovered = page !== open.last(),
                onOpen = { title ->
                    if (title is LibraryTitle.Film) open.put(title.film) else door?.open?.invoke(title)
                },
            )
        }
    }
}

private fun SnapshotStateList<OpenFilm>.put(film: MovieEntity) {
    // The one it all began from stays; of the rest the oldest gives way, or a weak box would hold them all.
    if (size >= DEEPEST) removeAt(1)
    add(OpenFilm(film))
}

private const val DEEPEST = 5
