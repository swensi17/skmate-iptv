package tv.own.owntv.ui.stage

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.focusMarquee
import tv.own.owntv.ui.components.marqueeOverflow
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.stage.PartText as Text
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/**
 * The eyebrow a popup shows when it gives none of its own: none, unless a screen provides one.
 */
val LocalPopupEyebrow = staticCompositionLocalOf<String?> { null }

/**
 * The Stage popup: the wash over the screen, one glass panel (radius 30, padding
 * 30) with the eyebrow 15/800, the title 38/800 and a muted 18 px text, then [content], then [buttons]
 * at the bottom right. Drawn in design pixels; the host applies Popup size and popup font size. While the TV keyboard is up the panel moves to the top and is capped to the room above the
 * keys, so the field being typed in stays visible. Focus never leaves it; Back closes it.
 *
 * [scroll] = false when [content] holds its own LazyColumn (give it `weight(1f, fill = false)`).
 */
@Composable
fun StagePopup(
    onDismiss: () -> Unit,
    title: String?,
    modifier: Modifier = Modifier,
    eyebrow: String? = LocalPopupEyebrow.current,
    /** The eyebrow in accent ("✦ Auto-match EPG · 41 channels matched"), with an optional glyph. */
    eyebrowAccent: Boolean = false,
    eyebrowIcon: OwnTVIcon? = null,
    body: String? = null,
    width: Dp = 880.mpx,
    scroll: Boolean = true,
    dismissOnBackPress: Boolean = true,
    buttons: (@Composable RowScope.() -> Unit)? = null,
    /** An arrow before the title, for a finger or a mouse; a remote's Back does the same. */
    back: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    OwnTVPopup(onDismissRequest = onDismiss, dismissOnBackPress = dismissOnBackPress, stageLayout = true) {
        val ime = LocalTvImeMetrics.current
        val density = LocalDensity.current
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(StageColors.Scrim)
                // A tablet's bar of apps lies over the window: the buttons at the foot went under it.
                .windowInsetsPadding(WindowInsets.navigationBars)
                // A tap or click anywhere outside the panel closes it, like Back (mouse, touch, emulator).
                .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
                .trapAllFocusExit()
                .focusGroup(),
            contentAlignment = if (ime.visible) Alignment.TopCenter else Alignment.Center,
        ) {
            val edge = 40.mpx
            // Room above the keyboard, less a gap; the whole height when it is down.
            val room = if (ime.visible) with(density) { ime.keyboardTopPx.toDp() } - edge - 24.mpx else maxHeight - edge * 2
            Column(
                modifier
                    .padding(top = if (ime.visible) edge else 0.mpx)
                    .width(width.coerceAtMost(maxWidth - edge * 2))
                    .heightIn(max = room.coerceAtLeast(120.mpx))
                    .then(if (tv.own.owntv.features.shell.TvBoxNav) Modifier.solidCard(4.mpx) else Modifier.stageGlass(4.mpx, overContent = true))
                    // Taps on the panel itself stay on it instead of reaching the closing backdrop.
                    .pointerInput(Unit) { detectTapGestures { } }
                    .then(if (scroll) Modifier.listScroll(rememberScrollState()) else Modifier)
                    // Close to the sides, so the rows get the width; the heading lines up with their text.
                    // Without buttons the last row is the foot: no empty band left under it.
                    .padding(start = POPUP_SIDE_PADDING.mpx, end = POPUP_SIDE_PADDING.mpx, top = 30.mpx, bottom = (POPUP_SIDE_PADDING + POPUP_TEXT_STEP).mpx),
            ) {
                // A column, not a box: the heading is several lines stacked one under another.
                Row(Modifier.padding(horizontal = 18.mpx), horizontalArrangement = Arrangement.spacedBy(18.mpx)) {
                    back?.invoke()
                    Column(Modifier.weight(1f).padding(top = if (back != null) BACK_TITLE_STEP.mpx else 0.mpx)) {
                        StagePopupHeading(title, eyebrow, eyebrowAccent, eyebrowIcon, body)
                    }
                }
                // Text given no style of its own reads as the popup's body text. Rows reach past the side padding
                // to the card's edges, their text on the heading's line, as in the settings sheet.
                // Plain text in a popup starts on the title's line ([SHEET_TEXT_INSET] from the card's edge); rows
                // still reach the card's edges, bleeding past that inset as well as the side padding.
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalSheetEditorInset provides (POPUP_SIDE_PADDING + POPUP_TEXT_STEP).mpx,
                ) {
                    // A list that scrolls itself takes what is left after the buttons, never their place.
                    val held = if (scroll) Modifier else Modifier.weight(1f, fill = false)
                    Column(held.padding(horizontal = POPUP_TEXT_STEP.mpx)) {
                        androidx.tv.material3.ProvideTextStyle(stageText(19, 500)) { content() }
                    }
                }
                if (buttons != null) {
                    // Long labels or a large font: the buttons go on to a second line instead of being cut off.
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.fillMaxWidth().padding(top = 24.mpx, start = 18.mpx, end = 18.mpx),
                        horizontalArrangement = Arrangement.spacedBy(14.mpx, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(10.mpx),
                    ) { buttons() }
                }
            }
        }
    }
}

