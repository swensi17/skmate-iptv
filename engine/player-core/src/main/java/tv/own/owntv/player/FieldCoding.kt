package tv.own.owntv.player

/**
 * Whether an H.264 stream is coded as separate fields (PAFF): 1080i where every field is a picture of its own, 50 a
 * second. On boxes like the Tanix TX5 libVLC plays such a channel in jerks while the system player plays it smoothly,
 * and the other way round for ordinary 1080p, so Auto sends these channels, and only these, to the system player.
 * MBAFF (frame pictures with field macroblocks) is not counted: the box's video processor deinterlaces it smoothly
 * on libVLC's direct path.
 *
 * Read from the sequence parameter set in a piece of an MPEG-TS segment, as published (no decoding).
 */
internal object FieldCoding {
    enum class Scan { FIELDS, FRAMES, UNKNOWN }

    /** What the first H.264 sequence parameter set in [ts], a piece of a transport stream, says. */
    fun scanTs(ts: ByteArray): Scan {
        val start = syncOffset(ts) ?: return Scan.UNKNOWN
        var pmtPid = -1
        var videoPid = -1
        val video = java.io.ByteArrayOutputStream()
        var nextLook = LOOK_EVERY
        var at = start
        while (at + TS_PACKET <= ts.size) {
            if (ts[at] != SYNC) break
            val pid = ((ts[at + 1].toInt() and 0x1f) shl 8) or (ts[at + 2].toInt() and 0xff)
            val unitStart = ts[at + 1].toInt() and 0x40 != 0
            val payload = payloadOf(ts, at)
            when {
                payload == null -> Unit
                pid == 0 && unitStart && pmtPid < 0 -> pmtPid = patPmtPid(ts, payload)
                pid == pmtPid && unitStart && videoPid < 0 -> {
                    videoPid = pmtVideoPid(ts, payload)
                    if (videoPid == NOT_H264) return Scan.UNKNOWN
                }
                pid == videoPid && videoPid >= 0 -> {
                    video.write(ts, payload.first, payload.last - payload.first + 1)
                    // Looked for now and then, not after every packet: the copy would cost more than the read.
                    if (video.size() >= nextLook) {
                        nextLook = video.size() + LOOK_EVERY
                        findSps(video.toByteArray())?.let { return spsScan(it) }
                    }
                }
            }
            at += TS_PACKET
        }
        return findSps(video.toByteArray())?.let(::spsScan) ?: Scan.UNKNOWN
    }

    /** FIELDS when the sequence parameter set [nal] (its header byte first) allows field pictures without MBAFF. */
    fun spsScan(nal: ByteArray): Scan = runCatching {
        val r = Bits(unescape(nal, 1))
        val profile = r.u(BYTE)
        r.u(BYTE); r.u(BYTE); r.ue()
        if (profile in HIGH_PROFILES) {
            val chroma = r.ue()
            if (chroma == CHROMA_444) r.u(1)
            r.ue(); r.ue(); r.u(1)
            if (r.u(1) == 1) repeat(if (chroma == CHROMA_444) SCALING_LISTS_444 else SCALING_LISTS) { i ->
                if (r.u(1) == 1) skipScalingList(r, if (i < SMALL_LISTS) SMALL_LIST else LARGE_LIST)
            }
        }
        r.ue()
        when (r.ue()) {
            0 -> r.ue()
            1 -> { r.u(1); r.se(); r.se(); repeat(r.ue()) { r.se() } }
        }
        r.ue(); r.u(1); r.ue(); r.ue()
        val frameMbsOnly = r.u(1) == 1
        val mbaff = !frameMbsOnly && r.u(1) == 1
        if (!frameMbsOnly && !mbaff) Scan.FIELDS else Scan.FRAMES
    }.getOrDefault(Scan.UNKNOWN)

    private fun skipScalingList(r: Bits, size: Int) {
        var last = SCALE_START
        var next = SCALE_START
        repeat(size) {
            if (next != 0) next = (last + r.se() + SCALE_RANGE) % SCALE_RANGE
            if (next != 0) last = next
        }
    }

    private fun syncOffset(ts: ByteArray): Int? =
        (0 until minOf(TS_PACKET, ts.size)).firstOrNull { i ->
            ts[i] == SYNC && (i + TS_PACKET >= ts.size || ts[i + TS_PACKET] == SYNC)
        }

    /** The payload's first and last index in the packet at [at], or null when it carries none. */
    private fun payloadOf(ts: ByteArray, at: Int): IntRange? {
        val control = (ts[at + 3].toInt() shr 4) and 3
        if (control and 1 == 0) return null
        var from = at + 4
        if (control and 2 != 0) from += 1 + (ts[at + 4].toInt() and 0xff)
        val end = at + TS_PACKET - 1
        return if (from > end) null else from..end
    }

