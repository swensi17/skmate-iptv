package tv.own.owntv.features.mobile.away

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.koin.core.context.GlobalContext
import tv.own.owntv.R
import tv.own.owntv.player.PlaybackSession

/** The buttons outside of the app: in the notification and in the small window. */
internal enum class AwayButton(@DrawableRes val icon: Int, @StringRes val label: Int) {
    PREVIOUS(R.drawable.away_previous, R.string.settings_remote_button_previous),
    PLAY(R.drawable.away_play, R.string.content_action_play),
    PAUSE(R.drawable.away_pause, R.string.settings_live_key_action_pause),
    NEXT(R.drawable.away_next, R.string.settings_remote_button_next),
    CLOSE(R.drawable.away_close, R.string.content_close),
    ;

    fun picture(context: Context): Icon = Icon.createWithResource(context, icon)

    fun press(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, ordinal, Intent(context, AwayButtons::class.java).setAction(name),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class AwayButtons : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val koin = GlobalContext.getOrNull() ?: return
        val away = koin.get<AwaySound>()
        when (AwayButton.entries.firstOrNull { it.name == intent.action }) {
            AwayButton.PREVIOUS -> away.player?.step(-1)
            AwayButton.NEXT -> away.player?.step(1)
            AwayButton.PLAY, AwayButton.PAUSE -> koin.get<PlaybackSession>().playPause()
            AwayButton.CLOSE -> away.close()
            null -> Unit
        }
    }
}
