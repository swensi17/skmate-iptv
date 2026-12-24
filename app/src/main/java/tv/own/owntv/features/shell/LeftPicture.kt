package tv.own.owntv.features.shell

import tv.own.owntv.core.nav.MainSection

/**
 * What was on full screen when the viewer left it for a section and it closed: a channel (live or its archive), a film,
 * an episode or a recording. The way back leads to the screen [from], where [replay] opens it at the same moment;
 * it answers false when nothing opened in this player. [source] is the section that plays it.
 */
internal class LeftPicture(val from: MainSection, val source: MainSection, val replay: suspend () -> Boolean)

/** Names a block as the way to open a picture again. */
internal fun replayOf(block: suspend () -> Boolean): suspend () -> Boolean = block
