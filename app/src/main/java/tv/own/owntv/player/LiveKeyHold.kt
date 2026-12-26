package tv.own.owntv.player

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import tv.own.owntv.core.settings.LiveKey
import tv.own.owntv.core.settings.LiveKeyAction
import tv.own.owntv.core.settings.LiveKeyMap

/** A key held this long does its other job. The same as for the remote's other buttons. */
internal const val KEY_HOLD_MS = 600L

/** One event of a key: [repeat] counts what a held key sends by itself, [atMs] is the event's own time. */
internal data class KeyStep(val key: LiveKey, val down: Boolean, val repeat: Int, val atMs: Long)

/** OK or an arrow; null: any other key. */
internal fun liveKeyOf(key: Key): LiveKey? = when (key) {
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> LiveKey.OK
    Key.DirectionUp -> LiveKey.UP
    Key.DirectionDown -> LiveKey.DOWN
    Key.DirectionLeft -> LiveKey.LEFT
    Key.DirectionRight -> LiveKey.RIGHT
    else -> null
}

internal fun keyStep(key: LiveKey, event: KeyEvent): KeyStep =
    KeyStep(key, event.action == KeyEvent.ACTION_DOWN, event.repeatCount, event.eventTime)

/** Jobs that go on while the key is held; the rest happen once. */
private val LIVE_KEY_REPEATS = setOf(
    LiveKeyAction.NEXT_CHANNEL,
    LiveKeyAction.PREVIOUS_CHANNEL,
    LiveKeyAction.REWIND,
    LiveKeyAction.FORWARD,
    LiveKeyAction.VOLUME_UP,
    LiveKeyAction.VOLUME_DOWN,
)

/** Jobs that bring the timeline up. */
private val ON_TIMELINE = setOf(LiveKeyAction.REWIND, LiveKeyAction.FORWARD)

/**
 * Tells a press of OK or an arrow from a held one, for the keys the viewer gave a job on a channel.
 *
 * A key with only a short job works at once, as it always did: an arrow on press, again and again while held where
 * that makes sense, OK on release (a list it opens on press would take the release as its own OK). A key with a job
 * for holding waits for the release to know which of the two is meant; a repeating job runs while it is held.
 */
internal class LiveKeyHold {
    private var key: LiveKey? = null
    private var pressedAt = 0L
    private var ran = false

    /**
     * A press of [key] begun here waits for its release, whatever has come on the screen meanwhile. Not once it
     * rewinds: the timeline is up then, and the rest of the hold belongs to it, faster as it lasts.
     */
    fun waits(keys: LiveKeyMap, key: LiveKey): Boolean {
        val long = keys[key.long]
        return this.key == key && long != LiveKeyAction.AS_PRESS && !(ran && long in ON_TIMELINE)
    }

    /** Forgets a key whose release never came: another press begins. */
    fun begin(step: KeyStep) {
        if (step.down && step.repeat == 0) key = null
    }

    /** The job to do now, or null: nothing yet. [usual] is what a brief press does with no job chosen. */
    fun step(keys: LiveKeyMap, step: KeyStep, usual: LiveKeyAction): LiveKeyAction? {
        if (step.down && step.repeat == 0) {
            key = step.key
            pressedAt = step.atMs
            ran = false
        }
        val short = if (keys.isCustom(step.key)) keys[step.key] else usual
        val long = keys[step.key.long]
        val mine = key == step.key
        if (!step.down) key = null
        return when {
            long != LiveKeyAction.AS_PRESS -> if (mine) twoJobs(step, short, long) else null
            step.key == LiveKey.OK -> short.takeIf { mine && !step.down }
            else -> short.takeIf { step.down && (step.repeat == 0 || it in LIVE_KEY_REPEATS) }
        }
    }

    private fun twoJobs(step: KeyStep, short: LiveKeyAction, long: LiveKeyAction): LiveKeyAction? {
        val held = step.atMs - pressedAt >= KEY_HOLD_MS
        if (!step.down) return (if (held) long else short).takeIf { !ran }
        val goes = held && long in LIVE_KEY_REPEATS
        ran = ran || goes
        return long.takeIf { goes }
    }
}

/**
 * What a brief press of [key] does on a channel with nothing chosen for it. [rewinds]: ◀ ▶ go back and forward in
 * the archive (the older switch); otherwise they open the lists, mirrored where the interface reads from the right.
 */
internal fun usualLiveAction(key: LiveKey, rewinds: Boolean, mirrored: Boolean): LiveKeyAction = when {
    key == LiveKey.LEFT && rewinds -> LiveKeyAction.REWIND
    key == LiveKey.RIGHT && rewinds -> LiveKeyAction.FORWARD
    key == LiveKey.LEFT && mirrored -> LiveKeyAction.HISTORY
    key == LiveKey.RIGHT && mirrored -> LiveKeyAction.CHANNEL_LIST
    else -> LiveKeyMap.defaultFor(key)
}

/**
 * Whether the viewer's jobs answer [key] now. [bare]: nothing on screen but the picture, or an info that came up by
 * itself. With the info line opened by the viewer only a job of the key's own counts, as before: a brief press
 * there means something else (OK puts the line away), and holding has nothing to be told from.
 */
internal fun LiveKeyMap.answers(key: LiveKey?, bare: Boolean): Boolean =
    key != null && (isCustom(key) || (bare && isCustom(key.long)))
