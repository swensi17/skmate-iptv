package tv.own.owntv.core.uispec

/**
 * One screen an AI assistant may redraw: what it is for, what data the app hands to it and what its buttons may do.
 * A [page] fills the content area (the side menu and Settings stay the app's own); a row template only draws the
 * inside of one list row: the row itself keeps its focus, click and long-press.
 */
data class SduiScreen(
    val id: String,
    val title: String,
    val role: String,
    val page: Boolean,
    /** Single values by path: `channel.name` -> `text`, `bool`, `number` (0..1 when it is a progress) or `image`. */
    val values: Map<String, String>,
    /** Lists by name, each with the fields of one item (reached as `item.field` inside the list's `item` node). */
    val lists: Map<String, Map<String, String>> = emptyMap(),
    /** Action name -> what it does and which arguments it takes. */
    val actions: Map<String, String> = emptyMap(),
    val example: String,
    /** A screen the app still draws itself: the assistant adds layers behind and in front and restyles its [zones]. */
    val host: Boolean = false,
    val zones: Map<String, SduiZone> = emptyMap(),
)

/** A piece of a host screen the assistant may move, scale, fade, repaint or (when [hideable]) take away. */
data class SduiZone(val role: String, val hideable: Boolean)

object SduiCatalog {
    const val TEXT = "text"
    const val BOOL = "bool"
    const val NUMBER = "number"
    const val IMAGE = "image"

    val SECTIONS = listOf("HOME", "LIVE_TV", "SPORTS", "MOVIES", "SERIES", "EPG", "SEARCH", "MORE", "SETTINGS", "RECORDINGS")

    private val CHANNEL_ITEM = mapOf(
        "id" to TEXT, "name" to TEXT, "number" to TEXT, "logo" to IMAGE, "nowTitle" to TEXT, "progress" to NUMBER,
    )

    private val HOST_VALUES = mapOf(
        "clock.time" to TEXT, "clock.date" to TEXT, "profile.name" to TEXT, "section.title" to TEXT,
    )

    private const val HOST_EXAMPLE = """{"behind":{"type":"box","children":[
              {"type":"shape","style":{"width":"fill","height":"fill","background":{"gradient":{"colors":["#0B1220","#1B3A2A"],"direction":"vertical"}}}}]},
            "front":{"type":"text","text":"{{clock.time}}","size":28,"color":"#FFD166","style":{"alpha":0.5,"offsetX":1500,"offsetY":16}},
            "zones":{"__ZONE__":{"radius":24,"background":"#1B2A41CC","offsetY":8}}}"""

    private fun hostScreen(id: String, title: String, role: String, zones: Map<String, SduiZone>, extra: Map<String, String> = emptyMap()) =
        SduiScreen(
            id = id, title = title, role = role, page = false, values = HOST_VALUES + extra, host = true, zones = zones,
            example = HOST_EXAMPLE.replace("__ZONE__", zones.keys.first()),
        )

