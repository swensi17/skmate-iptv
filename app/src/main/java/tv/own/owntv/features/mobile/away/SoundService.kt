@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.away

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import tv.own.owntv.player.PlaybackSession

/**
 * Keeps the app alive while its sound goes on off screen, with the notification that steers it. It starts only as
 * the app leaves the screen ([AwaySound.leave]) and ends with [AwaySound.on].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SoundService : Service() {
    private val away: AwaySound by inject()
    private val session: PlaybackSession by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notice by lazy { SoundNotice(this, session) }
    private val awake by lazy { SoundLocks(this) }
    private var work: Job? = null
    private var ended = false

    private class Shown(val card: AwayCard, val art: Bitmap?)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ended = false
        // Always first: a service started this way must show itself, even when there is nothing left to play.
        if (!show()) away.letGo()
        work?.cancel()
        work = scope.launch {
            val player = away.player
            if (player != null && away.on.value) launch { follow(player) }
            away.on.first { !it }
            // A newer start, the app left again meanwhile, keeps the service.
            ended = stopSelfResult(startId)
            if (ended) ServiceCompat.stopForeground(this@SoundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            work?.cancel()
        }
        return START_NOT_STICKY
    }

    private fun show(): Boolean = runCatching {
        ServiceCompat.startForeground(
            this, NOTICE, notice.build(AwayCard.hidden(steps = true), null, playing = true),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
    }.onFailure { Log.w(TAG, "no foreground for the sound", it) }.isSuccess

    private suspend fun follow(player: AwayPlayer) = coroutineScope {
        session.closeAsked = away::close
        session.steps = player::step
        try {
            launch { player.engine.collect { if (it == null) away.close() else session.attach(it) } }
            launch { player.heard().collectLatest { on -> if (on) awake.hold() else waitForPlay() } }
            combine(player.shown(), player.heard()) { shown, on -> shown to on }.collect { (shown, on) ->
                notice.describe(shown.card, shown.art)
                getSystemService(NotificationManager::class.java)?.notify(NOTICE, notice.build(shown.card, shown.art, on))
            }
        } finally {
            session.closeAsked = null
            session.steps = null
            session.describe(null)
        }
    }

    /** The name at once, its cover when it has come. */
    private fun AwayPlayer.shown(): Flow<Shown> = cards.transformLatest { card ->
        emit(Shown(card, null))
        notice.art(card.logo)?.let { emit(Shown(card, it)) }
    }

    /** The button shows a pause while a channel loads: that is what a press on it would do. */
    private fun AwayPlayer.heard(): Flow<Boolean> = engine.filterNotNull()
        .flatMapLatest { combine(it.isPlaying, it.buffering, it.error) { on, waits, error -> sounds(on, waits, error != null, false) } }
        .distinctUntilChanged()

    /** A paused channel still holds the provider's connection: after a while it is let go, but never during a call. */
    private suspend fun waitForPlay() {
        do delay(PAUSE_MS) while (session.interrupted)
        away.letGo()
    }

    /** Swiped out of the recent apps: the viewer is done with it. */
    override fun onTaskRemoved(rootIntent: Intent?) = away.close()

    override fun onDestroy() {
        scope.cancel()
        // Taken down by the system: without the service the sound may not go on. After an end of its own there may be a newer one.
        if (!ended) away.letGo()
        super.onDestroy()
    }

    private companion object {
        const val NOTICE = 4_325
        const val PAUSE_MS = 10 * 60_000L
        const val TAG = "SoundService"
    }
}
