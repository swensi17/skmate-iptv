package tv.own.owntv.features.live

import tv.own.owntv.core.parser.XtEpgEntry

/**
 * What to remember for the channels just [asked] about: what was [found], else the programme already [known] while
 * it is still on, else null ("no guide"). A programme from the provider's own short guide is never in the stored
 * one, so without the middle step its row went blank at the next minute although nothing had changed.
 */
internal fun nowPlayingAnswers(
    asked: List<Long>,
    found: Map<Long, XtEpgEntry>,
    known: Map<Long, XtEpgEntry?>,
    now: Long,
): Map<Long, XtEpgEntry?> = asked.associateWith { id ->
    found[id] ?: known[id]?.takeIf { now >= it.startMs && now < it.stopMs }
}
