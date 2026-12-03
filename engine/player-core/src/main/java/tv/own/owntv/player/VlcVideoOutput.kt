package tv.own.owntv.player

import android.content.Context

/**
 * Which libVLC output paints the picture. Direct (android_display) hands the decoder's frames to the
 * screen as they are, as VLC for Android does: no green picture on Amlogic boxes. Some boxes cannot keep up
 * with it and drop most frames; OpenGL (gles2) is the way out there. Read once, when [SharedLibVlc] builds
 * its instance, so a change takes effect on the next start.
 */
object VlcVideoOutput {
    fun openGl(context: Context): Boolean = prefs(context).getBoolean(KEY, false)

    /** Saved at once (commit), because the app restarts right after. */
    fun setOpenGl(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY, on).commit()
    }

    internal fun module(context: Context): String = if (openGl(context)) "gles2" else "android_display"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val PREFS = "vlc_output"
    private const val KEY = "opengl"
}
