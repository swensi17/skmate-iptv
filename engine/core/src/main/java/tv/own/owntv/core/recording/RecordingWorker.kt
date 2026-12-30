package tv.own.owntv.core.recording

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import tv.own.owntv.core.i18n.LocaleStore

/**
 * Runs whatever is due to record, in a **`mediaPlayback`** foreground service so it keeps going once
 * the user leaves OwnTV — and so it is not subject to the six-hours-a-day cap Android 15 puts on
 * `dataSync`, which a DVR would hit. See [RecordingNotifications].
 *
 * One of these at a time (unique work, KEEP). It lives until nothing is recording and nothing is due;
 * the scheduler wakes it again at the next start time.
 *
 * **Network constraint is `CONNECTED`, never `UNMETERED`.** A file could wait for Wi-Fi, being
 * there tomorrow; a live programme is not, so a recording runs on whatever connection
 * exists. There is deliberately no "record over Wi-Fi only" here.
 */
class RecordingWorker(
    appContext: Context,
    params: WorkerParameters,
    private val engine: RecordingEngine,
    private val localeStore: LocaleStore,
    private val gallery: RecordingGallery,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        // Android 14 gives no exact alarms by default, and an inexact one does not let the app start a foreground
        // service from the background: the refusal ended the worker before the recording began. It records without one.
        runCatching { setForeground(RecordingNotifications.foregroundInfo(applicationContext, null, localeStore)) }
            .onFailure {
                if (it is CancellationException) throw it
                Log.w(TAG, "recording stays in the background: ${it.message}")
            }
        var lastTick = 0L
        // The copies for the gallery go on under this same service, and a recording due meanwhile is not kept waiting:
        // this worker is the only one there is, so it looks at the queue again between them.
        while (true) {
            engine.drainQueue { progress ->
                val now = System.currentTimeMillis()
                if (now - lastTick > NOTIFICATION_INTERVAL_MS) {
                    lastTick = now
                    runCatching {
                        setForegroundAsync(
                            RecordingNotifications.foregroundInfo(applicationContext, progress, localeStore),
                        )
                    }
                }
            }
            if (!gallery.busy) break
            delay(COPY_POLL_MS)
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "owntv-recordings"
        private const val TAG = "RecordingWorker"
        private const val NOTIFICATION_INTERVAL_MS = 5_000L
        private const val COPY_POLL_MS = 1_000L

        /**
         * Make sure anything due is being recorded. KEEP, not REPLACE: a worker already running will
         * pick the new row up on its next poll, and replacing it would cut off whatever it is
         * currently writing.
         */
        fun kick(context: Context) {
            val request = OneTimeWorkRequestBuilder<RecordingWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                )
                .addTag(WORK_NAME)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
