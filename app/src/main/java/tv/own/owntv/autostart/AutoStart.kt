package tv.own.owntv.autostart

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * The box opens SkMate by itself: when it is switched on and when it wakes from sleep. Off unless the
 * viewer turns it on. Kept in plain preferences, not the settings store, because the receivers read it
 * the moment the system wakes them, before anything else has loaded.
 *
 * Android 10 and newer let an app open its screen from the background only with the "display over other
 * apps" permission; turning the setting on asks for it where the box has that page.
 */
object AutoStart {
    var enabled by mutableStateOf(false)
        private set

    /** Whether SkMate is on screen now; the activity sets it, so a wake while watching changes nothing. */
    @Volatile
    var visible = false

    private var prefs: android.content.SharedPreferences? = null
    private val main = Handler(Looper.getMainLooper())

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { prefs = it }
        enabled = p.getBoolean(KEY_ON, false)
    }

    fun toggle(context: Context) {
        init(context)
        enabled = !enabled
        prefs?.edit()?.putBoolean(KEY_ON, enabled)?.apply()
        if (enabled && needsPermission(context)) askPermission(context)
    }

    /** On Android 10+ the screen may be opened from the background only with "display over other apps". */
    fun needsPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !Settings.canDrawOverlays(context)

    /** The system page for that permission; false where the box has none (some TV firmwares hide it). */
    fun askPermission(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess

    /** Listens for the screen coming back while the app is alive in the background (sleep, not power-off). */
    fun watchWake(app: Application) {
        init(app)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != Intent.ACTION_SCREEN_ON || !enabled) return
                // The box first brings back what was on screen; a moment later it is clear whether that was SkMate.
                main.postDelayed({ open(context.applicationContext) }, WAKE_SETTLE_MS)
            }
        }
        ContextCompat.registerReceiver(
            app, receiver, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Opens SkMate unless it is already on screen. */
    fun open(context: Context) {
        init(context)
        if (!enabled || visible) return
        val pm = context.packageManager
        val launch = pm.getLeanbackLaunchIntentForPackage(context.packageName)
            ?: pm.getLaunchIntentForPackage(context.packageName)
            ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { context.startActivity(launch) }
            .onFailure { Log.w(TAG, "could not open the app after wake", it) }
    }

    private const val TAG = "AutoStart"
    private const val FILE = "autostart"
    private const val KEY_ON = "on"
    private const val WAKE_SETTLE_MS = 1_500L
}

/** Switching the box on: the system's boot broadcast (and the quick-boot one some TV boxes send instead). */
class AutoStartBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Only the system may send BOOT_COMPLETED; the quick-boot ones are open to any app, so they count
        // only in the first minutes after the box really started.
        val action = intent.action
        val booted = action == Intent.ACTION_BOOT_COMPLETED ||
            (action in BOOT_ACTIONS && android.os.SystemClock.elapsedRealtime() < QUICK_BOOT_WINDOW_MS)
        if (!booted) return
        AutoStart.open(context.applicationContext)
    }

    private companion object {
        val BOOT_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
        )
        const val QUICK_BOOT_WINDOW_MS = 5 * 60_000L
    }
}
