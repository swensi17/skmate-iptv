package tv.own.owntv.player

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is held of a channel before it is opened: from a key picture on, no longer than asked for. */
class StreamTailTest {

    @Test fun aChannelJoinedInTheMiddleStartsOnItsFirstKeyPicture() {
        val tail = StreamTail(keepMs = 1_000, maxBytes = MB)
        tail.feedAll(tables() + frames(from = 1, to = 4))
        assertFalse(tail.startable)
        tail.feedAll(frames(from = 4, to = 6))
        assertTrue(tail.startable)
        val first = tail.drain().packets()
        assertEquals("the tables come first", listOf(0, PMT_PID, VIDEO_PID), first.take(3).map { it.pid() })
        assertTrue("then the key picture", first[2].isKey())
    }

    @Test fun onlyTheNewestSecondsAreKept() {
        val tail = StreamTail(keepMs = 1_000, maxBytes = MB)
        tail.feedAll(tables() + frames(from = 0, to = 41))
        // A key picture every 2 s, the last at 20 s: the start is the newest one with a second behind it, at 18 s.
        val kept = tail.drain().packets().filter { it.pid() == VIDEO_PID }
        assertEquals(5, kept.size)
        assertTrue(kept.first().isKey())
    }

    @Test fun onceTakenNothingIsLostAndTheStreamGoesOn() {
        val tail = StreamTail(keepMs = 1_000, maxBytes = MB)
        tail.feedAll(tables() + frames(from = 0, to = 6))
        tail.take()
        tail.feedAll(frames(from = 6, to = 40))
        tail.close()
        val out = ByteArrayOutputStream()
        tail.copyTo(out)
        assertEquals(36, out.toByteArray().packets().count { it.pid() == VIDEO_PID })
    }

    @Test fun aStreamWithNoMarkedKeyPictureIsNeverStartedOn() {
        val tail = StreamTail(keepMs = 1_000, maxBytes = MB)
        tail.feedAll(tables() + frames(from = 0, to = 40, marked = false))
        assertFalse(tail.startable)
    }

    @Test fun tooMuchToKeepOrNoStreamAtAllIsGivenUp() {
        val big = StreamTail(keepMs = 1_000, maxBytes = 5 * PACKET)
        big.feedAll(tables() + frames(from = 1, to = 12))
        assertFalse(big.usable)
        val page = StreamTail(keepMs = 1_000, maxBytes = MB)
        page.feedAll(ByteArray(70_000) { 'a'.code.toByte() })
        assertFalse(page.usable)
    }

    @Test fun aSecondStreamOnlyWhereThePlaylistIsKnownToAllowIt() {
        assertFalse("unknown", ReadyChannel.allows(max = 0, others = 0))
        assertFalse(ReadyChannel.allows(max = 1, others = 0))
        assertTrue(ReadyChannel.allows(max = 2, others = 0))
        assertFalse("the other one records", ReadyChannel.allows(max = 2, others = 1))
        assertTrue(ReadyChannel.allows(max = 3, others = 1))
    }

    @Test fun aPlaylistOfSegmentsIsNotHeld() {
        assertTrue(ReadyChannel.canHold("http://tv.example/live/u/p/7.ts"))
        assertTrue(ReadyChannel.canHold("http://tv.example/play/7"))
        assertFalse(ReadyChannel.canHold("http://tv.example/7/index.m3u8?token=1"))
        assertFalse(ReadyChannel.canHold("rtsp://tv.example/7"))
        assertFalse("the rewind's own copy", ReadyChannel.canHold("http://127.0.0.1:4000/x/live.ts"))
    }

    // ---- a stream of a picture every half second, every fourth one a key picture ----

    private fun StreamTail.feedAll(bytes: ByteArray) = feed(bytes, bytes.size)

    private fun StreamTail.drain(): ByteArray {
        take(); close()
        return ByteArrayOutputStream().also(::copyTo).toByteArray()
    }

    private fun tables() = packet(0, pat()) + packet(PMT_PID, pmt())

    private fun frames(from: Int, to: Int, marked: Boolean = true): ByteArray =
        (from until to).fold(ByteArray(0)) { all, i -> all + frame(key = marked && i % KEY_EVERY == 0, ms = i * 500L) }

    private fun frame(key: Boolean, ms: Long): ByteArray {
        val p = ByteArray(PACKET)
        header(p, VIDEO_PID, control = 0x30)
        p[4] = 7
        p[5] = (0x10 or if (key) 0x40 else 0).toByte()
        val base = ms * 90
        p[6] = (base shr 25).toByte(); p[7] = (base shr 17).toByte(); p[8] = (base shr 9).toByte()
        p[9] = (base shr 1).toByte(); p[10] = ((base and 1) shl 7).toByte()
        p[14] = 1
        return p
    }

    private fun packet(pid: Int, payload: ByteArray): ByteArray {
        val p = ByteArray(PACKET)
        header(p, pid, control = 0x10)
        payload.copyInto(p, 4)
        return p
    }

    private fun header(p: ByteArray, pid: Int, control: Int) {
        p[0] = 0x47; p[1] = (0x40 or (pid shr 8)).toByte(); p[2] = pid.toByte(); p[3] = control.toByte()
    }

    private fun pat() = byteArrayOf(
        0, 0, 0xB0.toByte(), 13, 0, 1, 0xC1.toByte(), 0, 0, 0, 1, (0xE0 or (PMT_PID shr 8)).toByte(), PMT_PID.toByte(), 0, 0, 0, 0,
    )

    private fun pmt() = byteArrayOf(
        0, 2, 0xB0.toByte(), 18, 0, 1, 0xC1.toByte(), 0, 0, 0xE1.toByte(), 0, 0xF0.toByte(), 0,
        0x1B, (0xE0 or (VIDEO_PID shr 8)).toByte(), VIDEO_PID.toByte(), 0xF0.toByte(), 0, 0, 0, 0, 0,
    )

    private fun ByteArray.packets(): List<ByteArray> = toList().chunked(PACKET).map { it.toByteArray() }
    private fun ByteArray.pid(): Int = ((this[1].toInt() and 0x1F) shl 8) or (this[2].toInt() and 0xFF)
    private fun ByteArray.isKey(): Boolean = this[3].toInt() and 0x20 != 0 && this[5].toInt() and 0x40 != 0

    private companion object {
        const val PACKET = 188
        const val PMT_PID = 0x100
        const val VIDEO_PID = 0x101
        const val KEY_EVERY = 4
        const val MB = 1024 * 1024
    }
}