    private val HOST_SCREENS: List<SduiScreen> = listOf(
        hostScreen(
            "shell", "The whole app",
            "The frame around every screen: the side menu and the area where screens are shown. behind is drawn under everything " +
                "(a background, art, lights), front over everything (marks, a clock, a frame; faint and not touchable). The viewer's " +
                "focus and the remote work as always.",
            mapOf(
                "menu" to SduiZone("The side menu with the section icons: move, scale, repaint; it stays on screen so every section can be opened.", false),
                "content" to SduiZone("The area where the current section is shown.", false),
            ),
        ),
        hostScreen(
            "live", "Live TV",
            "The channel screen: the title, the search and tool row, the channel list, the picture and the programme. Rows come from channel_row.",
            mapOf(
                "header" to SduiZone("The big title with the category name and the count.", true),
                "tools" to SduiZone("Search, sort, guide view and more: the viewer's way to find a channel.", false),
                "list" to SduiZone("The channel list (the rows are drawn by channel_row).", false),
                "preview" to SduiZone("The live picture with the channel's name and what is on.", true),
                "programme" to SduiZone("The programme and archive of the channel in focus.", true),
            ),
            mapOf("channel.name" to TEXT, "channel.number" to TEXT, "channel.logo" to IMAGE, "list.count" to NUMBER, "category.name" to TEXT),
        ),
        hostScreen(
            "player", "The player",
            "Over the picture: the channel info, the clock, the progress line and the tool tiles. Controls and the remote stay as they are.",
            mapOf(
                "info" to SduiZone("The channel name, the programme and its progress at the bottom.", true),
                "clock" to SduiZone("The time and date in the corner.", true),
                "controls" to SduiZone("Everything the viewer presses: tiles, seek bar. Move, scale, repaint; never hidden.", false),
            ),
            mapOf("channel.name" to TEXT, "channel.number" to TEXT, "channel.logo" to IMAGE),
        ),
        hostScreen("epg", "TV guide", "The programme grid.", mapOf("page" to SduiZone("The whole guide.", false))),
        hostScreen("movies", "Movies", "The movie shelves and details.", mapOf("page" to SduiZone("The whole screen.", false))),
        hostScreen("series", "Series", "The series shelves and details.", mapOf("page" to SduiZone("The whole screen.", false))),
        hostScreen("search", "Search", "The search screen.", mapOf("page" to SduiZone("The whole screen.", false))),
        hostScreen(
            "settings", "Settings",
            "The settings pages. The standard look can always be brought back with the remote alone: open the app three times within 40 seconds, or press Menu five times in a row.",
            mapOf("page" to SduiZone("The whole screen.", false)),
        ),
    )

