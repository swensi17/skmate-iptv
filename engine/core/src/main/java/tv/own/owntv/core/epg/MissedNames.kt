package tv.own.owntv.core.epg

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import tv.own.owntv.core.repository.programmeKey

/**
 * The channel names no guide has anything like, kept between runs. A hundred new channels in a playlist of twenty
 * thousand had every one of them compared with every name in the guides again, for the same answer.
 *
 * Good only for the very guides it was worked out with: other names in them, and it is started over.
 */
class MissedNames(private val file: File?) {
    internal fun of(guides: Long): Set<Long> = runCatching {
        DataInputStream(file?.inputStream()?.buffered() ?: return emptySet()).use { input ->
            if (input.readLong() != guides) return emptySet()
            val size = input.readInt()
            if (size !in 0..MOST) return emptySet()
            HashSet<Long>(size * 2).apply { repeat(size) { add(input.readLong()) } }
        }
    }.getOrDefault(emptySet())

    internal fun keep(guides: Long, missed: Set<Long>) {
        val target = file ?: return
        // Written aside first: half a file must not pass for a whole one.
        runCatching {
            val fresh = File(target.path + ".new")
            DataOutputStream(fresh.outputStream().buffered()).use { out ->
                out.writeLong(guides)
                out.writeInt(missed.size)
                missed.forEach(out::writeLong)
            }
            if (!fresh.renameTo(target)) {
                target.delete()
                fresh.renameTo(target)
            }
        }
    }

    internal companion object {
        private const val MOST = 200_000

        fun key(name: String): Long = programmeKey(name, 0L)
    }
}
