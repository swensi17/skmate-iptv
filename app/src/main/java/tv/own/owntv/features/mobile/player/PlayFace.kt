@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import tv.own.owntv.R
import tv.own.owntv.features.mobile.MobilePlayback
import tv.own.owntv.features.mobile.engine
import tv.own.owntv.features.mobile.kit.MobileIconButton
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner

/** What the play button shows: it plays, it stands paused, or it is on its way. */
internal enum class PlayFace { PAUSE, PLAY, WAIT }

/** What an engine says now; [held] when the viewer paused it here, [failed] when it gave up. */
internal data class PlaySigns(val playing: Boolean, val buffering: Boolean, val held: Boolean = false, val failed: Boolean = false)

/**
 * Turns an engine's signs into the button's face for one channel or film. Between channels an engine still says
 * "plays" about the last one, and says "stands" a moment before it says "loads": neither may flash on the button.
 */
internal class PlayFaceRules {
    private var started = false

    /** The engine was seen not playing, so what plays next is the new one. */
    private var stopped = false

    /** The face for [signs], and how long they must last before it is shown. */
    @Suppress("CyclomaticComplexMethod")
    fun next(signs: PlaySigns, now: PlayFace): Pair<PlayFace, Long> {
        val flows = signs.playing && !signs.buffering
        if (!flows) stopped = true
        val face = when {
            signs.failed || (signs.held && !signs.playing) -> PlayFace.PLAY
            flows -> PlayFace.PAUSE
            signs.buffering || !started -> PlayFace.WAIT
            else -> PlayFace.PLAY
        }
        val wait = when {
            face == now || signs.held || signs.failed -> 0L
            face == PlayFace.PAUSE -> if (started || stopped) 0L else LEFTOVER_MS
            started -> BLINK_MS
            else -> 0L
        }
        return face to wait
    }

    fun shown(face: PlayFace) {
        if (face == PlayFace.PAUSE) started = true
    }

    private companion object {
        const val LEFTOVER_MS = 1_200L
        const val BLINK_MS = 350L
    }
}

/** Keeps [MobilePlayback.face] true to what plays, for the player and the strip alike. */
@Composable
internal fun PlayFaceEffect(playback: MobilePlayback) {
    val engine = playback.engine()
    val channel by playback.models.live.previewChannel.collectAsStateWithLifecycle()
    val meta by engine.currentMeta.collectAsStateWithLifecycle()
    val item: Any? = if (playback.live) channel?.id else meta.contentKey ?: meta.title
    LaunchedEffect(engine, item) {
        val rules = PlayFaceRules()
        var played = engine.isPlaying.value
        playback.held = false
        playback.face = PlayFace.WAIT
        combine(engine.isPlaying, engine.buffering, snapshotFlow { playback.held }, engine.error) { playing, buffering, held, error ->
            PlaySigns(playing, buffering, held, failed = error != null)
        }.collectLatest { signs ->
            // It goes on, from here or from the headphones: the pause is over.
            if (signs.playing && !played) playback.held = false
            played = signs.playing
            val (face, wait) = rules.next(signs, playback.face)
            delay(wait)
            rules.shown(face)
            playback.face = face
        }
    }
}

/** Pause, play, or a circle in the very same place while it loads. */
@Composable
internal fun PlayButton(playback: MobilePlayback, tint: Color, onTouch: () -> Unit = {}) {
    val engine = playback.engine()
    if (playback.face == PlayFace.WAIT) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { OwnTVSpinner(sizeDp = 24, color = tint) }
        return
    }
    val plays = playback.face == PlayFace.PAUSE
    MobileIconButton(
        if (plays) OwnTVIcon.PAUSE else OwnTVIcon.PLAY, stringResource(if (plays) R.string.home_trending_pause else R.string.content_play),
        { onTouch(); playback.togglePause(engine) }, tint = tint, filled = true,
    )
}
