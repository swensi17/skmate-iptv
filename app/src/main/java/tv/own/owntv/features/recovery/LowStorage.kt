package tv.own.owntv.features.recovery

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import tv.own.owntv.features.settings.AppStorage

/**
 * Whether the box has room to open the app at all. On a full one the database cannot make its own working files,
 * and the first query anywhere ended the app. The app asks here before it touches the database: its own cache goes
 * first, and when that is not enough [NoSpaceActivity] says what to do instead.
 */
object LowStorage {
    private const val MB = 1024 * 1024

    /** With this much free nothing is tried: a start on a healthy box costs one look at the free space. */
    internal const val PLENTY = 200L * MB

    /**
     * The database's working files and what the rest of the box takes meanwhile: with 2 MB asked for, the check
     * passed and the database failed a second later.
     */
    private const val NEEDED = 8 * MB
    private const val PROBE = "room.probe"

    /** No room when this process started: the database is not to be touched by it. */
    @Volatile var full = false
        private set

    /** Looks again, and makes room if it can. True when there is still none. */
    fun check(context: Context): Boolean {
        val room = StartRoom(
            free = { context.filesDir.usableSpace },
            canWrite = { canWrite(context.filesDir) },
            spare = AppStorage.spareParts(context),
        )
        full = !room.enough()
        return full
    }

    /** Really writes: a nearly full box reports tens of free megabytes that it gives to nobody. */
    private fun canWrite(dir: File): Boolean {
        val probe = File(dir, PROBE)
        return try {
            FileOutputStream(probe).use {
                it.write(ByteArray(NEEDED))
                it.fd.sync()
            }
            true
        } catch (_: java.io.IOException) {
            false
        } finally {
            probe.delete()
        }
    }
}

/** The rule itself: [spare] parts go one at a time, only while a write fails. */
internal class StartRoom(
    private val free: () -> Long,
    private val canWrite: () -> Boolean,
    private val spare: List<() -> Unit>,
) {
    fun enough(): Boolean = free() >= LowStorage.PLENTY || canWrite() || spare.any { part ->
        runCatching(part)
        canWrite()
    }
}
