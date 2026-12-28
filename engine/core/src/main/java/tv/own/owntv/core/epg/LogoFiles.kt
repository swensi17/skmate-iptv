package tv.own.owntv.core.epg

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.graphics.scale
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.storage.MediaTarget

/** Channel logos from this device: small copies of the pictures picked by hand, and the viewer's folder of logos. */
class LogoFiles(private val context: Context, private val customize: CustomizationStore) {

    private val dir: File get() = File(context.filesDir, DIR)
    private val saving = Mutex()

    /**
     * Keeps a small copy of the picture at [source] and returns how it is written down ([OwnLogo]), or null when it
     * cannot be read. The copy is named by what is in it, so the same picture on ten channels is one file.
     */
    suspend fun keep(source: Uri): String? = withContext(Dispatchers.IO) {
        runCatching { small(source) }.onFailure { Log.w(TAG, "logo not read: ${it.javaClass.simpleName}") }.getOrNull()
            ?.let { bytes ->
                saving.withLock {
                    runCatching {
                        dir.mkdirs()
                        clearUnused()
                        val name = MessageDigest.getInstance("SHA-256").digest(bytes).take(NAME_BYTES)
                            .joinToString("") { "%02x".format(Locale.ROOT, it) } + ".png"
                        val part = File(dir, "$name.part").apply { writeBytes(bytes) }
                        val kept = File(dir, name)
                        check(part.renameTo(kept) || kept.isFile)
                        OwnLogo.saved(name)
                    }.onFailure { Log.w(TAG, "logo not saved: ${it.javaClass.simpleName}") }.getOrNull()
                }
            }
    }

    /** The logos of a profile as addresses to show ([OwnLogo.shown]). */
    suspend fun shown(logos: Map<String, String>): Map<String, String> {
        if (logos.values.none { OwnLogo.fileOf(it) != null }) return logos
        return withContext(Dispatchers.IO) {
            OwnLogo.shown(logos, dir.list().orEmpty().toSet()) { Uri.fromFile(File(dir, it)).toString() }
        }
    }

    /** Copies no channel of any profile shows any more; a fresh one may still be on its way to its channel. */
    private suspend fun clearUnused() {
        val old = System.currentTimeMillis() - FRESH_MS
        val spare = dir.listFiles().orEmpty().filter { it.lastModified() < old }
        if (spare.isEmpty()) return
        val used = customize.exportAll().values
        spare.filter { file -> used.none { file.name in it } }.forEach { it.delete() }
    }

    private fun small(source: Uri): ByteArray? {
        fun read(options: BitmapFactory.Options): Bitmap? =
            context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) }

        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read(size)
        val side = maxOf(size.outWidth, size.outHeight)
        if (minOf(size.outWidth, size.outHeight) <= 0) return null
        var sample = 1
        while (side / (sample * 2) >= SIDE_PX) sample *= 2
        val picture = read(BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val share = SIDE_PX.toFloat() / maxOf(picture.width, picture.height)
        val fitted = if (share >= 1f) {
            picture
        } else {
            picture.scale((picture.width * share).toInt().coerceAtLeast(1), (picture.height * share).toInt().coerceAtLeast(1))
        }
        return ByteArrayOutputStream().also { fitted.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }.toByteArray()
    }

    /**
     * The names in the folder at [place], a path or a tree the system picker gave. A folder that is gone, or that may
     * no longer be read, is an empty one. [known] is given back when nothing changed in it.
     */
    suspend fun folder(place: String, known: LogoFolder): LogoFolder = withContext(Dispatchers.IO) {
        if (place.isBlank()) return@withContext LogoFolder.NONE
        val logos = runCatching { if (MediaTarget.isDocument(place)) treeLogos(place.toUri()) else pathLogos(File(place)) }
            .onFailure { Log.w(TAG, "logo folder not read: ${it.javaClass.simpleName}") }
            .getOrDefault(emptyList())
        if (known.place == place && known.logos.size == logos.size && known.logos.toSet() == logos.toSet()) known
        else LogoFolder(place, logos)
    }

    private fun pathLogos(folder: File): List<FolderLogo> {
        val base = Uri.fromFile(folder).toString().trimEnd('/')
        return folder.list().orEmpty().asSequence().filter(LogoFolder::isPicture).take(MAX_LOGOS)
            .map { FolderLogo(it.substringBeforeLast('.'), "$base/${Uri.encode(it)}") }.toList()
    }

    private fun treeLogos(tree: Uri): List<FolderLogo> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val out = ArrayList<FolderLogo>()
        context.contentResolver.query(children, columns, null, null, null)?.use { rows ->
            while (rows.moveToNext() && out.size < MAX_LOGOS) {
                val name = rows.getString(1)?.takeIf(LogoFolder::isPicture) ?: continue
                val address = DocumentsContract.buildDocumentUriUsingTree(tree, rows.getString(0)).toString()
                out += FolderLogo(name.substringBeforeLast('.'), address)
            }
        }
        return out
    }

    /** Keeps the right to read the tree the system picker gave, for the next start too. */
    fun keepAccess(tree: Uri): Boolean = runCatching {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }.isSuccess

    /** A USB drive or a card came or went: the folder may be on it. At a box's start it comes after the app. */
    fun drives(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        val news = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(context, receiver, news, ContextCompat.RECEIVER_NOT_EXPORTED)
        awaitClose { runCatching { context.unregisterReceiver(receiver) } }
    }

    private companion object {
        const val TAG = "LogoFiles"
        const val DIR = "logos"

        /** More than any screen draws a logo at. */
        const val SIDE_PX = 320
        const val PNG_QUALITY = 100
        const val NAME_BYTES = 16
        const val MAX_LOGOS = 20_000
        const val FRESH_MS = 60 * 60 * 1000L
    }
}
