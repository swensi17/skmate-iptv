package tv.own.owntv.player

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the player is given of the times of a stream. */
@androidx.annotation.OptIn(UnstableApi::class)
class SteadyTsTest {
    private val given = mutableListOf<Triple<Int, Long, Int>>()

    private inner class Kept(private val id: Int) : TrackOutput {
        override fun format(format: Format) = Unit
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int) = length
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) = Unit
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            given += Triple(id, timeUs, size)
        }
    }

    private val output = SteadyOutput(
        object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = Kept(id)
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        },
        SteadyClock(),
    )

    @Test
    fun `every track is given its samples by one steady clock`() {
        val tracks = listOf(output.track(1, C.TRACK_TYPE_VIDEO), output.track(2, C.TRACK_TYPE_AUDIO))
        for (at in listOf(59_000_000L, 59_500_000L, 0L, 500_000L)) tracks.forEach { it.sampleMetadata(at, 0, 7, 0, null) }
        val joint = 59_500_000L + SteadyClock.JOINT_US
        for (id in 1..2) {
            assertEquals(listOf(59_000_000L, 59_500_000L, joint, joint + 500_000L), given.filter { it.first == id }.map { it.second })
        }
        assertEquals(setOf(7), given.map { it.third }.toSet())
    }

    @Test
    fun `a sample with no time has none`() {
        output.track(1, C.TRACK_TYPE_VIDEO).sampleMetadata(C.TIME_UNSET, 0, 1, 0, null)
        assertEquals(C.TIME_UNSET, given.single().second)
    }
}
