package tv.own.owntv.core.launcher

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * The first [limit] items that [from] comes to, in its order, looking no further than that takes. [prepare] is the
 * cheap look at one entry (null: it is not listed) and hands back the costly rest; as many of those run side by side
 * as there are places left, and one that comes to nothing is made up for by the entries after it.
 */
internal suspend fun <T, R : Any> firstBuilt(
    from: List<T>,
    limit: Int,
    prepare: suspend (T) -> (suspend () -> R?)?,
): List<R> = coroutineScope {
    val out = ArrayList<R>(limit)
    val rest = from.iterator()
    while (out.size < limit && rest.hasNext()) {
        val batch = ArrayList<suspend () -> R?>()
        while (batch.size < limit - out.size && rest.hasNext()) prepare(rest.next())?.let { batch.add(it) }
        out += batch.map { build -> async { build() } }.awaitAll().filterNotNull()
    }
    out
}
