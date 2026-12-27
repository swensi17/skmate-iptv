@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.away

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.session.PlaybackState
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import tv.own.owntv.R
import tv.own.owntv.core.brand.AppIconSwitcher
import tv.own.owntv.core.i18n.AppLocale
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.player.PlaybackSession

/**
 * The media notification of the sound that goes on outside of the app. The system draws it on the lock screen and,
 * where the maker has one, in the island by the camera: for both it wants the session's token, a cover and a name.
 */
internal class SoundNotice(private val context: Context, private val session: PlaybackSession) {
    private val words = AppLocale.wrap(context, LocaleStore.from(context).readBlocking())
    private val app = context.getString(R.string.app_name)
    private val own: Bitmap? by lazy { cover(ContextCompat.getDrawable(context, R.drawable.skmate_sk_mark)?.toBitmap()) }

    private val opens: PendingIntent by lazy {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(AppIconSwitcher.launchComponent(context))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun describe(card: AwayCard, art: Bitmap?) {
        val close = PlaybackState.CustomAction.Builder(AwayButton.CLOSE.name, words.getString(AwayButton.CLOSE.label), AwayButton.CLOSE.icon).build()
        session.describe(PlaybackSession.Card(card.title ?: app, card.line, art ?: own, card.steps, opens, close))
    }

    fun build(card: AwayCard, art: Bitmap?, playing: Boolean): Notification {
        val buttons = listOfNotNull(
            AwayButton.PREVIOUS.takeIf { card.steps }, if (playing) AwayButton.PAUSE else AwayButton.PLAY,
            AwayButton.NEXT.takeIf { card.steps }, AwayButton.CLOSE,
        )
        val style = Notification.MediaStyle()
        if (card.steps) style.setShowActionsInCompactView(0, 1, 2) else style.setShowActionsInCompactView(0, 1)
        session.token?.let(style::setMediaSession)
        val notice = builder()
            .setSmallIcon(R.drawable.owntv_notification)
            .setContentTitle(card.title ?: app)
            .setContentText(card.line)
            .setLargeIcon(art ?: own)
            .setStyle(style)
            .setContentIntent(opens)
            .setDeleteIntent(AwayButton.CLOSE.press(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        buttons.forEach { notice.addAction(Notification.Action.Builder(it.picture(context), words.getString(it.label), it.press(context)).build()) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            notice.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return notice.build()
    }

    /** Channels exist from Android 8; before it a notification has a priority of its own. */
    private fun builder(): Notification.Builder {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            return Notification.Builder(context).setPriority(Notification.PRIORITY_LOW)
        }
        val channel = NotificationChannel(CHANNEL, words.getString(R.string.settings_background_playback), NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        return Notification.Builder(context, CHANNEL)
    }

    /** The channel's logo as a cover, or null when there is none to be had. */
    suspend fun art(logo: String?): Bitmap? {
        if (logo.isNullOrBlank()) return null
        val request = ImageRequest.Builder(context).data(logo).size(COVER).allowHardware(false).build()
        return runCatching { cover(SingletonImageLoader.get(context).execute(request).image?.toBitmap()) }.getOrNull()
    }

    /** Logos are wide, small and see-through: whole on a dark square they read on any wallpaper. */
    private fun cover(logo: Bitmap?): Bitmap? {
        if (logo == null || logo.width <= 0 || logo.height <= 0) return null
        val scale = minOf(COVER * LOGO_SHARE / logo.width, COVER * LOGO_SHARE / logo.height)
        val width = (logo.width * scale).toInt().coerceAtLeast(1)
        val height = (logo.height * scale).toInt().coerceAtLeast(1)
        val left = (COVER - width) / 2
        val top = (COVER - height) / 2
        return createBitmap(COVER, COVER).also {
            val canvas = Canvas(it)
            canvas.drawColor(GROUND)
            canvas.drawBitmap(logo, null, Rect(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }

    private companion object {
        const val CHANNEL = "skmate_sound"
        const val COVER = 512
        const val LOGO_SHARE = 0.72f
        const val GROUND = 0xFF1C1E24.toInt()
    }
}
