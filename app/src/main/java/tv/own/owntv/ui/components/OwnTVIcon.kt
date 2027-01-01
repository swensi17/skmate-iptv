package tv.own.owntv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser

/**
 * The app's marks: the Solar set ([solarShapes]), the same as on the LG and Samsung app, drawn with Canvas on a
 * 24 grid in one colour. Some also stand solid ([OwnTVIcon] `filled`).
 */
enum class OwnTVIcon {
    LIVE_TV, MOVIES, SERIES, DOWNLOADS, MENU, STAR, PLAY, SEARCH, HOME, HISTORY,
    PERSON, ADD, SETTINGS, PALETTE, THEME, ZOOM, PLAYLIST, EPG, VIDEO, SHARE, CHEVRON, CHEVRON_UP, CHEVRON_DOWN, FAVORITE,
    PAUSE, REWIND, FORWARD, AUDIO, SUBTITLE, SKIP_NEXT, SKIP_PREVIOUS,
    BACK, VOLUME_HIGH, VOLUME_LOW, VOLUME_MUTE, ASPECT, PIP, CLOSE,
    SORT, SWAP, HEADPHONES, EXPAND,
    IMAGE, INFO, LANGUAGE, GEAR, SPARKLE,
    CATCHUP,
    WEATHER, NETWORK, TEXT_SIZE, BACKUP, REFRESH, POWER, MOTION, GLOW, WARNING, LIST_GRID,
    // Marks that exist so one glyph stops doing two jobs: NETWORK was both proxy and DNS, EXPAND was
    // both panel width and focus highlight, SKIP_NEXT was both channel paging and autoplay-next.
    DNS, PANEL_WIDTH, FOCUS_HIGHLIGHT, CH_NAV, AUTOPLAY_NEXT, LIVE_DOT, SEEK_BACK, SEEK_FORWARD, MORE,
    REMOTE_CHANNEL_UP, REMOTE_CHANNEL_DOWN, PAGE_TOWARD_FIRST, PAGE_TOWARD_LAST,

    // Through a long list: an arrow against the upper line, two to the middle one, an arrow against the lower line.
    TO_START,
    TO_MIDDLE,
    TO_END,

    // Where the files go. A gear said "settings for this screen"; the question this button actually
    // asks is "which folder?", and a folder is the one mark that says so without a word.
    FOLDER,
    // Local sync: the other device in the house, and the direction data leaves in. Before these, an
    // archive box stood for a paired phone, for "let this one be found", and for "send to it" — three
    // meanings on one screen, and all three already meant "backup" everywhere else in the app.
    PHONE, SEND,

    /** How the player holds the phone: as it is turned, upright or on its side. */
    ROTATE,

    /** Lists side by side. */
    COLUMNS,

    // The sleep timer: a crescent moon, the phone's mark for the same button.
    BEDTIME,
    // Stage marks with no older counterpart (see StageGlyphs.kt). TILES is the More destination.
    PLAY_CIRCLE, BELL, REC, CHEVRON_LEFT, GRID, LIST, CHECK, CLOCK, SUN, TREND, LAYERS, PENCIL,
    EYE_OFF, MOVE, EXTERNAL, TRASH, MULTIVIEW, NOW, CALENDAR, TILES,
    // Audio mode's equaliser mark (the bar at rest, the rail's Now playing item).
    EQ,
    // The Sports Hub's trophy (rail, Settings → Sports).
    SPORTS,

    /** A screen over rows of seats: the film hall. */
    KINO,

    // "How to use": a question in a circle, so the guide is not one more ⓘ among the settings.
    HELP,

    // About the app and the logs: </>, what the app is made of, in place of the ⓘ the settings had everywhere.
    CODE,
}

private const val GRID_UNITS = 24f
private const val GROUP_UNITS = 800f

/** Only these are drawn solid; every other mark ignores `filled`. */
private val Fillable = setOf(
    OwnTVIcon.PLAY, OwnTVIcon.STAR, OwnTVIcon.FAVORITE, OwnTVIcon.REC,
    OwnTVIcon.PAUSE, OwnTVIcon.REWIND, OwnTVIcon.FORWARD, OwnTVIcon.SKIP_PREVIOUS,
)

/** Paths are parsed once per mark, on first use. */
private val Parsed = java.util.concurrent.ConcurrentHashMap<Any, List<Pair<SolarShape, Path>>>()

private fun parse(shapes: List<SolarShape>) = shapes.map { shape ->
    val path = PathParser().parsePathString(shape.d).toPath()
    if (shape.evenOdd) path.fillType = PathFillType.EvenOdd
    shape to path
}

private fun DrawScope.drawMark(shapes: List<Pair<SolarShape, Path>>, tint: Color, solid: Boolean) {
    shapes.forEach { (shape, path) ->
        if (shape.full || solid) drawPath(path, tint, alpha = shape.alpha, style = Fill)
        if (shape.line > 0f) {
            drawPath(path, tint, alpha = shape.alpha, style = Stroke(shape.line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** The set's heart has a gap in its line, and filled it lost a corner: this is the same one closed. */
private val SolidHeart = SolarShape(
    "M12 20.5C13 20.5 14 19.7294 15.0383 18.9109C17.9806 16.5914 22 14 22 9.1371" +
        "C22 4.27416 16.4998 0.825464 12 5.50063C7.50016 0.825464 2 4.27416 2 9.1371" +
        "C2 14 6.01943 16.5914 8.96173 18.9109C10 19.7294 11 20.5 12 20.5Z",
    line = 1.5f,
    full = true,
)

private fun DrawScope.drawIcon(icon: OwnTVIcon, tint: Color, sizePx: Float, filled: Boolean) {
    val k = sizePx / GRID_UNITS
    val shapes = if (filled && icon == OwnTVIcon.FAVORITE) {
        Parsed.getOrPut(SolidHeart) { parse(listOf(SolidHeart)) }
    } else {
        Parsed.getOrPut(icon) { parse(solarShapes(icon)) }
    }
    scale(k, k, pivot = Offset.Zero) { drawMark(shapes, tint, filled && icon in Fillable) }
}

/** A mark drawn straight into a Canvas (the guide's programme cells), [sizePx] square at [topLeft]. */
internal fun DrawScope.drawStageGlyph(
    icon: OwnTVIcon,
    tint: Color,
    topLeft: Offset,
    sizePx: Float,
    filled: Boolean = false,
) = translate(topLeft.x, topLeft.y) { drawIcon(icon, tint, sizePx, filled) }

@Composable
fun OwnTVIcon(
    icon: OwnTVIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    Canvas(modifier = modifier) { drawIcon(icon, tint, size.minDimension, filled) }
}

/** A group's mark in the Settings list; [fallback] where the set has none for the group. */
@Composable
internal fun SettingsGroupMark(name: String?, fallback: OwnTVIcon, tint: Color, modifier: Modifier = Modifier) {
    val shapes = name?.let(::solarGroupShapes) ?: return OwnTVIcon(fallback, tint, modifier)
    Canvas(modifier = modifier) {
        val k = size.minDimension / GROUP_UNITS
        scale(k, k, pivot = Offset.Zero) { drawMark(Parsed.getOrPut(name) { parse(shapes) }, tint, false) }
    }
}
