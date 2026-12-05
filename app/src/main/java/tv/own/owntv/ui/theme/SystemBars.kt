package tv.own.owntv.ui.theme

import android.app.Activity
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Boxes on Android 7-9 keep the status and navigation bars on screen, and the window theme paints them
 * by the system's day/night, not by the app's own theme: a white strip over a dark app. The bars take
 * the page colour of the chosen theme instead, with matching icons.
 */
@Suppress("FunctionNaming")
@Composable
internal fun SystemBarsFollowTheme(page: Color, light: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        paintSystemBars(window, view, page.toArgb(), light)
    }
}

@Suppress("DEPRECATION")
private fun paintSystemBars(window: Window, view: android.view.View, argb: Int, light: Boolean) {
    window.statusBarColor = argb
    window.navigationBarColor = argb
    WindowCompat.getInsetsController(window, view).apply {
        isAppearanceLightStatusBars = light
        isAppearanceLightNavigationBars = light
    }
}
