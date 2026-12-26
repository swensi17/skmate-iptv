package tv.own.owntv.player

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import tv.own.owntv.core.settings.LiveKey
import tv.own.owntv.core.settings.LiveKeyAction
import tv.own.owntv.core.settings.LiveKeyMap

/**
 * Back with a job of its own in the full-screen player, the channel list for one. The way out is never lost: the
 * second Back in a row leaves the player, whatever the first one opened.
 */
internal class BackJob {
    private var begun: (() -> Unit)? = null
    private var done = false
    private var leaving = false

    /**
     * Every key of the app comes here first. True: it is the second Back in a row and nobody else gets it; [leave]
     * runs on its release. With no picture [full] screen there is nothing to leave.
     */
    fun leaves(back: Boolean, down: Boolean, full: Boolean, leave: () -> Unit): Boolean {
        if (!full || !back) {
            if (down || !full) forget()
            return false
        }
        if (down) leaving = done
        val takes = leaving
        if (takes && !down) {
            forget()
            leave()
        }
        return takes
    }

    /** Back over the bare picture: true when the viewer's [job] takes it; the job runs on the release. */
    fun runs(down: Boolean, job: (() -> Unit)?): Boolean {
        if (down) begun = job
        val run = begun ?: return false
        if (!down) {
            begun = null
            done = true
            run()
        }
        return true
    }

    private fun forget() {
        begun = null
        done = false
        leaving = false
    }

    companion object {
        /** One remote, one Back: the app's screen and the player in it ask the same one. */
        val shared = BackJob()
    }
}

/** The app's side of [BackJob.leaves]. */
internal fun secondBackLeaves(e: KeyEvent, full: Boolean, leave: () -> Unit): Boolean =
    BackJob.shared.leaves(e.key == Key.Back, e.type == KeyEventType.KeyDown, full, leave)

/** The player's side: Back with nothing on the picture but the picture does what the viewer gave it. */
internal fun backJobRuns(e: KeyEvent, keys: LiveKeyMap, jobs: () -> Map<LiveKeyAction, () -> Unit>): Boolean {
    if (e.key != Key.Back || !keys.isCustom(LiveKey.BACK)) return false
    val down = e.type == KeyEventType.KeyDown
    return BackJob.shared.runs(down, if (down) jobs()[keys[LiveKey.BACK]] else null)
}
