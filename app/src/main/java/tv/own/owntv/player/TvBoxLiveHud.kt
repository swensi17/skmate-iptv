package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.core.uispec.ControlLook
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StepRow
import tv.own.owntv.ui.stage.chosenFocusRing
import tv.own.owntv.ui.stage.textIcon
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** One button of the TV-box player's action row: what it says, its icon and what it does. */
internal data class TvBoxAction(
    val label: String,
    val icon: OwnTVIcon,
    val onClick: () -> Unit,
    val active: Boolean = false,
    /** The tile's name in the UI spec (a `PlayerTile` name); empty for rows the spec does not cover. */
    val id: String = "",
)

/**
 * The TV-box player's second step (▼ again under the channel info): one even row of tools, each a glyph over
 * its caption, standing straight on the shade with no box around it. Focus is a white disc under the glyph
 * and a bolder caption, the way a TV's own menus show it.
 */
@Composable
internal fun TvBoxActionRow(
    standard: List<TvBoxAction>,
    firstFocus: FocusRequester,
    modifier: Modifier = Modifier,
    /** A film's tiles, already in their order: the look the spec gives the film's bar instead of the channels'. */
    film: tv.own.owntv.core.uispec.FilmBarSpec? = null,
) {
    // An assistant's UI spec may reorder, hide and restyle the tiles; with none the row is exactly as it always was.
    val spec by org.koin.compose.koinInject<tv.own.owntv.core.uispec.UiSpecStore>().spec.collectAsStateWithLifecycle()
    val live = spec.player.live
    val bar = film?.look ?: live.look
    val byId = standard.associateBy { it.id }
    val asGiven = film != null || standard.any { it.id.isEmpty() }
    val actions = if (asGiven) standard else live.arrange(standard.map { it.id }).mapNotNull { byId[it] }
    val ink = bar.ink.asColor() ?: Color.White
    val accent = bar.accent.asColor() ?: Color.White
    val onAccent = if (bar.accent == null) Color(0xFF16181D) else accent.readableInk()
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val narrow = tilesOverflow(actions.size, (bar.tileWidth ?: TILE_LEAST).mpx)
    val tileWidth = bar.tileWidth ?: TILE_NARROW.takeIf { narrow }
    // The tiles touch, thin lines between them; none at the side of the white one.
    val isJoined = bar.tileWidth == null
    var held by remember { mutableIntStateOf(-1) }
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth().onFocusChanged { if (!it.hasFocus) held = -1 }.runsSideways(narrow),
        horizontalArrangement = if (isJoined) Arrangement.Start else Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Top,
    ) {
        actions.forEachIndexed { i, action ->
            val hasEdge = isJoined && i > 0
            val interaction = remember { MutableInteractionSource() }
            val focused = interaction.collectIsFocusedAsState().value
            // OK acts on release, and only for a press that also went down here: the release of the OK
            // that opened the controls, or of one held on the row above, must not toggle a tile.
            var okDown by remember { mutableStateOf(false) }
            val look = if (film == null) live.lookOf(action.id) else film.controls[action.id] ?: ControlLook()
            val scale = (look.scalePercent ?: FULL) / FULL.toFloat()
            val own = look.tint.asColor()
            val tint = when {
                focused -> onAccent
                // A favourite is told by its whole heart, not by a colour.
                action.active && action.icon == OwnTVIcon.FAVORITE -> own ?: ink
                action.active -> own ?: if (bar.accent != null) accent else tv.own.owntv.ui.theme.liveAccent
                else -> own ?: ink
            }
            val disc = (DISC_DP * scale).mpx
            val shape = when (bar.shape) {
                null, "SQUARE" -> RoundedCornerShape(StageRadii.Tool)
                "ROUNDED" -> RoundedCornerShape((bar.radius ?: ROUNDED_DP).mpx)
                else -> androidx.compose.foundation.shape.CircleShape
            }
            val idle = bar.tileFill.asColor()?.copy(alpha = (bar.tileFillAlpha ?: FULL) / FULL.toFloat()) ?: Color.Transparent
            Column(
                Modifier
                    .then(if (tileWidth != null) Modifier.width(tileWidth.mpx) else Modifier.weight(1f))
                    .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier)
                    .onKeyEvent { e ->
                        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                        if (ok && e.type == KeyEventType.KeyDown) {
                            if (e.nativeKeyEvent.repeatCount == 0) okDown = true
                            true
                        } else if (ok && e.type == KeyEventType.KeyUp) {
                            if (okDown) { okDown = false; action.onClick() }
                            true
                        } else {
                            // The row's ends are walls: ◀ on the first tile and ▶ on the last stay put
                            // instead of escaping to the channel list or history behind the player.
                            e.type == KeyEventType.KeyDown &&
                                leavesRow(e.key, first = i == 0, last = i == actions.lastIndex, direction)
                        }
                    }
                    .onFocusChanged { if (it.isFocused) held = i }
                    .focusable(interactionSource = interaction)
                    .pointerPress(action.onClick)
                    .then(if (hasEdge && held != i && held != i - 1) Modifier.tileEdge() else Modifier)
                    .background(if (focused) accent else idle, shape)
                    .chosenFocusRing(focused, StageRadii.Tool)
                    .padding(top = 12.mpx, bottom = 14.mpx),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.mpx),
            ) {
                Box(
                    Modifier.size(disc),
                    contentAlignment = Alignment.Center,
                ) {
                    val glyph = look.glyph
                    val iconSize = (ICON_DP * scale * (bar.iconSizePercent ?: FULL) / FULL).mpx
                    when {
                        glyph == "TEXT" -> Text(
                            look.label ?: action.label,
                            style = stageText(TEXT_GLYPH_SP, 800), color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        glyph != null && glyph.startsWith("http") ->
                            coil3.compose.AsyncImage(model = glyph, contentDescription = null, modifier = Modifier.size(iconSize))
                        else -> tv.own.owntv.ui.components.OwnTVIcon(
                            glyph?.let { n -> OwnTVIcon.entries.firstOrNull { it.name == n } } ?: action.icon,
                            tint, Modifier.size(iconSize), filled = action.active,
                        )
                    }
                }
                if (bar.captions != false && look.glyph != "TEXT") {
                    Text(
                        look.label ?: action.label,
                        style = stageText(
                            CAPTION_SP * (bar.captionSizePercent ?: FULL) / FULL, if (focused) 700 else 500,
                        ).copy(shadow = CaptionShadow.takeIf { !focused }),
                        color = if (focused) onAccent else ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 4.mpx),
                    )
                }
            }
        }
    }
}

