package tv.own.owntv.core.recording

import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import tv.own.owntv.core.brand.BrandName
import tv.own.owntv.core.storage.MediaTarget
import tv.own.owntv.core.update.PublicDownloads
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** A new file in the phone's Movies folder. Nobody sees it until [publish]; [discard] removes only what this made. */
internal interface GalleryFile {
    /** What is remembered of it: a `content://` address or a path. */
    val stored: String
    fun muxer(): MediaMuxer
    fun output(): OutputStream
    fun read(extractor: MediaExtractor)
    fun publish(): String
    fun discard()

    companion object {
        /** Where the copies lie, in the words a file manager shows. */
        val FOLDER: String = "${Environment.DIRECTORY_MOVIES}/${BrandName.SHORT}"

        @Suppress("DEPRECATION")
        fun freeBytes(): Long = runCatching { Environment.getExternalStorageDirectory().usableSpace }.getOrDefault(0L)

        fun create(context: Context, name: String): GalleryFile =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) StoreFile(context, name) else PlainFile(context, name)

        /** Whether the copy remembered as [stored] is still there. */
        fun exists(context: Context, stored: String): Boolean = runCatching {
            if (!MediaTarget.isDocument(stored)) return@runCatching File(stored).length() > 0L
            context.contentResolver.query(Uri.parse(stored), arrayOf(MediaStore.MediaColumns._ID), null, null, null)
                ?.use { it.moveToFirst() } == true
        }.getOrDefault(false)

        /** Removes a copy that was cut off halfway, by the address it had. */
        fun discard(context: Context, stored: String) {
            runCatching {
                if (MediaTarget.isDocument(stored)) context.contentResolver.delete(Uri.parse(stored), null, null) else File(stored).delete()
            }
        }
    }
}

/** Android 10 and newer: an entry of the system's own library, no permission needed. */
@RequiresApi(Build.VERSION_CODES.Q)
private class StoreFile(private val context: Context, name: String) : GalleryFile {
    private val resolver = context.contentResolver
    private val uri: Uri = resolver.insert(
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
        ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(name))
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${GalleryFile.FOLDER}/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        },
    ) ?: throw IOException("no entry in Movies")

    override val stored: String get() = uri.toString()

    // The writer keeps a descriptor of its own, so this one may be closed at once.
    override fun muxer(): MediaMuxer = (resolver.openFileDescriptor(uri, "rw") ?: throw IOException("cannot open $uri"))
        .use { MediaMuxer(it.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) }

    override fun output(): OutputStream = resolver.openOutputStream(uri, "w") ?: throw IOException("cannot open $uri")

    override fun read(extractor: MediaExtractor) = extractor.setDataSource(context, uri, null)

    override fun publish(): String {
        val shown = resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        if (shown == 0) throw IOException("could not publish $uri")
        return stored
    }

    override fun discard() = GalleryFile.discard(context, stored)

    /** The type the system itself gives this ending: with another one it would add an ending of its own. */
    private fun mimeOf(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.'))?.takeIf { it.startsWith("video/") }
            ?: if (name.endsWith(".mp4")) "video/mp4" else "video/mp2ts"
}

/** Android 9 and older: an ordinary file, under a working name until it is whole. */
private class PlainFile(private val context: Context, private val name: String) : GalleryFile {
    @Suppress("DEPRECATION")
    private val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), BrandName.SHORT).also {
        if (!it.isDirectory && !it.mkdirs()) throw IOException("no Movies folder")
    }
    private val part = File(folder, ".$name.part")

    override val stored: String get() = part.absolutePath

    override fun muxer() = MediaMuxer(part.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

    override fun output(): OutputStream = part.outputStream()

    override fun read(extractor: MediaExtractor) = extractor.setDataSource(part.absolutePath)

    override fun publish(): String {
        val whole = PublicDownloads.freeName(folder, name)
        if (!part.renameTo(whole)) throw IOException("could not name $name")
        MediaScannerConnection.scanFile(context, arrayOf(whole.absolutePath), null, null)
        return whole.absolutePath
    }

    override fun discard() {
        part.delete()
    }
}