    /** The PMT's PID from a PAT section, or -1. */
    private fun patPmtPid(ts: ByteArray, p: IntRange): Int {
        val s = p.first + 1 + (ts[p.first].toInt() and 0xff)
        if (s + 8 > p.last) return -1
        val length = ((ts[s + 1].toInt() and 0x0f) shl 8) or (ts[s + 2].toInt() and 0xff)
        var i = s + 8
        val end = minOf(s + 3 + length - CRC, p.last + 1)
        while (i + 4 <= end) {
            val program = ((ts[i].toInt() and 0xff) shl 8) or (ts[i + 1].toInt() and 0xff)
            if (program != 0) return ((ts[i + 2].toInt() and 0x1f) shl 8) or (ts[i + 3].toInt() and 0xff)
            i += 4
        }
        return -1
    }

    /** The H.264 stream's PID from a PMT section, [NOT_H264] for another video codec, or -1. */
    private fun pmtVideoPid(ts: ByteArray, p: IntRange): Int {
        val s = p.first + 1 + (ts[p.first].toInt() and 0xff)
        if (s + 12 > p.last) return -1
        val length = ((ts[s + 1].toInt() and 0x0f) shl 8) or (ts[s + 2].toInt() and 0xff)
        val infoLength = ((ts[s + 10].toInt() and 0x0f) shl 8) or (ts[s + 11].toInt() and 0xff)
        var i = s + 12 + infoLength
        val end = minOf(s + 3 + length - CRC, p.last + 1)
        var other = false
        while (i + 5 <= end) {
            val type = ts[i].toInt() and 0xff
            val pid = ((ts[i + 1].toInt() and 0x1f) shl 8) or (ts[i + 2].toInt() and 0xff)
            if (type == TYPE_H264) return pid
            if (type in OTHER_VIDEO) other = true
            i += 5 + (((ts[i + 3].toInt() and 0x0f) shl 8) or (ts[i + 4].toInt() and 0xff))
        }
        return if (other) NOT_H264 else -1
    }

    /** The first complete SPS NAL in [es], an H.264 elementary stream with PES headers still in it. */
    private fun findSps(es: ByteArray): ByteArray? {
        var i = 0
        while (i + 3 < es.size) {
            if (es[i] == Z && es[i + 1] == Z && es[i + 2] == ONE && es[i + 3].toInt() and NAL_TYPE == NAL_SPS) {
                val from = i + 3
                var j = from + 1
                while (j + 2 < es.size && !(es[j] == Z && es[j + 1] == Z && (es[j + 2] == ONE || es[j + 2] == Z))) j++
                return if (j + 2 < es.size) es.copyOfRange(from, j) else null
            }
            i++
        }
        return null
    }

    /** The bytes of [nal] after [skip], without the 0x03 that keeps start codes out of the payload. */
    private fun unescape(nal: ByteArray, skip: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(nal.size)
        var zeros = 0
        for (k in skip until nal.size) {
            val b = nal[k]
            if (zeros >= 2 && b.toInt() == ESCAPE) { zeros = 0; continue }
            out.write(b.toInt())
            zeros = if (b == Z) zeros + 1 else 0
        }
        return out.toByteArray()
    }

    private class Bits(private val b: ByteArray) {
        private var i = 0
        fun u(n: Int): Int {
            var v = 0
            repeat(n) {
                require(i shr 3 < b.size)
                v = (v shl 1) or ((b[i shr 3].toInt() shr (7 - (i and 7))) and 1)
                i++
            }
            return v
        }
        fun ue(): Int {
            var zeros = 0
            while (u(1) == 0) { zeros++; require(zeros < MAX_GOLOMB) }
            return (1 shl zeros) - 1 + u(zeros)
        }
        fun se(): Int = ue().let { k -> if (k and 1 == 1) (k + 1) / 2 else -(k / 2) }
    }

    private const val TS_PACKET = 188
    private const val LOOK_EVERY = 4_096
    private const val SYNC = 0x47.toByte()
    private const val CRC = 4
    private const val TYPE_H264 = 0x1b
    private val OTHER_VIDEO = setOf(0x01, 0x02, 0x10, 0x24, 0x42)
    private const val NOT_H264 = -2
    private const val Z: Byte = 0
    private const val ONE: Byte = 1
    private const val ESCAPE = 3
    private const val NAL_TYPE = 0x1f
    private const val NAL_SPS = 7
    private const val BYTE = 8
    private val HIGH_PROFILES = setOf(100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135)
    private const val CHROMA_444 = 3
    private const val SCALING_LISTS = 8
    private const val SCALING_LISTS_444 = 12
    private const val SMALL_LISTS = 6
    private const val SMALL_LIST = 16
    private const val LARGE_LIST = 64
    private const val SCALE_START = 8
    private const val SCALE_RANGE = 256
    private const val MAX_GOLOMB = 31
}
