package tv.own.owntv.ui.theme

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView

/**
 * The window's own background fills the whole screen under the app on every frame, though the app's root
 * paints the page colour over all of it: one wasted full-screen pass, which a weak TV box pays on every
 * frame of every scroll. Dropped once the root is on screen; the theme keeps it for the start.
 */
@Suppress("FunctionNaming")
@Composable
internal fun DropWindowFill() {
    val view = LocalView.current
    if (view.isInEditMode) return
    LaunchedEffect(view) {
        (view.context as? Activity)?.window?.setBackgroundDrawable(null)
    }
}
