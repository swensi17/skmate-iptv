package tv.own.owntv.features.title

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.picks.FilmMore
import tv.own.owntv.core.picks.LibraryTitle
import tv.own.owntv.core.picks.MoreRow
import tv.own.owntv.core.picks.MoreScope
import tv.own.owntv.core.picks.PageOf
import tv.own.owntv.core.picks.PickScope
import tv.own.owntv.ui.stage.KeptRows
import tv.own.owntv.ui.stage.keptList

/** The viewer's library beyond the page on screen, and the way to another title's own page in its section. */
@Stable
internal class TitleDoor(
    val films: StateFlow<PickScope>,
    val shows: StateFlow<PickScope>,
    val open: (LibraryTitle) -> Unit,
)

/** Null where there is no library to look into: the page is then without its rows. */
internal val LocalTitleDoor = compositionLocalOf<TitleDoor?> { null }

@Composable
internal fun rememberTitleDoor(
    films: StateFlow<PickScope>,
    shows: StateFlow<PickScope>,
    onOpen: (LibraryTitle) -> Unit,
): TitleDoor {
    val latest by rememberUpdatedState(onOpen)
    return remember(films, shows) { TitleDoor(films, shows) { latest(it) } }
}

/**
 * How far a page was read and what was found for it. Kept while another title's page lies over it, so Back shows it as
 * it was, with the cursor on the poster it went in by.
 */
@Stable
internal class MorePlace {
    val page = keptList()
    val list: LazyListState get() = page.state

    /** The poster another page was opened from. */
    var at by mutableStateOf<String?>(null)
    val card = FocusRequester()

    /** Another page lies over this one. */
    var isCovered by mutableStateOf(false)

    /** The actor whose films are shown under the faces. */
    var who by mutableStateOf<CastMember?>(null)
        private set

    /** What [who] plays in; null while it is looked for. */
    var plays by mutableStateOf<List<LibraryTitle>?>(null)
        private set
    var rows by mutableStateOf<List<MoreRow>>(emptyList())
        private set
    private var found: Pair<Int?, Boolean>? = null
    private val strips = KeptRows()

    @Composable
    fun strip(row: String): LazyListState = strips.of(row).shown()

    /** The same face again hides what it showed. */
    fun press(person: CastMember) {
        plays = null
        who = person.takeIf { it != who }
    }

    suspend fun look(more: FilmMore, page: PageOf, isKnown: Boolean, scope: () -> MoreScope) {
        val asked = page.tmdbId to isKnown
        if (found == asked) return
        // At once when the viewer goes down, else when the page has stood a moment: it opens with nothing in its way.
        withTimeoutOrNull(STOOD_MS) { snapshotFlow { list.isScrolled }.first { it } }
        if (!isKnown) delay(UNKNOWN_MS)
        rows = more.under(page, scope())
        found = asked
    }

    suspend fun lookFor(person: CastMember, more: FilmMore, page: PageOf, scope: MoreScope) {
        if (plays != null) return
        plays = more.ofActor(person, page, scope)
        // The row comes under the faces: at the foot of the screen it would open out of sight.
        castAt()?.let { list.animateScrollToItem(it) }
    }

    private fun castAt(): Int? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == CAST }?.index

    private companion object {
        const val STOOD_MS = 1_500L

        /** TMDB may still be asked which film it is: without an answer the playlist's own group is shown alone. */
        const val UNKNOWN_MS = 5_000L
    }
}

/** The rows of [place] and where a poster of them leads; [hasActors]: a face can be pressed. */
@Stable
internal class MoreUi(val place: MorePlace, val hasActors: Boolean, val open: (LibraryTitle) -> Unit)

/** The list of a title's page, standing where the page was left; its own when there are no rows under it. */
@Composable
internal fun MoreUi?.rememberPageList(): LazyListState {
    val kept = remember { this?.place?.page }
    return kept?.shown() ?: remember { LazyListState() }
}

/** What stands under the page [page] of a title, looked for off the main thread. [isTmdb]: TMDB may be asked. */
@Composable
internal fun rememberMore(page: PageOf, isTmdb: Boolean, place: MorePlace, onOpen: (LibraryTitle) -> Unit): MoreUi? {
    val door = LocalTitleDoor.current ?: return null
    val more = koinInject<FilmMore>()
    val films by door.films.collectAsStateWithLifecycle()
    val shows by door.shows.collectAsStateWithLifecycle()
    val hasTitles = films.sourceIds.isNotEmpty() || shows.sourceIds.isNotEmpty()
    val open by rememberUpdatedState(onOpen)
    LaunchedEffect(place, page.tmdbId, isTmdb, hasTitles) {
        if (hasTitles) place.look(more, page, isKnown = page.tmdbId != null || !isTmdb) { MoreScope(films, shows) }
    }
    LaunchedEffect(place, place.who, hasTitles) {
        val who = place.who
        if (who != null && hasTitles) place.lookFor(who, more, page, MoreScope(films, shows))
    }
    return remember(place, isTmdb) { MoreUi(place, isTmdb) { open(it) } }
}

/** The list's own name of the row of faces. */
internal const val CAST = "cast"