/** The line at the side of a tile where the one before it ends. */
private fun Modifier.tileEdge(): Modifier = drawBehind {
    val x = if (layoutDirection == LayoutDirection.Rtl) size.width else 0f
    val line = Color.White.copy(alpha = EDGE_LIGHT)
    drawLine(line, Offset(x, size.height * EDGE_FROM), Offset(x, size.height * EDGE_TO), 1.mpx.toPx())
}

private val CaptionShadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), blurRadius = 4f)
private const val EDGE_LIGHT = 0.24f
private const val EDGE_FROM = 0.26f
private const val EDGE_TO = 0.74f
private const val FULL = 100
private const val DISC_DP = 44

/** The least width a tile still reads at, and its width in a row that runs sideways. */
private const val TILE_LEAST = 84
private const val TILE_NARROW = 120
private const val ICON_DP = 32
private const val ROUNDED_DP = 18
private const val TEXT_GLYPH_SP = 20
private const val CAPTION_SP = 18
private const val DARK_INK = 0xFF16181D

/** Black or white, whichever reads better on this colour. */
private fun Color.readableInk(): Color = if (luminance() > 0.4f) Color(DARK_INK) else Color.White

/**
 * A recently watched channel for the row under the tiles: its name, logo, what is on it ([nowTitle] from
 * [startMs] to [stopMs], when the guide knows) and what OK on it does.
 */
class TvBoxRecent(
    val id: Long,
    val name: String,
    val logoUrl: String?,
    val nowTitle: String?,
    val startMs: Long,
    val stopMs: Long,
    val onClick: () -> Unit,
)

/** Up to [TV_BOX_RECENT_MAX] channels watched before this one, newest first; empty where there is no history. */
val LocalTvBoxRecent = androidx.compose.runtime.compositionLocalOf<List<TvBoxRecent>> { emptyList() }

/** How many recently watched channels the row under the tiles shows. */
const val TV_BOX_RECENT_MAX = 10

/**
 * The channels watched before this one, under the tiles: a logo card each with its name under it, the focused one
 * in a white frame. ▲ goes back to the tiles, OK switches to the channel. [onFocusIn] says whether focus is here.
 */
