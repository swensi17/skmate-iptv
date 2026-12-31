package tv.own.owntv.core.epg

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.own.owntv.core.CorePerf
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.live.workDispatcher

/** A guide channel proposed for a channel the matcher was not confident enough to link on its own. */
data class AutoMatchSuggestion(
    val channel: ChannelEntity,
    val epgChannelId: String,
    val displayName: String?,
    val score: Double,
    /** False when the winning guide channel has no programmes stored — never auto-applied. */
    val hasProgrammes: Boolean,
)

/** What one auto-match run decided. Presentation is the app's; the decisions are not. */
data class AutoMatchOutcome(
    /** Confident hits, already checked to have programmes: item key → guide channel id. */
    val applied: List<Pair<String, String>>,
    /** Everything the user is asked about, best first. */
    val review: List<AutoMatchSuggestion>,
    /** False when there is no guide data at all — a different message from "nothing matched". */
    val hadCandidates: Boolean,
    /** A confident hit was held back because its guide channel carries no programmes. */
    val withheldForNoProgrammes: Int,
)

/**
 * Matching channels to guide channels by name, in one place.
 *
 * This existed three times — the television's bulk run, the television's single-channel run, and the
 * phone's bulk run — and the three had already drifted apart on which candidates they considered.
 * Presentation stays in each app; the decisions do not.
 *
 * Two of those decisions changed here, and both were previously dishonest:
 *
 * **"Needs a match" means no programmes, not an unknown id.** A channel whose `tvg-id` appears as an
 * empty `<channel>` entry in some feed was treated as already having a working guide, so it was
 * skipped on every run, for ever, while its guide row stayed blank.
 *
 * **A winner with no programmes is never applied silently.** A 0.95 name hit onto a guide channel
 * with nothing scheduled was counted as a success and reported as one, leaving the user with the same
 * empty row and a message saying it had been fixed. It now goes to review with its score, so the
 * choice is the user's.
 */
