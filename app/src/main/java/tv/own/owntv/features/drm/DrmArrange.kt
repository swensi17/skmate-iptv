package tv.own.owntv.features.drm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveViewModel

/** The order is read from the database; a list that cannot be moved never comes. */
private const val READ_WITHIN_MS = 5_000L

/** Channels and categories put elsewhere or hidden, by the same means as on the app's own channels screen. */
internal class DrmArrange(
    private val vm: LiveViewModel,
    private val lists: DrmLists,
    private val scope: CoroutineScope,
) {
    /** False when [ask] is about something else. */
    fun heard(ask: DrmAsk): Boolean {
        when (ask) {
            is DrmAsk.Move -> lists.keyOf(ask.category)?.let { scope.launch { move(ask, it) } }
            is DrmAsk.MoveCategory -> lists.keyOf(ask.category)?.let { scope.launch { moveCategory(ask, it) } }
            is DrmAsk.Hide -> lists[ask.channel]?.let(vm::hideChannel)
            is DrmAsk.HideCategory -> lists.keyOf(ask.category)?.let(vm::hideCategory)
            else -> return false
        }
        return true
    }

    private suspend fun move(ask: DrmAsk.Move, key: LiveKey) {
        val channel = lists[ask.channel] ?: return
        vm.enterMoveMode(channel, key)
        val now = withTimeoutOrNull(READ_WITHIN_MS) { vm.moveState.filterNotNull().first() } ?: return
        val to = placeFor(now.items.map { it.id }, now.activeIndex, ask.before)
        vm.move(now.activeIndex, to)
        vm.commitMove()?.join()
        lists.reread()
    }

    private suspend fun moveCategory(ask: DrmAsk.MoveCategory, key: LiveKey) {
        vm.enterCategoryMoveMode(key)
        val now = withTimeoutOrNull(READ_WITHIN_MS) { vm.categoryMoveState.filterNotNull().first() } ?: return
        // The same list on both sides, or nothing is moved: two playlists can have categories of one name.
        val own = lists.own()
        if (own.size == now.rows.size && own.getOrNull(now.activeIndex) == ask.category) {
            vm.moveCategory(now.activeIndex, placeFor(own, now.activeIndex, ask.before))
            vm.commitCategoryMove()
        } else {
            vm.cancelCategoryMove()
        }
    }
}

/** Where the item at [from] stands once it is put before [before]; the end without one. */
internal fun <T> placeFor(items: List<T>, from: Int, before: T?): Int {
    val at = if (before == null) -1 else items.indexOf(before)
    return if (at < 0) items.lastIndex else if (at > from) at - 1 else at
}
