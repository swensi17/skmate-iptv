package tv.own.owntv.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.core.theme.ThemeColours

/**
 * Design tokens of the Stage design.
 *
 * The design is drawn at 1920×1080 and is matched at the default UI Zoom of 90%. The TV runs
 * 320 dpi with a 1920×1080 override, so density = 2.0 × zoom = 1.8 px per dp there, and one
 * design pixel is 1 / 1.8 dp. Every value is then written in design pixels: an 84 px row
 * is `84.mpx`. At other zooms Stage scales with the setting like everything else.
 */
private const val DP_PER_MPX = 1f / 1.8f

/** A design pixel as dp (see the file comment). */
val Number.mpx: Dp get() = (toFloat() * DP_PER_MPX).dp

/** A design pixel as sp, so the user's font size still scales Stage type. */
val Number.mpxSp: TextUnit get() = (toFloat() * DP_PER_MPX).sp

/**
 * Stage's neutrals for one theme (`.mine` / `.mine.light`). Accent and on-accent stay the user's
 * own, from [OwnTVTheme.colors]; in light the focus ring is the accent too (see [stageAccent]).
 */
@Immutable
data class StagePalette(
    val isLight: Boolean,
    val text: Color,
    val muted: Color,
    val dim: Color,
    /** Idle text of menu items, sheet items and category rows (`--item`). */
    val itemText: Color,
    val menuItemText: Color,
    val tagText: Color,
    /** `--ink-rgb`: the base of every flat surface, used at the alphas the dark theme uses for white. */
    val ink: Color,
    /** `--page`: the page colour, also the gap between a focused item and its accent ring in light. */
    val page: Color,
    val glassTint: Color,
    val glassOff: Color,
    val ok: Color,
    val warn: Color,
    val danger: Color,
    /** `--body`: plots, descriptions and panel text. */
    val body: Color,
    /** `--navtxt`: idle rail labels. */
    val navText: Color,
    /** Title and second line of a focused FX row (on the accent sweep). */
    val fxText: Color,
    val fxLine: Color,
    /** `.scrim`: the wash behind a sheet or popup. */
    val scrim: Color,
    /** `--wash-rgb`: what a backdrop photo fades into. */
    val wash: Color,
    /** The tint of every drop shadow on the page; light shadows are a third as strong ([shadow]). */
    val shadowTint: Color,
    val shadowScale: Float,
    /** The chosen part of a segmented control. */
    val segmentOn: Color,
    /** A switch's knob when off. */
    val knobOff: Color,
    /** Key caps in the key hints. */
    val keycap: Color,
    /** The amber "score" chip (auto-match). */
    val chipWarnText: Color,
    val chipWarnFill: Color,
) {
    /** The one "idle control fill" everywhere: tools, search fields, segmented. */
    val controlFill: Color get() = ink.copy(alpha = 0.06f)

    /** A drop shadow of the dark theme's [alpha], in this palette. */
    fun shadow(alpha: Float): Color = shadowTint.copy(alpha = alpha * shadowScale)

    companion object {
        /** SkMate's dark theme: the neutral greys of TV-box interfaces, no tint. */
        val Dark = StagePalette(
            isLight = false,
            text = Color(0xFFF1F2F3),
            muted = Color(0xFFA9ADB2),
            dim = Color(0xFF6E7378),
            itemText = Color(0xFFD7DADD),
            menuItemText = Color(0xFFDDE0E3),
            tagText = Color(0xFFC9CDD1),
            ink = Color.White,
            // The side menu's grey (TvBoxMenuFill): the page and the panels on it read as one surface.
            page = Color(0xFF232629),
            glassTint = Color(0xFF1E2125),
            glassOff = Color(0xFF1E2125),
            ok = Color(0xFF7BE3A4),
            warn = Color(0xFFFFB86B),
            danger = Color(0xFFFF8A7A),
            body = Color(0xFFCBCFD3),
            navText = Color(0xFFC6CACE),
            fxText = Color.White,
            fxLine = Color(0xFFDADDE0),
            scrim = Color(4, 5, 6).copy(alpha = 0.55f),
            wash = Color(19, 22, 25),
            shadowTint = Color.Black,
            shadowScale = 1f,
            segmentOn = Color.White.copy(alpha = 0.13f),
            knobOff = Color(0xFFD0D3D6),
            keycap = Color.White.copy(alpha = 0.08f),
            chipWarnText = Color(0xFFFFD27A),
            chipWarnFill = Color(255, 200, 80).copy(alpha = 0.14f),
        )
        /** The dark theme on a true black page, for OLED screens: focus and selection stay as they are. */
        val Oled by lazy {
            Dark.copy(page = Color.Black, glassTint = Color.Black, glassOff = Color.Black, wash = Color.Black)
        }

        /** The dark theme on a coloured theme's ground, in its own two text colours. */
        fun coloured(theme: ThemeColours): StagePalette {
            val ground = Color(theme.ground)
            val ink = Color(theme.ink)
            val sub = Color(theme.sub)
            val panel = DarkGround.shifted(Dark.glassOff, ground)
            return Dark.copy(
                text = ink, itemText = lerp(ink, sub, SOFTER), menuItemText = lerp(ink, sub, SOFTER),
                tagText = lerp(ink, sub, SOFTER), body = lerp(ink, sub, SOFTER), navText = lerp(ink, sub, SOFTER),
                muted = sub, dim = lerp(ground, sub, DIMMER), fxText = ink, fxLine = lerp(ink, sub, SOFTER),
                page = ground, glassTint = panel, glassOff = panel, wash = ground,
            )
        }

        private const val SOFTER = 0.35f
        private const val DIMMER = 0.7f

        /** SkMate's light theme: the Family palette, cream paper and warm ink, flat, almost no shadow. */
        val Light = StagePalette(
            isLight = true,
            text = Color(0xFF121212),
            muted = Color(0xFF474645),
            dim = Color(0xFF7E7E7D),
            itemText = Color(0xFF343433),
            menuItemText = Color(0xFF343433),
            tagText = Color(0xFF474645),
            ink = Color(0xFF121212),
            page = Color(0xFFFBFAF9),
            glassTint = Color.White,
            glassOff = Color.White,
            ok = Color(0xFF00A862),
            warn = Color(0xFFD48F00),
            danger = Color(0xFFFF2B3A),
            body = Color(0xFF474645),
            navText = Color(0xFF7E7E7D),
            fxText = Color(0xFF121212),
            fxLine = Color(0xFF343433),
            scrim = Color(18, 18, 18).copy(alpha = 0.30f),
            wash = Color(251, 250, 249),
            shadowTint = Color.Black,
            shadowScale = 0.15f,
            segmentOn = Color.White,
            knobOff = Color.White,
            keycap = Color(0xFFF2F0ED),
            chipWarnText = Color(0xFFD48F00),
            chipWarnFill = Color(255, 187, 38).copy(alpha = 0.18f),
        )
    }
}

