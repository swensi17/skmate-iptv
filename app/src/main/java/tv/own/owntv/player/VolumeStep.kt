package tv.own.owntv.player

import android.content.Context
import android.media.AudioManager

private const val PLAYER_VOLUME_STEP = 5

/** One step of the TV's own volume, with the system's bar; where that is fixed, the player's own level. */
internal fun stepVolume(context: Context, player: PlaybackEngine, up: Boolean) {
    val audio = context.getSystemService(AudioManager::class.java)
    if (audio == null || audio.isVolumeFixed) {
        player.adjustVolumeByUser(if (up) PLAYER_VOLUME_STEP else -PLAYER_VOLUME_STEP)
        return
    }
    val direction = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
}
