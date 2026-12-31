package tv.own.owntv.ui.theme

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import tv.own.owntv.core.sports.RebuildState
import tv.own.owntv.core.sports.SportsActivityTracker
import tv.own.owntv.core.sync.EpgActivityTracker
import tv.own.owntv.core.sync.SyncActivityTracker
import tv.own.owntv.core.sync.TrendingActivityTracker

/**
 * The work that makes any box drop frames for a while: a frame missed under it says nothing of the animations.
 * [Work.tailMs]: what is left to do after it, the database put in order or the picture coming up to speed.
 */
internal class MotionLoad {
    enum class Work(val tailMs: Long) { DOWNLOAD(60_000L), CHANNEL(5_000L) }

    private val busyUntil = ConcurrentHashMap<Work, Long>()

    fun set(work: Work, isOn: Boolean, now: Long = uptimeMs()) {
        if (isOn) {
            busyUntil[work] = Long.MAX_VALUE
        } else if (busyUntil[work] == Long.MAX_VALUE) {
            busyUntil[work] = now + work.tailMs
        }
    }

    fun isCalm(now: Long): Boolean = busyUntil.values.all { now >= it }
}

internal fun uptimeMs(): Long = System.nanoTime() / 1_000_000L

/** The playlists, the guides, what is trending and the matches, for the whole run of the app. */
internal fun watchDownloads(scope: CoroutineScope) = scope.launch {
    val koin = GlobalContext.get()
    combine(
        koin.get<SyncActivityTracker>().active,
        koin.get<EpgActivityTracker>().active,
        koin.get<TrendingActivityTracker>().active,
        koin.get<SportsActivityTracker>().rebuild,
    ) { playlists, guides, trending, matches ->
        playlists.isNotEmpty() || guides.isNotEmpty() || trending.isNotEmpty() || matches is RebuildState.Running
    }.distinctUntilChanged().collect { MotionPrefs.load.set(MotionLoad.Work.DOWNLOAD, it) }
}
