package tv.own.owntv.core.recording

import tv.own.owntv.core.storage.StorageAccess

/** What a finished recording holds, as far as copying it goes. */
internal data class RecordingContents(val isMp4: Boolean, val video: String?, val audio: List<String>, val bytes: Long)

/** How a recording gets to the gallery: as it is, or its tracks put into an mp4 without encoding anything again. */
internal enum class GalleryWay(val extension: String, val repacks: Boolean) {
    MP4_AS_IS("mp4", false),
    MP4_REPACKED("mp4", true),

    /** A transport stream many galleries do not list. */
    TS_AS_IS("ts", false),
}

/** Every decision of the gallery copy that needs no file and no phone. */
internal object GalleryPlan {

    /** Left free on the phone after a copy the viewer asked for. */
    const val MARGIN_BYTES = 100L * 1024 * 1024

    /** Android's own writer keeps 32-bit offsets on older versions: past 4 GB the file would be broken. */
    private const val MP4_LIMIT_BYTES = 3_900L * 1024 * 1024

    /** Before Android 7.1 the writer refuses frames that are shown out of order, and nearly every channel has them. */
    private const val REORDERS_FROM_SDK = 25

    private val Video = setOf("video/avc", "video/hevc", "video/mp4v-es", "video/3gpp")
    private val Audio = setOf("audio/mp4a-latm", "audio/3gpp", "audio/amr-wb")

    /** Null when the sound was to be left out and cannot be. A track that has no place in mp4 is never dropped silently. */
    fun wayFor(contents: RecordingContents, silent: Boolean, sdk: Int): GalleryWay? {
        val fits = sdk >= REORDERS_FROM_SDK && contents.video in Video && contents.bytes < MP4_LIMIT_BYTES
        return when {
            silent -> if (fits) GalleryWay.MP4_REPACKED else null
            contents.isMp4 -> GalleryWay.MP4_AS_IS
            fits && contents.audio.all { it in Audio } -> GalleryWay.MP4_REPACKED
            else -> GalleryWay.TS_AS_IS
        }
    }

    /** An mp4 says so in its fifth to eighth bytes. The name does not: a DASH recording in a picked folder is a `.ts`. */
    fun isMp4(head: ByteArray): Boolean = head.size >= 8 && String(head, 4, 4, Charsets.US_ASCII) == "ftyp"

    /** The recording's own file name with the container it got, and [mark] ("no sound") when there is one. */
    fun nameFor(channelName: String, title: String, startMs: Long, way: GalleryWay, mark: String?): String {
        val stem = RecordingRules.fileName(channelName, title, startMs).substringBeforeLast('.')
        val marked = if (mark.isNullOrBlank()) stem else "$stem (${StorageAccess.sanitize(mark)})"
        return "$marked.${way.extension}"
    }

    /** A copy nobody asked for leaves recordings their reserve; one that was asked for may take more. */
    fun hasRoom(bytes: Long, freeBytes: Long, asked: Boolean): Boolean = freeBytes - bytes >= marginFor(asked)

    fun marginFor(asked: Boolean): Long = if (asked) MARGIN_BYTES else RecordingRules.RESERVE_BYTES

    /**
     * Whether a repacked copy holds the whole recording. A transport stream is a few percent of wrapping; a reader
     * that gave up in a damaged place leaves far more behind, and then the untouched file is the better copy.
     */
    fun isWhole(readBytes: Long, sourceBytes: Long): Boolean = readBytes >= sourceBytes * WHOLE_PERCENT / 100

    private const val WHOLE_PERCENT = 70
}

/**
 * One even clock for a recording that was reconnected: the channel's own clock jumps there, to anywhere. A jump of one
 * track opens a new shift, and the others move to the same one, so picture and sound stay together.
 */
internal class JoinedTime {
    private val shifts = mutableListOf(0L)
    private val shiftOf = HashMap<Int, Int>()
    private val last = HashMap<Int, Long>()
    var furthest = 0L
        private set

    fun place(track: Int, timeUs: Long): Long {
        // The copy begins at nought wherever the channel's clock stood.
        if (last.isEmpty()) shifts[0] = -timeUs
        val before = last[track]
        val known = shiftOf[track] ?: 0
        val shift = when {
            before == null || near(timeUs + shifts[known], before) -> known
            near(timeUs + shifts.last(), before) -> shifts.lastIndex
            else -> {
                shifts += furthest + JOIN_US - timeUs
                shifts.lastIndex
            }
        }
        shiftOf[track] = shift
        val placed = (timeUs + shifts[shift]).coerceAtLeast(0L)
        last[track] = placed
        furthest = maxOf(furthest, placed)
        return placed
    }

    private fun near(a: Long, b: Long) = a - b in -JUMP_US..JUMP_US

    private companion object {
        const val JUMP_US = 5_000_000L
        const val JOIN_US = 40_000L
    }
}

/** AAC as a transport stream carries it: frames with a header each, several in one piece. An mp4 wants them bare. */
internal object Adts {

    /** A bare frame inside the piece. */
    data class Frame(val offset: Int, val size: Int)

    /** The frames of [data], or null when it is not a chain of headed frames from end to end. */
    fun frames(data: ByteArray, size: Int): List<Frame>? {
        val found = mutableListOf<Frame>()
        var at = 0
        while (at < size) {
            if (at + SHORT_HEADER > size || !isHeader(data, at)) return null
            val length = (byte(data, at + 3) and 0x03 shl 11) or (byte(data, at + 4) shl 3) or (byte(data, at + 5) shr 5)
            val header = if (byte(data, at + 1) and 0x01 == 1) SHORT_HEADER else LONG_HEADER
            if (length <= header || at + length > size) return null
            found += Frame(at + header, length - header)
            at += length
        }
        return found.takeIf { it.isNotEmpty() }
    }

    private fun isHeader(data: ByteArray, at: Int) = byte(data, at) == 0xFF && byte(data, at + 1) and 0xF6 == 0xF0

    private fun byte(data: ByteArray, at: Int) = data[at].toInt() and 0xFF

    /** Samples in one AAC frame. */
    const val FRAME_SAMPLES = 1024L
    private const val SHORT_HEADER = 7
    private const val LONG_HEADER = 9
}
