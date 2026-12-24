package tv.own.owntv.features.recordings

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch

/** Focus in the recordings list, by row key: entry, back from a player, the neighbour of a deleted row. */
@Stable
internal class FileListFocus(val listState: LazyListState) {
    /** The rows' keys, top to bottom. */
    var keys by mutableStateOf(emptyList<String>())

    /** The folder button: where focus goes when the list has nothing to hold it. */
    val folder = FocusRequester()

    /** The row that has focus, or had it last. */
    var last by mutableStateOf<String?>(null)
        private set
    private var inList = false
    private var leftListAt = 0L
    private var acted: String? = null
    private var actedIndex = -1

    /** Playback went to another app: the window's focus has to be put back on the row on return. */
    var wentExternal = false

    private val rows = HashMap<String, FocusRequester>()

    fun of(key: String): FocusRequester = rows.getOrPut(key) { FocusRequester() }

    fun focused(key: String) { last = key }

    fun listFocusChanged(has: Boolean) {
        if (inList && !has) leftListAt = System.currentTimeMillis()
        inList = has
    }

    /** The row [key] is about to go: focus then moves to the one that takes its place. */
    fun acted(key: String) {
        acted = key
        actedIndex = keys.indexOf(key)
    }

    /** ▶ from the menu and the first opening: the first row, or the folder button when there is none. */
    fun enter(loaded: Boolean): Boolean {
        val first = keys.firstOrNull()
        if (first != null && tryFocus(of(first))) return true
        return loaded && tryFocus(folder)
    }

    /** Focus the row for [key], scrolling near it first when it is not composed (the index counts no group labels). */
    suspend fun focusRow(key: String) {
        if (tryFocus(of(key))) return
        runCatching { listState.scrollToItem(keys.indexOf(key).coerceAtLeast(0)) }
        withFrameNanos { }
        tryFocus(of(key))
    }

    /** A deleted row takes its focus with it: move to the row that now sits in its place. */
    suspend fun afterDelete() {
        val gone = acted ?: return
        if (gone in keys) return
        acted = null
        withFrameNanos { }
        val neighbour = keys.getOrNull(actedIndex.coerceAtMost(keys.lastIndex))
        if (neighbour != null) focusRow(neighbour) else tryFocus(folder)
    }

    /** A row that changes group (a recording ends) is laid out anew and drops focus: put it back, if lost just now. */
    suspend fun afterRegroup() {
        val key = last ?: return
        withFrameNanos { }
        withFrameNanos { }
        if (!inList && System.currentTimeMillis() - leftListAt < LOST_JUST_NOW_MS && key in keys) focusRow(key)
    }

    private fun tryFocus(target: FocusRequester): Boolean = runCatching { target.requestFocus() }.getOrDefault(false)

    private companion object {
        const val LOST_JUST_NOW_MS = 1_000L
    }
}

/** Keeps [focus] on a row through what happens to the list. [group] is whatever names the focused row's group. */
@Suppress("FunctionNaming")
@Composable
internal fun FileListFocusEffects(focus: FileListFocus, group: Any?) {
    LaunchedEffect(focus.keys) { focus.afterDelete() }
    LaunchedEffect(group) { focus.afterRegroup() }
    // Back from an external player the window regains focus on the menu; return it to the row that was played.
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (focus.wentExternal) {
            focus.wentExternal = false
            focus.last?.let { key -> scope.launch { withFrameNanos { }; withFrameNanos { }; focus.focusRow(key) } }
        }
    }
}

/** Returning from the player: back on the row that was played. */
@Suppress("FunctionNaming")
@Composable
internal fun FileListRestoreEffect(focus: FileListFocus, restore: Boolean, played: String?, onRestored: () -> Unit) {
    // Read once: a later tap must not count as what the player returns to.
    val target = remember { played }
    LaunchedEffect(restore, focus.keys.size) {
        if (!restore || focus.keys.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        if (target != null && target in focus.keys) focus.focusRow(target) else focus.enter(loaded = true)
        onRestored()
    }
}
