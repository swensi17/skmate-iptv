package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import tv.own.owntv.core.nav.MainSection

/**
 * The way back to the full-screen picture from a section opened over it, whichever way it was opened: the player's
 * own Settings button, the side menu over the picture, a key on the remote. For Settings (More,
 * which holds them, and the recordings, which they open) the picture waits in its corner and grows back; for any other
 * section the channel is closed and opened again.
 */
internal class PictureReturn<Channel : Any> {
    /** The section opened over the picture; null when nothing waits. */
    private var opened: MainSection? = null
    private var docked = false
    private var closed: Channel? = null

    /** The picture went to its corner and [section] opens. */
    fun dockedFor(section: MainSection) { opened = section; docked = true; closed = null }

    /** [channel] is closed and [section] opens; null for a picture that is no live channel. */
    fun closedFor(section: MainSection, channel: Channel?) {
        opened = section.takeIf { channel != null }
        docked = false
        closed = channel
    }

    /** The picture waiting in its corner is closed: Back opens [channel] again instead. */
    fun closeDocked(channel: Channel?) {
        if (docked) opened?.let { closedFor(it, channel) }
    }

    /** Something else plays, or the viewer went elsewhere: nothing to go back to. */
    fun forget() { opened = null; docked = false; closed = null }

    /** Back out of [section] leads straight to the picture, past More and the side menu. */
    fun leadsBack(section: MainSection): Boolean = opened == section

    /** The channel to open again on the way back, once; null when it waits in its corner instead. */
    fun takeClosed(): Channel? = closed?.also { forget() }

    /** The viewer is in [section] now; true when the docked picture grows back to full screen. */
    fun entered(section: MainSection): Boolean {
        val away = section == opened || section in overPicture
        if (opened == null || away) return false
        val expand = docked && section == MainSection.LIVE_TV
        forget()
        return expand
    }

    private companion object {
        val overPicture = setOf(MainSection.SETTINGS, MainSection.MORE, MainSection.RECORDINGS)
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun PictureReturnEffect(back: PictureReturn<*>, section: MainSection, docked: Boolean, onExpand: () -> Unit) {
    LaunchedEffect(section) { if (back.entered(section) && docked) onExpand() }
}
