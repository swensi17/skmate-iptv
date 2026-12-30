package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.settings.LiveKey
import tv.own.owntv.core.settings.LiveKeyAction
import tv.own.owntv.core.settings.LiveKeyMap
import tv.own.owntv.ui.components.OwnTVIcon

// Names and icons for "Buttons on a channel" in the remote buttons settings.

/**
 * The key's usual job first, then the rest; rewinding is on the side keys only, volume never takes OK. A held key can
 * also do nothing of its own: the same as pressed. Leaving the player is Back's own job, closing the app held Back's.
 */
internal fun liveKeyChoices(key: LiveKey): List<LiveKeyAction> {
    val usual = LiveKeyMap.defaultFor(key)
    val side = key.short == LiveKey.LEFT || key.short == LiveKey.RIGHT
    val all = LiveKeyAction.entries.filter {
        when (it) {
            LiveKeyAction.REWIND, LiveKeyAction.FORWARD -> side
            LiveKeyAction.VOLUME_UP, LiveKeyAction.VOLUME_DOWN -> key.short != LiveKey.OK && key.short != LiveKey.BACK
            LiveKeyAction.NOTHING -> key != LiveKey.BACK
            LiveKeyAction.LEAVE -> key == LiveKey.BACK
            LiveKeyAction.CLOSE_APP -> key == LiveKey.BACK_LONG
            LiveKeyAction.AS_PRESS -> key.isLong && key != LiveKey.BACK_LONG
            else -> true
        }
    }
    return listOf(usual) + (all - usual)
}

/** Each key's name and mark. */
private val KEY_LOOK: Map<LiveKey, Pair<Int, OwnTVIcon>> = mapOf(
    LiveKey.OK to (R.string.settings_live_key_ok to OwnTVIcon.CHECK),
    LiveKey.UP to (R.string.settings_live_key_up to OwnTVIcon.CHEVRON_UP),
    LiveKey.DOWN to (R.string.settings_live_key_down to OwnTVIcon.CHEVRON_DOWN),
    LiveKey.LEFT to (R.string.settings_live_key_left to OwnTVIcon.CHEVRON_LEFT),
    LiveKey.RIGHT to (R.string.settings_live_key_right to OwnTVIcon.CHEVRON),
    LiveKey.BACK to (R.string.common_back to OwnTVIcon.BACK),
)

@Composable
internal fun liveKeyLabel(key: LiveKey): String {
    val name = stringResource(KEY_LOOK.getValue(key.short).first)
    if (!key.isLong) return name
    return name + dotSeparator() + stringResource(R.string.settings_remote_shortcuts_long_press)
}

internal fun liveKeyIcon(key: LiveKey): OwnTVIcon = KEY_LOOK.getValue(key.short).second

/** Each action's name and mark. */
private val ACTION_LOOK: Map<LiveKeyAction, Pair<Int, OwnTVIcon>> = mapOf(
    LiveKeyAction.INFO to (R.string.settings_live_key_action_info to OwnTVIcon.INFO),
    LiveKeyAction.CHANNEL_LIST to (R.string.settings_live_key_action_list to OwnTVIcon.LIST),
    LiveKeyAction.HISTORY to (R.string.settings_live_key_action_history to OwnTVIcon.HISTORY),
    LiveKeyAction.GUIDE to (R.string.settings_seg_guide to OwnTVIcon.EPG),
    LiveKeyAction.NEXT_CHANNEL to (R.string.settings_live_key_action_next to OwnTVIcon.REMOTE_CHANNEL_UP),
    LiveKeyAction.PREVIOUS_CHANNEL to (R.string.settings_live_key_action_previous to OwnTVIcon.REMOTE_CHANNEL_DOWN),
    LiveKeyAction.LAST_CHANNEL to (R.string.settings_live_key_action_last to OwnTVIcon.SWAP),
    LiveKeyAction.REWIND to (R.string.settings_live_key_action_rewind to OwnTVIcon.SEEK_BACK),
    LiveKeyAction.FORWARD to (R.string.settings_live_key_action_forward to OwnTVIcon.SEEK_FORWARD),
    LiveKeyAction.PLAY_PAUSE to (R.string.settings_live_key_action_pause to OwnTVIcon.PAUSE),
    LiveKeyAction.DESCRIPTION to (R.string.settings_live_key_action_description to OwnTVIcon.INFO),
    LiveKeyAction.RESTART to (R.string.settings_live_key_action_restart to OwnTVIcon.REFRESH),
    LiveKeyAction.VOLUME_UP to (R.string.settings_live_key_action_volume_up to OwnTVIcon.VOLUME_HIGH),
    LiveKeyAction.VOLUME_DOWN to (R.string.settings_live_key_action_volume_down to OwnTVIcon.VOLUME_LOW),
    LiveKeyAction.MUTE to (R.string.player_mute to OwnTVIcon.VOLUME_LOW),
    LiveKeyAction.FAVORITE to (R.string.player_tool_favorite to OwnTVIcon.FAVORITE),
    LiveKeyAction.RECORD to (R.string.recording_record to OwnTVIcon.REC),
    LiveKeyAction.AUDIO to (R.string.player_tool_audio to OwnTVIcon.AUDIO),
    LiveKeyAction.SUBTITLES to (R.string.player_tool_subtitles to OwnTVIcon.SUBTITLE),
    LiveKeyAction.QUALITY to (R.string.player_tool_quality to OwnTVIcon.VIDEO),
    LiveKeyAction.ASPECT to (R.string.player_tool_aspect to OwnTVIcon.ASPECT),
    LiveKeyAction.STREAM_INFO to (R.string.player_tool_info to OwnTVIcon.INFO),
    LiveKeyAction.SLEEP_TIMER to (R.string.player_sleep_timer to OwnTVIcon.BEDTIME),
    LiveKeyAction.MULTIVIEW to (R.string.multiview_button to OwnTVIcon.LIST_GRID),
    LiveKeyAction.GO_LIVE to (R.string.player_go_live to OwnTVIcon.LIVE_TV),
    LiveKeyAction.MINI_PLAYER to (R.string.settings_remote_action_mini_player to OwnTVIcon.PIP),
    LiveKeyAction.AUDIO_ONLY to (R.string.player_tool_audio_only to OwnTVIcon.HEADPHONES),
    LiveKeyAction.SEARCH to (R.string.common_nav_search to OwnTVIcon.SEARCH),
    LiveKeyAction.SETTINGS to (R.string.common_nav_settings to OwnTVIcon.SETTINGS),
    LiveKeyAction.PLAYLISTS to (R.string.settings_playlists to OwnTVIcon.PLAYLIST),
    LiveKeyAction.RECORDINGS to (R.string.recording_title to OwnTVIcon.REC),
    LiveKeyAction.LIBRARY to (R.string.kino_title to OwnTVIcon.KINO),
    LiveKeyAction.AS_PRESS to (R.string.settings_live_key_action_as_press to OwnTVIcon.CHECK),
    LiveKeyAction.NOTHING to (R.string.settings_live_key_action_nothing to OwnTVIcon.CLOSE),
    LiveKeyAction.LEAVE to (R.string.settings_live_key_action_leave to OwnTVIcon.BACK),
    LiveKeyAction.CLOSE_APP to (R.string.settings_live_key_action_close to OwnTVIcon.POWER),
)

