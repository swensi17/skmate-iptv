package tv.own.owntv.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.model.DownloadReason
import tv.own.owntv.core.model.DownloadStatus

/** Films and episodes saved by an earlier version, per profile. No new rows are written. */
@Dao
interface DownloadDao {
    @Delete
    suspend fun delete(download: DownloadEntity)

    /** Every row whose file is [path]. */
    @Query("SELECT * FROM downloads WHERE filePath = :path")
    suspend fun byPath(path: String): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE profileId = :profileId ORDER BY createdAt DESC")
    fun observeForProfile(profileId: Long): Flow<List<DownloadEntity>>

    /** Rows an earlier version left waiting or half-way, oldest first. */
    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAt ASC")
    suspend fun pending(): List<DownloadEntity>

    @Query(
        "UPDATE downloads SET status = :status, downloadedBytes = :downloaded, totalBytes = :total, " +
            "updatedAt = :timestamp, reason = :reason, httpCode = :httpCode WHERE id = :id",
    )
    suspend fun updateProgress(
        id: Long, status: DownloadStatus, downloaded: Long, total: Long, timestamp: Long,
        reason: DownloadReason?, httpCode: Int?,
    )
}
