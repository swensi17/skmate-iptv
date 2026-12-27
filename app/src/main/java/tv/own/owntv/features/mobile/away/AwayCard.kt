@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.away

import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import tv.own.owntv.player.PlaybackEngine

/** What plays, as the notification says it. Without a [title] only the app is named. */
internal data class AwayCard(val title: String?, val line: String?, val logo: String?, val steps: Boolean) {
    companion object {
        /** An adult or a hidden channel: its name is nobody's business on a locked screen. */
        fun hidden(steps: Boolean) = AwayCard(null, null, null, steps)
    }
}

/** What plays, for the sound outside of the app and the small window. The phone's shell gives it while it is there. */
internal interface AwayPlayer {
    /** Null once nothing plays any more. */
    val engine: Flow<PlaybackEngine?>
    val cards: Flow<AwayCard>

    /** The picture's own shape, null until it is known. */
    val aspect: Flow<Float?>
    fun now(): PlaybackEngine?
    fun step(by: Int)
    fun close()
}

/** The programme under the channel's name: the one watched in the archive, never the one on air in its place. */
internal fun awayLine(channel: String, archive: Boolean, meta: Pair<String?, String?>, recorded: String?, onAir: String?): String? =
    if (archive) meta.first.takeIf { it != channel } ?: meta.second else recorded ?: onAir

private const val WIDEST = 2.35f
private const val NARROWEST = 0.42f
private const val WIDE = 16f / 9f
private const val RATIO_BASE = 1_000

/** The small window's sides for a picture; Android refuses anything much wider or narrower than a cinema screen. */
internal fun cornerRatio(aspect: Float?): Pair<Int, Int> {
    val shape = aspect?.takeIf { it.isFinite() && it > 0f } ?: WIDE
    return (shape.coerceIn(NARROWEST, WIDEST) * RATIO_BASE).roundToInt() to RATIO_BASE
}

/** Whether something is heard now or is about to be: loading, or waiting for the end of a call. */
internal fun sounds(playing: Boolean, buffering: Boolean, failed: Boolean, interrupted: Boolean): Boolean =
    interrupted || (!failed && (playing || buffering))