/** The arrow of a popup's `back`: the same square, in the same corner of every window. */
@Suppress("FunctionNaming")
@Composable
fun StagePopupBack(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.common_back)
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    StageButton(
        null, onClick = onClick, icon = OwnTVIcon.BACK, round = true, height = BACK_SIZE.mpx, textSize = BACK_GLYPH,
        modifier = modifier.semantics { contentDescription = label }.graphicsLayer { scaleX = if (rtl) -1f else 1f },
    )
}

/**
 * A Stage question with two answers: [title], [body], then Cancel and [confirm] (tinted) at the bottom
 * right. Focus starts on Cancel when [focusCancel] — for anything a mis-press must not trigger.
 */
@Composable
fun StageConfirm(
    title: String,
    body: String?,
    confirm: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    cancel: String = androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.common_cancel),
    focusCancel: Boolean = false,
    eyebrow: String? = LocalPopupEyebrow.current,
    width: Dp = 760.mpx,
    /** What Back does, when it is not the same as [cancel] (the resume prompt: Back closes, Start over restarts). */
    onBack: () -> Unit = onCancel,
) {
    val first = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
    StagePopup(
        onDismiss = onBack, title = title, body = body, eyebrow = eyebrow, width = width,
        buttons = {
            StageButton(cancel, onClick = onCancel, height = 56.mpx, textSize = 19, modifier = if (focusCancel) Modifier.focusRequester(first) else Modifier)
            StageButton(confirm, onClick = onConfirm, height = 56.mpx, textSize = 19, tinted = true, modifier = if (focusCancel) Modifier else Modifier.focusRequester(first))
        },
    )
}

/** A Stage message with one answer: [title], [body] and a tinted [ok] (OK by default) at the bottom right. */
@Composable
fun StageNotice(
    title: String,
    body: String?,
    onDismiss: () -> Unit,
    ok: String = androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.common_ok),
    eyebrow: String? = LocalPopupEyebrow.current,
) {
    val first = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
    StagePopup(
        onDismiss = onDismiss, title = title, body = body, eyebrow = eyebrow, width = 760.mpx,
        buttons = { StageButton(ok, onClick = onDismiss, height = 56.mpx, textSize = 19, tinted = true, modifier = Modifier.focusRequester(first)) },
    )
}

@Composable
private fun StagePopupHeading(title: String?, eyebrow: String?, accent: Boolean, icon: OwnTVIcon?, body: String?) {
    val a = stageAccent
    if (eyebrow != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) OwnTVIcon(
                icon, if (accent) a.accent else StageColors.Dim, Modifier.size(textIcon(20.mpx)),
            )
            Text(
                eyebrow,
                style = if (accent) stageText(19, 700) else stageText(15, 800, 0.12.em),
                color = if (accent) a.accent else StageColors.Dim,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (title != null) {
        Text(
            title, style = stageText(38, 800, (-0.5).mpxSp), color = StageColors.Text,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = if (eyebrow != null) 6.mpx else 0.mpx),
        )
    }
    if (body != null) {
        Text(
            body, style = stageText(18, 400).copy(lineHeight = (18 * 1.45f).mpxSp), color = StageColors.Muted,
            modifier = Modifier.padding(top = 10.mpx),
        )
    }
    if (title != null || body != null || eyebrow != null) Box(Modifier.height(20.mpx))
}

/**
 * The side padding of the settings sheet's editor, or of a popup, around a list of choices: such a row reaches
 * past it with [sheetBleed], so its focus bar runs from edge to edge as the sheet's own rows do. Zero elsewhere.
 */
val LocalSheetEditorInset = androidx.compose.runtime.compositionLocalOf { 0.mpx }

/** Past the sheet editor's side padding ([LocalSheetEditorInset]); unchanged anywhere else. */
@Composable
fun Modifier.sheetBleed(): Modifier {
    val inset = LocalSheetEditorInset.current
    if (inset <= 0.mpx) return this
    return layout { measurable, constraints ->
        val extra = (inset * 2).roundToPx()
        val wide = constraints.maxWidth + extra
        val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
    }
}

