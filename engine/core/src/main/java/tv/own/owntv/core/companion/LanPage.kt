package tv.own.owntv.core.companion

import android.content.Context
import androidx.annotation.StringRes
import org.json.JSONObject
import tv.own.owntv.core.R
import tv.own.owntv.core.sync.refreshDaysText

/**
 * The page a phone opens on the TV, one file with everything in it (assets/lan/): no fonts, scripts or pictures from
 * anywhere else, so it works without the internet. The key of the QR is not in it: the page finds it after the `#`.
 * Every sentence comes from the app's resources in the app's language.
 */
internal object LanPage {
    /** Day intervals the page offers; any 1–99 figure can still be set on the TV itself. */
    private val DAYS = listOf(1, 2, 7, 14, 30)

    fun window(context: Context, mode: CompanionMode): String = when (mode) {
        CompanionMode.ADD_SOURCE -> page(context, R.string.companion_add_page_title, card(context, R.string.companion_add_heading, R.string.companion_add_description, playlists(context)), sentSource(context))
        CompanionMode.BACKUP_RESTORE -> page(
            context, R.string.companion_backup_page_title,
            card(context, R.string.companion_backup_heading, R.string.companion_backup_description, file(context, "backup", R.string.companion_backup_file, R.string.companion_choose_backup, ".own,.json,application/json,application/octet-stream")),
            context.h(R.string.companion_saved_backup_body),
        )
        CompanionMode.IMAGE_UPLOAD -> page(
            context, R.string.companion_image_page_title,
            card(context, R.string.companion_image_heading, R.string.companion_image_description, file(context, "image", R.string.companion_image_file, R.string.companion_choose_image, "image/*")),
            context.h(R.string.companion_saved_image_body),
        )
        CompanionMode.BACKUP_DOWNLOAD -> page(
            context, R.string.companion_download_page_title,
            card(context, R.string.companion_download_heading, R.string.companion_download_description, """<form><button class="go" id="take" type="button">${context.h(R.string.companion_download_backup)}</button></form>"""),
            "",
        )
        CompanionMode.TMDB_CONFIG -> service(context, R.string.settings_metadata_remote_advanced, R.string.settings_metadata_remote_advanced_description, R.string.settings_tmdb_api_key, account = "")
        CompanionMode.OPEN_SUBTITLES_CONFIG -> service(
            context, R.string.settings_open_subtitles_setup_title, R.string.companion_open_subtitles_description, R.string.settings_open_subtitles_api_key,
            account = field(context.h(R.string.player_subtitles_username), """name="username" autocomplete="username" autocapitalize="off" spellcheck="false"""") +
                field(context.h(R.string.player_subtitles_password), """name="password" type="password" autocomplete="current-password""""),
        )
        CompanionMode.LOCAL_SYNC -> localSync(context)
    }

    /**
     * The only page local sync serves. There is nothing for a browser to do there — the other device's app is the client —
     * but the address is shown on screen, so someone will type it in, and a blank page would look like a broken feature.
     */
    fun localSync(context: Context): String {
        val title = context.h(R.string.local_sync_browser_title)
        return shell(context, title, """<div class="card"><h1>$title</h1><p>${context.h(R.string.local_sync_browser_body)}</p></div>""")
    }

    private fun shell(context: Context, title: String, body: String): String {
        val config = context.resources.configuration
        val lang = (config.locales[0] ?: java.util.Locale.getDefault()).toLanguageTag().ifBlank { "en" }
        val dir = if (config.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) "rtl" else "ltr"
        return """<!doctype html><html lang="${lang.h()}" dir="$dir"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><meta name="referrer" content="no-referrer">
<title>$title</title><style>${asset(context, "page.css")}</style></head><body><main>
<div class="brandrow"><span class="brand">skmate</span></div>
$body
</main></body></html>"""
    }

    /** The gate for an address typed by hand, the window's own [main] part, what is said once it is sent, and the scripts. */
    private fun page(context: Context, @StringRes title: Int, main: String, sent: String): String {
        val text = JSONObject()
            .put("reach", context.getString(R.string.companion_phone_unreachable))
            .put("over", context.getString(R.string.companion_window_over))
            .put("many", context.getString(R.string.companion_pin_blocked))
            .put("pin", context.getString(R.string.companion_pin_mismatch))
            .put("big", context.getString(R.string.companion_file_too_large))
            .put("unread", context.getString(R.string.companion_could_not_read))
            .put("sending", context.getString(R.string.companion_sending))
            .put("loading", context.getString(R.string.settings_loading))
        // "</" cannot end the script early: JSONObject writes the slash after "<" with a backslash, and this makes it sure.
        val setup = JSONObject().put("text", text).put("most", CompanionHttpProtocol.UPLOAD_BODY_LIMIT).toString().replace("</", "<\\/")
        return shell(
            context, context.h(title),
            """<div class="card">
<div id="gate" hidden><h1>${context.h(R.string.companion_pin_heading)}</h1><p>${context.h(R.string.companion_pin_description)}</p>
<form id="gateForm"><div class="pinbox" id="pinbox">
<input class="pinin" id="pin" inputmode="numeric" pattern="[0-9]*" maxlength="6" autocomplete="one-time-code" aria-label="${context.h(R.string.companion_pin_aria)}">
${"<span class=\"cell\"></span>".repeat(PIN_CELLS)}</div>
<button class="go" type="submit">${context.h(R.string.companion_continue)}</button></form></div>
<div id="main" hidden><p class="warn" id="open" hidden>${context.h(R.string.companion_open_by_pin)}</p>
$main</div>
<div id="done" hidden><h1>${context.h(R.string.companion_saved_heading)}</h1><p>$sent</p></div>
<p class="err" id="status" role="status"></p></div>
<script>${asset(context, "seal.js")}</script>
<script>var SK=$setup;</script>
<script>${asset(context, "page.js")}</script>""",
        )
    }

    private fun card(context: Context, @StringRes heading: Int, @StringRes about: Int, form: String) =
        "<h1>${context.h(heading)}</h1><p>${context.h(about)}</p>\n$form"

    private fun sentSource(context: Context): String = context.h(R.string.companion_saved_source_next)

    private fun send(context: Context) = """<button class="go" type="submit">${context.h(R.string.companion_send_to_tv)}</button>"""

    private fun field(label: String, input: String) = "<label>$label <input $input></label>\n"

    private fun file(context: Context, kind: String, @StringRes label: Int, @StringRes empty: Int, accept: String) =
        """<form class="send" data-k="$kind" novalidate>${field(context.h(label), """type="file" accept="$accept" required data-empty="${context.h(empty)}"""")}${send(context)}</form>"""

    private fun service(context: Context, @StringRes title: Int, @StringRes about: Int, @StringRes keyLabel: Int, account: String) = page(
        context, title,
        card(
            context, title, about,
            """<form class="send" data-k="config" novalidate>
$account${field(context.h(keyLabel), """name="apiKey" autocomplete="off" autocapitalize="off" spellcheck="false"""")}
${field(context.h(R.string.settings_worker_server_url), """name="serverUrl" type="url" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="https://"""")}
${send(context)}</form>""",
        ),
        context.h(R.string.companion_service_config_sent),
    )

    private fun playlists(context: Context): String {
        val optional = """placeholder="${context.h(R.string.settings_metadata_optional)}""""
        val agent = field(context.h(R.string.setup_user_agent_optional), """name="userAgent" $optional""")
        val guide = field(context.h(R.string.settings_epg_sources_url), """name="epgUrl" $optional""")
        val asDefault = """<label class="check"><input type="checkbox" name="isDefault" value="true"> ${context.h(R.string.companion_default_playlist)}</label>""" + send(context)
        fun top(@StringRes name: Int) = """<div class="grid">${field(context.h(R.string.setup_source_name_optional), """name="name" placeholder="${context.h(name)}"""")}${refresh(context)}</div>"""
        fun scopes(vod: String) = """<div class="grid">${scope(context, "syncLive", R.string.setup_live_tv, "now")}${scope(context, "syncMovies", R.string.setup_movies, vod)}${scope(context, "syncSeries", R.string.setup_series, vod)}</div>"""
        return """<div class="tabs"><span class="pill" id="pill"></span>
<button type="button" class="tab active" data-k="xtream">${context.h(R.string.setup_xtream)}</button>
<button type="button" class="tab" data-k="m3u">${context.h(R.string.setup_m3u)}</button>
<button type="button" class="tab" data-k="stalker">${context.h(R.string.setup_stalker_mac)}</button></div>
<form class="panel send active" data-k="xtream">
${top(R.string.setup_default_iptv)}
${field(context.h(R.string.setup_server_url), """name="server" autocapitalize="off" spellcheck="false" placeholder="${context.h(R.string.setup_server_example)}" required""")}
<div class="grid">${field(context.h(R.string.setup_username), """name="user" autocomplete="username" autocapitalize="off" spellcheck="false" required""")}
${field(context.h(R.string.setup_password), """name="password" type="password" autocomplete="current-password" required""")}</div>
$agent$guide<p class="hint">${context.h(R.string.companion_sync_xtream_hint)}</p>${scopes("now")}
$asDefault</form>
<form class="panel send" data-k="m3u">
${top(R.string.setup_name_default_playlist)}
${field(context.h(R.string.setup_playlist_url_local_file), """name="server" autocapitalize="off" spellcheck="false" placeholder="${context.h(R.string.setup_playlist_example)}"""")}
${field(context.h(R.string.companion_playlist_file), """type="file" accept=".m3u,.m3u8,audio/x-mpegurl,application/vnd.apple.mpegurl,text/plain" data-empty="${context.h(R.string.companion_playlist_url_or_file)}"""")}
$agent$guide$asDefault</form>
<form class="panel send" data-k="stalker">
${top(R.string.setup_default_portal)}
${field(context.h(R.string.setup_portal_url), """name="portalUrl" autocapitalize="off" spellcheck="false" placeholder="${context.h(R.string.setup_portal_example)}" required""")}
${field(context.h(R.string.setup_mac_address), """name="mac" placeholder="${context.h(R.string.setup_mac_example)}" required""")}
<h3>${context.h(R.string.setup_stalker_advanced_identity)}</h3>
<div class="grid">${field(context.h(R.string.setup_stalker_serial_number_optional), """name="serialNumber"""")}
${field(context.h(R.string.setup_stalker_device_id_optional), """name="deviceId"""")}
${field(context.h(R.string.setup_stalker_device_id2_optional), """name="deviceId2"""")}
${field(context.h(R.string.setup_stalker_signature_optional), """name="signature"""")}</div>
$agent<p class="hint">${context.h(R.string.companion_sync_stalker_hint)}</p>${scopes("later")}
$asDefault</form>"""
    }

    /** Auto-refresh choices; every day is selected, as on the TV's own form. */
    private fun refresh(context: Context): String {
        val options = listOf(
            "OFF" to context.getString(R.string.setup_off),
            "STARTUP" to context.getString(R.string.settings_sources_refresh_startup),
            "HOURS_6" to context.getString(R.string.settings_sources_refresh_6h),
            "HOURS_12" to context.getString(R.string.settings_sources_refresh_12h),
        ) + DAYS.map { "MANUAL:$it" to refreshDaysText(context.resources, it) }
        return select(context.h(R.string.setup_auto_refresh), "autoRefresh", options, "MANUAL:1")
    }

    private fun scope(context: Context, name: String, @StringRes label: Int, chosen: String) = select(
        context.h(label), name,
        listOf("now" to context.getString(R.string.setup_now), "later" to context.getString(R.string.setup_later), "off" to context.getString(R.string.setup_off)),
        chosen,
    )

    private fun select(label: String, name: String, options: List<Pair<String, String>>, chosen: String) =
        """<label>$label <select name="$name">""" +
            options.joinToString("") { (value, text) -> """<option value="$value"${if (value == chosen) " selected" else ""}>${text.h()}</option>""" } + "</select></label>"

    private fun asset(context: Context, name: String): String = context.assets.open("lan/$name").use { it.readBytes().toString(Charsets.UTF_8) }

    private fun Context.h(@StringRes id: Int): String = getString(id).h()

    private fun String.h(): String =
        replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private const val PIN_CELLS = 6
}
