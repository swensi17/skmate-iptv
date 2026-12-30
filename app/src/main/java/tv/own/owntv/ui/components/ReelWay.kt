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

    /** Grows with every opening: each has a player of its own. */
    var turns by mutableIntStateOf(0)
        private set

    /** This way has been opened a second time already. */
    private var isAnew = false
    private var hasBroken = false

    /** Neither [reel] played nor is another way left. */
    fun isOver(reel: TrailerReel): Boolean = isShut || (reel.failed && !canTurn && !canOpenAnew(reel))

    /** The clip had been playing, by this way or another: it is not one that cannot be seen, and the list waits. */
    fun hasPlayed(reel: TrailerReel): Boolean = hasBroken || reel.isBroken

    private fun canOpenAnew(reel: TrailerReel) = reel.isBroken && !isAnew

    /**
     * [reel] did not play: the other way, from the place it had come to. One cut short is first opened once more by the
     * same way. A site that said nothing at all is closed.
     */
    fun turn(reel: TrailerReel) {
        if (reel.isClosed) gate.silent()
        if (reel.isBroken) hasBroken = true
        val isSame = canOpenAnew(reel)
        if (!isSame && !canTurn) return
        if (!isSame) at++
        open(reel, isSame)
    }

    /** From the beginning of the ways, by the viewer's word. */
    fun retry(reel: TrailerReel) {
        at = 0
        open(reel, isSame = false)
    }

    private fun open(reel: TrailerReel, isSame: Boolean) {
        isAnew = isSame
        from = reel.reached
        turns++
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
