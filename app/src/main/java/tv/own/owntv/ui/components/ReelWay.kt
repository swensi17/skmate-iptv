package tv.own.owntv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.core.metadata.TmdbWay
import tv.own.owntv.core.metadata.TmdbWays

/**
 * By which site a clip plays: YouTube's by its key [main], or the same film at the [spare] address where a provider
 * closes YouTube. That it is closed is remembered for a day in [tube], and only once the spare one has played: without
 * the network at all neither does.
 */
@Stable
internal class ReelWay(main: String, spare: String?, from: Float, private val tube: TmdbWay) {
    private val ways: List<String> = when {
        spare == null || SiteTalk.isSite(main) -> listOf(main)
        tube.serverFirst -> listOf(spare, main)
        else -> listOf(main, spare)
    }
    private var at by mutableIntStateOf(0)
    private var wasSilent = false
    val key: String get() = ways[at]

    /** Where it goes on from, in seconds. */
    var from: Float = from
        private set
    val canTurn: Boolean get() = at < ways.lastIndex

    /** [reel] did not play: the other way, from the place it had come to. */
    fun turn(reel: TrailerReel) {
        if (!canTurn) return
        from = reel.reached
        wasSilent = reel.isSilent
        at++
    }

    /** A way that plays tells of the other one; a clip that was refused by itself says nothing of YouTube. */
    fun begun() {
        if (ways.size == 1) return
        if (!SiteTalk.isSite(key)) tube.came(server = false) else if (wasSilent) tube.came(server = true)
    }
}

@Composable
internal fun rememberReelWay(videoKey: String, film: ReelFilm?): ReelWay {
    val ways = koinInject<TmdbWays>()
    return remember(videoKey) { ReelWay(videoKey, film?.spare, (film?.startMs ?: 0L) / MS, ways.tube) }
}

/** How long [reel] is waited for, and what comes when it does not play. */
@Composable
internal fun reelPatience(reel: TrailerReel, way: ReelWay) {
    LaunchedEffect(reel, reel.at, reel.started) {
        if (reel.started) way.begun()
        if (reel.started || reel.failed) return@LaunchedEffect
        delay(TrailerReel.ANSWER_MS)
        // With nothing else to play a slow box has its time.
        if (reel.isReady || !way.canTurn) delay(TrailerReel.START_MS - TrailerReel.ANSWER_MS)
        reel.late()
    }
    LaunchedEffect(reel, reel.failed) { if (reel.failed) way.turn(reel) }
}

private const val MS = 1_000f
