package tv.own.owntv.core.epg

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/**
 * The big shared guide ([DefaultGuide.spare]): it stands on the list like the others, but is downloaded only when they
 * leave many channels without a programme, and never by itself on a weak device. The user may still update it by hand.
 */
class SpareGuide(
    private val context: Context,
    private val sources: EpgSourceStore,
    private val scheduler: EpgSyncScheduler,
    private val defaults: () -> GuideDefaults,
) {
    private val keys: Set<String> by lazy { defaults().spareKeys }

    fun isSpare(source: EpgSource): Boolean = GuideKey.of(source.url) in keys

    /** A weak device never downloads it by itself: nothing to count the empty channels for. */
    fun mayAsk(): Boolean = !PlayerBudget.of(context).lowSpec

    /** Asks for the download when [wanted]. It runs in the background: what the other guides gave is already shown. */
    suspend fun request(wanted: Boolean) {
        if (!wanted || !mayAsk()) return
        val now = System.currentTimeMillis()
        for (guide in sources.getAll().filter { isSpare(it) && isDue(it.lastSyncAt, now) }) {
            Log.i(TAG, "many channels have no programme: asking for '${guide.name}'")
            scheduler.enqueueSync(guide.id, reason = REASON, policy = ExistingWorkPolicy.KEEP)
        }
    }

    companion object {
        /** It holds several days: channels no guide knows at all must not bring it down every day. */
        private const val AGAIN_MS = 2 * 24 * 60 * 60 * 1000L
        private const val REASON = "spare_guide"
        private const val TAG = "SpareGuide"

        internal fun isDue(lastSyncAt: Long?, now: Long): Boolean = lastSyncAt == null || now - lastSyncAt >= AGAIN_MS
    }
}