/** The palette of the resolved Theme, provided by [OwnTVTheme]. */
val LocalStagePalette = staticCompositionLocalOf { StagePalette.Dark }

/** Stage's neutrals, read from the current [StagePalette]. */
object StageColors {
    val Text: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.text
    val Muted: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.muted
    val Dim: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.dim
    val ItemText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.itemText
    val MenuItemText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.menuItemText
    val TagText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.tagText
    val ControlFill: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.controlFill
    val GlassOff: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.glassOff
    /** Rating chips are unchanged in light. */
    val RatingStar = Color(0xFFFFCC4D)
    /** `.ok`: "✓ Ready to watch". */
    val Ok: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.ok
    /** The amber of "⚠ Never" and the Never-backed-up card. */
    val Warn: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.warn
    /** `.danger`: Clear watch history, Clear log. */
    val Danger: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.danger
    val Body: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.body
    val NavText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.navText
    val FxText: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.fxText
    val FxLine: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.fxLine
    /** Flat surfaces: the dark theme's white, at the same alphas. */
    val Ink: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.ink
    val Scrim: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.scrim
    val Wash: Color @Composable @ReadOnlyComposable get() = LocalStagePalette.current.wash
}

/*
 * The player's chrome over video. Dark: white ink on black shades, exactly as before. Light: the text
 * colour on paper-white shades, a little stronger than the black ones so dark text reads over any picture.
 * Text drawn straight on the video with no panel behind it (status, subtitles) stays white in both.
 */

/** Text and icons of the player chrome. */
val hudInk: Color
    @Composable @ReadOnlyComposable
    get() = if (LocalStagePalette.current.isLight) LocalStagePalette.current.text else Color.White

/** A player panel or scrim of the dark theme's black [alpha]. */
@Composable
@ReadOnlyComposable
fun hudShade(alpha: Float): Color =
    if (LocalStagePalette.current.isLight) Color(244, 247, 245).copy(alpha = (alpha * 1.15f).coerceAtMost(0.92f)) else Color.Black.copy(alpha = alpha)

/** The accent on player chrome: dark keeps the brightened on-video accent, light uses the accent itself. */
val hudAccent: Color
    @Composable @ReadOnlyComposable
    get() = if (LocalStagePalette.current.isLight) OwnTVTheme.colors.primary else OwnTVTheme.colors.accentOnVideo
