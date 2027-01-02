package tv.own.owntv.core.live

import android.content.Context
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.SourceDao

/**
 * Which playlists have a channel that another one has too. Leaving repeats out costs a look at the other playlists
 * for every row, and most viewers have nothing to leave out: this is asked first, and it is worked out once after a
 * refresh and kept between runs. Until it is known for a playlist, that one may have them: the lists are right from
 * the start.
 */
object PlaylistTwins {
    private data class Known(val asked: Set<Long>, val twinned: Set<Long>)

    private val known = MutableStateFlow<Known?>(null)

    /** The playlists among [sourceIds] to look for repeats in, none when there can be no repeat. */
    fun among(sourceIds: List<Long>): List<Long> = known.value.among(sourceIds)

    /** [among] as it changes. */
    fun observe(sourceIds: List<Long>): Flow<List<Long>> = known.map { it.among(sourceIds) }.distinctUntilChanged()

    private val hiddenCopies = MutableStateFlow<List<Long>>(emptyList())

    /** Copies the viewer hid while another one of the channel is listed: Favorites and History pass them by. */
    val gone: List<Long> get() = hiddenCopies.value

    /** [ids] are the copies hidden now (see [VisibleRepeats.gone]), as many as one query can take. */
    internal fun hidden(ids: Set<Long>) {
        hiddenCopies.value = ids.sorted().take(MAX_GONE)
    }

    /** What the counts of Favorites and History go by. */
    data class Look(val twins: List<Long>, val gone: List<Long>)

    fun observeLook(sourceIds: List<Long>): Flow<Look> = observe(sourceIds).combine(hiddenCopies, ::Look)

    private fun Known?.among(ids: List<Long>): List<Long> = when {
        ids.size < 2 -> emptyList()
        this == null || !asked.containsAll(ids) -> ids
        else -> ids.filter { it in twinned }.takeIf { it.size > 1 }.orEmpty()
    }

    /** Of the playlists [asked], [twinned] share a channel with another one of them. */
    fun learn(asked: Collection<Long>, twinned: Collection<Long>) {
        known.value = Known(asked.toSet(), twinned.toSet())
    }

    /** Nothing is known yet, as before the first look. */
    fun forget() {
        known.value = null
        hiddenCopies.value = emptyList()
    }

    /** Keeps the answer current for the whole run of the app: read from the last run, looked up after each refresh. */
    @OptIn(FlowPreview::class)
    suspend fun follow(context: Context, channels: ChannelDao, sources: SourceDao) {
        val kept = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (kept.contains(STATE)) learn(idsOf(kept.getString(ASKED, null)), idsOf(kept.getString(TWINNED, null)))
        var isFirst = true
        channels.observeTotal().debounce(SETTLE_MS).collect { total ->
            val all = sources.getAllOnce()
            val state = all.joinToString(",", postfix = ":$total") { "${it.id}@${it.lastSyncAt}" }
            // The first look of a run finds the channels as the last run left them.
            val isSame = isFirst && state == kept.getString(STATE, null)
            isFirst = false
            if (isSame) return@collect
            val ids = all.map { it.id }
            val twinned = if (ids.size < 2) emptyList() else channels.twinned(ids)
            learn(ids, twinned)
            kept.edit().putString(ASKED, ids.joinToString(",")).putString(TWINNED, twinned.joinToString(","))
                .putString(STATE, state).apply()
        }
    }

    private fun idsOf(text: String?): List<Long> = text.orEmpty().split(",").mapNotNull { it.toLongOrNull() }

    private const val FILE = "playlist_twins"
    private const val STATE = "state"
    private const val ASKED = "asked"
    private const val TWINNED = "twinned"

    private const val MAX_GONE = 300

    /** A refresh writes the channels in many steps: they are looked at once it has been quiet this long. */
    private const val SETTLE_MS = 2_000L
}
