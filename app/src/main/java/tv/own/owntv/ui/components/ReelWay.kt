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
import tv.own.owntv.core.kino.KinoStore
import tv.own.owntv.core.kino.TubeGate

/**
 * By which site a clip plays: YouTube's by its key [main], or the same film at the [spare] address, first where YouTube
 * is known to be closed ([gate]).
 */
@Stable
internal class ReelWay(main: String, spare: String?, from: Float, private val gate: TubeGate) {
    private val ways: List<String> = when {
        spare == null || SiteTalk.isSite(main) -> listOf(main)
        gate.isClosed.value -> listOf(spare, main)
        else -> listOf(main, spare)
    }

    /** It is on YouTube alone, and that is closed: nothing to wait for. */
    val isShut: Boolean = ways.size == 1 && !SiteTalk.isSite(main) && gate.isClosed.value
    private var at by mutableIntStateOf(0)
    val key: String get() = ways[at]

    /** Where it goes on from, in seconds. */
    var from: Float = from
        private set
    val canTurn: Boolean get() = at < ways.lastIndex

    /** Neither [reel] played nor is another way left. */
    fun isOver(reel: TrailerReel): Boolean = isShut || (reel.failed && !canTurn)

    /** [reel] did not play: the other way, from the place it had come to. A site that said nothing at all is closed. */
    fun turn(reel: TrailerReel) {
        if (reel.isClosed) gate.silent()
        if (!canTurn) return
        from = reel.reached
        at++
    }

    fun begun() {
        if (!SiteTalk.isSite(key)) gate.played()
    }
}

@Composable
internal fun rememberReelWay(videoKey: String, film: ReelFilm?): ReelWay {
    val store = koinInject<KinoStore>()
    return remember(videoKey) { ReelWay(videoKey, film?.spare, (film?.startMs ?: 0L) / MS, store.gate) }
}

/** How long [reel] is waited for, and what comes when it does not play. */
@Composable
internal fun reelPatience(reel: TrailerReel, way: ReelWay) {
    LaunchedEffect(reel, reel.at, reel.started) {
        if (reel.started) way.begun()
        if (reel.started || reel.failed || way.isShut) return@LaunchedEffect
        delay(TrailerReel.ANSWER_MS)
        // With nothing else to play a slow box has its time.
        if (reel.isReady || !way.canTurn) delay(TrailerReel.START_MS - TrailerReel.ANSWER_MS)
        reel.late()
    }
    LaunchedEffect(reel, reel.failed) { if (reel.failed) way.turn(reel) }
}

private const val MS = 1_000f
