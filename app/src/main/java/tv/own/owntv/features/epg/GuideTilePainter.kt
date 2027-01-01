package tv.own.owntv.features.epg

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.drawStageGlyph
import tv.own.owntv.ui.theme.mpx

/**
 * Draws a channel's programmes, each a separate tile with one bold title and no time (the ruler says it). The one on
 * now is brighter, past ones have their text at half; only the programme under the cursor is lit, and its title runs
 * to its end when it does not fit.
 */
internal class GuideTilePainter(
    private val look: GuideLook,
    private val hours: GuideHours,
    private val marks: GuideMarks,
    private val clock: GuideClock,
) {
    private val colors = look.colors

    /** While the row is read, a quiet bar where its programmes go, so the grid never opens on empty rows. */
    fun DrawScope.reading() {
        val pad = READING_PAD.mpx.toPx()
        drawRoundRect(
            colors.text.copy(alpha = READING_ALPHA), Offset(0f, pad), Size(size.width, size.height - 2 * pad),
            CornerRadius(CORNER.mpx.toPx()),
        )
    }

    fun DrawScope.tiles(cells: GuideCells, channel: Long, cursor: Long) {
        val end = tilesEnd(size.width, TILE_BLEED.mpx.toPx(), layoutDirection)
        clipRect(left = 0f, top = 0f, right = end, bottom = size.height) {
            // The cursor on a stretch with nothing on (a feed that stops): that gap is the lit tile.
            val gap = if (cursor == NO_CURSOR) null else cells.gapAt(cursor, hours.windowStart, hours.windowEnd)
            val isGap = gap != null && litGap(gap, end)
            var cell = cells.firstEndingAfter(hours.time(0f))
            var reached = if (cell > 0) cells.stop(cell - 1) else hours.windowStart
            while (cell < cells.size && hours.x(cells.start(cell)) < size.width) {
                nothing(reached, cells.start(cell), end, gap.takeIf { isGap })
                tile(cells, cell, channel, cursor)
                reached = cells.stop(cell)
                cell++
            }
            val until = if (cell < cells.size) cells.start(cell) else hours.windowEnd
            nothing(reached, until, end, gap.takeIf { isGap })
        }
    }

    /**
     * Nothing is on from [since] to [until]: said on what is seen of it, rather than a row that looks broken. [lit] is
     * the stretch under the cursor, drawn already.
     */
    private fun DrawScope.nothing(since: Long, until: Long, end: Float, lit: LongRange?) {
        if (lit != null && since < lit.last && until > lit.first) return
        val half = TILE_GAP.mpx.toPx() / 2f
        val from = tileFrom(hours.x(since) + half)
        val to = (hours.x(until) - half).coerceAtMost(end)
        // A few minutes between two programmes are no news.
        if (to - from <= LEAST_GAP.mpx.toPx()) return
        drawRoundRect(
            colors.ink.copy(alpha = PAST), Offset(from, 0f), Size(to - from, size.height),
            CornerRadius(CORNER.mpx.toPx()),
        )
        val pad = TILE_PAD.mpx.toPx()
        val label = look.texts.none.fitted(look.none, stepped(to - from - 2 * pad))
        drawText(label, colors.dim, Offset(from + pad, (size.height - label.size.height) / 2f))
    }

    private fun DrawScope.litGap(gap: LongRange, end: Float): Boolean {
        val half = TILE_GAP.mpx.toPx() / 2f
        val from = (hours.x(gap.first) + half).coerceAtLeast(0f)
        val to = (hours.x(gap.last) - half).coerceAtMost(end)
        if (to <= from) return false
        lit(from, to)
        val label = look.texts.none.whole(look.none)
        val at = Offset(from + TILE_PAD.mpx.toPx(), (size.height - label.size.height) / 2f)
        drawText(label, colors.litText, at)
        return true
    }

    /** The one bright tile, with the frame chosen in Appearance inside it. */
    private fun DrawScope.lit(from: Float, to: Float) {
        val corner = CornerRadius(CORNER.mpx.toPx())
        drawRoundRect(colors.litFill, Offset(from, 0f), Size(to - from, size.height), corner)
        val frame = look.frame ?: return
        val width = frame.width.toPx()
        val room = Size(to - from - width, size.height - width)
        if (room.width <= 0f) return
        val at = Offset(from + width / 2f, width / 2f)
        drawRoundRect(frame.color ?: colors.litText, at, room, corner, style = Stroke(width))
    }

    private fun DrawScope.tile(cells: GuideCells, cell: Int, channel: Long, cursor: Long) {
        val half = TILE_GAP.mpx.toPx() / 2f
        val to = hours.x(cells.stop(cell)) - half
        val from = tileFrom(hours.x(cells.start(cell)) + half)
        if (to <= from) return
        val programme = cells.programme(cell)
        val isLit = cursor != NO_CURSOR && cursor in programme.startMs until programme.stopMs
        val isPast = !isLit && programme.stopMs <= hours.now
        if (isLit) {
            lit(from, to)
        } else {
            val strength = if (isPast) PAST else if (hours.now >= programme.startMs) ON_NOW else TO_COME
            val corner = CornerRadius(CORNER.mpx.toPx())
            drawRoundRect(colors.ink.copy(alpha = strength), Offset(from, 0f), Size(to - from, size.height), corner)
        }
        val px = 1.mpx.toPx()
        // Text starts at the visible part of a tile that began before the timeline's left edge.
        if (to - from - TILE_SIDES * px > LEAST_TITLE * px) {
            // Under the cursor a title longer than what is seen of its tile runs, also where the tile goes off screen.
            val end = if (isLit) minOf(to, size.width) else to
            words(programme, channel, from + TILE_PAD * px, end - TILE_PAD * px, isLit)
        } else if (to - from > TILE_GAP * px) {
            dot((from + to) / 2f, isLit, isPast)
        }
    }

    /** A sliver of a programme says nothing readable, and drawn empty a run of them read as a broken row. */
    private fun DrawScope.dot(x: Float, isLit: Boolean, isPast: Boolean) {
        val color = when {
            isLit -> colors.litText.copy(alpha = LIT_DOT)
            isPast -> colors.dim.copy(alpha = PAST_DOT)
            else -> colors.dim.copy(alpha = DOT)
        }
        drawCircle(color, DOT_RADIUS * 1.mpx.toPx(), Offset(x, size.height / 2f))
    }

    /** Returns how much of the room it took: nothing where it does not fit. */
    private fun DrawScope.glyph(mark: OwnTVIcon, color: Color, from: Float, to: Float): Float {
        val side = TILE_ICON.mpx.toPx()
        if (from + side > to) return 0f
        drawStageGlyph(mark, color, Offset(from, (size.height - side) / 2f), side, filled = mark == OwnTVIcon.REC)
        return side + ICON_GAP.mpx.toPx()
    }

    private fun DrawScope.words(programme: EpgProgrammeEntity, channel: Long, from: Float, to: Float, isLit: Boolean) {
        val fade = if (!isLit && programme.stopMs <= hours.now) HALF else 1f
        var x = from
        if (marks.isRecorded(channel, programme.startMs)) {
            x += glyph(OwnTVIcon.REC, if (isLit) colors.litText else Color(REC_RED).copy(alpha = fade), x, to)
        }
        if (programme.startMs > hours.now && marks.isReminded(channel, programme.startMs)) {
            x += glyph(OwnTVIcon.BELL, if (isLit) colors.litText else colors.bell.copy(alpha = fade), x, to)
        }
        if (to - x <= LEAST_ROOM) return
        val whole = if (isLit) look.texts.title.whole(programme.title) else null
        if (whole != null && whole.size.width > to - x) {
            clock.isLong = true
            runningTitle(whole, x, to)
        } else {
            val title = whole ?: look.texts.title.fitted(programme.title, stepped(to - x))
            val color = if (isLit) colors.litText else colors.text.copy(alpha = fade)
            drawText(title, color, Offset(x, (size.height - title.size.height) / 2f))
        }
    }

    /** The lit title runs to its end and comes round again. */
    private fun DrawScope.runningTitle(title: TextLayoutResult, from: Float, to: Float) {
        val px = 1.mpx.toPx()
        val way = title.size.width + TITLE_GAP * px
        val shift = titleShift(clock.ms, way, TITLE_SPEED * px)
        val top = (size.height - title.size.height) / 2f
        clipRect(left = from, top = 0f, right = to, bottom = size.height) {
            drawText(title, colors.litText, Offset(from - shift, top))
            if (shift > 0f) drawText(title, colors.litText, Offset(from - shift + way, top))
        }
    }
}

/** Room for a cut title, by steps: with the hours moving every pixel of it would be another text to measure. */
private fun stepped(room: Float): Int = (room / ROOM_STEP).toInt() * ROOM_STEP

/** Rows and tiles have their corners barely softened, as everything on the TV. */
internal const val CORNER = 4
private const val TILE_GAP = 8
private const val TILE_BLEED = 40
private const val TILE_PAD = 16
private const val TILE_SIDES = 40
private const val TILE_ICON = 18
private const val ICON_GAP = 10
private const val LEAST_TITLE = 44
private const val LEAST_GAP = 84
private const val LEAST_ROOM = 4f
private const val ROOM_STEP = 8
private const val TO_COME = 0.11f
private const val ON_NOW = 0.15f
private const val PAST = 0.06f
private const val HALF = 0.5f
private const val DOT = 0.7f
private const val LIT_DOT = 0.62f
private const val PAST_DOT = 0.35f
private const val DOT_RADIUS = 2.5f
private const val TITLE_GAP = 60
private const val TITLE_SPEED = 60f
private const val READING_PAD = 6
private const val READING_ALPHA = 0.05f
private const val REC_RED = 0xFFFF5B5B
