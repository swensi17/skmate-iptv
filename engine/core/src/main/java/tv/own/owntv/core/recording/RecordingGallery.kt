package tv.own.owntv.core.recording

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tv.own.owntv.core.R
import tv.own.owntv.core.database.dao.RecordingDao
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.storage.MediaTarget
import tv.own.owntv.core.update.PublicDownloads
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Why a copy did not get to the gallery. */
enum class GalleryProblem { NO_ROOM, NO_ACCESS, SOUND_STAYS, FAILED }

/** What there is to tell the viewer about a recording that ended or a copy of it. */
sealed interface GalleryNews {
    val recording: RecordingEntity

    data class Recorded(override val recording: RecordingEntity, val copying: Boolean) : GalleryNews

    /** [listed] is false for a transport stream: many galleries do not show one. */
    data class Saved(override val recording: RecordingEntity, val listed: Boolean) : GalleryNews
    data class Already(override val recording: RecordingEntity) : GalleryNews
    data class Failed(override val recording: RecordingEntity, val problem: GalleryProblem, val needsBytes: Long = 0L) : GalleryNews
}

/**
 * Copies of recordings in the phone's gallery. **The recording itself is only ever read**: whatever happens to a copy,
 * it stays where it was. Copies are made one after another and go on with their page closed; one that Android cut off
 * together with the app is made again, once, at the next start.
 */
