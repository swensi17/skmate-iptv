package tv.own.owntv.core.metadata

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext

/**
 * Carried by a lookup made while the cursor only rests on a poster, before its page is opened. Such lookups have an
 * allowance of their own: looking around never takes what an opened page needs.
 */
object AheadOfPage : CoroutineContext.Element, CoroutineContext.Key<AheadOfPage> {
    override val key: CoroutineContext.Key<*> get() = this

    /** Whether the lookup running now is one of them. */
    internal suspend fun isOn(): Boolean = currentCoroutineContext()[AheadOfPage] != null
}
