package tv.own.owntv.core.backup

import java.io.File

/** The backups lying in the folder the last one was saved to, so a copy is restored without looking for it. */
object SavedCopies {

    /**
     * The newest [limit] copies beside [lastPath], newest first. None for a copy that was only handed to another
     * device: that one lives in [cacheDir] and is not kept.
     */
    fun beside(lastPath: String, cacheDir: File?, limit: Int = LIMIT): List<File> {
        if (lastPath.isBlank()) return emptyList()
        val last = File(lastPath)
        if (cacheDir != null && last.startsWith(cacheDir)) return emptyList()
        return last.parentFile?.listFiles().orEmpty()
            .filter { it.isFile && it.length() > 0 && (it.extension.lowercase() == EXTENSION || it == last) }
            .sortedByDescending { it.lastModified() }
            .take(limit)
    }

    private const val EXTENSION = "own"
    private const val LIMIT = 3
}
