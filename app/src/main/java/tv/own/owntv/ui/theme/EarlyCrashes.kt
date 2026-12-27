package tv.own.owntv.ui.theme

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File

/**
 * Counts starts that ended in a crash within [EARLY_MS]. A look of the channel list that cannot be drawn is read again
 * at the next start and closes the app again, before the viewer can reach the setting: after [REPEATED] such starts in
 * a row the list goes back to its usual look ([ChannelViewPrefs]). A start that lived longer clears the count.
 */
internal object EarlyCrashes {
    /** From `Application.onCreate`, once the crash recorder is in place. */
    fun watch(context: Context) {
        val count = countFile(context)
        val started = SystemClock.elapsedRealtime()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            if (SystemClock.elapsedRealtime() - started < EARLY_MS) runCatching { add(count) }
            previous?.uncaughtException(thread, error)
        }
        Handler(Looper.getMainLooper()).postDelayed({ count.delete() }, EARLY_MS)
    }

    /** True once after [REPEATED] early crashes in a row; the count begins anew then. */
    fun takeRepeated(context: Context): Boolean = takeRepeated(countFile(context))

    fun takeRepeated(count: File): Boolean {
        if (!count.exists() || read(count) < REPEATED) return false
        count.delete()
        return true
    }

    fun add(count: File) = count.writeText((read(count) + 1).toString())

    private fun read(count: File): Int = runCatching { count.readText().trim().toInt() }.getOrDefault(0)

    private fun countFile(context: Context) = File(context.noBackupFilesDir, "early-crashes")

    private const val EARLY_MS = 60_000L
    private const val REPEATED = 2
}
