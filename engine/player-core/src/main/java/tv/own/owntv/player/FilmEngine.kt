package tv.own.owntv.player

import tv.own.owntv.core.player.EnginePreference

/** Which player a film starts on when its sound has a say in it. */
internal object FilmEngine {
    fun forSound(chosen: EnginePreference, s: PlaybackSettings?): EnginePreference =
        forSound(chosen, s != null && AudioDynamics.passthroughAllowed(s.audioDirect, s.nightMode, s.volumeLevelling))

    /** mpv always decodes, so undecoded sound needs the other one first; an "only mpv" of the viewer's stays. */
    fun forSound(chosen: EnginePreference, direct: Boolean): EnginePreference =
        if (direct && chosen == EnginePreference.MPV_FIRST) EnginePreference.EXO_FIRST else chosen
}
