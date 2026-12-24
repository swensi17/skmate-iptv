package tv.own.owntv.core.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.storage.MediaTarget
import java.io.File

/** What an earlier version saved stays with the user, finished or not. */
class EarlierDownloadsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun row(id: Long, status: DownloadStatus, bytes: Long = 0, path: String? = "/films/$id.mp4") = DownloadEntity(
        id = id, profileId = 1, mediaType = MediaType.MOVIE, itemId = id, title = "Film $id",
        streamUrl = "http://example.invalid/$id", filePath = path, status = status, downloadedBytes = bytes, totalBytes = 1_000,
    )

    @Test
    fun `a finished file is listed whatever its byte count says`() {
        assertEquals(listOf(1L), onDisk(listOf(row(1, DownloadStatus.COMPLETED))).map { it.id })
    }

    @Test
    fun `a part left on the disk is listed so it can be deleted`() {
        val rows = listOf(row(1, DownloadStatus.PAUSED, 400), row(2, DownloadStatus.FAILED, 10), row(3, DownloadStatus.QUEUED))
        assertEquals(listOf(1L, 2L), onDisk(rows).map { it.id })
    }

    @Test
    fun `a row that never had a file is not listed`() {
        val rows = listOf(row(1, DownloadStatus.COMPLETED, path = null), row(2, DownloadStatus.FAILED, 5, path = ""))
        assertTrue(onDisk(rows).isEmpty())
    }

    @Test
    fun `a running row stops at what is really in the file, and the file stays`() {
        val file = File(temp.newFolder(), "part.mp4").apply { writeBytes(ByteArray(1_500)) }
        val stopped = stoppedAt(row(1, DownloadStatus.RUNNING, 1_000), MediaTarget.Path(file))
        assertEquals(DownloadStatus.PAUSED, stopped.status)
        assertEquals(1_500L, stopped.downloadedBytes)
        assertEquals(1_500L, file.length())
    }

    @Test
    fun `with the stick out the saved count is kept`() {
        val gone = MediaTarget.Path(File(temp.newFolder(), "gone.mp4"))
        assertEquals(700L, stoppedAt(row(1, DownloadStatus.RUNNING, 700), gone).downloadedBytes)
        assertEquals(700L, stoppedAt(row(1, DownloadStatus.QUEUED, 700), null).downloadedBytes)
    }
}