val hudOnAccent: Color
    @Composable @ReadOnlyComposable
    get() = if (LocalStagePalette.current.isLight) OwnTVTheme.colors.onPrimary else OwnTVTheme.colors.onAccentOnVideo

/** A one-off dark shade kept exactly as it is, with its [light] counterpart: dark stays pixel-identical. */
@Composable
@ReadOnlyComposable
fun stageTone(dark: Color, light: Color): Color = if (LocalStagePalette.current.isLight) light else dark

/** A drop shadow of the dark theme's [alpha] in the current palette (black → a soft green-grey in light). */
@Composable
@ReadOnlyComposable
fun stageShadow(alpha: Float): Color = LocalStagePalette.current.shadow(alpha)

/**
 * Corner radii, in design pixels. One corner for everything with a straight side; faces, dots, sliders, switches and
 * spinners are round and take a circle instead.
 */
object StageRadii {
    val Corner = 4.mpx
    val Sheet = Corner
    val Menu = Corner
    val Button = Corner
    val Row = Corner
    val Pill = Corner
    val Poster = Corner
    val SheetItem = Corner
    val Tool = Corner
    val MenuItem = Corner
    val Plate = Corner
    val Tag = Corner
}

/** [StageRadii.Corner] as the shape most of the app is cut to. */
val StageCornerShape = RoundedCornerShape(StageRadii.Corner)

/** The accent triple every Stage treatment is built from. */
data class StageAccent(val accent: Color, val onAccent: Color, val focus: Color)

val stageAccent: StageAccent
    @Composable
    @ReadOnlyComposable
    // In light the pale focus colour vanishes on white, so every ring is the accent itself.
    get() = LocalStageAccentOverride.current ?: OwnTVTheme.colors.let {
        StageAccent(it.primary, it.onPrimary, if (LocalStagePalette.current.isLight) it.primary else it.focusBorder)
    }

/** A part of the screen with colours of its own (the dark settings sheet) sets its accent here. */
val LocalStageAccentOverride = staticCompositionLocalOf<StageAccent?> { null }

/** Inside the settings sheet: focus is a light grey bar with dark text, as TV boxes draw it. */
val LocalInSettingsSheet = staticCompositionLocalOf { false }

/**
 * Stage type: a design size and weight in the user's main font (Plus Jakarta Sans by default).
 * Line height is left to the font, as the design's `line-height: normal` leaves it to the browser.
 */
@Composable
@ReadOnlyComposable
fun stageText(size: Number, weight: Int, letterSpacing: TextUnit = TextUnit.Unspecified) = TextStyle(
    fontFamily = LocalMainFontFamily.current,
    // Nothing smaller than this is readable from the couch.
    fontSize = size.toFloat().coerceAtLeast(SMALLEST_TEXT).mpxSp,
    fontWeight = FontWeight(weight),
    letterSpacing = letterSpacing,
)

private const val SMALLEST_TEXT = 16f

/** The app's and the system's font size together, never under 1: what fixed places for text grow by. */
@Composable
@ReadOnlyComposable
internal fun fontGrowth(): Float = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)

/** The width of a column of numbers or short marks: it grows with the font, so "100%" never wraps or is cut. */
@Composable
@ReadOnlyComposable
internal fun Number.textColumn(): Dp = (toFloat() * fontGrowth()).mpx

/**
 * A page's headline: big as drawn, so a larger font leaves it as it is. Growing too, it pushed the text and
 * the buttons under it out of their place.
 */
@Composable
@ReadOnlyComposable
internal fun headlineText(size: Number, weight: Int, letterSpacing: TextUnit = TextUnit.Unspecified) =
    stageText(size.toFloat() / fontGrowth(), weight, letterSpacing)

/** SkMate's brand blue. */
internal val SkMateBlue = Color(0xFF0086FC)

/**
 * The app's live colour (on-air tags, progress, the playing channel, focus rings): the user's chosen accent,
 * or the brand blue while the accent is the default near-black ink, which would vanish on the dark page.
 */
val liveAccent: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalLiveAccent.current ?: OwnTVTheme.colors.primary.liveColour()

/** An accent as the live colour: a grey has none of its own, so the brand blue stands in for it. */
internal fun Color.liveColour(): Color = if (isGrey()) SkMateBlue else this

/** The settings sheet's and the player lists' accent: the live colour, with the ink that reads on it. */
internal val sheetAccent: StageAccent
    @Composable
    @ReadOnlyComposable
    get() = liveAccent.let { StageAccent(it, it.plateInk(), Color.White) }

/** The default ink accent is black or white by theme: a grey, no colour of its own. */
fun Color.isGrey(): Boolean = maxOf(red, green, blue) - minOf(red, green, blue) < GREY_CHROMA

private const val GREY_CHROMA = 0.12f
