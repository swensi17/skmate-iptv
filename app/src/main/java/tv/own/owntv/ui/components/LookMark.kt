package tv.own.owntv.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/** One solid block of a [LookMark], in units of its grid. */
internal class Block(val x: Float, val y: Float, val width: Float, val height: Float, val radius: Float)

/**
 * The marks of the switch of looks: solid blocks on the grid of 24, the same on every platform. Blocks and not paths:
 * the switch draws them again on every frame while its bubble moves.
 */
@Suppress("MagicNumber")
internal enum class LookMark(vararg val blocks: Block) {
    TILES(
        Block(3f, 3f, 8f, 8f, 2f), Block(13f, 3f, 8f, 8f, 2f),
        Block(3f, 13f, 8f, 8f, 2f), Block(13f, 13f, 8f, 8f, 2f),
    ),
    LIST(
        Block(3f, 4f, 4f, 4f, 1.5f), Block(9f, 4.75f, 12f, 2.5f, 1.25f),
        Block(3f, 10f, 4f, 4f, 1.5f), Block(9f, 10.75f, 12f, 2.5f, 1.25f),
        Block(3f, 16f, 4f, 4f, 1.5f), Block(9f, 16.75f, 12f, 2.5f, 1.25f),
    ),
    COLUMNS(Block(3f, 3f, 5f, 18f, 2f), Block(9.5f, 3f, 5f, 18f, 2f), Block(16f, 3f, 5f, 18f, 2f)),

    /** The programme by the hours. */
    HOURS(
        Block(3f, 4f, 11f, 4f, 1.5f), Block(16f, 4f, 5f, 4f, 1.5f),
        Block(3f, 10f, 5f, 4f, 1.5f), Block(10f, 10f, 11f, 4f, 1.5f),
        Block(3f, 16f, 9f, 4f, 1.5f), Block(14f, 16f, 7f, 4f, 1.5f),
    ),
}

/** [mark] in a square of [side] pixels at [at]. */
internal fun DrawScope.drawLookMark(mark: LookMark, ink: Color, at: Offset, side: Float) {
    val unit = side / LOOK_GRID
    for (block in mark.blocks) {
        drawRoundRect(
            ink,
            topLeft = at + Offset(block.x * unit, block.y * unit),
            size = Size(block.width * unit, block.height * unit),
            cornerRadius = CornerRadius(block.radius * unit),
        )
    }
}

internal const val LOOK_GRID = 24f
