package tv.own.owntv.player

import android.content.Context
import tv.own.owntv.R
import tv.own.owntv.core.settings.LiveKeyAction
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.ui.components.RemoteShortcutEnvironment
import tv.own.owntv.ui.components.TvNotices

/** What the player can do right now for a key the viewer gave a job; null: not on this channel or film. */
internal data class HudAbilities(
    val context: Context,
    val engine: PlaybackEngine,
    val remote: RemoteShortcutEnvironment,
    val info: () -> Unit,
    val hide: () -> Unit,
    val dialog: (HudDialog) -> Unit,
    val streamInfo: () -> Unit,
    val list: (() -> Unit)?,
    val history: (() -> Unit)?,
    val guide: (() -> Unit)?,
    val zap: ((Int) -> Unit)?,
    val scrub: ((Int) -> Unit)?,
    val favorite: (() -> Unit)?,
    val favoriteOn: Boolean,
    val record: (() -> Unit)?,
    val multiview: (() -> Unit)?,
)

/** The jobs of OK and the arrows that can be done now. A job not here leaves the key its usual one. */
internal fun hudJobs(a: HudAbilities): Map<LiveKeyAction, () -> Unit> = buildMap {
    putPictureJobs(a)
    putPlayerJobs(a)
    SHELL_JOBS.forEach { (job, action) -> put(job) { a.remote.dispatch(action) } }
    put(LiveKeyAction.NOTHING) {}
}

/** The lists, the channels and the archive. */
private fun MutableMap<LiveKeyAction, () -> Unit>.putPictureJobs(a: HudAbilities) {
    put(LiveKeyAction.INFO, a.info)
    // The description is the info line, opened with the whole text.
    put(LiveKeyAction.DESCRIPTION) { TvBoxAbout.open = !TvBoxAbout.open; a.info() }
    a.list?.let { open -> put(LiveKeyAction.CHANNEL_LIST) { a.hide(); open() } }
    a.history?.let { open -> put(LiveKeyAction.HISTORY) { a.hide(); open() } }
    a.guide?.let { open -> put(LiveKeyAction.GUIDE) { a.hide(); open() } }
    a.multiview?.let { open -> put(LiveKeyAction.MULTIVIEW) { a.hide(); open() } }
    a.zap?.let { zap ->
        put(LiveKeyAction.NEXT_CHANNEL) { zap(1) }
        put(LiveKeyAction.PREVIOUS_CHANNEL) { zap(-1) }
    }
    a.scrub?.let { scrub ->
        put(LiveKeyAction.REWIND) { scrub(LIVE_SCRUB_STEP_SEC) }
        put(LiveKeyAction.FORWARD) { scrub(-LIVE_SCRUB_STEP_SEC) }
    }
    a.favorite?.let { toggle ->
        put(LiveKeyAction.FAVORITE) {
            toggle()
            val name = a.context.getString(R.string.player_tool_favorite)
            val state = a.context.getString(if (a.favoriteOn) R.string.common_off else R.string.common_on)
            TvNotices.show(name, state, kind = LiveKeyAction.FAVORITE.name)
        }
    }
    a.record?.let { put(LiveKeyAction.RECORD, it) }
}

/** Sound, picture and the player's own windows. */
private fun MutableMap<LiveKeyAction, () -> Unit>.putPlayerJobs(a: HudAbilities) {
    put(LiveKeyAction.PLAY_PAUSE) { a.engine.togglePlayPause() }
    put(LiveKeyAction.RESTART) { a.engine.retry() }
    put(LiveKeyAction.VOLUME_UP) { stepVolume(a.context, a.engine, up = true) }
    put(LiveKeyAction.VOLUME_DOWN) { stepVolume(a.context, a.engine, up = false) }
    put(LiveKeyAction.MUTE) {
        val silent = a.engine.volume.value > 0
        a.engine.toggleMute()
        val said = a.context.getString(if (silent) R.string.player_mute else R.string.player_unmute)
        TvNotices.show(said, kind = LiveKeyAction.MUTE.name)
    }
    put(LiveKeyAction.AUDIO) { a.dialog(HudDialog.AUDIO) }
    put(LiveKeyAction.SUBTITLES) { a.dialog(HudDialog.SUBS) }
    put(LiveKeyAction.ASPECT) { a.dialog(HudDialog.ZOOM) }
    put(LiveKeyAction.SLEEP_TIMER) { a.dialog(HudDialog.SLEEP_TIMER) }
    if (a.engine.videoQualities.value.size > 1) put(LiveKeyAction.QUALITY) { a.dialog(HudDialog.QUALITY) }
    put(LiveKeyAction.STREAM_INFO, a.streamInfo)
}

/** A remote's button in full screen: the player's own job, else the app's. */
internal fun runHudShortcut(action: RemoteShortcutAction, a: HudAbilities) {
    val own = PLAYER_JOBS[action]
    if (own == null) a.remote.dispatch(action) else hudJobs(a)[own]?.invoke()
}

