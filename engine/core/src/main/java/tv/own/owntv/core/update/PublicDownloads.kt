package tv.own.owntv.core.update

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * The TV's own Download folder: what is put there stays when the app is removed, unlike anything in the app's folders.
 * Nothing already there is replaced or deleted: a file of the same name gets its new neighbour under another one.
 */
object PublicDownloads {

    /** Android 10 and newer needs no permission for a file of one's own there; older ones ask the viewer. */
    fun canWrite(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        val answer = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        return answer == PackageManager.PERMISSION_GRANTED
    }

    /** Copies [source] there as [name] and returns the name it got. */
    @Throws(IOException::class)
    fun save(context: Context, source: File, name: String, mime: String): String {
        val stored = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { viaMediaStore(context, source, name, mime) }.getOrNull()
        } else {
            null
        }
        return stored ?: directly(source, name)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun viaMediaStore(context: Context, source: File, name: String, mime: String): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("no entry in Downloads")
        try {
            copy(source, resolver.openOutputStream(uri, "w"))
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) {
            runCatching { resolver.delete(uri, null, null) } // the half-written file this very call made
            throw e
        }
        return nameOf(context, uri) ?: name
    }

    private fun copy(source: File, target: OutputStream?) {
        val copied = target?.use { out -> source.inputStream().use { it.copyTo(out) } }
        if (copied != source.length()) throw IOException("short copy: $copied of ${source.length()}")
    }

    private fun nameOf(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    private fun directly(source: File, name: String): String {
        @Suppress("DEPRECATION")
        val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("no Download folder")
        val target = freeName(folder, name)
        source.copyTo(target)
        return target.name
    }

    internal fun freeName(folder: File, name: String): File {
        val stem = name.substringBeforeLast('.')
        val ending = name.substringAfterLast('.')
        return generateSequence(0) { it + 1 }
            .map { File(folder, if (it == 0) name else "$stem ($it).$ending") }
            .first { !it.exists() }
    }
}
