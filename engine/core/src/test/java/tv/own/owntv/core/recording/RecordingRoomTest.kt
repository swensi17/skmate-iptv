package tv.own.owntv.core.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus

class RecordingRoomTest {
    private val now = 10_000_000L

    private fun row(status: RecordingStatus, bytes: Long, seconds: Long, ended: Long = now) = RecordingEntity(
        profileId = 1, sourceId = 1, channelId = 1, channelName = "One", streamUrl = "", title = "News",
        programmeStartMs = 0, programmeStopMs = 1, startMs = 0, stopMs = 1, status = status, bytes = bytes,
        startedAt = ended - seconds * 1000, endedAt = if (status == RecordingStatus.COMPLETED) ended else null,
    )

    @Test
    fun `with nothing measured an ordinary channel is assumed`() {
        assertEquals(RecordingRoom.USUAL_BYTES_PER_SECOND, RecordingRoom.rate(emptyList(), now))
        // Seconds long: too short to tell anything.
        assertEquals(RecordingRoom.USUAL_BYTES_PER_SECOND, RecordingRoom.rate(listOf(row(RecordingStatus.COMPLETED, 9_000_000, 3)), now))
    }

    @Test
    fun `finished recordings say what the next one takes`() {
        val rows = listOf(row(RecordingStatus.COMPLETED, 100_000_000, 100), row(RecordingStatus.COMPLETED, 300_000_000, 100))
        assertEquals(2_000_000L, RecordingRoom.rate(rows, now))
    }

    @Test
    fun `recordings that run at once take the space together`() {
        val rows = listOf(row(RecordingStatus.RECORDING, 100_000_000, 100), row(RecordingStatus.RECORDING, 200_000_000, 100))
        assertEquals(3_000_000L, RecordingRoom.rate(rows, now))
        // One that only began counts as an ordinary one.
        assertEquals(1_000_000L + RecordingRoom.USUAL_BYTES_PER_SECOND, RecordingRoom.rate(listOf(rows[0], row(RecordingStatus.RECORDING, 0, 1)), now))
    }

    @Test
    fun `the reserve is not counted as room`() {
        assertEquals(0L, RecordingRoom.secondsLeft(RecordingRules.RESERVE_BYTES, 1_000_000))
        assertEquals(0L, RecordingRoom.secondsLeft(0L, 1_000_000))
        assertEquals(60L, RecordingRoom.secondsLeft(RecordingRules.RESERVE_BYTES + 60_000_000, 1_000_000))
    }

    @Test
    fun `less than an hour is little`() {
        assertTrue(RecordingRoom.isLow(3_599))
        assertFalse(RecordingRoom.isLow(3_600))
    }

    @Test
    fun `a guess is rounded down`() {
        assertEquals(listOf(0, 7, 40, 60, 100), listOf(59L, 7 * 60L, 44 * 60L, 69 * 60L, 109 * 60L).map(RecordingRoom::roundedMinutes))
    }
}