/**
 * Runs the job a viewer gave one of the remote's keys on a channel, from [jobs]: what the player can
 * do here. Returns false when the job is not among them (no archive to rewind, no list to open), so
 * the key keeps its usual job. No [action]: the key waits, and nobody else takes it.
 */
internal fun runLiveKey(action: LiveKeyAction?, jobs: Map<LiveKeyAction, () -> Unit>): Boolean {
    val job = action?.let(jobs::get)
    job?.invoke()
    return action == null || job != null
}

/**
 * The viewer gave the 0 a job of its own. It then keeps it in full screen too while no number is being typed:
 * no channel number starts with a zero.
 */
internal fun zeroIsAssigned(digit: Char?, typed: String, keyCode: Int, remote: RemoteShortcutEnvironment): Boolean =
    digit == '0' && typed.isEmpty() && remote.enabled &&
        RemoteShortcutBindings.outsideList(remote.bindings, keyCode).isNotEmpty()

internal val PLAYER_JOBS: Map<RemoteShortcutAction, LiveKeyAction> = mapOf(
    RemoteShortcutAction.OPEN_SUBTITLE_CONTROLS to LiveKeyAction.SUBTITLES,
    RemoteShortcutAction.OPEN_AUDIO_CONTROLS to LiveKeyAction.AUDIO,
    RemoteShortcutAction.OPEN_ASPECT_CONTROLS to LiveKeyAction.ASPECT,
    RemoteShortcutAction.TOGGLE_PLAYBACK_INFO to LiveKeyAction.STREAM_INFO,
    RemoteShortcutAction.OPEN_CHANNEL_LIST to LiveKeyAction.CHANNEL_LIST,
    RemoteShortcutAction.OPEN_HISTORY to LiveKeyAction.HISTORY,
    RemoteShortcutAction.OPEN_CHANNEL_GUIDE to LiveKeyAction.GUIDE,
    RemoteShortcutAction.SHOW_CHANNEL_INFO to LiveKeyAction.INFO,
    RemoteShortcutAction.SHOW_DESCRIPTION to LiveKeyAction.DESCRIPTION,
    RemoteShortcutAction.NEXT_CHANNEL to LiveKeyAction.NEXT_CHANNEL,
    RemoteShortcutAction.PREVIOUS_IN_LIST to LiveKeyAction.PREVIOUS_CHANNEL,
    RemoteShortcutAction.REWIND to LiveKeyAction.REWIND,
    RemoteShortcutAction.FAST_FORWARD to LiveKeyAction.FORWARD,
    RemoteShortcutAction.RESTART_CHANNEL to LiveKeyAction.RESTART,
    RemoteShortcutAction.TOGGLE_FAVORITE to LiveKeyAction.FAVORITE,
    RemoteShortcutAction.TOGGLE_RECORDING to LiveKeyAction.RECORD,
    RemoteShortcutAction.OPEN_QUALITY_CONTROLS to LiveKeyAction.QUALITY,
    RemoteShortcutAction.OPEN_SLEEP_TIMER to LiveKeyAction.SLEEP_TIMER,
    RemoteShortcutAction.OPEN_MULTIVIEW to LiveKeyAction.MULTIVIEW,
    RemoteShortcutAction.TOGGLE_MUTE to LiveKeyAction.MUTE,
    RemoteShortcutAction.VOLUME_UP to LiveKeyAction.VOLUME_UP,
    RemoteShortcutAction.VOLUME_DOWN to LiveKeyAction.VOLUME_DOWN,
)

/** Jobs of OK and the arrows that the app does, not the player. */
internal val SHELL_JOBS: Map<LiveKeyAction, RemoteShortcutAction> = mapOf(
    LiveKeyAction.LAST_CHANNEL to RemoteShortcutAction.PREVIOUS_CHANNEL,
    LiveKeyAction.GO_LIVE to RemoteShortcutAction.RETURN_TO_LIVE,
    LiveKeyAction.MINI_PLAYER to RemoteShortcutAction.ENTER_MINI_PLAYER,
    LiveKeyAction.AUDIO_ONLY to RemoteShortcutAction.ENTER_AUDIO_MODE,
    LiveKeyAction.SEARCH to RemoteShortcutAction.OPEN_SEARCH,
    LiveKeyAction.SETTINGS to RemoteShortcutAction.OPEN_SETTINGS,
    LiveKeyAction.PLAYLISTS to RemoteShortcutAction.OPEN_PLAYLIST_SWITCHER,
    LiveKeyAction.RECORDINGS to RemoteShortcutAction.OPEN_RECORDINGS,
    LiveKeyAction.LIBRARY to RemoteShortcutAction.OPEN_LIBRARY,
)
