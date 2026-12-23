package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * A finished video that plays as a channel, in the terms of the player's rewind: how many seconds are left to its
 * end, as an archive says how many it is behind live. The keys, the slider and the steps are then the archive's own.
 */
class FinishedVideoSeek(
    private val position: State<Long>,
    private val duration: State<Long>,
    private val seekBy: (Long) -> Unit,
) {
    val positionMs: Long get() = position.value
    val durationMs: Long get() = duration.value

    fun fraction(): Float = (positionMs.toFloat() / durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)

    /** Seconds to the end; the end itself counts as one, so the keys go on winding there. */
    fun leftSec(): Int = ((durationMs - positionMs) / MS_PER_SECOND).toInt().coerceAtLeast(1)

    fun reachSec(): Int = (durationMs / MS_PER_SECOND).toInt()

    /** [backSec] back, or on when negative, as the archive's scrub takes it. */
    fun scrub(backSec: Int) = seekBy(-backSec * MS_PER_SECOND)

    fun seekTo(fraction: Float) = seekBy((fraction * durationMs).toLong() - positionMs)

    fun toStart() = seekBy(-durationMs)

    private companion object {
        const val MS_PER_SECOND = 1_000L
    }
}

/** The finished video on screen, for the info's line; null on a true live channel and in its archive. */
val LocalFinishedVideo = compositionLocalOf<FinishedVideoSeek?> { null }

@Composable
fun rememberFinishedVideo(engine: PlaybackEngine, channel: Boolean): FinishedVideoSeek? {
    val finished by engine.finishedVideo.collectAsStateWithLifecycle()
    val position = engine.position.collectAsStateWithLifecycle()
    val duration = engine.duration.collectAsStateWithLifecycle()
    val seek = remember(engine) { FinishedVideoSeek(position, duration, engine::seekBy) }
    return seek.takeIf { finished && channel }
}
