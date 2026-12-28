package tv.own.owntv.features.drm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.customize.CustomizedCategory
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
        val rows = now.rows.map { it.railKey() }
        val before = ask.before?.let(lists::keyOf)
        // The row it was put before may be gone by now: then everything stays where it was.
        if (rows.getOrNull(now.activeIndex) != key || (ask.before != null && before !in rows)) {
            vm.cancelCategoryMove()
            return
        }
        val to = placeFor(rows, now.activeIndex, before)
        vm.moveCategory(now.activeIndex, to)
        vm.commitCategoryMove()
        lists.ordered(rows.toMutableList().apply { add(to, removeAt(now.activeIndex)) }.filterNotNull())
    }
}

private fun CustomizedCategory.railKey(): LiveKey? =
    categoryId?.let { LiveKey.Folder(it) } ?: customId?.let { LiveKey.Custom(it) }

/** Where the item at [from] stands once it is put before [before]; the end without one. */
internal fun <T> placeFor(items: List<T>, from: Int, before: T?): Int {
    val at = if (before == null) -1 else items.indexOf(before)
    return if (at < 0) items.lastIndex else if (at > from) at - 1 else at
}