    val screens: Map<String, SduiScreen> = (HOST_SCREENS + listOf(
        SduiScreen(
            id = "channel_row",
            title = "A channel row",
            role = "One row of the channel list (Live TV, and the channel list over the player). Draw what is inside the row: " +
                "number, logo, name, what is on now, progress, marks. The row keeps its own focus light, click and long-press, " +
                "so it always works with the remote; style.height of the root sets the row's height (48..200).",
            page = false,
            values = mapOf(
                "channel.number" to TEXT, "channel.name" to TEXT, "channel.logo" to IMAGE, "channel.nowTitle" to TEXT,
                "channel.timeLeft" to TEXT, "channel.progress" to NUMBER, "channel.favorite" to BOOL, "channel.playing" to BOOL,
                "channel.catchup" to BOOL, "channel.archive" to TEXT, "channel.watched" to BOOL, "channel.tags" to TEXT,
                "state.focused" to BOOL,
            ),
            example = """{"type":"row","style":{"height":96,"padding":[16,8,16,8],"gap":16,"align":"center"},"children":[
              {"type":"text","text":"{{channel.number}}","size":22,"color":"#8FA3B3","style":{"width":56}},
              {"type":"image","src":"{{channel.logo}}","fit":"fit","style":{"width":84,"height":56,"radius":10,"background":"#1B2A41"}},
              {"type":"column","style":{"weight":1},"children":[
                {"type":"text","text":"{{channel.name}}","size":26,"weight":700,"color":"#FFFFFF","maxLines":1},
                {"type":"text","text":"{{channel.nowTitle}} {{channel.timeLeft}}","size":18,"color":"#B8C4CE","maxLines":1},
                {"type":"progress","value":"{{channel.progress}}","color":"#FFD166","track":"#2A3441","style":{"height":4,"radius":2}}]},
              {"type":"icon","icon":"FAVORITE","tint":"#FF6B81","if":"channel.favorite","style":{"width":28,"height":28}}]}""",
        ),
        SduiScreen(
            id = "home",
            title = "Home",
            role = "The first screen: what to continue, recent and favourite channels, movies and series, and the way to every " +
                "section. It fills the content area; the side menu stays, and Settings can always be opened from it.",
            page = true,
            values = mapOf(
                "profile.name" to TEXT, "clock.time" to TEXT, "clock.date" to TEXT,
                "state.hasContinue" to BOOL, "state.hasRecent" to BOOL, "state.hasFavoriteChannels" to BOOL,
                "state.hasFavoriteMovies" to BOOL, "state.hasFavoriteSeries" to BOOL,
            ),
            lists = mapOf(
                "continueWatching" to mapOf(
                    "key" to TEXT, "title" to TEXT, "subtitle" to TEXT, "image" to IMAGE, "progress" to NUMBER, "kind" to TEXT,
                ),
                "recentChannels" to CHANNEL_ITEM,
                "favoriteChannels" to CHANNEL_ITEM,
                "favoriteMovies" to mapOf("id" to TEXT, "title" to TEXT, "image" to IMAGE, "year" to TEXT),
                "favoriteSeries" to mapOf("id" to TEXT, "title" to TEXT, "image" to IMAGE, "year" to TEXT),
            ),
            actions = mapOf(
                "open_channel" to "plays the channel: id must be exactly {{item.id}} inside the item of recentChannels / favoriteChannels",
                "open_movie" to "opens the movie page: id must be exactly {{item.id}} inside the item of favoriteMovies",
                "open_series" to "opens the series page: id must be exactly {{item.id}} inside the item of favoriteSeries",
                "resume" to "continues a movie or episode: key must be exactly {{item.key}} inside the item of continueWatching",
                "open_section" to "goes to a section: section is one of ${SECTIONS.joinToString()}",
            ),
            example = """{"type":"scroll","style":{"padding":[48,32,48,32],"gap":24},"children":[
              {"type":"row","style":{"gap":24,"align":"center"},"children":[
                {"type":"text","text":"{{clock.time}}","size":56,"weight":800,"color":"#FFFFFF"},
                {"type":"text","text":"{{profile.name}}","size":24,"color":"#B8C4CE"}]},
              {"type":"text","text":"Continue","size":28,"weight":700,"color":"#FFD166","if":"state.hasContinue"},
              {"type":"lazy_row","items":"continueWatching","style":{"gap":16,"height":220},"item":{"type":"column",
                "style":{"width":260,"radius":16,"background":"#1B2A41","padding":10,"gap":8},
                "focused":{"scale":1.06,"border":{"width":3,"color":"#FFD166"}},
                "onClick":{"action":"resume","key":"{{item.key}}"},"children":[
                  {"type":"image","src":"{{item.image}}","fit":"crop","style":{"height":120,"radius":10}},
                  {"type":"text","text":"{{item.title}}","size":20,"color":"#FFFFFF","maxLines":1},
                  {"type":"progress","value":"{{item.progress}}","color":"#FFD166","track":"#2A3441","style":{"height":4}}]}},
              {"type":"row","style":{"gap":16},"children":[
                {"type":"button","style":{"padding":[24,14,24,14],"radius":14,"background":"#1B2A41"},
                 "focused":{"background":"#FFD166"},"onClick":{"action":"open_section","section":"LIVE_TV"},
                 "children":[{"type":"text","text":"Live TV","size":24,"color":"#FFFFFF"}]}]}]}""",
        ),
    )).associateBy { it.id }

    /** Every node type with what it does, for the schema an assistant reads. */
    val nodeTypes: Map<String, String> = mapOf(
        "column" to "children stacked top to bottom",
        "row" to "children side by side",
        "box" to "children on top of each other (first at the back); style.align places them",
        "scroll" to "a column that scrolls up and down when it is taller than the screen",
        "grid" to "items in a grid: columns 1..8, items = list name, item = the node drawn per entry",
        "lazy_row" to "items in a horizontal scrolling row: items = list name, item = the node drawn per entry",
        "lazy_column" to "items in a vertical scrolling list: items = list name, item = the node drawn per entry",
        "text" to "text: text with {{bindings}}, size 12..120, weight 100..900, color, maxLines, align",
        "image" to "picture from a link or {{binding}}: src, fit crop|fit, tint",
        "icon" to "a built-in icon: icon (a name from icons), tint; or your own icon: src = https link to a png, svg or webp (fit, tint)",
        "shape" to "an empty block: fill it with style.background (colour or gradient), radius, border, shadow",
        "spacer" to "empty space: style.width / style.height or style.weight",
        "progress" to "a progress line: value 0..1 (or {{binding}}), color, track",
        "button" to "like box but focusable: needs onClick; focused = how it looks when selected",
    )
}
