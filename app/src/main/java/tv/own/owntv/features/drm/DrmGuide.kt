package tv.own.owntv.features.drm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveViewModel

private const val MINUTE_MS = 60_000L
private const val SECOND_MS = 1_000L
private const val HOURS_KEPT = 40
private const val LOAD = 0.75f
private const val NEXT_SHOWN = 10

/** The programme guide for the page: now and next of the rows it shows, one channel's days, a programme's text. */
internal class DrmGuide(private val vm: LiveViewModel, private val channel: (Long) -> ChannelEntity?) {
    private val wanted = MutableStateFlow<List<Long>>(emptyList())
    private var day: Pair<Long, List<EpgProgrammeEntity>>? = null
    private var dayJob: Job? = null
    private var gridJob: Job? = null

    /** The channels of the table read last, the oldest given up first. */
    private val hours = object : LinkedHashMap<Long, List<EpgProgrammeEntity>>(HOURS_KEPT, LOAD, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, List<EpgProgrammeEntity>>) = size > HOURS_KEPT
    }

    suspend fun run(say: (String) -> Unit) {
        combine(wanted, vm.guideChanged, ::Pair).collectLatest { (ids, changed) ->
            if (changed != hoursOf) { hoursOf = changed; hours.clear() }
            while (ids.isNotEmpty()) {
                say(DrmSay.now(nowOf(ids.mapNotNull(channel))))
                delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            }
        }
    }

    private var hoursOf = 0

    /** The page went off the memory: what was read for its lists goes too, and a new one asks for its rows anew. */
    fun rest() {
        listOf(dayJob, gridJob).forEach { it?.cancel() }
        wanted.value = emptyList()
        day = null
        hours.clear()
    }

    private suspend fun nowOf(list: List<ChannelEntity>): Map<Long, Pair<DrmProgramme?, DrmProgramme?>> {
        val found = vm.nowAndNext(list)
        val playing = vm.previewChannel.value?.id
        return list.associate { ch ->
            val (on, next) = found[ch.id] ?: (null to null)
            // The channel on the screen has the provider's short guide when none is stored.
            val short = vm.zapGuide.value?.takeIf { on == null && ch.id == playing }
            ch.id to ((on?.wire(ch) ?: short?.now?.wire(ch.catchup)) to (next?.wire(ch) ?: short?.next?.wire(false)))
        }
    }

    private fun XtEpgEntry.wire(archive: Boolean) = DrmProgramme(startMs, stopMs, title, archive)

    private fun EpgProgrammeEntity.wire(ch: ChannelEntity): DrmProgramme {
        val now = System.currentTimeMillis()
        val kept = ch.catchup && startMs in (now - vm.catchupWindowOf(ch) * SECOND_MS)..now
        return DrmProgramme(startMs, stopMs, title, kept)
    }

    /** The programme of [ch] that was on at [at], as the archive plays it. */
    suspend fun programmeAt(ch: ChannelEntity, at: Long): EpgProgrammeEntity? =
        dayOf(ch).lastOrNull { at in it.startMs until it.stopMs }

    private suspend fun dayOf(ch: ChannelEntity): List<EpgProgrammeEntity> =
        day?.takeIf { it.first == ch.id }?.second ?: vm.programmesAround(ch).also { day = ch.id to it }

    /** Answers what the page asks of the guide; false when [ask] is about something else. */
    fun heard(ask: DrmAsk, scope: CoroutineScope, say: (String) -> Unit): Boolean {
        when (ask) {
            is DrmAsk.Want -> wanted.value = ask.channels
            is DrmAsk.Details -> scope.launch { say(DrmSay.details(ask.n, describe(ask), following(ask))) }
            is DrmAsk.Grid -> {
                gridJob?.cancel()
                gridJob = scope.launch { ask.channels.mapNotNull(channel).forEach { say(row(ask, it)) } }
            }
            is DrmAsk.Day -> channel(ask.channel)?.let { ch ->
                dayJob?.cancel()
                dayJob = scope.launch {
                    day = null
                    say(DrmSay.day(ch.id, dayOf(ch).map { it.wire(ch) }))
                }
            }
            else -> return false
        }
        return true
    }

    private suspend fun row(ask: DrmAsk.Grid, ch: ChannelEntity): String {
        val all = hours[ch.id] ?: vm.programmesAround(ch).also { hours[ch.id] = it }
        val some = all.filter { it.stopMs > ask.from && it.startMs < ask.to }
        return DrmSay.grid(ask.n, ch.id, some.map { it.wire(ch) })
    }

    private suspend fun following(ask: DrmAsk.Details): List<DrmProgramme> {
        val ch = channel(ask.channel) ?: return emptyList()
        return dayOf(ch).filter { it.startMs > ask.start }.take(NEXT_SHOWN).map { it.wire(ch) }
    }

    private suspend fun describe(ask: DrmAsk.Details): String? {
        val p = channel(ask.channel)?.let { dayOf(it) }?.firstOrNull { it.startMs == ask.start }
        val stored = p?.description ?: p?.id?.takeIf { it > 0 }?.let { vm.programmeDescription(it) }
        return stored ?: vm.zapGuide.value?.now?.takeIf { it.startMs == ask.start }?.description
    }
}
