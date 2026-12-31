package tv.own.owntv.features.title

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos

/**
 * A page put together over its first frames: the picture, the name and Watch are there at once, what else is on the first
 * screen comes with the next frame in the place kept for it, and what is under it after that. All of it in one frame held
 * a slow TV for over a tenth of a second.
 */
internal class TitleSteps(isWhole: Boolean) {
    private var done by mutableIntStateOf(if (isWhole) LAST else 0)

    /** The other buttons and the poster. */
    val hasFirstScreen by derivedStateOf { done >= FIRST_SCREEN }

    /** The strip right under the first screen. */
    val hasParts by derivedStateOf { done >= PARTS }

    val isWhole by derivedStateOf { done >= LAST }

    suspend fun goOn() {
        while (done < LAST) {
            withFrameNanos { }
            done++
        }
    }

    private companion object {
        const val FIRST_SCREEN = 1
        const val PARTS = 2
        const val LAST = 3
    }
}

/** [isWhole]: at once, for a page come back to away from its beginning. Asked once, not with every step of a scroll. */
@Composable
internal fun rememberTitleSteps(isWhole: () -> Boolean): TitleSteps {
    val steps = remember { TitleSteps(Snapshot.withoutReadObservation(isWhole)) }
    LaunchedEffect(steps) { steps.goOn() }
    return steps
}
