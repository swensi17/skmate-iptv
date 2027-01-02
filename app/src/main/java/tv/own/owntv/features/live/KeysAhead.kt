package tv.own.owntv.features.live

import android.os.SystemClock
import android.view.KeyEvent

/**
 * The remote pressed while the channels change their look. Until the cursor is on a channel nothing on the screen
 * takes a key, so the arrows and OK wait here and are handed on, in order, once it is there.
 */
internal class KeysAhead(private val now: () -> Long = SystemClock::uptimeMillis) {
    private val held = ArrayDeque<Pair<Int?, () -> Unit>>()
    private val down = mutableSetOf<Int>()
    private var until = 0L
    private var isHanding = false

    val isWaiting: Boolean get() = isHanding || now() < until

    /** A look was picked with the remote. */
    fun expect() {
        forget()
        until = now() + LIMIT_MS
    }

    /** True when the key waits; [send] hands it on later. Any key but the arrows and OK ends the waiting. */
    fun takes(code: Int, isDown: Boolean, isRepeat: Boolean, send: () -> Unit): Boolean = when {
        !isWaiting -> false
        code !in KEYS -> false.also { forget() }
        // Let go of a key pressed before the waiting: whoever saw it pressed has to see this too.
        !isDown -> down.remove(code).also { if (it) held.addLast(null to send) }
        else -> true.also { if (!isRepeat && held.size < MOST && down.add(code)) held.addLast(code to send) }
    }

    /** The cursor is on a channel: one key a [frame], so each finds the cursor where the one before it left it. */
    suspend fun landed(frame: suspend () -> Unit) {
        if (isHanding || !isWaiting) return
        isHanding = true
        try {
            while (held.isNotEmpty()) {
                val (code, send) = held.removeFirst()
                down.remove(code)
                send()
                frame()
            }
        } finally {
            forget()
        }
    }

    private fun forget() {
        held.clear()
        down.clear()
        until = 0L
        isHanding = false
    }

    companion object {
        val shared = KeysAhead()

        /** A list with nothing to land on must not keep the remote any longer. */
        private const val LIMIT_MS = 2_000L
        private const val MOST = 16
        private val KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        )
    }
}