@Composable
internal fun TvBoxRecentRow(
    recents: List<TvBoxRecent>,
    firstFocus: FocusRequester,
    /** Cards before the channels and after them (the guide, the history), drawn the same way. */
    beside: Pair<List<TvBoxAction>, List<TvBoxAction>> = emptyList<TvBoxAction>() to emptyList(),
    onFocusIn: (Boolean) -> Unit,
    onPick: (TvBoxRecent) -> Unit,
) {
    val (lead, tail) = beside
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    Column(
        Modifier.fillMaxWidth().onFocusChanged { onFocusIn(it.hasFocus) },
        verticalArrangement = Arrangement.spacedBy(12.mpx),
    ) {
        Text(
            androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.content_category_recently_watched),
            style = stageText(RECENT_TITLE, 700), color = Color.White.copy(alpha = 0.86f),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // One clock for every card's bar: half a minute is the finest step a bar this short shows.
        val now by androidx.compose.runtime.produceState(System.currentTimeMillis()) {
            while (true) {
                kotlinx.coroutines.delay(RECENT_TICK_MS - System.currentTimeMillis() % RECENT_TICK_MS)
                value = System.currentTimeMillis()
            }
        }
        StepRow(
            horizontalArrangement = Arrangement.spacedBy(RECENT_GAP.mpx),
            // Room for the focused card to grow without being cut at the row's edges.
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = RECENT_EDGE.mpx, vertical = RECENT_EDGE.mpx),
        ) {
            items(lead.size, key = { "lead$it" }) { i ->
                recentLeadCard(lead[i], first = i == 0, last = false, firstFocus = firstFocus)
            }
            items(recents.size, key = { recents[it].id }) { i ->
                val r = recents[i]
                val interaction = remember { MutableInteractionSource() }
                val focused = interaction.collectIsFocusedAsState().value
                var okDown by remember { mutableStateOf(false) }
                // A square card: the logo on its own darker tile, what is on under it, and how far it has got along
                // the card's foot. The focused one grows a little and lightens.
                val grow by androidx.compose.animation.core.animateFloatAsState(
                    if (focused) RECENT_GROW else 1f, recentGrowSpec(), label = "recentGrow",
                )
                val shape = RoundedCornerShape(RECENT_RADIUS.mpx)
                val onAir = r.nowTitle != null && now in r.startMs until r.stopMs
                // The card takes the logo's own colour; the frame alone while it is not known yet.
                val tint = tv.own.owntv.ui.components.rememberLogoTint(r.logoUrl)
                Box(
                    Modifier.size(RECENT_CARD_W.mpx, recentCardHeight())
                        .graphicsLayer { scaleX = grow; scaleY = grow }
                        .then(if (i == 0 && lead.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier)
                        .clip(shape)
                        .background((tint ?: RecentMatte).let { if (focused) androidx.compose.ui.graphics.lerp(it, Color.White, RECENT_FOCUS_FILL) else it })
                        .chosenFocusRing(focused, RECENT_RADIUS.mpx, plain = Color.White, usual = RECENT_RING.mpx)
                        .onKeyEvent { e ->
                            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                            when {
                                ok && e.type == KeyEventType.KeyDown -> { if (e.nativeKeyEvent.repeatCount == 0) okDown = true; true }
                                ok && e.type == KeyEventType.KeyUp -> { if (okDown) { okDown = false; onPick(r) }; true }
                                else -> {
                                    val head = i == 0 && lead.isEmpty()
                                    val foot = i == recents.lastIndex && tail.isEmpty()
                                    e.type == KeyEventType.KeyDown && leavesRow(e.key, head, foot, direction)
                                }
                            }
                        }
                        .focusable(interactionSource = interaction),
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = RECENT_PAD.mpx, vertical = RECENT_PAD_TOP.mpx),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.mpx),
                    ) {
                        Box(
                            // The card's whole width: a wide logo was squeezed into a square.
                            Modifier.fillMaxWidth().height(RECENT_LOGO.mpx).padding(RECENT_LOGO_PAD.mpx),
                            contentAlignment = Alignment.Center,
                        ) {
                            tv.own.owntv.ui.components.pictureLogoTile(r.logoUrl, Modifier.fillMaxSize()) {
                                val ink = Color.White.copy(alpha = 0.6f)
                                tv.own.owntv.ui.components.OwnTVIcon(OwnTVIcon.LIVE_TV, ink, Modifier.size(34.mpx))
                            }
                        }
                        Text(
                            if (onAir) r.nowTitle.orEmpty() else r.name,
                            style = stageText(RECENT_NAME, if (focused) 600 else 500),
                            color = if (focused) Color.White else Color.White.copy(alpha = RECENT_TEXT_ALPHA),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (onAir) {
                        val done = ((now - r.startMs).toFloat() / (r.stopMs - r.startMs).coerceAtLeast(1)).coerceIn(0f, 1f)
                        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(RECENT_BAR_H.mpx).background(Color.White.copy(alpha = 0.14f)))
                        Box(
                            Modifier.align(Alignment.BottomStart).fillMaxWidth(done).height(RECENT_BAR_H.mpx)
                                .background(Color.White.copy(alpha = 0.7f)),
                        )
                    }
                }
            }
            items(tail.size, key = { "tail$it" }) { i ->
                recentLeadCard(tail[i], first = false, last = i == tail.lastIndex, firstFocus = firstFocus)
            }
        }
    }
}

