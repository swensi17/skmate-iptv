package tv.own.owntv.player

import androidx.compose.runtime.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinishedVideoSeekTest {
    private class At(override var value: Long) : State<Long>

    private val position = At(600_000L)
    private val duration = At(3_600_000L)
    private val seek = FinishedVideoSeek(position, duration) { by ->
        position.value = (position.value + by).coerceIn(0L, duration.value)
    }

    /** The archive's keys count seconds behind live; for a finished video that is the time left to its end. */
    @Test fun theArchiveKeysWindTheVideo() {
        assertEquals(3_000, seek.leftSec())
        val back = archiveSeekTarget(seek.leftSec(), 60, back = true, reachSec = seek.reachSec())
        seek.scrub(back - seek.leftSec())
        assertEquals(540_000L, seek.positionMs)
        val on = archiveSeekTarget(seek.leftSec(), 120, back = false, reachSec = seek.reachSec())
        seek.scrub(on - seek.leftSec())
        assertEquals(660_000L, seek.positionMs)
    }

    @Test fun theKeysStopAtTheStartAndStillWindAtTheEnd() {
        val far = archiveSeekTarget(seek.leftSec(), 1_800, back = true, reachSec = seek.reachSec())
        seek.scrub(far - seek.leftSec())
        assertEquals(0L, seek.positionMs)
        position.value = duration.value
        assertTrue(inArchive { seek.leftSec() })
    }

    @Test fun aClickOnTheLineAndFromTheStart() {
        seek.seekTo(0.5f)
        assertEquals(1_800_000L, seek.positionMs)
        assertEquals(0.5f, seek.fraction(), 0.001f)
        seek.toStart()
        assertEquals(0L, seek.positionMs)
    }
}
