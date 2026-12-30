package tv.own.owntv.core.mcp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.player.ControlCluster
import tv.own.owntv.core.player.PlayerControl
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.uispec.SduiCatalog
import tv.own.owntv.core.uispec.UiLimits
import tv.own.owntv.core.uispec.UiParse
import tv.own.owntv.core.uispec.UiSpecStore
import tv.own.owntv.core.uispec.UiSpecs

/**
 * The layout tools: an AI client reads what each zone of the screen is for (get_ui_schema), then describes the layout
 * it wants as a UI spec. The app checks it (sizes, contrast, required controls) and draws it; nothing runs as code.
 */
internal class McpUiTools(
    private val store: UiSpecStore,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private var previewJob: Job? = null

    private fun err(message: String) = JSONObject().put("error", message)

    fun schema(): JSONObject = JSONObject()
        .put("how", HOW)
        .put("zones", JSONObject().put("player", playerZone()).put("screens", screensZone()))
        .put("cannot", JSONArray(CANNOT))
        .put("example", JSONObject(EXAMPLE))

    private fun playerZone(): JSONObject {
        val controls = JSONArray()
        PlayerControl.orderFor(tv = true).forEach { c ->
            controls.put(
                JSONObject().put("id", c.name).put("defaultHalf", c.cluster.name.lowercase())
                    .put("role", ROLES[c] ?: "").put("required", c in UiLimits.REQUIRED),
            )
        }
        val tiles = JSONArray()
        UiLimits.LIVE_TILE_IDS.forEach { id ->
            tiles.put(JSONObject().put("id", id).put("role", TILE_ROLES[id] ?: "").put("required", id == UiLimits.LIVE_REQUIRED))
        }
        val film = JSONObject()
            .put("role", "The control bar for movies, series and channels without the TV-box tiles: a row of tool tiles (icon over " +
                "caption) along the bottom, in two halves: media (left) and tools (right). Playback buttons, the seek bar " +
                "and channel switching are not in the spec: they stay.")
            .put("controls", controls)
            .put("fields", FILM_FIELDS)
        val live = JSONObject()
            .put("role", "The row of round tiles under the channel info of a live channel (press down twice on the remote). " +
                "Each tile is a glyph in a disc over its caption; focus lights the disc. The viewer's own order and hidden " +
                "tiles (Settings > Remote buttons) are the starting point, the spec reorders and restyles from there.")
            .put("tiles", tiles)
            .put("fields", LIVE_FIELDS)
        return JSONObject()
            .put("film", film)
            .put("live", live)
            .put("look", LOOK_FIELDS)
            .put("limits", JSONObject().put("labelMaxChars", UiLimits.LABEL_MAX)
                .put("requiredControls", JSONArray(UiLimits.REQUIRED.map { it.name }.plus(UiLimits.LIVE_REQUIRED)))
                .put("minContrast", "${UiLimits.MIN_CONTRAST.toInt()}:1 between a colour and what it sits on"))
            .put("icons", JSONArray(UiSpecs.knownIcons.sorted()))
    }

    private fun screensZone(): JSONObject {
        val list = JSONObject()
        SduiCatalog.screens.values.forEach { s ->
            val o = JSONObject().put("title", s.title).put("role", s.role)
                .put(
                    "kind",
                    when {
                        s.host -> "host screen: the app draws it; spec = {behind: <block>, front: <block>, zones: {<zone>: {look}}}"
                        s.page -> "page (fills the content area)"
                        else -> "row template (the inside of one row)"
                    },
                )
                .put("values", JSONObject(s.values)).put("example", JSONObject(s.example))
            if (s.lists.isNotEmpty()) o.put("lists", JSONObject(s.lists.mapValues { JSONObject(it.value) }))
            if (s.actions.isNotEmpty()) o.put("actions", JSONObject(s.actions))
            if (s.zones.isNotEmpty()) {
                val z = JSONObject()
                s.zones.forEach { (k, v) -> z.put(k, JSONObject().put("role", v.role).put("canHide", v.hideable)) }
                o.put("zones", z)
            }
            list.put(s.id, o)
        }
        return JSONObject()
            .put("role", "Whole screens drawn from blocks: spec = {\"screens\": {\"<screen id>\": <root block>}}. Each screen below says " +
                "what it is for, which values and lists the app hands to it ({{path}} in text, src, value, and \"if\": \"bool.path\") " +
                "and which actions a button may run. A screen you send replaces that screen as a whole; null puts the standard one back. " +
                "Host screens (shell, live, player, epg, movies, series, search, settings) keep the app's own controls and focus: you " +
                "draw a background and art behind (behind), faint marks in front (front, fills at most 50% opaque), and move, scale, " +
                "fade, repaint or hide each zone (zones). The side menu, the list and the tools can be moved and restyled but not hidden.")
            .put("screens", list)
            .put("blocks", JSONObject(SduiCatalog.nodeTypes))
            .put("style", STYLE_HELP)
            .put("rules", JSONArray(SDUI_RULES))
    }

    suspend fun get(): JSONObject = JSONObject().put("spec", store.currentJson()).put("standard", store.isStandard())
        .put("canRevert", store.hasPrevious())

    suspend fun preview(args: JSONObject): JSONObject = change(args, PREVIEW_SECONDS)

    suspend fun apply(args: JSONObject): JSONObject = change(args, 0)

    private suspend fun change(args: JSONObject, previewSeconds: Int): JSONObject {
        val patch = args.optJSONObject("spec") ?: return err("pass spec: an object, see get_ui_schema")
        val base = if (args.optBoolean("replace", false)) JSONObject() else store.currentJson()
        val merged = UiSpecs.merge(base, patch)
        val light = settings.themeMode.first() == ThemeMode.LIGHT
        when (val parsed = UiSpecs.parse(merged, light)) {
            is UiParse.Refused -> return err(parsed.errors.joinToString("; "))
            is UiParse.Ok -> {
                if (previewJob?.isActive == true) {
                    previewJob?.cancel()
                    store.revert()
                }
                val before = store.currentJson()
                store.set(merged, parsed.spec)
                previewJob = null
                if (previewSeconds > 0) store.markPreview(before) else store.keep()
                if (previewSeconds > 0) {
                    previewJob = scope.launch {
                        delay(previewSeconds * MS)
                        store.revert()
                    }
                }
            }
        }
        val out = JSONObject().put("spec", store.currentJson())
        if (previewSeconds > 0) out.put("revertsInSeconds", previewSeconds) else out.put("canRevert", store.hasPrevious())
        return out
    }

    suspend fun revert(): JSONObject {
        previewJob?.cancel()
        previewJob = null
        return if (store.revert()) get() else err("nothing to revert")
    }

    suspend fun reset(): JSONObject {
        previewJob?.cancel()
        previewJob = null
        store.reset()
        return get()
    }

    fun versions(): JSONObject {
        val list = JSONArray()
        store.versionNames().forEach { list.put(it) }
        return JSONObject().put("versions", list).put("max", UiSpecStore.MAX_VERSIONS)
    }

    fun saveVersion(args: JSONObject): JSONObject {
        val name = args.optString("name").trim()
        if (name.isEmpty() || name.length > UiSpecStore.MAX_NAME) return err("name: 1..${UiSpecStore.MAX_NAME} characters")
        if (!store.saveVersion(name)) return err("at most ${UiSpecStore.MAX_VERSIONS} versions: delete one with delete_ui_version first")
        return versions().put("saved", name)
    }

    suspend fun restoreVersion(args: JSONObject): JSONObject {
        val name = args.optString("name").trim()
        val saved = store.version(name) ?: return err("no version named \"$name\": list_ui_versions shows the names")
        previewJob?.cancel()
        previewJob = null
        store.keep()
        val light = settings.themeMode.first() == ThemeMode.LIGHT
        return when (val parsed = UiSpecs.parse(saved, light)) {
            is UiParse.Refused -> err("this version no longer passes the checks: " + parsed.errors.joinToString("; "))
            is UiParse.Ok -> {
                store.set(saved, parsed.spec)
                get().put("restored", name)
            }
        }
    }

    fun deleteVersion(args: JSONObject): JSONObject {
        val name = args.optString("name").trim()
        return if (store.deleteVersion(name)) versions() else err("no version named \"$name\"")
    }

    fun stop() {
        if (previewJob?.isActive == true) {
            previewJob?.cancel()
            store.revert()
        }
        previewJob = null
    }

    private companion object {
        const val PREVIEW_SECONDS = 60
        const val MS = 1000L

        const val HOW = "The screens are native, so there is no CSS or JavaScript. Describe the layout as a JSON spec " +
            "instead: spec = {\"player\": {...}, \"screens\": {...}}. apply_ui_spec merges it into the current spec (a JSON null removes a " +
            "field, replace:true starts from the standard look), preview_ui_spec shows it for 60 seconds first. The app " +
            "validates everything and refuses the whole spec on one error, with the reason. Standard look = empty spec."

        val CANNOT = listOf(
            "Hide VOLUME, AUDIO or SUBTITLES: the viewer needs them to control playback.",
            "Change playback buttons, the seek bar, channel switching or remote-control (D-pad) behaviour: the structure and focus stay.",
            "Use colours with less than 3:1 contrast against what they sit on, tiles narrower than 72, captions or icons smaller than 60-70%.",
            "Run code: no CSS, JavaScript, HTML or scripts; pictures only as http(s) links.",
        )

        val ROLES = mapOf(
            PlayerControl.GO_LIVE to "Back to the live edge of a channel with an archive.",
            PlayerControl.FROM_START to "Starts the film or the episode again from its beginning.",
            PlayerControl.EPISODES to "Episode picker of the show on screen (series only).",
            PlayerControl.DESCRIPTION to "What the film or the episode is about, when it is known.",
            PlayerControl.SETTINGS to "Opens the app's settings; Back returns to the picture.",
            PlayerControl.VOLUME to "Opens the volume panel.",
            PlayerControl.SPEED to "Playback speed (its glyph is the current rate, e.g. 1.0x).",
            PlayerControl.SUBTITLES to "Subtitle picker; the badge shows how many tracks exist.",
            PlayerControl.AUDIO to "Audio track picker.",
            PlayerControl.SKIPS to "What to skip: marked ads and intros (only when what plays has such marks).",
            PlayerControl.FAVOURITE to "Adds or removes the playing item from favourites.",
            PlayerControl.CATCH_UP to "Jump to a time in this channel's archive (catch-up channels only).",
            PlayerControl.PREVIOUS_CHANNEL to "Return to the previously watched channel.",
            PlayerControl.OTHER_CHANNELS to "Other channels showing the same match (Sports Hub only).",
            PlayerControl.ASPECT to "Picture fit / zoom mode.",
            PlayerControl.QUALITY to "Video quality of streams that offer several.",
            PlayerControl.MINI_PLAYER to "Shrinks the picture into a floating mini player.",
            PlayerControl.AUDIO_ONLY to "Sound-only mode.",
            PlayerControl.MULTIVIEW to "Starts the multi-picture grid (only when enabled in settings).",
            PlayerControl.RECORD to "Records the playing channel (only when enabled in settings).",
            PlayerControl.SLEEP_TIMER to "Stops playback after a chosen time.",
            PlayerControl.INFO to "Shows stream technical information.",
            PlayerControl.REPORT to "Reports the stream (shown only while Info is open).",
            PlayerControl.EXIT to "Closes the app, after a question.",
        )

        val SDUI_RULES = listOf(
            "A page needs at least one button or block with onClick, so the remote can select something; the side menu and Settings stay the app's own.",
            "A row template draws only the inside of the row: the row keeps focus, click and long-press, so onClick is not allowed there.",
            "Text is 12..120, text colour must have 3:1 contrast against the block behind it, blocks are 4..1920 wide or high.",
            "At most 300 blocks, 12 levels deep, 60 children in one container, 40000 characters per screen.",
            "Errors name the path (screens.home.children[2].style.padding) and what to change: fix and send again.",
            "Preview first (preview_ui_spec shows it for 60 s), then apply_ui_spec. reset_ui_spec or the Standard screens row on the TV undoes everything.",
            "Read what is drawn now with get_ui_spec and change only what is needed: you do not have to start from nothing. Keep named snapshots with save_ui_version and come back with restore_ui_version.",
            "Host screens: behind / front layers are blocks like any other but only looked at (no onClick); zones take hidden, alpha, scale, offsetX, offsetY, background, radius, border, shadow.",
            "Your own icon or picture: any block icon / image takes src = an https link to a png, svg or webp.",
        )

        val STYLE_HELP: JSONObject = JSONObject(
            """{
              "style": {"width/height/minWidth/minHeight": "0..1920 or \"fill\"", "weight": "share of free space in a row/column", "padding": "n or [l,t,r,b]",
                "gap": "space between children", "background": "#RRGGBB[AA] or {gradient:{colors:[..],direction:vertical|horizontal|diagonal}}",
                "alpha": "0..1", "radius": "0..100", "border": "{width,color}", "shadow": "0..40", "align": "where children sit (start|center|end|top|bottom|topStart...)",
                "arrangement": "start|center|end|between|around|evenly", "scale": "0.5..1.5", "offsetX/offsetY": "-400..400"},
              "focused": "what changes while the block is selected by the remote: background, alpha, scale (animated), border, shadow, radius, color",
              "if / ifNot": "show the block only when a bool value is true / false",
              "id": "optional name of a block (1..40 letters, digits, _ -): get_screen_state lists its place and whether it is focused"
            }""",
        )

        val TILE_ROLES = mapOf(
            "GUIDE" to "Opens the programme guide.", "CHANNEL_LIST" to "Opens the channel list.", "HISTORY" to "Recently watched channels.",
            "PREVIOUS_CHANNEL" to "Back to the previous channel.", "FAVORITE" to "Adds or removes the channel from favourites.",
            "RECORD" to "Records the channel.", "AUDIO" to "Audio track and delay.", "QUALITY" to "Video quality.",
            "SUBTITLES" to "Subtitles.", "SETTINGS" to "Opens Settings: always kept, so a layout can be undone from the player.",
            "MINI_PLAYER" to "Floating mini player.", "MULTIVIEW" to "Multi-picture grid.", "AUDIO_ONLY" to "Sound-only mode.",
            "SLEEP_TIMER" to "Sleep timer.", "ASPECT" to "Picture fit / zoom.",
            "SEARCH" to "Opens the app's search.",
            "EXIT" to "Closes the app, after a question.",
        )

        val FILM_FIELDS: JSONObject = JSONObject(
            """{
              "media": "array of control ids: puts exactly these first, in this order, into the left half (others keep their place)",
              "tools": "array of control ids, same for the right half; an id may move from one half to the other",
              "controls": "object id -> control look (see look.control)",
              "look": "bar look shared by all tiles (see look.bar)"
            }""",
        )

        val LIVE_FIELDS: JSONObject = JSONObject(
            """{
              "order": "array of tile ids: these first, in this order; the rest follow in the viewer's order",
              "tiles": "object tile id -> control look (see look.control)",
              "look": "bar look shared by all tiles (see look.bar)"
            }""",
        )

        val LOOK_FIELDS: JSONObject = JSONObject(
            """{
              "control": {"hidden": "bool", "label": "text up to 14 chars", "glyph": "ICON_NAME | TEXT (caption only, large) | https picture link",
                          "tint": "#RRGGBB", "scalePercent": "70..160"},
              "bar": {
                "shape": "ROUNDED | CIRCLE | SQUARE (tile outline)", "radius": "0..60 corner radius for ROUNDED",
                "tileWidth": "72..200", "captions": "bool, show the caption under the glyph",
                "captionSizePercent": "70..160", "iconSizePercent": "60..180",
                "tileFill": "#RRGGBB background of every tile", "tileFillAlpha": "0..100 opacity of tileFill",
                "ink": "#RRGGBB colour of glyphs and captions", "accent": "#RRGGBB colour of the focused / active tile"
              }
            }""",
        )

        const val EXAMPLE = """{"player":{"film":{"tools":["INFO","ASPECT"],"controls":{"FAVOURITE":{"glyph":"TEXT","label":"Like"}},
            "look":{"shape":"SQUARE","tileFill":"#1B2A41","accent":"#FFD166"}},
            "live":{"order":["FAVORITE","GUIDE"],"tiles":{"HISTORY":{"hidden":true},"GUIDE":{"glyph":"TEXT","label":"TV"}},
            "look":{"shape":"ROUNDED","radius":20,"tileFill":"#1B2A41","tileFillAlpha":70,"accent":"#FFD166"}}}}"""
    }
}