/** A card's growth follows the Animations switch and stands still on a weak box: it changes the card's size. */
private fun recentGrowSpec() = androidx.compose.animation.core.tween<Float>(
    tv.own.owntv.ui.theme.MotionPrefs.dur(RECENT_GROW_MS),
)

private const val RECENT_GROW_MS = 170

/** One of the cards beside the channels: its mark over its name on the matte grey, in the channels' size. */
@Composable
private fun recentLeadCard(action: TvBoxAction, first: Boolean, last: Boolean, firstFocus: FocusRequester) {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState().value
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    var okDown by remember { mutableStateOf(false) }
    val grow by androidx.compose.animation.core.animateFloatAsState(
        if (focused) RECENT_GROW else 1f, recentGrowSpec(), label = "leadGrow",
    )
    val shape = RoundedCornerShape(RECENT_RADIUS.mpx)
    Column(
        Modifier.size(RECENT_CARD_W.mpx, recentCardHeight())
            .graphicsLayer { scaleX = grow; scaleY = grow }
            .then(if (first) Modifier.focusRequester(firstFocus) else Modifier)
            .clip(shape)
            .background(if (focused) androidx.compose.ui.graphics.lerp(RecentMatte, Color.White, RECENT_FOCUS_FILL) else RecentMatte)
            .chosenFocusRing(focused, RECENT_RADIUS.mpx, plain = Color.White, usual = RECENT_RING.mpx)
            .onKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                when {
                    ok && e.type == KeyEventType.KeyDown -> { if (e.nativeKeyEvent.repeatCount == 0) okDown = true; true }
                    ok && e.type == KeyEventType.KeyUp -> { if (okDown) { okDown = false; action.onClick() }; true }
                    else -> e.type == KeyEventType.KeyDown && leavesRow(e.key, first, last, direction)
                }
            }
            .focusable(interactionSource = interaction)
            .padding(RECENT_PAD.mpx),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.mpx, Alignment.CenterVertically),
    ) {
        tv.own.owntv.ui.components.OwnTVIcon(action.icon, Color.White, Modifier.size(textIcon(RECENT_LEAD_ICON.mpx)))
        Text(
            action.label, style = stageText(RECENT_NAME, if (focused) 600 else 500), color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

/** The card grows by what larger text adds to its one line, or the name was cut at the foot. */
@Composable
private fun recentCardHeight(): androidx.compose.ui.unit.Dp {
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    return (RECENT_CARD_H + RECENT_LINE * (scale - 1f)).mpx
}

private const val RECENT_LINE = 22
private const val RECENT_LEAD_ICON = 40

/** A matte card in the logo's colour (a dark grey for a white or black logo); focus lightens it and adds a white ring. */
private val RecentMatte = Color(0xFF30343A)
private const val RECENT_RING = 2
private const val RECENT_FOCUS_FILL = 0.12f
private const val RECENT_TEXT_ALPHA = 0.8f

private const val RECENT_TITLE = 20
private const val RECENT_GAP = 14
private const val RECENT_CARD_W = 184
private const val RECENT_CARD_H = 122
private const val RECENT_RADIUS = 4
private const val RECENT_PAD = 12
private const val RECENT_PAD_TOP = 10
private const val RECENT_LOGO = 70
private const val RECENT_LOGO_PAD = 4
private const val RECENT_GROW = 1.06f
private const val RECENT_NAME = 16
private const val RECENT_BAR_H = 4
private const val RECENT_EDGE = 10
private const val RECENT_TICK_MS = 30_000L

/** The TV-box player's bottom shade: clear above, dark under the info and the tiles. */
internal val TvBoxShade = Color(0xB3000000)

/** A focus holder for the info step: nothing to press, but the keys have to land somewhere. */
@Composable
internal fun TvBoxInfoFocus(focus: FocusRequester, modifier: Modifier = Modifier) {
    Box(modifier.size(1.mpx).focusRequester(focus).focusable())
}
