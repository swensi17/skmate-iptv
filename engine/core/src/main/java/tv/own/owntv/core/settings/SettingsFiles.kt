package tv.own.owntv.core.settings

import android.content.Context
import java.io.File

/**
 * Puts back a settings file that was lost while it was being replaced.
 *
 * DataStore writes the whole file anew beside the old one, as `<name>.tmp`, and moves it into place. From Android 8 on
 * it moves with `Files.move(REPLACE_EXISTING)`, which removes the old file first and renames the new one after. A
 * process killed in between, as every update kills it, leaves the finished `.tmp` alone, and the next start reads no
 * file as no settings at all: the first-run terms, no profile, every choice gone.
 */
object SettingsFiles {
    private const val FOLDER = "datastore"
    private const val SUFFIX = ".preferences_pb"
    private const val WRITTEN = ".tmp"

    /** Every entry of the file starts so: field 1, with its length after it. */
    private const val ENTRY = 0x0A
    private const val MORE = 0x80
    private const val BITS = 7
    private const val LONGEST_LENGTH = 5

    /** To be called before anything reads the settings, and by the one process that writes them. */
    fun recover(context: Context): Int = recover(File(context.filesDir, FOLDER))

    fun recover(folder: File): Int = folder.listFiles().orEmpty().count { written ->
        val place = File(folder, written.name.removeSuffix(WRITTEN))
        written.name.endsWith(SUFFIX + WRITTEN) && !place.exists() &&
            runCatching { isWhole(written.readBytes()) && written.renameTo(place) }.getOrDefault(false)
    }

    /** Whether [bytes] end where their last entry does; a file cut short while being written does not. */
    private fun isWhole(bytes: ByteArray): Boolean {
        var at = 0
        while (at < bytes.size) {
            if (bytes[at++].toInt() != ENTRY) return false
            var length = 0
            var read = 0
            do {
                if (at == bytes.size || read == LONGEST_LENGTH) return false
                val part = bytes[at++].toInt()
                length = length or ((part and (MORE - 1)) shl (BITS * read++))
            } while (part and MORE != 0)
            if (length < 0 || length > bytes.size - at) return false
            at += length
        }
        return bytes.isNotEmpty()
    }
}
