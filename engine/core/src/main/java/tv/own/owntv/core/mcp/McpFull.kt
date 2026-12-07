package tv.own.owntv.core.mcp

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import org.json.JSONObject
import org.koin.core.Koin
import tv.own.owntv.core.settings.SettingsRepository

/**
 * The tools behind "Full access": settings, playlists, guide sources, channels, profiles and the background picture.
 * Everything is built on first use, so an app whose MCP link is off pays nothing for them.
 */
class McpFull(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val koin: Koin,
    private val applier: ThemeApplier,
) {
    private val settingsTools by lazy { McpSettingsTools(settings, context) }
    private val library by lazy {
        McpLibraryTools(
            context, scope, settings, koin.get(), koin.get(), koin.get(), koin.get(), koin.get(), koin.get(), koin.get(),
            koin.get(), applier,
        )
    }
    private val ui by lazy { McpUiTools(koin.get(), settings, scope) }
    private val channels by lazy {
        McpChannelTools(context, settings, koin.get(), koin.get(), koin.get(), koin.get(), koin.get())
    }

    private val control by lazy { McpControlTools(settings, koin.get(), koin.get(), koin.get(), koin.get()) }

    suspend fun status(): JSONObject = library.status()

    /** Ends a running layout preview (the link closed): the layout is put back. */
    fun stop() = ui.stop()

    @Suppress("CyclomaticComplexMethod")
    suspend fun call(tool: String, args: JSONObject): JSONObject {
        val result = when (tool) {
            "list_settings" -> settingsTools.list(args)
            "get_setting" -> settingsTools.get(args)
            "set_setting" -> settingsTools.set(args)
            "reset_setting" -> settingsTools.reset(args)
            "revert_settings" -> settingsTools.revert(args)
            "list_playlists" -> library.listPlaylists()
            "add_playlist" -> library.addPlaylist(args)
            "edit_playlist" -> library.editPlaylist(args)
            "refresh_playlist" -> library.refreshPlaylist(args)
            "delete_playlist" -> library.deletePlaylist(args)
            "restore_playlist" -> library.restorePlaylist(args)
            "list_epg_sources" -> library.listEpgSources()
            "add_epg_source" -> library.addEpgSource(args)
            "edit_epg_source" -> library.editEpgSource(args)
            "refresh_epg_source" -> library.refreshEpgSource(args)
            "remove_epg_source" -> library.removeEpgSource(args)
            "list_categories" -> channels.listCategories(args)
            "update_categories" -> channels.updateCategories(args)
            "set_category_order" -> channels.setCategoryOrder(args)
            "search_channels" -> channels.searchChannels(args)
            "update_channels" -> channels.updateChannels(args)
            "revert_channels" -> channels.revertChannels()
            "list_profiles" -> library.listProfiles()
            "switch_profile" -> library.switchProfile(args)
            "create_profile" -> library.createProfile(args)
            "set_profile_picture" -> library.setProfilePicture(args)
            "navigate" -> control.navigate(args)
            "play" -> control.play(args)
            "find_titles" -> control.findTitles(args)
            "list_episodes" -> control.listEpisodes(args)
            "player_control" -> control.playerControl(args)
            "press_key" -> control.pressKey(args)
            "search_live" -> control.search(args)
            "get_screen_state" -> control.screenState()
            "get_screenshot" -> control.screenshot()
            "get_ui_schema" -> ui.schema()
            "get_ui_spec" -> ui.get()
            "preview_ui_spec" -> ui.preview(args)
            "apply_ui_spec" -> ui.apply(args)
            "revert_ui_spec" -> ui.revert()
            "reset_ui_spec" -> ui.reset()
            "save_ui_version" -> ui.saveVersion(args)
            "list_ui_versions" -> ui.versions()
            "restore_ui_version" -> ui.restoreVersion(args)
            "delete_ui_version" -> ui.deleteVersion(args)
            "set_background_image" -> library.setBackgroundImage(args)
            "clear_background_image" -> library.clearBackgroundImage()
            else -> return JSONObject().put("ok", false).put("error", "unknown tool")
        }
        return if (result.has("error")) {
            JSONObject().put("ok", false).put("error", result.getString("error"))
        } else {
            JSONObject().put("ok", true).put("result", result)
        }
    }

    companion object {
        /** The tool names that need full access. */
        val TOOLS: Set<String> = setOf(
            "list_settings", "get_setting", "set_setting", "reset_setting", "revert_settings",
            "list_playlists", "add_playlist", "edit_playlist", "refresh_playlist", "delete_playlist", "restore_playlist",
            "list_epg_sources", "add_epg_source", "edit_epg_source", "refresh_epg_source", "remove_epg_source",
            "list_categories", "update_categories", "set_category_order", "search_channels", "update_channels",
            "revert_channels", "list_profiles", "switch_profile", "create_profile", "set_profile_picture",
            "set_background_image", "clear_background_image",
            "navigate", "play", "find_titles", "list_episodes", "player_control", "press_key", "search_live",
            "get_screen_state", "get_screenshot",
            "get_ui_schema", "get_ui_spec", "preview_ui_spec", "apply_ui_spec", "revert_ui_spec", "reset_ui_spec",
            "save_ui_version", "list_ui_versions", "restore_ui_version", "delete_ui_version",
        )
    }
}
