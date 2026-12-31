package tv.own.owntv.core.timeshift

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** A saved copy across a joint of its stream, as a player reads it: in play, paused there, behind it and rewound over it. */
class TsSteadyClockTest {
    private val dir: File = Files.createTempDirectory("steady-test").toFile()
    private val now = AtomicLong(1_000_000L)
    private val session = TimeshiftSession("tok", "ch", File(dir, "s"), clock = { now.get() })
    private var cutter = TsCutter(targetMs = 2_000L, wallClock = { now.get() })
    private val sent = ByteArrayOutputStream()
    private val sink = object : TsCutter.Sink {
        var open = false
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            if (!open) { session.beginPiece(); open = true }
            session.write(bytes, offset, length)
        }
        override fun cut(durationMs: Long) {
            session.endPiece(durationMs)
            session.beginPiece()
        }
    }

    @After
    fun cleanUp() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun send(vararg packets: ByteArray) = packets.forEach {
        sent.write(it)
        cutter.feed(it, 0, it.size, sink)
        session.flush()
    }

    /** What the provider sends of [from]..[to] by its own clock: a picture and a sound every [FRAME], a second ahead of the clock. */
    private fun air(from: Long, to: Long) {
        for (at in from until to step FRAME) {
            send(video(at, at + AHEAD), sound(at + AHEAD))
            now.addAndGet(FRAME)
        }
    }

    private class Time(val pid: Int, val clock: Long?, val pts: Long)

    /** The times in [count] picture and sound packets of [input], in ms. */
    private fun times(input: InputStream, count: Int): List<Time> {
        val out = mutableListOf<Time>()
        val p = ByteArray(TsCutter.PACKET)
        while (out.size < count) {
            var n = 0
            while (n < p.size) n += input.read(p, n, p.size - n).also { check(it > 0) }
            val pid = (p[1].toInt() and 0x1F shl 8) or (p[2].toInt() and 0xFF)
            if (pid != TsCutterTest.VIDEO_PID && pid != SOUND_PID) continue
            val hasClock = p[3].toInt() and 0x20 != 0
            val body = if (hasClock) 5 + p[4] else 4
            out += Time(pid, if (hasClock) base(p, 6) / 90 else null, pts(p, body + 9) / 90)
        }
        return out
    }

    private fun assertGoesOn(all: List<Time>) {
        for (pid in listOf(TsCutterTest.VIDEO_PID, SOUND_PID)) {
            all.filter { it.pid == pid }.zipWithNext { a, b -> assertEquals("after ${a.pts} of $pid", FRAME, b.pts - a.pts) }
        }
        all.mapNotNull { it.clock }.zipWithNext { a, b -> assertEquals(FRAME, b - a) }
        all.filter { it.clock != null }.forEach { assertEquals(AHEAD, it.pts - it.clock!!) }
    }

    private val pat = TsCutterTest.packet(pid = 0, pusi = true, payload = TsCutterTest.patPayload())
    private val pmt = TsCutterTest.packet(pid = TsCutterTest.PMT_PID, pusi = true, payload = TsCutterTest.pmtPayload())

    private fun tables() = send(pat, pmt)

    @Test
    fun `a channel without joints is given byte for byte`() {
        tables()
        air(0, 9_000)
        val given = ByteArray(sent.size())
        val plain = ByteArray(given.size)
        session.openSteady(0).use { read(it, given) }
        session.open(0).use { read(it, plain) }
        assertArrayEquals(plain, given)
    }

    private fun read(input: InputStream, into: ByteArray) {
        var n = 0
        while (n < into.size) n += input.read(into, n, into.size - n)
    }

    @Test
    fun `the clock goes on where the channel's is thrown back, and ahead`() {
        tables()
        air(0, 60_000)
        air(0, 60_000)
        air(3_600_000, 3_620_000)
        air(0, 5_000)
        assertGoesOn(times(session.openSteady(0), 2 * (145_000 / FRAME).toInt()))
    }

    @Test
    fun `a jump of a few seconds is one too`() {
        tables()
        air(0, 20_000)
        air(15_000, 30_000)
        assertGoesOn(times(session.openSteady(0), 2 * (35_000 / FRAME).toInt()))
    }

    @Test
    fun `a player paused before the joint goes on over it`() {
        tables()
        air(0, 4_000)
        val player = session.openSteady(0)
        val before = times(player, 2 * (4_000 / FRAME).toInt())
        // It waits for more while the joint comes in.
        val writer = thread { Thread.sleep(50); air(0, 4_000) }
        val after = times(player, 2 * (4_000 / FRAME).toInt())
        writer.join()
        assertGoesOn(before + after)
        player.close()
    }

    @Test
    fun `the place on screen is the same behind the joint, before it and after a rewind over it`() {
        val start = now.get()
        tables()
        air(0, 20_000)
        air(0, 20_000)
        // The sound of what was on air [at] ms from the start, reached from any piece.
        for (from in listOf(3_000L, 15_000L, 19_000L, 25_000L)) {
            val piece = session.pieceAt(start + from)!!
            val player = session.openSteady(piece)
            val read = times(player, 2 * (12_000 / FRAME).toInt())
            assertGoesOn(read)
            val shown = session.readingFromWallMs!! + read.last { it.clock != null }.clock!! - read.first { it.clock != null }.clock!!
            val aired = session.wallStartOf(piece)!! + 12_000 - FRAME
            assertEquals("from $from", aired.toDouble(), shown.toDouble(), 2.0)
            player.close()
        }
        assertEquals(session.liveEdgeWallMs()!!.toDouble(), now.get().toDouble(), 100.0)
    }

    @Test
    fun `a hole keeps its length when the provider starts its clock over after it`() {
        val start = now.get()
        tables()
        air(0, 10_000)
        session.endPiece(null)
        session.markGap()
        sink.open = false
        cutter = TsCutter(targetMs = 2_000L, wallClock = { now.get() })
        now.addAndGet(30_000)
        tables()
        air(0, 5_000)
        val clocks = times(session.openSteady(0), 2 * (15_000 / FRAME).toInt()).mapNotNull { it.clock }
        assertTrue(clocks.zipWithNext().all { (a, b) -> b > a })
        assertEquals((session.wallStartOf(session.livePieceIndex()!!)!! - start).toDouble(), 42_000.0, 2_100.0)
        assertEquals(45_000.0, (clocks.last() - clocks.first()).toDouble(), 300.0)
    }

    @Test
    fun `the files keep what the provider sent`() {
        tables()
        air(0, 5_000)
        air(0, 5_000)
        times(session.openSteady(0), 200)
        val saved = File(dir, "s").listFiles()!!.sorted().map { it.readBytes() }.reduce(ByteArray::plus)
        val own = packets(saved).filterNot(::isTable)
        assertEquals(packets(sent.toByteArray()).filterNot(::isTable), own)
    }

    private fun packets(b: ByteArray) = b.toList().chunked(TsCutter.PACKET)
    private fun isTable(p: List<Byte>) = p == pat.toList() || p == pmt.toList()

    @Test
    fun `a clock that starts over after a day is no jump`() {
        val clock = TsSteadyClock()
        val day = (1L shl 33) / 90
        for (at in listOf(day - 80, day - 40)) clock.packet(video(at, at), 0)
        val next = video(3, 3)
        val given = next.copyOf().also { clock.packet(it, 0) }
        assertArrayEquals(next, given)
    }

    @Test
    fun `several programmes are left as they came, and still cut into pieces`() {
        val many = TsCutterTest.packet(
            pid = 0, pusi = true,
            payload = byteArrayOf(0, 0, 0xB0.toByte(), 17, 0, 1, 0xC1.toByte(), 0, 0, 0, 1, 0xE1.toByte(), 0, 0, 2, 0xE2.toByte(), 0, 0, 0, 0, 0),
        )
        send(many, pmt)
        for (at in 0L until 9_000L step FRAME) {
            send(video(at, at + AHEAD), other(at + 50_000_000, at + 50_000_000))
            now.addAndGet(FRAME)
        }
        val given = ByteArray(sent.size())
        val plain = ByteArray(given.size)
        session.openSteady(0).use { read(it, given) }
        session.open(0).use { read(it, plain) }
        assertArrayEquals(plain, given)
        assertTrue("${session.livePieceIndex()}", session.livePieceIndex()!! >= 3)
    }

    @Test
    fun `sound far from the clock and a clock out of order are left as they came`() {
        val clock = TsSteadyClock()
        for (at in 0L until 60_000L step FRAME) {
            val late = if (at % 400 == 0L) 100 else 0
            for (p in listOf(video(at + 1_000 - late, at + 2_000), sound(at + 40_000 - at % 80))) {
                assertArrayEquals("at $at", p, p.copyOf().also { clock.packet(it, 0) })
            }
        }
    }

    @Test
    fun `sound that comes to the joint first, with the old clock after it, stays with the picture`() {
        val clock = TsSteadyClock()
        val seen = mutableListOf<Time>()
        fun give(p: ByteArray) {
            clock.packet(p, 0)
            seen += times(p.inputStream(), 1)
        }
        for (at in 0L until 20_000L step FRAME) { give(video(at, at + AHEAD)); give(sound(at + AHEAD)) }
        give(sound(AHEAD))
        give(video(20_000, 20_000 + AHEAD))
        for (at in 0L until 20_000L step FRAME) { give(video(at, at + AHEAD)); give(sound(at + FRAME + AHEAD)) }
        seen.filter { it.pid == SOUND_PID }.zipWithNext { a, b -> assertEquals(FRAME, b.pts - a.pts) }
        val pictures = seen.filter { it.pid == TsCutterTest.VIDEO_PID }
        pictures.zipWithNext { a, b -> assertTrue("${a.pts} ${b.pts}", b.pts - a.pts in 0..2 * FRAME) }
        pictures.forEach { assertEquals(AHEAD, it.pts - it.clock!!) }
        assertTrue(kotlin.math.abs(seen.last().pts - pictures.last().pts) <= 2 * FRAME)
    }

    private companion object {
        const val FRAME = 40L
        const val AHEAD = 700L
        const val SOUND_PID = 0x102

        fun video(clockMs: Long, ptsMs: Long) =
            TsCutterTest.packet(TsCutterTest.VIDEO_PID, pusi = true, rai = true, pcrMs = clockMs, payload = pes(0xE0, ptsMs))

        fun other(clockMs: Long, ptsMs: Long) =
            TsCutterTest.packet(0x201, pusi = true, rai = true, pcrMs = clockMs, payload = pes(0xE0, ptsMs))

        fun sound(ptsMs: Long) = TsCutterTest.packet(SOUND_PID, pusi = true, payload = pes(0xC0, ptsMs))

        fun pes(stream: Int, ptsMs: Long): ByteArray {
            val t = ptsMs * 90
            return byteArrayOf(
                0, 0, 1, stream.toByte(), 0, 0, 0x80.toByte(), 0x80.toByte(), 5,
                (0x21L or (t shr 30 and 7 shl 1)).toByte(), (t shr 22).toByte(), (t shr 15 shl 1 or 1).toByte(),
                (t shr 7).toByte(), (t shl 1 or 1).toByte(),
            )
        }

        private fun ByteArray.at(i: Int) = this[i].toLong() and 0xFF
        fun base(p: ByteArray, i: Int) =
            (p.at(i) shl 25) or (p.at(i + 1) shl 17) or (p.at(i + 2) shl 9) or (p.at(i + 3) shl 1) or (p.at(i + 4) shr 7)
        fun pts(p: ByteArray, i: Int) =
            (p.at(i) shr 1 and 7 shl 30) or (p.at(i + 1) shl 22) or (p.at(i + 2) shr 1 shl 15) or (p.at(i + 3) shl 7) or (p.at(i + 4) shr 1)
    }
}
