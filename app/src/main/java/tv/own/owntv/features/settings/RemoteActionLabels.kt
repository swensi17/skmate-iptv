package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.ui.components.OwnTVIcon

private typealias Action = RemoteShortcutAction

/** Each action's name and mark in the remote buttons settings. */
internal val REMOTE_ACTION_LOOK: Map<RemoteShortcutAction, Pair<Int, OwnTVIcon>> = mapOf(
    Action.OPEN_HOME to (R.string.common_nav_home to OwnTVIcon.HOME),
    Action.OPEN_LIVE_TV to (R.string.common_nav_live_tv to OwnTVIcon.LIVE_TV),
    Action.OPEN_MOVIES to (R.string.common_nav_movies to OwnTVIcon.MOVIES),
    Action.OPEN_SERIES to (R.string.common_nav_series to OwnTVIcon.SERIES),
    Action.OPEN_LIBRARY to (R.string.kino_title to OwnTVIcon.KINO),
    Action.OPEN_RECORDINGS to (R.string.recording_title to OwnTVIcon.REC),
    Action.OPEN_GUIDE to (R.string.common_nav_guide to OwnTVIcon.EPG),
    Action.OPEN_SEARCH to (R.string.common_nav_search to OwnTVIcon.SEARCH),
    Action.OPEN_SETTINGS to (R.string.common_nav_settings to OwnTVIcon.SETTINGS),
    Action.OPEN_PROFILE_SWITCHER to (R.string.profiles_title to OwnTVIcon.PERSON),
    Action.OPEN_PLAYLIST_SWITCHER to (R.string.settings_playlists to OwnTVIcon.PLAYLIST),
    Action.CONTINUE_LAST_WATCHED to (R.string.settings_remote_action_continue to OwnTVIcon.PLAY),
    Action.FOCUS_NOW_PLAYING to (R.string.settings_remote_action_focus_now_playing to OwnTVIcon.FOCUS_HIGHLIGHT),
    Action.EXPAND_NOW_PLAYING to (R.string.settings_remote_action_expand_now_playing to OwnTVIcon.EXPAND),
    Action.ENTER_MINI_PLAYER to (R.string.settings_remote_action_mini_player to OwnTVIcon.PIP),
    Action.ENTER_AUDIO_MODE to (R.string.player_tool_audio_only to OwnTVIcon.AUDIO),
    Action.PLAY_PAUSE to (R.string.settings_remote_action_play_pause to OwnTVIcon.PLAY),
    Action.PAGE_TOWARD_FIRST to (R.string.settings_remote_action_page_first to OwnTVIcon.SKIP_PREVIOUS),
    Action.PAGE_TOWARD_LAST to (R.string.settings_remote_action_page_last to OwnTVIcon.SKIP_NEXT),
    Action.JUMP_TO_FIRST to (R.string.settings_remote_action_jump_first to OwnTVIcon.SKIP_PREVIOUS),
    Action.JUMP_TO_LAST to (R.string.settings_remote_action_jump_last to OwnTVIcon.SKIP_NEXT),
    Action.RETURN_TO_LIVE to (R.string.player_go_live to OwnTVIcon.LIVE_TV),
    Action.PREVIOUS_CHANNEL to (R.string.player_previous_channel to OwnTVIcon.HISTORY),
    Action.OPEN_SUBTITLE_CONTROLS to (R.string.player_tool_subtitles to OwnTVIcon.SUBTITLE),
    Action.OPEN_AUDIO_CONTROLS to (R.string.player_tool_audio to OwnTVIcon.AUDIO),
    Action.OPEN_ASPECT_CONTROLS to (R.string.player_tool_aspect to OwnTVIcon.ASPECT),
    Action.TOGGLE_PLAYBACK_INFO to (R.string.player_tool_info to OwnTVIcon.INFO),
    Action.OPEN_CHANNEL_LIST to (R.string.content_channel_overlay_title to OwnTVIcon.LIST),
    Action.OPEN_HISTORY to (R.string.content_category_recently_watched to OwnTVIcon.HISTORY),
    Action.OPEN_CHANNEL_GUIDE to (R.string.settings_remote_action_channel_guide to OwnTVIcon.EPG),
    Action.SHOW_CHANNEL_INFO to (R.string.settings_live_key_action_info to OwnTVIcon.INFO),
    Action.SHOW_DESCRIPTION to (R.string.settings_live_key_action_description to OwnTVIcon.INFO),
    Action.NEXT_CHANNEL to (R.string.player_next_channel_in_list to OwnTVIcon.REMOTE_CHANNEL_UP),
    Action.PREVIOUS_IN_LIST to (R.string.player_previous_channel_in_list to OwnTVIcon.REMOTE_CHANNEL_DOWN),
    Action.REWIND to (R.string.settings_remote_button_rewind to OwnTVIcon.SEEK_BACK),
    Action.FAST_FORWARD to (R.string.settings_remote_button_fast_forward to OwnTVIcon.SEEK_FORWARD),
    Action.RESTART_CHANNEL to (R.string.settings_live_key_action_restart to OwnTVIcon.REFRESH),
    Action.TOGGLE_FAVORITE to (R.string.player_tool_favorite to OwnTVIcon.FAVORITE),
    Action.TOGGLE_RECORDING to (R.string.recording_record to OwnTVIcon.REC),
    Action.OPEN_QUALITY_CONTROLS to (R.string.player_tool_quality to OwnTVIcon.VIDEO),
    Action.OPEN_SLEEP_TIMER to (R.string.player_sleep_timer to OwnTVIcon.BEDTIME),
    Action.OPEN_MULTIVIEW to (R.string.multiview_button to OwnTVIcon.LIST_GRID),
    Action.TOGGLE_MUTE to (R.string.player_mute to OwnTVIcon.VOLUME_LOW),
    Action.VOLUME_UP to (R.string.settings_live_key_action_volume_up to OwnTVIcon.VOLUME_HIGH),
    Action.VOLUME_DOWN to (R.string.settings_live_key_action_volume_down to OwnTVIcon.VOLUME_LOW),
)

@Composable
internal fun remoteActionLabel(action: RemoteShortcutAction): String =
    stringResource(REMOTE_ACTION_LOOK.getValue(action).first)

internal fun remoteActionIcon(action: RemoteShortcutAction): OwnTVIcon = REMOTE_ACTION_LOOK.getValue(action).second
