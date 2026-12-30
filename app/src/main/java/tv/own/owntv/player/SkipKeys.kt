package tv.own.owntv.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import tv.own.owntv.core.kino.SkipPart

/** The two buttons over a part: leave it, or watch it; watching puts them away. */
internal enum class SkipKey { SKIP, KEEP }

/**
 * The remote on the two buttons of [skips]. It is on them from the moment they come, whatever has the cursor under
 * them: OK is theirs at the first press.
 */
@Stable
internal class SkipKeys(private val skips: FilmSkips) {
    /** The button the remote is on; null: it is in the controls under them. */
    val lit: SkipKey? get() = cursor.takeIf { skips.offer != null && skips.canShow }
    private var cursor by mutableStateOf<SkipKey?>(null)

    /** The part whose buttons have had the remote: a window closed over them does not call it back. */
    private var greeted: Double? = null
    private var held: Key? = null

    /** Whether the film's controls are up; with them hidden there is nowhere else for the remote to be. */
    var isUp by mutableStateOf(false)
        private set

    /** How tall those controls are, in the screen's points: the buttons stand over them. */
    var panel by mutableIntStateOf(0)

    fun greet(part: SkipPart) {
        if (greeted == part.from) return
        greeted = part.from
        cursor = SkipKey.SKIP
    }

    fun forget() {
        greeted = null
    }

    fun raise(isUp: Boolean) {
        this.isUp = isUp
        if (!isUp && cursor == null) cursor = SkipKey.SKIP
    }

    /** The cursor came to [key] from the controls by itself. */
    fun stand(key: SkipKey) {
        cursor = key
    }

    fun press(key: SkipKey) = if (key == SkipKey.SKIP) skips.leave() else skips.keep()

    /**
     * Whether the buttons take the key, before anything under them can. A key taken is theirs till it is let go. One
     * held since before they came is not: a film wound past an intro is wound on.
     */
    fun takes(key: Key, isDown: Boolean, isAnew: Boolean): Boolean {
        val isPress = isDown && isAnew
        if (held == key && !isPress) {
            if (!isDown) held = null
            return true
        }
        held = key.takeIf { isPress && answers(it) }
        return held != null
    }

    /** OK presses the button the remote is on, the arrows go between the two and down to the controls. */
    private fun answers(key: Key): Boolean {
        val at = lit ?: return false
        val isOurs = when (key) {
            Key.DirectionUp, Key.DirectionDown -> isUp
            else -> key in OK || key == Key.DirectionLeft || key == Key.DirectionRight
        }
        if (key in OK) press(at)
        if (isOurs) {
            when (key) {
                Key.DirectionLeft -> cursor = SkipKey.SKIP
                Key.DirectionRight -> cursor = SkipKey.KEEP
                Key.DirectionDown -> cursor = null
            }
        }
        return isOurs
    }
}

private val OK = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)
