package tv.own.owntv.core.util

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * An error in background work (a read of the database, a picture, a request) ends that piece of work, not the app.
 *
 * kotlinx.coroutines hands an uncaught error to the thread's handler from inside its own worker, and the worker goes on
 * once the handler returns; the platform's handler never returns, it kills the process. So on those threads the error is
 * written down and the platform's handler is left out. Every other thread, the main one first, still ends the app:
 * nothing would be left running there to go on with.
 */
object BackgroundErrors {
    private const val TAG = "BackgroundErrors"
    private const val WORKER = "DefaultDispatcher-worker"

    @Volatile private var survived: (Thread, Throwable) -> Unit = { _, _ -> }

    /**
     * A screen model's own scope, on the main thread as the usual one: there a read that failed closed the app, here
     * only that piece of work ends.
     */
    fun screenScope(): CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, error -> runCatching { survived(Thread.currentThread(), error) } },
    )

    /** From `Application.onCreate`, after every other handler: this one is asked first. */
    fun install(context: Context) {
        val app = context.applicationContext
        install { thread, error ->
            Log.e(TAG, "background work failed on ${thread.name}", error)
            CrashRecorder.keep(app, thread, error)
        }
    }

    internal fun install(survived: (Thread, Throwable) -> Unit) {
        this.survived = survived
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Only from inside the worker: a thread that is already over has no loop to go back to.
            if (thread === Thread.currentThread() && thread.name.startsWith(WORKER)) {
                runCatching { survived(thread, error) }
            } else {
                previous?.uncaughtException(thread, error)
            }
        }
    }
}
