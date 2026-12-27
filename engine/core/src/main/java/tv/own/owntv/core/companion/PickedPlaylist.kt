package tv.own.owntv.core.companion

import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import tv.own.owntv.core.parser.startsAsPlaylist

private const val TAG = "PickedPlaylist"

/**
 * Copies a picked playlist to [file] byte for byte, so a list of any length, in UTF-16 or gzipped, reaches the
 * parser as it is. [open] is called twice: to look at the start and to copy. False, with nothing left behind,
 * when it is no playlist or could not be kept.
 */
internal suspend fun keepPlaylist(file: File, open: () -> InputStream?): Boolean = try {
    if (open()?.use { startsAsPlaylist(it) } == true) {
        file.parentFile?.mkdirs()
        open()?.use { input -> file.outputStream().use { input.copyTo(it) } } != null
    } else {
        false
    }
} catch (e: IOException) {
    failed(file, e)
} catch (e: SecurityException) {
    // The app the file belongs to took it back.
    failed(file, e)
}

private fun failed(file: File, cause: Exception): Boolean {
    Log.w(TAG, "The picked playlist was not kept", cause)
    file.delete()
    return false
}
