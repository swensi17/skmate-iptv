package tv.own.owntv.features.epg

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.R
import tv.own.owntv.features.live.ArchiveTagLook
import tv.own.owntv.features.live.RowParts
import tv.own.owntv.features.live.guidePartsFor
import tv.own.owntv.features.live.rememberArchiveTag
import tv.own.owntv.ui.components.logoSurfaceLuminance
import tv.own.owntv.ui.theme.FocusFrame
import tv.own.owntv.ui.theme.LocalFocusFrame
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.liveAccent
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/** The colours of the guide's rows. */
@Immutable
internal data class GuideColors(
    val ink: Color,
    val text: Color,
    val dim: Color,
    /** The chosen channel's number and name. */
    val chosen: Color,
    val bell: Color,
    val litFill: Color,
    val litText: Color,
    val logoFill: Color,
    /** How light the page under a logo is. */
    val surface: Float,
)

/** The guide's columns, and how much larger than usual their letters are. */
@Immutable
internal data class GuideColumns(
    val label: Dp,
    val hours: Dp,
    val number: Dp,
    val growth: Float = 1f,
    /** A phone upright: the logo says which channel it is, and the name only where there is none. */
    val isLogoOnly: Boolean = false,
)

/** All that the rows are drawn with, prepared once for all of them. */
internal class GuideLook(
    val colors: GuideColors,
    val columns: GuideColumns,
    val frame: FocusFrame?,
    val tag: ArchiveTagLook?,
    val texts: Texts,
    val none: String,
) {
    class Texts(
        val title: GuideTexts,
        val none: GuideTexts,
        val number: GuideTexts,
        val name: GuideTexts,
        val tag: GuideTexts?,
    )

    /** What the name of a channel with this many days of archive leaves free for its tag; null for no archive. */
    fun tagRoom(days: Int?): Dp = if (days == null) 0.mpx else tag?.room(days, GUIDE_NAME_END) ?: 0.mpx

    fun parts(tagRoom: Dp): RowParts = guidePartsFor(columns.label, columns.number, tagRoom, columns.growth)
}

@Composable
private fun guideColors(): GuideColors {
    val isLight = LocalStagePalette.current.isLight
    return GuideColors(
        ink = StageColors.Ink,
        text = StageColors.Text,
        dim = StageColors.Dim,
        chosen = liveAccent,
        bell = stageAccent.accent,
        litFill = if (isLight) Color(LIT_DARK) else Color.White,
        litText = if (isLight) Color.White else Color(LIT_INK),
        logoFill = StageColors.ControlFill,
        surface = logoSurfaceLuminance(),
    )
}

@Composable
internal fun rememberGuideLook(columns: GuideColumns): GuideLook {
    val colors = guideColors()
    val tag = rememberArchiveTag()
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val title = stageText(TILE_TITLE, BOLD).copy(textDirection = TextDirection.Content)
    val none = stageText(TILE_NONE, SEMI_BOLD)
    val number = stageText(NUMBER_TEXT, BOLD).copy(fontFeatureSettings = TABULAR)
    val name = stageText(NAME_TEXT, BOLD)
    val texts = remember(measurer, title, none, number, name, tag?.text) {
        GuideLook.Texts(
            title = GuideTexts(measurer, title),
            none = GuideTexts(measurer, none),
            number = GuideTexts(measurer, number),
            name = GuideTexts(measurer, name),
            tag = tag?.let { GuideTexts(measurer, it.text) },
        )
    }
    val frame = LocalFocusFrame.current
    val nothing = stringResource(R.string.content_epg_no_programme)
    return remember(colors, columns, frame, tag, texts, nothing) {
        GuideLook(colors, columns, frame, tag, texts, nothing)
    }
}

/** Where a row's parts are, in pixels. In Arabic the channels stand on the right, the hours go on as ever. */
@Immutable
internal data class GuidePlaces(val label: Float, val labelWidth: Float, val hours: Float, val hoursWidth: Float) {
    val isBack: Boolean get() = hours < label

    /** [from] the start of the channel's column, whichever side that is, for something [wide]. */
    fun fromStart(from: Float, wide: Float): Float = if (isBack) label + labelWidth - from - wide else label + from
}

@Composable
internal fun rememberGuidePlaces(columns: GuideColumns): GuidePlaces {
    val isBack = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    return remember(columns, isBack, density) {
        with(density) {
            val label = columns.label.toPx()
            val hours = columns.hours.toPx()
            if (isBack) GuidePlaces(hours, label, 0f, hours) else GuidePlaces(0f, label, label, hours)
        }
    }
}

private const val LIT_DARK = 0xFF1D2026
private const val LIT_INK = 0xFF121418
private const val TILE_TITLE = 22
private const val TILE_NONE = 20
private const val NUMBER_TEXT = 20
private const val NAME_TEXT = 21
private const val BOLD = 700
private const val SEMI_BOLD = 600
private const val TABULAR = "tnum"

/** From a name's end to the column's edge. */
internal const val GUIDE_NAME_END = 12
