package tv.own.owntv.core.download

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.dao.DownloadDao
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.storage.MediaTarget

/**
 * The films and episodes people saved with an earlier version. Nothing new is saved any more; what is
 * on the disk stays theirs: listed on the Recordings screen, to watch or to delete.
 *
 * Created at start, because a transfer the earlier version left going has to be put away once: the
 * system still holds its queued job, and its row says "running".
 */
class EarlierDownloads(private val context: Context, private val downloadDao: DownloadDao) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch {
            // Each on its own: a system service that refuses must not cost the rows, nor bring the app down.
            runCatching { putAwayQueue() }.onFailure { Log.w(TAG, "old queue", it) }
            runCatching { stopUnfinished() }.onFailure { Log.w(TAG, "unfinished rows", it) }
        }
    }

    /** What of the earlier version's is on the disk, newest first. */
    fun observe(profileId: Long): Flow<List<DownloadEntity>> = downloadDao.observeForProfile(profileId).map(::onDisk)

    /** Removes the row and its file. */
    fun delete(download: DownloadEntity) {
        scope.launch {
            // Rows made before every download had its own file can share one: it stays for the other.
            val shared = download.filePath?.let { path -> downloadDao.byPath(path).any { it.id != download.id } } == true
            if (!shared) MediaTarget.of(context, download.filePath)?.delete()
            downloadDao.delete(download)
        }
    }

    private fun putAwayQueue() {
        WorkManager.getInstance(context).cancelUniqueWork(QUEUE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.deleteNotificationChannel(CHANNEL)
        }
    }

    private suspend fun stopUnfinished() = downloadDao.pending().forEach { row ->
        val stopped = stoppedAt(row, MediaTarget.of(context, row.filePath))
        downloadDao.updateProgress(
            stopped.id, stopped.status, stopped.downloadedBytes, stopped.totalBytes, System.currentTimeMillis(), null, null,
        )
    }

    private companion object {
        const val TAG = "EarlierDownloads"

        /** The earlier version's job queue and notification channel, by the names it gave them. */
        const val QUEUE = "owntv-downloads"
        const val CHANNEL = "owntv_downloads"
    }
}

/** Rows with something on the disk: the finished ones, and those cut short that did save a part. */
internal fun onDisk(rows: List<DownloadEntity>): List<DownloadEntity> =
    rows.filter { !it.filePath.isNullOrBlank() && (it.status == DownloadStatus.COMPLETED || it.downloadedBytes > 0) }

/**
 * An interrupted row, stopped where it got to. The file is the truth, the saved count can lag behind it; with
 * the file out of reach (the stick is out) the count is all there is.
 */
internal fun stoppedAt(row: DownloadEntity, file: MediaTarget?): DownloadEntity = row.copy(
    status = DownloadStatus.PAUSED,
    downloadedBytes = if (file != null && file.exists()) file.length() else row.downloadedBytes.coerceAtLeast(0L),
)
