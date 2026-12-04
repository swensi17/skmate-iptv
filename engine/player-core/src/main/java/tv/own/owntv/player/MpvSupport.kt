package tv.own.owntv.player

import android.os.Build

/**
 * Whether this device can run mpv at all.
 *
 * libmpv is built for Android 8 (API 26). The app itself runs from Android 7, so on an older box the
 * library is never loaded: movies, series and catch-up play on ExoPlayer, live on libVLC, and every
 * route that would hand over to mpv stays closed.
 */
object MpvSupport {
    val available: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
}
