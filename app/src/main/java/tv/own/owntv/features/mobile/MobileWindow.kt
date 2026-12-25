@file:Suppress("FunctionNaming", "DEPRECATION", "MaxLineLength")

package tv.own.owntv.features.mobile

import android.graphics.Color
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import tv.own.owntv.MainActivity
import tv.own.owntv.ui.theme.LocalStagePalette

/**
 * The window of the touch interface: drawn under the system bars and the camera hole, with the keyboard told
 * apart from the bars. Put back as the TV interface has it when that one is chosen.
 */
@Composable
internal fun MobileWindow() {
    val window = MainActivity.from(LocalContext.current)?.window ?: return
    val view = LocalView.current
    val light = LocalStagePalette.current.isLight
    DisposableEffect(window) {
        val keyboard = window.attributes.softInputMode
        window.edgeToEdge()
        onDispose {
            WindowCompat.setDecorFitsSystemWindows(window, true)
            window.setSoftInputMode(keyboard)
        }
    }
    SideEffect {
        val bars = WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = light
        bars.isAppearanceLightNavigationBars = light
    }
}

private fun Window.edgeToEdge() {
    WindowCompat.setDecorFitsSystemWindows(this, false)
    setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    statusBarColor = Color.TRANSPARENT
    // Before Android 8 the buttons of the bar are always white: they need something dark behind them.
    navigationBarColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Color.TRANSPARENT else Color.BLACK
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isNavigationBarContrastEnforced = false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        attributes = attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
    }
}