/**
 * The rows already span their panel from edge to edge (a strip flush with the screen's edge, where reaching
 * past a padding would put them off screen): their text starts [SHEET_TEXT_INSET] in, as the settings rows'.
 */
val LocalEdgeToEdgeRows = androidx.compose.runtime.compositionLocalOf { false }

/** Where a row's text starts from the sheet's edge once it reaches it: the settings rows' inset. */
const val SHEET_TEXT_INSET = 30

/** The arrow before a popup's title, and how far down the title goes to stand at its middle. */
private const val BACK_SIZE = 56
private const val BACK_GLYPH = 28
private const val BACK_TITLE_STEP = 5

/** A popup's side padding; its heading starts [SHEET_TEXT_INSET] in, on its rows' line. */
private const val POPUP_SIDE_PADDING = 12

/** From the side padding to the title's line: 12 + 18 = [SHEET_TEXT_INSET]. */
private const val POPUP_TEXT_STEP = 18

/**
 * `.opt`: a popup row — [leading] (a radio, a check or an icon), a 25/600 title over an optional 19 px
 * muted line, then an optional accent [value] with ›; 96 high with a line, 84 without, as tall as a
 * settings row; focused = FX, and a title too long for the row scrolls while focused.
 */
@Composable
fun StagePopupOption(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    /** The title in the danger colour ("Delete"). */
    danger: Boolean = false,
    /** The title in accent while idle: the chosen row of a list without radios. */
    chosen: Boolean = false,
    leading: (@Composable RowScope.(focused: Boolean) -> Unit)? = null,
    trailing: (@Composable RowScope.(focused: Boolean) -> Unit)? = null,
) {
    val a = stageAccent
    val bled = LocalSheetEditorInset.current > 0.mpx
    StageSurface(
        onClick = onClick,
        radius = 4.mpx,
        modifier = modifier.sheetBleed().fillMaxWidth()
            .heightIn(min = if (subtitle != null) OPTION_LINED_HEIGHT.mpx else OPTION_HEIGHT.mpx)
            .alpha(if (enabled) 1f else 0.45f),
        focusStyle = StageFocus.FX,
        enabled = enabled,
        onLongClick = onLongClick,
    ) { focused ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (bled) SHEET_TEXT_INSET.mpx else 24.mpx, vertical = 10.mpx),
            horizontalArrangement = Arrangement.spacedBy(18.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke(this, focused)
            Column(Modifier.weight(1f)) {
                Text(
                    title, style = stageText(OPTION_TITLE_SIZE, 600),
                    color = when {
                        danger -> StageColors.Danger
                        chosen && !focused -> a.accent
                        else -> StageColors.Text
                    },
                    maxLines = 1, overflow = marqueeOverflow(focused),
                    modifier = Modifier.focusMarquee(focused),
                )
                if (subtitle != null) {
                    Text(
                        subtitle, style = stageText(OPTION_LINE_SIZE, 500), color = StageColors.Muted,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (value != null) {
                val valueColor = if (focused) tv.own.owntv.ui.theme.liveAccent else a.accent
                Text(
                    "$value ›", style = stageText(18, 700), color = valueColor,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            trailing?.invoke(this, focused)
        }
    }
}

/**
 * The single-choice marker: a check on the chosen row (accent; white on the focused row) and nothing on
 * the others, as Android TV's own lists do. It goes at the row's end (the option's trailing slot); the
 * same 24 px slot either way, so the row's right edge stays even.
 */
@Composable
fun StagePopupRadio(on: Boolean, focused: Boolean) {
    val a = stageAccent
    Box(Modifier.size(textIcon(24.mpx)), contentAlignment = Alignment.Center) {
        // Blue (SkMate's link blue) on a light page; white only over a dark focused row.
        val light = tv.own.owntv.ui.theme.LocalStagePalette.current.isLight
        val tint = when {
            light -> tv.own.owntv.ui.theme.liveAccent
            focused -> Color.White
            else -> a.accent
        }
        if (on) tv.own.owntv.ui.components.OwnTVIcon(
            tv.own.owntv.ui.components.OwnTVIcon.CHECK, tint, Modifier.size(textIcon(24.mpx)),
        )
    }
}

/** A tick box for multi-select rows: 24 px, a 2 px dim ring; ticked = accent fill with a tick (white fill on the focused row). */
@Composable
fun StagePopupCheck(on: Boolean, focused: Boolean) {
    val a = stageAccent
    val fill = if (focused) Color.White else a.accent
    val dim = StageColors.Dim
    Box(
        Modifier.size(textIcon(24.mpx)).drawBehind {
            val r = 7.mpx.toPx()
            if (on) drawRoundRect(fill, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
            else drawRoundRect(dim, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r), style = androidx.compose.ui.graphics.drawscope.Stroke(2.mpx.toPx()))
        },
        contentAlignment = Alignment.Center,
    ) {
        if (on) OwnTVIcon(OwnTVIcon.CHECK, if (focused) a.accent else a.onAccent, Modifier.size(textIcon(17.mpx)))
    }
}

/** A popup row's icon, 21 px in text colour, as the Navigation popup draws them. */
@Composable
fun StagePopupIcon(icon: OwnTVIcon, tint: Color = StageColors.Text) {
    OwnTVIcon(icon, tint, Modifier.size(textIcon(21.mpx)))
}

/** The 1 px line between a popup's parts. */
@Composable
fun StagePopupDivider() {
    Box(Modifier.padding(vertical = 18.mpx).fillMaxWidth().height(1.mpx).background(StageColors.Ink.copy(alpha = 0.10f)))
}

/** A dim group label inside a popup ("PRESETS", "HEX CODE"). Passed in capitals; see [StageGroupLabel]. */
@Composable
fun StagePopupLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = stageText(14, 800, 0.12.em), color = StageColors.Dim,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(top = 6.mpx, bottom = 10.mpx),
    )
}

/**
 * A button inside a popup's content: the main action ([primary]) on accent 20% in accent text, the
 * others on white 8% in text colour, radius 14; focused = the FILLED treatment (accent fill, focus
 * ring, glow). Disabled at 45%.
 */
@Composable
fun StagePopupButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    icon: OwnTVIcon? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    // Denser (tighter padding + smaller icon) for space-constrained popups like the storage picker.
    compact: Boolean = false,
) {
    // One look in every popup, no accent colour: the main button white with dark text, the others grey; the
    // focused one fully white and a little larger, so where focus is never depends on which button it is.
    val light = tv.own.owntv.ui.theme.LocalStagePalette.current.isLight
    // TV-box look: square, as the buttons and rows in Settings.
    val radius = TV_BUTTON_RADIUS
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(radius)
    StageSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        radius = radius,
        enabled = enabled,
        focusStyle = StageFocus.NONE,
        modifier = modifier.then(if (enabled) Modifier else Modifier.alpha(0.45f)),
        contentAlignment = Alignment.Center,
    ) { focused ->
        val (fill, content) = popupButtonColors(light, primary, focused)
        Row(
            modifier = Modifier
                .graphicsLayer { val k = if (focused) FOCUSED_SCALE else 1f; scaleX = k; scaleY = k }
                .background(fill, shape)
                .chosenFocusRing(focused, radius)
                .padding(horizontal = if (compact) 13.dp else 22.dp, vertical = if (compact) 6.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
        ) {
            if (icon != null) OwnTVIcon(
                icon = icon, tint = content, filled = true,
                modifier = Modifier.size(textIcon(if (compact) 14.dp else 20.dp)),
            )
            Text(
                text = label,
                style = (if (compact) tv.own.owntv.ui.theme.stageText(16, 700) else tv.own.owntv.ui.theme.stageText(19, 700))
                    .copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** A popup button's fill and text: white (ink on a light page) when focused, a softer one for the main button. */
@Composable
private fun popupButtonColors(light: Boolean, primary: Boolean, focused: Boolean): Pair<Color, Color> {
    val strong = if (light) PopupButtonInk else Color.White
    val onStrong = if (light) Color.White else PopupButtonInk
    return when {
        focused -> strong to onStrong
        primary -> strong.copy(alpha = PRIMARY_IDLE_ALPHA) to onStrong
        else -> StageColors.Text.copy(alpha = SECONDARY_FILL_ALPHA) to StageColors.Text
    }
}

/** The popup buttons' dark ink (the main button's text, or its fill on a light page). */
private val PopupButtonInk = Color(POPUP_BUTTON_INK)
private const val POPUP_BUTTON_INK = 0xFF16181B
private const val PRIMARY_IDLE_ALPHA = 0.86f
private const val SECONDARY_FILL_ALPHA = 0.12f
private const val FOCUSED_SCALE = 1.06f

/** A popup row is as tall and its title as large as a settings row in the sheet. */
private const val OPTION_HEIGHT = 84
private const val OPTION_LINED_HEIGHT = 96
private const val OPTION_TITLE_SIZE = 25
private const val OPTION_LINE_SIZE = 19