class RecordingGallery(private val context: Context, private val recordingDao: RecordingDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val oneAtATime = Mutex()
    private val remux = GalleryRemux(context)
    private val prefs by lazy { context.getSharedPreferences(FILE, Context.MODE_PRIVATE) }

    /** Whether a finished recording is copied by itself. The phone's interface sets it; a TV has no gallery. */
    @Volatile
    var auto: () -> Boolean = { false }

    private val _progress = MutableStateFlow<Map<Long, Int>>(emptyMap())

    /** Copies being made or waiting their turn, by recording: how many percent are done. */
    val progress: StateFlow<Map<Long, Int>> = _progress.asStateFlow()

    private val _news = MutableSharedFlow<GalleryNews>(extraBufferCapacity = NEWS, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val news: SharedFlow<GalleryNews> = _news.asSharedFlow()

    /** Copies go on: the recorder's service stays until they are done. */
    val busy: Boolean get() = jobs.isNotEmpty()

    init {
        scope.launch { finishInterrupted() }
    }

    /** The recorder closed [recording]: told once, whichever way it ended. */
    internal fun recordingFinished(recording: RecordingEntity) {
        val copy = recording.status == RecordingStatus.COMPLETED && auto()
        _news.tryEmit(GalleryNews.Recorded(recording, copy))
        if (copy) start(recording, silent = false, asked = false, again = true)
    }

    fun save(recording: RecordingEntity, silent: Boolean) = start(recording, silent, asked = true, again = true)

    fun cancel(recordingId: Long) {
        jobs[recordingId]?.cancel()
    }

    /** The copy of [recording] that is in the gallery now, or null. Asks the system, so not for the main thread. */
    fun copyOf(recording: RecordingEntity, silent: Boolean = false): String? {
        val (stored, bytes) = prefs.getString(keyOf(recording.id, silent), null)?.split(SEPARATOR)?.takeIf { it.size == 2 } ?: return null
        // The same row recorded once more is another recording.
        if (bytes.toLongOrNull() != sizeOf(recording)) return null
        return stored.takeIf { GalleryFile.exists(context, it) }
    }

    private fun sizeOf(recording: RecordingEntity): Long = MediaTarget.of(context, recording.filePath)?.length() ?: 0L

    private fun start(recording: RecordingEntity, silent: Boolean, asked: Boolean, again: Boolean) {
        val id = recording.id
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val mark = "$id$SEPARATOR$silent"
            if (again) editWanted { it + mark }
            try {
                oneAtATime.withLock { _news.tryEmit(copy(recording, silent, asked)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "copy failed id=$id: ${e.message}")
                _news.tryEmit(GalleryNews.Failed(recording, GalleryProblem.FAILED))
            } finally {
                editWanted { it - mark }
            }
        }
        // In the map before it runs: the recorder's service looks there to see whether it may go.
        if (jobs.putIfAbsent(id, job) != null) {
            job.cancel()
            return
        }
        _progress.update { it + (id to 0) }
        job.invokeOnCompletion {
            _progress.update { all -> all - id }
            jobs.remove(id, job)
        }
        job.start()
    }

    private suspend fun copy(recording: RecordingEntity, silent: Boolean, asked: Boolean): GalleryNews {
        val source = MediaTarget.of(context, recording.filePath)?.takeIf { it.length() > 0L }
            ?: return GalleryNews.Failed(recording, GalleryProblem.FAILED)
        if (copyOf(recording, silent) != null) return GalleryNews.Already(recording)
        val bytes = source.length()
        val way = GalleryPlan.wayFor(remux.contentsOf(source), silent, android.os.Build.VERSION.SDK_INT)
        val problem = when {
            !PublicDownloads.canWrite(context) -> GalleryProblem.NO_ACCESS
            way == null -> GalleryProblem.SOUND_STAYS
            !GalleryPlan.hasRoom(bytes, GalleryFile.freeBytes(), asked) -> GalleryProblem.NO_ROOM
            else -> null
        }
        if (problem != null || way == null) {
            return GalleryNews.Failed(recording, problem ?: GalleryProblem.FAILED, bytes + GalleryPlan.marginFor(asked))
        }
        // What cannot be repacked after all is copied as it is; without its sound it cannot be.
        val made = write(recording, source, way, silent)
            ?: (if (silent || !way.repacks) null else write(recording, source, GalleryWay.TS_AS_IS, false))
            ?: return GalleryNews.Failed(recording, if (silent) GalleryProblem.SOUND_STAYS else GalleryProblem.FAILED)
        prefs.edit { putString(keyOf(recording.id, silent), "${made.first}$SEPARATOR$bytes") }
        return GalleryNews.Saved(recording, listed = made.second != GalleryWay.TS_AS_IS)
    }

    /** One try at a copy; null when it could not be repacked. Whatever goes wrong, the unfinished file is taken away. */
    private suspend fun write(recording: RecordingEntity, source: MediaTarget, way: GalleryWay, silent: Boolean): Pair<String, GalleryWay>? {
        val mark = if (silent) context.getString(R.string.tel_rec_silent_mark) else null
        val file = GalleryFile.create(context, GalleryPlan.nameFor(recording.channelName, recording.title, recording.programmeStartMs, way, mark))
        // Written down at once: the app may be gone before the copy is.
        prefs.edit(commit = true) { putString(KEY_HALF, file.stored) }
        var whole = false
        try {
            val job = currentCoroutineContext()
            val total = source.length().coerceAtLeast(1L)
            val told: (Long) -> Unit = { done -> tell(recording.id, done, total) }
            if (way.repacks) {
                val muxer = runCatching { file.muxer() }.getOrNull()
                val repacked = muxer != null && remux.repack(source, muxer, silent, told) { job.isActive }
                if (!job.isActive) throw CancellationException("copy cancelled")
                if (!repacked || !remux.opens(file::read)) return null
            } else {
                copyBytes(source, file, told) { job.isActive }
            }
            val stored = file.publish()
            whole = true
            return stored to way
        } finally {
            if (!whole) file.discard()
            prefs.edit { remove(KEY_HALF) }
        }
    }

    private fun copyBytes(source: MediaTarget, file: GalleryFile, told: (Long) -> Unit, goOn: () -> Boolean) {
        val expected = source.length()
        var done = 0L
        source.openInput().use { input ->
            file.output().use { out ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    if (!goOn()) throw CancellationException("copy cancelled")
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    done += read
                    told(done)
                }
            }
        }
        if (done != expected) throw IOException("short copy: $done of $expected")
    }

    private fun tell(id: Long, done: Long, total: Long) {
        val percent = (done * PERCENT / total).toInt().coerceIn(0, PERCENT - 1)
        if (_progress.value[id].let { it != null && it != percent }) _progress.update { if (id in it) it + (id to percent) else it }
    }

    /** What the last run left: its half of a file goes, and the copies it owed are made, without a third try. */
    private suspend fun finishInterrupted() {
        val half = prefs.getString(KEY_HALF, null)
        val owed = prefs.getStringSet(KEY_WANTED, null)?.toSet().orEmpty()
        if (half == null && owed.isEmpty()) return
        half?.let { GalleryFile.discard(context, it) }
        prefs.edit(commit = true) { remove(KEY_HALF).remove(KEY_WANTED) }
        owed.forEach { mark ->
            val (id, silent) = mark.split(SEPARATOR).takeIf { it.size == 2 } ?: return@forEach
            val row = recordingDao.getById(id.toLongOrNull() ?: return@forEach) ?: return@forEach
            start(row, silent.toBoolean(), asked = false, again = false)
        }
    }

    @Synchronized
    private fun editWanted(change: (Set<String>) -> Set<String>) {
        val now = prefs.getStringSet(KEY_WANTED, null)?.toSet().orEmpty()
        val next = change(now)
        if (next != now) prefs.edit { putStringSet(KEY_WANTED, next) }
    }

    private fun keyOf(id: Long, silent: Boolean) = if (silent) "copy_${id}_silent" else "copy_$id"

    companion object {
        /** Where the copies lie, as a file manager names it. */
        val folder: String get() = GalleryFile.FOLDER

        private const val TAG = "RecordingGallery"
        private const val FILE = "recording_gallery"
        private const val KEY_HALF = "half"
        private const val KEY_WANTED = "wanted"
        private const val SEPARATOR = "|"
        private const val NEWS = 8
        private const val PERCENT = 100
        private const val BUFFER_BYTES = 256 * 1024
    }
}