@Composable
internal fun liveKeyActionLabel(action: LiveKeyAction): String = stringResource(ACTION_LOOK.getValue(action).first)

internal fun liveKeyActionIcon(action: LiveKeyAction): OwnTVIcon = ACTION_LOOK.getValue(action).second

private typealias Tile = tv.own.owntv.core.settings.PlayerTile

/** Each tile's name and mark, the ones the player itself draws it with. */
private val TILE_LOOK: Map<Tile, Pair<Int, OwnTVIcon>> = mapOf(
    Tile.GUIDE to (R.string.settings_seg_guide to OwnTVIcon.EPG),
    Tile.CHANNEL_LIST to (R.string.content_channel_overlay_title to OwnTVIcon.LIST),
    Tile.HISTORY to (R.string.content_category_history to OwnTVIcon.HISTORY),
    Tile.PREVIOUS_CHANNEL to (R.string.player_previous_channel to OwnTVIcon.SKIP_PREVIOUS),
    Tile.FAVORITE to (R.string.player_tool_favorite to OwnTVIcon.FAVORITE),
    Tile.RECORD to (R.string.recording_record to OwnTVIcon.REC),
    Tile.AUDIO to (R.string.player_tool_audio to OwnTVIcon.AUDIO),
    Tile.QUALITY to (R.string.player_tool_quality to OwnTVIcon.VIDEO),
    Tile.SUBTITLES to (R.string.player_tool_subtitles to OwnTVIcon.SUBTITLE),
    Tile.ASPECT to (R.string.player_tool_aspect to OwnTVIcon.ASPECT),
    Tile.SETTINGS to (R.string.settings_title to OwnTVIcon.GEAR),
    Tile.MINI_PLAYER to (R.string.player_tool_mini to OwnTVIcon.PIP),
    Tile.RECENTS to (R.string.content_category_recently_watched to OwnTVIcon.CLOCK),
    Tile.MULTIVIEW to (R.string.multiview_button to OwnTVIcon.LIST_GRID),
    Tile.AUDIO_ONLY to (R.string.player_tool_audio_only to OwnTVIcon.HEADPHONES),
    Tile.SLEEP_TIMER to (R.string.player_sleep_timer to OwnTVIcon.BEDTIME),
    Tile.SEARCH to (R.string.common_nav_search to OwnTVIcon.SEARCH),
    Tile.LIBRARY to (R.string.kino_title to OwnTVIcon.KINO),
    Tile.EXIT to (R.string.common_exit to OwnTVIcon.POWER),
)

@Composable
internal fun playerTileLabel(tile: Tile): String = stringResource(TILE_LOOK.getValue(tile).first)

internal fun playerTileIcon(tile: Tile): OwnTVIcon = TILE_LOOK.getValue(tile).second
