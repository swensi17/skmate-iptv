package tv.own.owntv.core.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryPlanTest {
    private val aac = "audio/mp4a-latm"
    private fun ts(video: String? = "video/avc", audio: List<String> = listOf(aac), bytes: Long = 1_000_000_000L) =
        RecordingContents(isMp4 = false, video = video, audio = audio, bytes = bytes)

    @Test
    fun `an ordinary channel is repacked into mp4`() {
        assertEquals(GalleryWay.MP4_REPACKED, GalleryPlan.wayFor(ts(), silent = false, sdk = 34))
        assertEquals(GalleryWay.MP4_REPACKED, GalleryPlan.wayFor(ts("video/hevc"), silent = false, sdk = 34))
        assertEquals(GalleryWay.MP4_REPACKED, GalleryPlan.wayFor(ts(audio = emptyList()), silent = false, sdk = 34))
    }

    @Test
    fun `what mp4 cannot hold is kept as it is and no track is lost`() {
        listOf(ts("video/mpeg2"), ts(audio = listOf("audio/ac3")), ts(audio = listOf(aac, "audio/mpeg-L2")), ts(video = null)).forEach {
            assertEquals("$it", GalleryWay.TS_AS_IS, GalleryPlan.wayFor(it, silent = false, sdk = 34))
        }
    }

    @Test
    fun `android 7 and files past four gigabytes are not repacked`() {
        assertEquals(GalleryWay.TS_AS_IS, GalleryPlan.wayFor(ts(), silent = false, sdk = 24))
        assertEquals(GalleryWay.TS_AS_IS, GalleryPlan.wayFor(ts(bytes = 5_000_000_000L), silent = false, sdk = 34))
    }

    @Test
    fun `a recording that is an mp4 already is only copied`() {
        val muxed = RecordingContents(isMp4 = true, video = "video/avc", audio = listOf("audio/eac3"), bytes = 9_000_000_000L)
        assertEquals(GalleryWay.MP4_AS_IS, GalleryPlan.wayFor(muxed, silent = false, sdk = 24))
    }

    @Test
    fun `the sound goes whatever it is, or the viewer is told it cannot`() {
        assertEquals(GalleryWay.MP4_REPACKED, GalleryPlan.wayFor(ts(audio = listOf("audio/ac3")), silent = true, sdk = 34))
        assertNull(GalleryPlan.wayFor(ts("video/mpeg2"), silent = true, sdk = 34))
        assertNull(GalleryPlan.wayFor(ts(), silent = true, sdk = 24))
    }

    @Test
    fun `an mp4 is known by its contents`() {
        assertTrue(GalleryPlan.isMp4(byteArrayOf(0, 0, 0, 32) + "ftyp".toByteArray()))
        assertFalse(GalleryPlan.isMp4(byteArrayOf(0x47, 0x40, 0, 0x10, 0, 0, 0, 0)))
        assertFalse(GalleryPlan.isMp4(ByteArray(0)))
    }

    @Test
    fun `the copy is named after the recording and its container`() {
        val plain = GalleryPlan.nameFor("One", "News", 0L, GalleryWay.MP4_REPACKED, null)
        assertTrue(plain, plain.startsWith("One - News - ") && plain.endsWith(".mp4"))
        val silent = GalleryPlan.nameFor("One", "News", 0L, GalleryWay.MP4_REPACKED, "без звука")
        assertTrue(silent, silent.endsWith(" (без звука).mp4"))
        assertTrue(GalleryPlan.nameFor("One", "News", 0L, GalleryWay.TS_AS_IS, null).endsWith(".ts"))
        assertFalse(GalleryPlan.nameFor("A/B", "C:D", 0L, GalleryWay.TS_AS_IS, null).contains(Regex("[/:]")))
    }

    @Test
    fun `a copy nobody asked for leaves the recorder its reserve`() {
        val free = 1_000L * 1024 * 1024
        val bytes = 700L * 1024 * 1024
        assertTrue(GalleryPlan.hasRoom(bytes, free, asked = true))
        assertFalse(GalleryPlan.hasRoom(bytes, free, asked = false))
        assertFalse(GalleryPlan.hasRoom(free, free, asked = true))
    }

    @Test
    fun `a copy that stopped halfway is not a copy`() {
        assertTrue(GalleryPlan.isWhole(readBytes = 940, sourceBytes = 1000))
        assertFalse(GalleryPlan.isWhole(readBytes = 500, sourceBytes = 1000))
    }
}

class JoinedTimeTest {
    @Test
    fun `an even recording begins at nought and keeps its times`() {
        val time = JoinedTime()
        assertEquals(0L, time.place(0, 7_000_000))
        assertEquals(20_000L, time.place(1, 7_020_000))
        assertEquals("shown before the one it comes after", 80_000L, time.place(0, 7_080_000))
        assertEquals(40_000L, time.place(0, 7_040_000))
    }

    @Test
    fun `after a reconnect both tracks go on together`() {
        val time = JoinedTime()
        time.place(0, 0)
        time.place(1, 0)
        time.place(0, 1_000_000)
        time.place(1, 1_000_000)
        // The channel's clock starts anywhere, behind or far ahead.
        for (clock in listOf(90_000_000_000L, 5_000L)) {
            val from = time.furthest
            assertEquals(from + 40_000, time.place(0, clock))
            assertEquals("the sound keeps its distance", from + 60_000, time.place(1, clock + 20_000))
            assertEquals(from + 80_000, time.place(0, clock + 40_000))
        }
    }

    @Test
    fun `sound still coming from before the jump stays where it was`() {
        val time = JoinedTime()
        time.place(0, 0)
        time.place(1, 0)
        time.place(0, 500_000)
        time.place(0, 80_000_000)
        assertEquals(400_000L, time.place(1, 400_000))
        assertEquals(560_000L, time.place(1, 80_020_000))
    }
}

class AdtsTest {
    private fun frame(payload: Int): ByteArray {
        val length = payload + 7
        return byteArrayOf(
            0xFF.toByte(), 0xF1.toByte(), 0x4C, (0x80 or (length shr 11)).toByte(), (length shr 3 and 0xFF).toByte(),
            ((length and 7 shl 5) or 0x1F).toByte(), 0xFC.toByte(),
        ) + ByteArray(payload)
    }

    @Test
    fun `every frame of a piece is found without its header`() {
        val data = frame(100) + frame(2000)
        assertEquals(listOf(Adts.Frame(7, 100), Adts.Frame(114, 2000)), Adts.frames(data, data.size))
    }

    @Test
    fun `bare aac is left as it is`() {
        assertNull(Adts.frames(byteArrayOf(0x21, 0x10, 0x04, 0x60, 1, 2, 3, 4), 8))
        val cut = frame(100)
        assertNull("a frame cut short", Adts.frames(cut, cut.size - 1))
        assertNull(Adts.frames(ByteArray(0), 0))
    }
}
