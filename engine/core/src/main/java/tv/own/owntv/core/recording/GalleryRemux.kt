package tv.own.owntv.core.recording

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import tv.own.owntv.core.storage.MediaTarget
import java.nio.ByteBuffer

/** Puts the tracks of a recording into an mp4. The samples go across untouched, as in [DashRemux]. */
internal class GalleryRemux(private val context: Context) {

    fun contentsOf(source: MediaTarget): RecordingContents {
        val head = ByteArray(HEAD_BYTES)
        val read = runCatching { source.openInput().use { it.read(head) } }.getOrDefault(0)
        val mimes = runCatching {
            withExtractor({ open(it, source) }) { x -> List(x.trackCount) { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty() } }
        }.getOrDefault(emptyList())
        return RecordingContents(
            isMp4 = GalleryPlan.isMp4(head.copyOf(read.coerceAtLeast(0))),
            video = mimes.firstOrNull { it.startsWith(VIDEO) },
            audio = mimes.filter { it.startsWith(AUDIO) },
            bytes = source.length(),
        )
    }

    /**
     * True only when all of [source] is in the file [muxer] writes. [onBytes] hears how much was read; [goOn] turning
     * false ends it early.
     */
    fun repack(source: MediaTarget, muxer: MediaMuxer, silent: Boolean, onBytes: (Long) -> Unit, goOn: () -> Boolean): Boolean {
        var started = false
        try {
            val whole = withExtractor({ open(it, source) }) { extractor ->
                val tracks = addTracks(extractor, muxer, silent)
                if (tracks.none { it.value.video }) return@withExtractor false
                muxer.start()
                started = true
                val read = copy(extractor, tracks, muxer, onBytes, goOn)
                goOn() && GalleryPlan.isWhole(read, source.length())
            }
            // Unlike the picture so far, a file that was not closed properly does not play at all.
            if (started) {
                started = false
                muxer.stop()
            }
            return whole
        } catch (e: Exception) {
            android.util.Log.w(TAG, "repack failed: ${e.message}")
            return false
        } finally {
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    /** A last look at the finished file: it opens, and there is a picture in it. */
    fun opens(prepare: (MediaExtractor) -> Unit): Boolean = runCatching {
        withExtractor(prepare) { x ->
            (0 until x.trackCount).any { index ->
                val format = x.getTrackFormat(index)
                format.getString(MediaFormat.KEY_MIME).orEmpty().startsWith(VIDEO) &&
                    format.containsKey(MediaFormat.KEY_DURATION) && format.getLong(MediaFormat.KEY_DURATION) > 0L
            }
        }
    }.getOrDefault(false)

    private fun addTracks(extractor: MediaExtractor, muxer: MediaMuxer, silent: Boolean): Map<Int, Track> {
        val tracks = HashMap<Int, Track>()
        for (index in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            val video = mime.startsWith(VIDEO)
            if (!video && !mime.startsWith(AUDIO)) continue
            extractor.selectTrack(index)
            val rate = if (video) 0 else format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            // A sound left out is still read: what was read is how a cut-off copy is noticed.
            val output = if (silent && !video) null else muxer.addTrack(if (mime == AAC) bareAac(format) else format)
            tracks[index] = Track(output, video, rate, mime == AAC)
        }
        return tracks
    }

    /** The format without the mark that its frames carry headers: they are taken off here. */
    private fun bareAac(format: MediaFormat): MediaFormat {
        val config = requireNotNull(format.getByteBuffer(CONFIG)) { "aac without its config" }
        return MediaFormat.createAudioFormat(
            AAC, format.getInteger(MediaFormat.KEY_SAMPLE_RATE), format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
        ).apply { setByteBuffer(CONFIG, config.duplicate()) }
    }

    private fun copy(
        extractor: MediaExtractor,
        tracks: Map<Int, Track>,
        muxer: MediaMuxer,
        onBytes: (Long) -> Unit,
        goOn: () -> Boolean,
    ): Long {
        val buffer = ByteBuffer.allocate(SAMPLE_BYTES)
        val info = MediaCodec.BufferInfo()
        val time = JoinedTime()
        var read = 0L
        while (goOn()) {
            val index = extractor.sampleTrackIndex
            if (index < 0) break
            val size = extractor.readSampleData(buffer, 0)
            val track = tracks[index]
            if (size > 0 && track != null) {
                read += size
                onBytes(read)
                val at = time.place(index, extractor.sampleTime)
                val key = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, size, at, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                if (track.output != null) write(track, track.output, buffer, info, muxer)
            }
            extractor.advance()
        }
        return read
    }

    private fun write(track: Track, output: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo, muxer: MediaMuxer) {
        if (track.video) {
            muxer.writeSampleData(output, buffer, info)
            return
        }
        val size = info.size
        val start = info.presentationTimeUs
        val frames = (if (track.aac) Adts.frames(buffer.array(), size) else null) ?: listOf(Adts.Frame(0, size))
        frames.forEachIndexed { i, frame ->
            // Sound may not step back, not even by a rounding at a join.
            val at = maxOf(start + i * Adts.FRAME_SAMPLES * SECOND_US / track.rate, track.lastUs + 1)
            track.lastUs = at
            info.set(frame.offset, frame.size, at, MediaCodec.BUFFER_FLAG_KEY_FRAME)
            muxer.writeSampleData(output, buffer, info)
        }
    }

    private fun open(extractor: MediaExtractor, source: MediaTarget) {
        if (source is MediaTarget.Path) extractor.setDataSource(source.file.absolutePath)
        else extractor.setDataSource(context, Uri.parse(source.stored), null)
    }

    private fun <T> withExtractor(prepare: (MediaExtractor) -> Unit, use: (MediaExtractor) -> T): T {
        val extractor = MediaExtractor()
        try {
            prepare(extractor)
            return use(extractor)
        } finally {
            extractor.release()
        }
    }

    private class Track(val output: Int?, val video: Boolean, val rate: Int, val aac: Boolean) {
        var lastUs = -1L
    }

    private companion object {
        const val TAG = "GalleryRemux"
        const val VIDEO = "video/"
        const val AUDIO = "audio/"
        const val AAC = "audio/mp4a-latm"
        const val CONFIG = "csd-0"
        const val HEAD_BYTES = 8
        const val SECOND_US = 1_000_000L

        /** Room for the largest key frame of a 4K channel. */
        const val SAMPLE_BYTES = 8 shl 20
    }
}
