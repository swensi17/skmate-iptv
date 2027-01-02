package tv.own.owntv.features.update

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.update.PublicDownloads

/** A whole backup in the Download folder, where it stays when the app is removed. */
class DownloadsBackup(
    private val context: Context,
    private val backup: BackupManager,
    private val settings: SettingsRepository,
) {
    fun canWrite(): Boolean = PublicDownloads.canWrite(context)

    /**
     * The name of the saved file. Written inside the app first and read back, so what lands in the Download folder is
     * known to open. [password] null: readable by anyone, and the saved passwords stay out of it.
     */
    suspend fun save(password: String?, included: Set<Long>): Result<String> = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "go-back").apply { mkdirs() }
        val everything = BackupManager.Section.entries.toSet()
        val saved = backup.export(folder, everything, password, included, recordAsBackup = false)
            .mapCatching { path ->
                val file = File(path)
                backup.sectionsIn(file, password).getOrThrow()
                val name = PublicDownloads.save(context, file, NAME, "application/octet-stream")
                settings.recordBackup(System.currentTimeMillis(), file.length(), password != null, "$FOLDER/$name")
                name
            }
        folder.deleteRecursively()
        saved
    }

    companion object {
        /** The folder's own name on every Android, as file managers show it. */
        const val FOLDER = "Download"
        const val NAME = "SkMate-IPTV-backup.own"
    }
}
