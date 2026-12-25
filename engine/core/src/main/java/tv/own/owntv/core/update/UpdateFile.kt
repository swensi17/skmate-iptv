package tv.own.owntv.core.update

import java.io.File
import java.security.MessageDigest

/**
 * Whether [file] is byte for byte the one that was published. The system reads only the head of a package before it
 * asks to install it, so one spoilt in the middle was kept, offered, refused without a word and offered again.
 * A release with no sum ([sha256] null) is left to the installer, which checks the signature over the whole file.
 */
internal fun isPublishedFile(file: File, sha256: String?): Boolean = sha256 == null || sha256Of(file) == sha256

internal fun sha256Of(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(BUFFER)
        generateSequence { input.read(buffer).takeIf { it >= 0 } }.forEach { digest.update(buffer, 0, it) }
    }
    return digest.digest().joinToString("") { (it.toInt() and BYTE).toString(HEX).padStart(2, '0') }
}

private const val BUFFER = 64 * 1024
private const val BYTE = 0xFF
private const val HEX = 16
