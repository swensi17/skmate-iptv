package tv.own.owntv.features.epg

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.live.ArchiveTagLook
import tv.own.owntv.ui.components.LogoPicture
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.drawStageGlyph
import tv.own.owntv.ui.components.marqueeMs
import tv.own.owntv.ui.theme.mpx

/** Draws a channel in its column of the guide: the number, the logo, the name and the archive's mark. */
internal class GuideChannelPainter(
    private val look: GuideLook,
    private val places: GuidePlaces,
    private val number: (Int, ChannelEntity) -> String,
    private val clock: GuideClock,
) {
    private val colors = look.colors
    private val logoShape = Path()
    private var logoShapeAt = Offset.Unspecified

    fun DrawScope.label(slot: GuideSlot, channel: ChannelEntity, isLit: Boolean) {
        if (look.columns.isLogoOnly) return badge(slot, isLit)
        val room = look.tagRoom(channel.catchupDays.takeIf { channel.catchup })
        val parts = look.parts(room)
        val ink = if (isLit) colors.chosen else colors.text
        var from = LABEL_START.mpx.toPx()
        val gap = LABEL_GAP.mpx.toPx()
        var tall = 0f
        if (parts.number) {
            val line = look.texts.number.whole(number(slot.row, channel))
            middle(line, from, if (isLit) colors.chosen else colors.dim)
            tall = line.size.height.toFloat()
            from += look.columns.number.toPx() + gap
        }
        if (parts.logo) {
            val box = Size(LOGO_W.mpx.toPx(), LOGO_H.mpx.toPx())
            logo(slot.logo, Offset(places.fromStart(from, box.width), (size.height - box.height) / 2f), box)
            tall = maxOf(tall, box.height)
            from += box.width + gap + LOGO_AFTER.mpx.toPx() + gap
        }
        val end = places.labelWidth - GUIDE_NAME_END.mpx.toPx()
        val height = name(slot.name, from, end - from - room.toPx(), ink, isLit)
        if (channel.catchup) look.tag?.let { archive(it, channel.catchupDays, maxOf(tall, height)) }
    }

    private fun DrawScope.badge(slot: GuideSlot, isLit: Boolean) {
        val from = LABEL_START.mpx.toPx()
        val logo = slot.logo
        if (logo != null && logo.painter == null) {
            name(slot.name, from, places.labelWidth - 2 * from, if (isLit) colors.chosen else colors.text, isLit)
            return
        }
        val box = Size(places.labelWidth - 2 * from, LOGO_H.mpx.toPx())
        logo(logo, Offset(places.fromStart(from, box.width), (size.height - box.height) / 2f), box)
    }

    private fun DrawScope.middle(line: TextLayoutResult, from: Float, color: Color) = drawText(
        line, color, Offset(places.fromStart(from, line.size.width.toFloat()), (size.height - line.size.height) / 2f),
    )

    /** Under the cursor a name cut short goes round twice and stands with its "…" again. Returns its height. */
    private fun DrawScope.name(name: String, from: Float, room: Float, color: Color, isLit: Boolean): Float {
        if (room < 1f) return 0f
        val whole = look.texts.name.whole(name)
        val isCut = whole.size.width > room
        val over = if (isLit && isCut) marqueeMs(room.toInt(), whole.size.width, NAME_SPEED.toPx(), NAME_PASSES) else 0L
        // Asked for the time only by the one line that runs: the rest are not drawn anew on its every step.
        if (over > 0L && clock.ms < over) {
            clock.isLong = true
            runningName(whole, from, room, color)
        } else {
            middle(if (isCut) look.texts.name.fitted(name, room.toInt()) else whole, from, color)
        }
        return whole.size.height.toFloat()
    }

    private fun DrawScope.runningName(line: TextLayoutResult, from: Float, room: Float, color: Color) {
        val way = line.size.width + room * NAME_SPACING
        val shift = nameShift(clock.ms, way, NAME_SPEED.toPx())
        val left = places.fromStart(from, room)
        val top = (size.height - line.size.height) / 2f
        clipRect(left, 0f, left + room, size.height) {
            // In Arabic a line begins at its right end and goes to the right.
            val start = if (places.isBack) left + room - line.size.width + shift else left - shift
            drawText(line, color, Offset(start, top))
            if (shift > 0f) drawText(line, color, Offset(if (places.isBack) start - way else start + way, top))
        }
    }

    private fun DrawScope.logo(logo: LogoPicture?, at: Offset, box: Size) {
        val corner = CornerRadius(CORNER.mpx.toPx())
        val painter = logo?.painter
        if (painter == null) {
            // On its way: a soft grey place, so the row never pops from empty to full. None at all: the TV mark.
            val fill = if (logo == null) colors.text.copy(alpha = LOGO_WAIT_ALPHA) else colors.logoFill
            drawRoundRect(fill, at, box, corner)
            if (logo != null) {
                val side = box.height * MARK_SHARE
                val mark = Offset(at.x + (box.width - side) / 2f, at.y + (box.height - side) / 2f)
                drawStageGlyph(OwnTVIcon.LIVE_TV, colors.dim, mark, side)
            }
            return
        }
        logo.plate(colors.surface)?.let { drawRoundRect(it, at, box, corner) }
        val own = painter.intrinsicSize.takeIf { it.isSpecified && it.width > 0f && it.height > 0f } ?: box
        val scale = minOf(box.width / own.width, box.height / own.height)
        val shown = Size(own.width * scale, own.height * scale)
        clipPath(logoPath(at, box, corner)) {
            translate(at.x + (box.width - shown.width) / 2f, at.y + (box.height - shown.height) / 2f) {
                with(painter) { draw(shown) }
            }
        }
    }

    /** The same in every row, so it is made once. */
    private fun logoPath(at: Offset, box: Size, corner: CornerRadius): Path {
        if (at != logoShapeAt) {
            logoShapeAt = at
            logoShape.reset()
            logoShape.addRoundRect(RoundRect(at.x, at.y, at.x + box.width, at.y + box.height, corner))
        }
        return logoShape
    }

    /** The archive's mark, on the end of the channel's column and level with the top of what stands in it. */
    private fun DrawScope.archive(tag: ArchiveTagLook, days: Int, tall: Float) {
        val label = tag.label(days)?.let { look.texts.tag?.whole(it) }
        val icon = tag.clock?.toPx() ?: 0f
        val gap = if (label != null && tag.clock != null) ArchiveTagLook.Gap.toPx() else 0f
        val wide = ArchiveTagLook.Side.toPx() * 2 + icon + gap + (label?.size?.width ?: 0)
        val high = ArchiveTagLook.Foot.toPx() * 2 + maxOf(icon, label?.size?.height?.toFloat() ?: 0f)
        val from = places.labelWidth - wide
        val at = Offset(places.fromStart(from, wide), (size.height - tall) / 2f)
        val round = CornerRadius(ArchiveTagLook.Corner.toPx())
        val none = CornerRadius.Zero
        val plate = Path().apply {
            addRoundRect(
                RoundRect(
                    at.x, at.y, at.x + wide, at.y + high,
                    topLeftCornerRadius = if (places.isBack) round else none,
                    topRightCornerRadius = if (places.isBack) none else round,
                    bottomRightCornerRadius = if (places.isBack) round else none,
                    bottomLeftCornerRadius = if (places.isBack) none else round,
                ),
            )
        }
        drawPath(plate, tag.plate)
        var x = from + ArchiveTagLook.Side.toPx()
        if (tag.clock != null) {
            val top = Offset(places.fromStart(x, icon), at.y + (high - icon) / 2f)
            drawStageGlyph(OwnTVIcon.HISTORY, tag.ink, top, icon)
            x += icon + gap
        }
        if (label != null) {
            val width = label.size.width.toFloat()
            drawText(label, tag.ink, Offset(places.fromStart(x, width), at.y + (high - label.size.height) / 2f))
        }
    }
}

private const val LABEL_START = 8
private const val LABEL_GAP = 12
private const val LOGO_W = 64
private const val LOGO_H = 44
private const val LOGO_AFTER = 2
private const val LOGO_WAIT_ALPHA = 0.06f

/** How much of the logo's height the TV mark fills when a channel has none. */
private const val MARK_SHARE = 0.78f

/** As the names of the other lists run. */
private const val NAME_PASSES = 2
private const val NAME_SPACING = 1f / 3f
private val NAME_SPEED = 30.dp
