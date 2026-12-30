package tv.own.owntv.di

import kotlinx.coroutines.flow.combine
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import tv.own.owntv.player.HeroPreviewEngine
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlaybackSession.FocusPolicy
import tv.own.owntv.player.SiteOnScreen
import tv.own.owntv.player.livePreviewEngine
import tv.own.owntv.player.ownTVPlayer

/** App-wide libmpv player. */
val playerModule = module {
    // Tails own-process logcat for MediaCodec/AudioTrack errors the engines can't expose.
    single { tv.own.owntv.player.PlayerDiagnostics() }
    // Both engines are built by core's shared builders (named arguments, one copy for both apps).
    single { ownTVPlayer() }
    // ExoPlayer engine for the fast Live preview pane (mpv stays the full/fullscreen player).
    single { livePreviewEngine() }
    // Multiview's engines. The `single` above stays exactly what it was — the one long-lived engine
    // behind the Live preview pane and promoted fullscreen playback. The pool builds its own, one per
    // tile, and is the only thing that owns more than one at a time.
    single { tv.own.owntv.player.LiveEnginePool { livePreviewEngine() } }
    // Muted ExoPlayer engine for the Home hero preview. The last argument lets it ask whether mpv is
    // already streaming, so a one-session provider isn't locked out by the hero preview.
    // Resolved lazily inside the lambda to keep this free of a construction-order dependency.
    single { HeroPreviewEngine(androidContext(), get(), get(), streamInUse = { get<OwnTVPlayer>().hasActiveStream }) }
    // Every engine above, so Home / the screensaver / memory pressure reach all of them in one call —
    // the Multiview pool included, which the hand-kept list in MainActivity used to miss.
    single {
        tv.own.owntv.player.PlaybackEngines(
            player = get(),
            livePreview = get(),
            pool = get(),
            heroPreview = get(),
        )
    }
    // Audio focus (duck-don't-pause) + the system MediaSession, driven by whichever engine is playing.
    // On a phone a call pauses the picture instead of quietening it, and so does pulling the headphones out.
    single {
        tv.own.owntv.device.Device.init(androidContext())
        val mobile = tv.own.owntv.device.Device.mobile
        val focus = if (mobile) FocusPolicy.PAUSE else FocusPolicy.DUCK
        tv.own.owntv.player.PlaybackSession(androidContext(), focus, pauseWhenOutputDisconnects = mobile)
    }
    // A phone plays on with the sound alone once the app is left (Settings › Playback).
    single { tv.own.owntv.features.mobile.away.AwaySound(androidContext(), get(), get()) }
    // Ends itself when the session detaches; what "stop" means is assigned by the shell.
    single { tv.own.owntv.player.ScreenOff(androidContext()) }
    single {
        // A site's clip plays past the session, and the timer is not idle over it.
        val active = combine(
            get<tv.own.owntv.player.PlaybackSession>().active, SiteOnScreen.now,
        ) { own, site -> own || site }
        tv.own.owntv.player.SleepTimer(active, screenOff = get(), itemEnd = get<OwnTVPlayer>())
    }
    // Bridges the playing item to the OpenSubtitles search. Bound here rather than with the rest of
    // the subtitle stack because it takes the player; it follows the engine to :player-core.
    single { tv.own.owntv.core.subtitles.SubtitleController(get(), get(), get(), get()) }
}