class EpgAutoMatcher(
    private val channelDao: ChannelDao,
    private val guideCandidates: GuideCandidates,
) {

    /**
     * Match every channel of [playlistIds] that has no working guide.
     *
     * Nothing is persisted here — the caller writes [AutoMatchOutcome.applied], because writing is
     * per-profile and the store is the app's to talk to.
     */
    suspend fun run(
        cust: SectionCustomizations,
        playlistIds: List<Long>,
        maxChannels: Int = MAX_CHANNELS,
        /**
         * Apply a confident hit even when its guide channel has no programmes stored yet. Right after a
         * download that is every channel nobody linked (the download keeps only linked channels), so
         * [GuideAutoLink] passes true and fills the programmes itself; the user's "Match EPG" keeps false.
         */
        applyWithoutProgrammes: Boolean = false,
        /** Matches below this are not looked for: a run nobody is shown the doubtful ones of asks for the sure ones only. */
        minScore: Double = EpgMatcher.REVIEW_THRESHOLD,
    ): AutoMatchOutcome {
        val candidates = guideCandidates.all()
        val channels = if (candidates.isEmpty()) emptyList() else channelDao.allForSources(playlistIds, maxChannels)
        return match(cust, channels, candidates, applyWithoutProgrammes, minScore)
    }

    /** [run] for [channels] and [candidates] already read. */
    suspend fun match(
        cust: SectionCustomizations,
        channels: List<ChannelEntity>,
        candidates: List<GuideCandidate>,
        applyWithoutProgrammes: Boolean,
        minScore: Double,
        /** Names known to be like nothing in [candidates] at this [minScore] are not compared again; the rest join them. */
        missed: MutableSet<Long>? = null,
    ): AutoMatchOutcome {
        val startedAt = SystemClock.elapsedRealtime()
        if (candidates.isEmpty()) {
            return AutoMatchOutcome(emptyList(), emptyList(), hadCandidates = false, withheldForNoProgrammes = 0)
        }
        // Only ids that actually have programmes count as "this channel already has a guide". An id
        // that exists but carries nothing is exactly the case that needs matching.
        val idsWithProgrammes = candidates.filter { it.hasProgrammes }
            .mapTo(HashSet()) { it.epgChannelId.trim().lowercase() }
        val hasProgrammesById = candidates.associate { it.epgChannelId to it.hasProgrammes }

        return withContext(workDispatcher(Dispatchers.Default)) {
            val prepared by lazy { prepareWithProgrammesFirst(candidates) }
            // Narrow before scoring: the scan is channels × candidates, which is millions of
            // comparisons on a full lineup and minutes of spinner on TV silicon if it runs unfiltered.
            val unmatched = channels.filter { needsMatch(it, cust, idsWithProgrammes) }
            val exact = GuideCandidates.exactIndex(candidates)
            val sure = unmatched.map { exactResult(exact, it.matchName) }
            // Only the channels no guide names to the letter are compared with every name in it.
            val rest = unmatched.filterIndexed { i, _ -> sure[i] == null }.map { it.matchName }
                .filterTo(LinkedHashSet()) { missed == null || MissedNames.key(it) !in missed }.toList()
            val scored = if (rest.isEmpty()) emptyMap() else rest.zip(EpgMatcher.bestEpgMatchBulk(rest, prepared, minScore)).toMap()
            if (missed != null) rest.forEach { if (scored[it] == null) missed.add(MissedNames.key(it)) }
            val best = sure.mapIndexed { i, exactly -> exactly ?: scored[unmatched[i].matchName] }

            val applied = mutableListOf<Pair<String, String>>()
            val review = mutableListOf<AutoMatchSuggestion>()
            var withheld = 0
            for ((channel, match) in unmatched.zip(best)) {
                if (match == null) continue
                val hasProgrammes = hasProgrammesById[match.epgChannelId] == true
                val confident = match.score >= EpgMatcher.AUTO_THRESHOLD
                when {
                    confident && (hasProgrammes || applyWithoutProgrammes) -> applied.add(CustomizeKeys.channel(channel) to match.epgChannelId)
                    // Confident, but the guide channel is empty. Applying it would report a success
                    // the user cannot see, so it is offered instead.
                    confident -> {
                        withheld++
                        review.add(match.toSuggestion(channel, hasProgrammes = false))
                    }
                    else -> review.add(match.toSuggestion(channel, hasProgrammes))
                }
            }
            CorePerf.log {
                "epg_automatch candidates=${candidates.size} withProgrammes=${idsWithProgrammes.size} " +
                    "channels=${channels.size} unmatched=${unmatched.size} " +
                    "applied=${applied.size} review=${review.size} withheld=$withheld " +
                    "totalMs=${SystemClock.elapsedRealtime() - startedAt}"
            }
            AutoMatchOutcome(
                applied = applied,
                review = review.sortedByDescending { it.score },
                hadCandidates = true,
                withheldForNoProgrammes = withheld,
            )
        }
    }

    /**
     * The best guide channel for one channel, for the long-press "Auto-match".
     *
     * Always a suggestion, never applied — a single deliberate action deserves to be confirmed, and
     * [AutoMatchSuggestion.hasProgrammes] tells the caller whether to warn that the guide is empty.
     */
    suspend fun one(channel: ChannelEntity): AutoMatchSuggestion? {
        val candidates = guideCandidates.all()
        if (candidates.isEmpty()) return null
        val hasProgrammesById = candidates.associate { it.epgChannelId to it.hasProgrammes }
        return withContext(Dispatchers.Default) {
            val best = exactResult(GuideCandidates.exactIndex(candidates), channel.matchName)
                ?: EpgMatcher.bestEpgMatchPrepared(channel.matchName, prepareWithProgrammesFirst(candidates))
            best?.toSuggestion(channel, hasProgrammesById[best.epgChannelId] == true)
        }
    }

    /** Whether there is a guide behind this channel today — matched, or via its own tvg-id. */
    private fun needsMatch(
        channel: ChannelEntity,
        cust: SectionCustomizations,
        idsWithProgrammes: Set<String>,
    ): Boolean {
        val key = CustomizeKeys.channel(channel)
        if (key in cust.hiddenItems) return false
        // Through the resolver, so a match that survived a re-added playlist is not matched again.
        if (cust.epgMatchResolver.epgIdFor(channel) != null) return false
        val tvg = channel.epgChannelId?.trim()?.lowercase()
        return tvg.isNullOrEmpty() || tvg !in idsWithProgrammes
    }

    /**
     * Candidates that carry programmes go first. The scorer keeps the first of equal scores, and feeds
     * often list one channel twice under the same name — once empty — so an empty entry seen first
     * won the tie, was then withheld for having no programmes, and the channel stayed unmatched.
     */
    private fun prepareWithProgrammesFirst(candidates: List<GuideCandidate>) = EpgMatcher.prepare(
        candidates.sortedByDescending { it.hasProgrammes }.map { EpgMatcher.Candidate(it.epgChannelId, it.displayName) },
    )

    private fun exactResult(index: Map<String, GuideCandidate>, name: String): EpgMatcher.Result? =
        index[GuideCandidates.exactKey(name)]?.let { EpgMatcher.Result(it.epgChannelId, it.displayName, 1.0) }

    private fun EpgMatcher.Result.toSuggestion(channel: ChannelEntity, hasProgrammes: Boolean) =
        AutoMatchSuggestion(
            channel = channel,
            epgChannelId = epgChannelId,
            displayName = displayName,
            score = score,
            hasProgrammes = hasProgrammes,
        )

    private companion object {
        /** Upper bound on channels scanned in one run. Matches what both apps already used. */
        const val MAX_CHANNELS = 20_000
    }
}
