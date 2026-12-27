package tv.own.owntv.features.live

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.live.LiveKey

private const val LEAVES_WITHIN_MS = 1_500L

/** The category that takes the place of a hidden one: the next in the list, or the one before where it was the last. */
internal fun List<LiveRailItem>.beside(key: LiveKey): LiveKey? {
    val at = indexOfFirst { it.key == key }
    return if (at < 0) null else (getOrNull(at + 1) ?: getOrNull(at - 1))?.key
}

/** Hiding is written first and the list follows: a row found before that would be one off once it does. */
internal suspend fun awaitLeft(key: LiveKey?, rail: () -> List<LiveRailItem>) {
    if (key == null) return
    withTimeoutOrNull(LEAVES_WITHIN_MS) { snapshotFlow { rail().none { it.key == key } }.first { it } }
}
