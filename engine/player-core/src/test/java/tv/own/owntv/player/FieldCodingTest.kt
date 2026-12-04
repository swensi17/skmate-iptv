package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FieldCodingTest {
    // Sequence parameter sets taken from real channels of one provider.
    private val firstOrig = "67640028ac34a501e0111f780a10101014000003000400000300ca50" // 1080i, field pictures
    private val renOrig = "27640029ac2d301e0111f780a5010101400000fa000030d43a1000243d0001cafdbdef83b4386270" // 1080i
    private val firstHd = "67640028ac2b403c0113f2e022000007d0000186a1c000006acf800019f09d779705" // 1080p25
    private val mirOrig = "274d0028968803c0113f2ffe0110010e9404040500000300020000030064e84001ab30001aac3bdef83b4386324000" // 1080p, Main

    @Test fun `field pictures are told from frames`() {
        assertEquals(FieldCoding.Scan.FIELDS, FieldCoding.spsScan(hex(firstOrig)))
        assertEquals(FieldCoding.Scan.FIELDS, FieldCoding.spsScan(hex(renOrig)))
        assertEquals(FieldCoding.Scan.FRAMES, FieldCoding.spsScan(hex(firstHd)))
        assertEquals(FieldCoding.Scan.FRAMES, FieldCoding.spsScan(hex(mirOrig)))
    }

    @Test fun `a cut parameter set is unknown, not a guess`() {
        assertEquals(FieldCoding.Scan.UNKNOWN, FieldCoding.spsScan(hex(firstOrig).copyOf(6)))
    }

    @Test fun `the parameter set is found in a transport stream`() {
        assertEquals(FieldCoding.Scan.FIELDS, FieldCoding.scanTs(ts(hex(firstOrig))))
        assertEquals(FieldCoding.Scan.FRAMES, FieldCoding.scanTs(ts(hex(firstHd))))
    }

    @Test fun `hevc or no video is unknown`() {
        assertEquals(FieldCoding.Scan.UNKNOWN, FieldCoding.scanTs(ts(hex(firstOrig), streamType = 0x24)))
        assertEquals(FieldCoding.Scan.UNKNOWN, FieldCoding.scanTs(ByteArray(1000)))
    }

    @Test fun `the playlists lead to the newest plain segment`() {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nhd/index.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=2\nsd.m3u8\n"
        assertEquals("hd/index.m3u8", FieldProbe.firstVariant(master))
        val media = "#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXTINF:5,\nseg1.ts\n#EXTINF:5,\nseg2.ts\n"
        assertEquals("seg2.ts", FieldProbe.mediaSegment(media))
        assertNull(FieldProbe.mediaSegment("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\"\n#EXTINF:5,\na.ts\n"))
        assertNull(FieldProbe.mediaSegment("#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:5,\na.m4s\n"))
        assertEquals("http://h/live/hd/seg2.ts", FieldProbe.resolve("http://h/live/hd/index.m3u8?t=1", "seg2.ts"))
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** PAT, PMT and one video packet carrying a PES with an access unit delimiter, [sps] and a slice start. */
    private fun ts(sps: ByteArray, streamType: Int = 0x1b): ByteArray {
        val pat = section(byteArrayOf(0x00, 0xb0.toByte(), 0x0d, 0, 1, 0xc1.toByte(), 0, 0, 0, 1, 0xe1.toByte(), 0x00))
        val pmt = section(
            byteArrayOf(
                0x02, 0xb0.toByte(), 0x12, 0, 1, 0xc1.toByte(), 0, 0, 0xe1.toByte(), 0x01, 0xf0.toByte(), 0,
                streamType.toByte(), 0xe1.toByte(), 0x01, 0xf0.toByte(), 0,
            ),
        )
        val es = byteArrayOf(0, 0, 0, 1, 9, 0xf0.toByte(), 0, 0, 0, 1) + sps + byteArrayOf(0, 0, 0, 1, 0x65, 0x88.toByte())
        val pes = byteArrayOf(0, 0, 1, 0xe0.toByte(), 0, 0, 0x80.toByte(), 0, 0) + es
        return packet(0x000, pat) + packet(0x100, pmt) + packet(0x101, pes)
    }

    private fun section(body: ByteArray) = byteArrayOf(0) + body + ByteArray(4)

    private fun packet(pid: Int, payload: ByteArray): ByteArray {
        val p = ByteArray(188) { 0xff.toByte() }
        p[0] = 0x47; p[1] = (0x40 or (pid shr 8)).toByte(); p[2] = (pid and 0xff).toByte(); p[3] = 0x10
        payload.copyInto(p, 4)
        return p
    }
}
