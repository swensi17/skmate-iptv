package tv.own.owntv.core.sync.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.sync.AutoRefresh

class EpgSyncScheduler(private val context: Context) {

    fun enqueueSync(sourceId: Long, reason: String, baseProgrammes: Int = 0, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        val request = OneTimeWorkRequestBuilder<EpgSyncWorker>()
            .setInputData(
                workDataOf(
                    EpgSyncWorker.KEY_SOURCE_ID to sourceId,
                    EpgSyncWorker.KEY_REASON to reason,
                    EpgSyncWorker.KEY_BASE_PROGRAMMES to baseProgrammes,
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .addTag(TAG_EPG_SYNC)
            .addTag("epg-source-$sourceId")
            .apply { if (reason == AutoRefresh.REASON) addTag(TAG_AUTOMATIC) }
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(sourceId), policy, request)
    }

    fun cancelSync(sourceId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(sourceId))
    }

    fun observeSync(sourceId: Long): Flow<EpgSyncState> =
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow(workName(sourceId))
            .map { infos ->
                val active = infos.firstOrNull { !it.state.isFinished && showsAsSyncing(it.tags, it.progress.keyValueMap.isEmpty()) }
                if (active == null) {
                    EpgSyncState.Idle
                } else {
                    EpgSyncState.Syncing(
                        channels = active.progress.getInt(EpgSyncWorker.KEY_PROGRESS_CHANNELS, 0),
                        programmes = active.progress.getInt(EpgSyncWorker.KEY_PROGRESS_PROGRAMMES, 0),
                        baseProgrammes = active.progress.getInt(EpgSyncWorker.KEY_BASE_PROGRAMMES, 0),
                    )
                }
            }
            .distinctUntilChanged()

    companion object {
        const val TAG_EPG_SYNC = "epg-sync"

        /**
         * How many guide downloads have finished: it rises each time one does, so a screen that showed
         * "no guide" while the first download was still running can look its programmes up again.
         */
        fun finishedSyncs(context: Context): Flow<Int> =
            WorkManager.getInstance(context)
                .getWorkInfosByTagFlow(TAG_EPG_SYNC)
                .map { infos -> infos.count { it.state == androidx.work.WorkInfo.State.SUCCEEDED } }
                .distinctUntilChanged()

        fun workName(sourceId: Long) = "epg-sync-source-$sourceId"
    }
}

/** Marks a refresh nobody asked for, see [showsAsSyncing]. */
internal const val TAG_AUTOMATIC = "automatic-refresh"

/** An automatic refresh waits minutes for its turn: it is on the screen once it reports something, not before. */
internal fun showsAsSyncing(tags: Set<String>, noProgress: Boolean): Boolean = TAG_AUTOMATIC !in tags || !noProgress

/**
 * How a refresh the user asked for joins the unfinished [jobs] of its source (their tags, and whether nothing was
 * reported yet): it takes the place of an automatic one that only waits, a running one carries on.
 */
internal fun policyWhenAsked(jobs: List<Pair<Set<String>, Boolean>>): ExistingWorkPolicy =
    if (jobs.any { (tags, noProgress) -> !showsAsSyncing(tags, noProgress) }) {
        ExistingWorkPolicy.REPLACE
    } else {
        ExistingWorkPolicy.KEEP
    }

sealed interface EpgSyncState {
    data object Idle : EpgSyncState
    data class Syncing(val channels: Int = 0, val programmes: Int = 0, val baseProgrammes: Int = 0) : EpgSyncState

    val isActive: Boolean
        get() = this is Syncing
}
