@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.player.AudioOnlyBadge
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.MpvVideoSurface
import tv.own.owntv.player.SubtitleOverlay
import tv.own.owntv.ui.components.OwnTVSpinner

private const val SMALL_SUBTITLES = 0.6f

/** The picture itself, at whatever size it is given. The same call in every layout, so moving it never restarts the stream. */
@Composable
internal fun PlayerPicture(playback: MobilePlayback, compact: Boolean, large: Boolean, modifier: Modifier = Modifier) {
    val onExo by playback.models.live.liveOnExo.collectAsStateWithLifecycle()
    val engine = playback.engine()
    val soundOnly by engine.audioOnlyMedia.collectAsStateWithLifecycle()
    val buffering by engine.buffering.collectAsStateWithLifecycle()
    val error by engine.error.collectAsStateWithLifecycle()
    Box(modifier.background(Color.Black)) {
        if (onExo) {
            ExoPreviewSurface(playback.models.live.previewEngine, Modifier.fillMaxSize(), keepAwake = true)
        } else {
            MpvVideoSurface(playback.player, Modifier.fillMaxSize(), autoFrameRate = false)
            SubtitleOverlay(playback.player, Modifier.fillMaxSize(), sizeScale = if (large) 1f else SMALL_SUBTITLES)
        }
        if (soundOnly) AudioOnlyBadge(Modifier.fillMaxSize(), compact = true)
        if (buffering && error == null) {
            OwnTVSpinner(Modifier.align(Alignment.Center).padding(4.dp), sizeDp = if (compact) 20 else 44, color = Color.White)
        }
    }
}
