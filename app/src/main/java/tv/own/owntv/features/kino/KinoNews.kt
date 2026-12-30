@file:Suppress("FunctionNaming")

package tv.own.owntv.features.kino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.kino.KinoFilms
import tv.own.owntv.core.kino.KinoGoing
import tv.own.owntv.core.kino.KinoRow
import tv.own.owntv.core.kino.KinoTiles

/** The kept catalogue at once, then what the author changes while it is looked at ([isSeen]), not in the background. */
@Composable
internal fun KinoWatch(vm: KinoViewModel, isSeen: Boolean) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(vm) { vm.load() }
    val isOpen = isSeen && vm.reel == null
    LaunchedEffect(vm, owner, isOpen) {
        if (isOpen) owner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.watch() }
    }
}

/** The cards of one row, as they stand; the grid is one row. */
internal class KinoLine(val id: String, val keys: List<String>)

/**
 * Where the cursor goes when its card [at] is gone: to the one after it, else before it, else to the row beside. [at]
 * itself while the card is there; null when nothing of the page is left.
 */
internal fun besideGone(at: String, old: List<KinoLine>, now: List<KinoLine>): String? {
    val line = old.indexOfFirst { at.startsWith("${it.id}|") && at.removePrefix("${it.id}|") in it.keys }
    if (line < 0) return at
    val (id, keys) = old[line].let { it.id to it.keys }
    val key = at.removePrefix("$id|")
    val left = now.firstOrNull { it.id == id }?.keys.orEmpty().toHashSet()
    val place = keys.indexOf(key)
    val beside = listOf(place) + (place + 1..keys.lastIndex) + (place - 1 downTo 0)
    val rows = (line + 1..old.lastIndex) + (line - 1 downTo 0)
    return beside.firstOrNull { keys[it] in left }?.let { "$id|${keys[it]}" }
        ?: rows.firstNotNullOfOrNull { i ->
            now.firstOrNull { it.id == old[i].id }?.let { row -> row.keys.firstOrNull()?.let { "${row.id}|$it" } }
        }
}

/** The key of the first card of the row. */
internal fun KinoRow.firstCard(): String? = when (this) {
    is KinoFilms -> items.firstOrNull()?.key
    is KinoTiles -> tiles.firstOrNull()?.id
}

internal fun linesOf(view: KinoView, going: List<KinoGoing>): List<KinoLine> {
    view.grid?.let { films -> return listOf(KinoLine(GRID, films.map { it.key })) }
    val rows = view.rows.map { row ->
        when (row) {
            is KinoFilms -> {
                val all = ALL_CLIPS.takeIf { row.tube?.hasMore == true }
                KinoLine(row.key, row.items.map { it.key } + listOfNotNull(all))
            }
            is KinoTiles -> KinoLine(row.key, row.tiles.map { it.id })
        }
    }
    return if (going.isEmpty()) rows else listOf(KinoLine(GOING, going.map { it.item.key })) + rows
}

/** A film taken out of the catalogue may be the one under the cursor: the cursor goes to the card beside it. */
@Composable
internal fun KeepCursor(vm: KinoViewModel, view: KinoView) {
    val going by vm.going.collectAsStateWithLifecycle()
    val place = vm.place
    DisposableEffect(place) {
        onDispose {
            place.isHeld = false
            place.isPut = false
        }
    }
    // Read before the card leaves the screen and takes the cursor with it.
    val wasHeld = remember(view, going) { place.isHeld }
    val before = remember { Before(view, going) }
    LaunchedEffect(view, going) {
        before.isHeld = before.isHeld || wasHeld
        val at = place.at
        val to = withContext(Dispatchers.Default) {
            at?.let { besideGone(it, linesOf(before.view, before.going), linesOf(view, going)) }
        }
        before.view = view
        before.going = going
        if (to != at && place.at == at) {
            place.at = to
            before.isLost = true
        }
        if (before.isLost && before.isHeld) place.land()
        before.isLost = false
        before.isHeld = false
    }
}

/** What stood on the page; the rows may change again before the cursor is brought back ([isLost]). */
private class Before(var view: KinoView, var going: List<KinoGoing>) {
    var isHeld = false
    var isLost = false
}
