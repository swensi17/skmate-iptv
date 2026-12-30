package tv.own.owntv.probe

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/** Measuring branch only: where a list stands in each frame drawn while it moves. Asks for no frames, silent at rest. */
@Composable
internal fun ScrollProbe(name: String, list: LazyListState) = Probe(name, list, { list.isScrollInProgress }, { list.firstVisibleItemIndex }) {
    list.layoutInfo.visibleItemsInfo.associate { it.key to it.offset }
}

@Composable
internal fun ScrollProbe(name: String, list: LazyGridState) = Probe(name, list, { list.isScrollInProgress }, { list.firstVisibleItemIndex }) {
    list.layoutInfo.visibleItemsInfo.associate { it.key to it.offset.y }
}

@Composable
private fun Probe(name: String, list: Any, moves: () -> Boolean, first: () -> Int, places: () -> Map<Any, Int>) {
    val view = LocalView.current
    DisposableEffect(list, view) {
        if (!Log.isLoggable("ScrollProbe", Log.DEBUG)) return@DisposableEffect onDispose { }
        val out = StringBuilder()
        val main = Handler(Looper.getMainLooper())
        val flush = Runnable {
            out.chunked(3000).forEach { Log.i("ScrollProbe", "$name-${System.identityHashCode(list)}|$it") }
            out.setLength(0)
        }
        var was = places()
        var at = 0
        var index = first()
        var moved = false
        val seen = ViewTreeObserver.OnPreDrawListener {
            val now = places()
            val same = now.keys.firstOrNull { it in was }
            val head = first()
            // No row in common: a leap over a whole screen, its length is not known.
            val step = if (same != null) was.getValue(same) - now.getValue(same) else if (was.isEmpty() || now.isEmpty()) 0 else if (head < index) -LEAP else LEAP
            was = now
            index = head
            at += step
            val moving = moves()
            if (step != 0 || moving || moved) {
                out.append(AnimationUtils.currentAnimationTimeMillis()).append(',').append(at).append(',')
                    .append(if (moving) 1 else 0).append(';')
                main.removeCallbacks(flush)
                main.postDelayed(flush, 400)
            }
            moved = step != 0 || moving
            true
        }
        view.viewTreeObserver.addOnPreDrawListener(seen)
        onDispose {
            view.viewTreeObserver.removeOnPreDrawListener(seen)
            main.removeCallbacks(flush)
            flush.run()
        }
    }
}

private const val LEAP = 100_000
