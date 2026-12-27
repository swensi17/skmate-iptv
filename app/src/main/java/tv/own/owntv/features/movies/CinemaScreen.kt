package tv.own.owntv.features.movies

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.content.Cinema
import tv.own.owntv.core.content.CinemaCard
import tv.own.owntv.core.content.CinemaGenre
import tv.own.owntv.core.content.CinemaKind
import tv.own.owntv.features.shell.components.VOD_SEARCH_W
import tv.own.owntv.features.shell.components.VOD_TOOL_H
import tv.own.owntv.features.shell.components.VOD_TOOL_TEXT
import tv.own.owntv.features.shell.components.VodEmptyState
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.overMiniPlayer
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.stage.ListFoot
import tv.own.owntv.ui.stage.ListGrid
import tv.own.owntv.ui.stage.StageMenu
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.stage.StageSearchField
import tv.own.owntv.ui.stage.StageTool
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageText

/** Where the viewer was on Films and on Series: the category and the card last opened, kept while the app runs. */
private class CinemaPlace(var genre: CinemaGenre? = null, var focusId: String? = null)

private val places = mapOf(CinemaKind.MOVIE to CinemaPlace(), CinemaKind.SERIES to CinemaPlace())

/**
 * Films or Series of a playlist made of cinema channels ([CinemaCatalog]): six tall posters to a row, the year in
 * the poster's top left corner and the channel's logo in its bottom right, the film's own name under it. OK opens
 * the channel itself ([onPlay]); Back from the player lands on the same poster. The category in the toolbar's
 * corner picks a genre. The same screen as the LG and Samsung app's.
 */
@Suppress("FunctionNaming", "LongMethod", "CyclomaticComplexMethod", "LongParameterList")
@Composable
internal fun CinemaScreen(
    kind: CinemaKind,
    cards: List<CinemaCard>,
    onPlay: (CinemaCard) -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val place = places.getValue(kind)
    val catalog = org.koin.compose.koinInject<CinemaCatalog>()
    // The grid never changes under the remote: new answers wait until the viewer leaves.
    DisposableEffect(catalog) {
        catalog.hold(true)
        onDispose { catalog.hold(false) }
    }
    val section = remember(cards, kind) { cards.filter { it.kind == kind } }
    val categories = remember(cards, kind) { Cinema.categories(cards, kind) }
    var genre by remember(kind) { mutableStateOf(place.genre?.takeIf { g -> categories.any { it.first == g } }) }
    var query by remember(kind) { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    val shown = remember(section, genre, query) {
        val q = query.trim()
        section.filter { c ->
            (genre == null || c.genre == genre) &&
                (q.isEmpty() || c.name.contains(q, ignoreCase = true) || c.channelName.contains(q, ignoreCase = true))
        }
    }
    val movies = kind == CinemaKind.MOVIE
    val sectionName = stringResource(if (movies) R.string.common_nav_movies else R.string.common_nav_series)
    val allLabel = stringResource(
        if (movies) R.string.content_category_all_movies else R.string.content_category_all_series,
    )
    val catLabel = genre?.let { cinemaGenreName(it) } ?: allLabel
    val icon = if (kind == CinemaKind.MOVIE) OwnTVIcon.MOVIES else OwnTVIcon.SERIES

    val gridState = rememberLazyGridState(shown.indexOfFirst { it.id == place.focusId }.coerceAtLeast(0))
    val backFocus = remember { FocusRequester() }
    val firstFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val backIndex = shown.indexOfFirst { it.id == place.focusId }

    /** The poster opened before, else the first, else the search; scrolled into view first. */
    fun focusCards(): Boolean {
        if (shown.isEmpty()) return runCatching { searchFocus.requestFocus() }.isSuccess
        scope.launch {
            val i = backIndex.coerceAtLeast(0)
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == i }) gridState.scrollToItem(i)
            withFrameNanos { }
            val back = backIndex >= 0 && runCatching { backFocus.requestFocus() }.isSuccess
            if (!back) runCatching { firstFocus.requestFocus() }
        }
        return true
    }
    DisposableEffect(onEntryHook, shown) {
        onEntryHook?.invoke { focusCards() }
        onDispose { onEntryHook?.invoke(null) }
    }
    // Back from the player: the poster the channel was opened from.
    LaunchedEffect(restoreFocus) {
        if (!restoreFocus) return@LaunchedEffect
        focusCards()
        onRestored()
    }

    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val screenW = maxWidth
        fun fx(px: Int) = screenW * (px / DESIGN_W)
        val tvBox = tv.own.owntv.features.shell.TvBoxNav
        // Only the section's name: the category is on the button in the corner, the count says nothing here.
        Text(
            sectionName,
            style = stageText(TITLE_TEXT, TITLE_WEIGHT, (-1).mpxSp),
            color = StageColors.Text,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = fx(EDGE_L), top = if (tvBox) HEADER_TOP_TV_BOX.mpx else HEADER_TOP.mpx)
                .width(fx(HEADER_W)),
        )
        Column(Modifier.padding(top = TOOL_TOP.mpx).fillMaxSize()) {
            Row(
                Modifier.padding(start = fx(TOOLS_L), end = fx(EDGE_R)).fillMaxWidth().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.mpx),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StageSearchField(
                    query = query, onQueryChange = { query = it },
                    placeholder = stringResource(R.string.content_search_in, catLabel),
                    modifier = Modifier.width(VOD_SEARCH_W.mpx).focusRequester(searchFocus),
                    height = VOD_TOOL_H.mpx,
                    textSize = VOD_TOOL_TEXT,
                )
                Spacer(Modifier.weight(1f))
                // The category in the corner: OK opens the genres of this section.
                StageTool(
                    text = catLabel, trailingIcon = OwnTVIcon.CHEVRON, onClick = { picking = true },
                    height = VOD_TOOL_H.mpx, textSize = VOD_TOOL_TEXT,
                )
            }
            if (shown.isEmpty()) {
                val q = query.trim()
                val empty = when {
                    q.isNotEmpty() && kind == CinemaKind.MOVIE -> stringResource(R.string.content_no_movies_found, q)
                    q.isNotEmpty() -> stringResource(R.string.content_no_series_found, q)
                    kind == CinemaKind.MOVIE -> stringResource(R.string.content_no_movies_here)
                    else -> stringResource(R.string.content_no_series_here)
                }
                Box(
                    Modifier.fillMaxSize().padding(bottom = (TOOL_TOP + VOD_TOOL_H).mpx),
                    contentAlignment = Alignment.Center,
                ) {
                    VodEmptyState(icon, empty, null)
                }
            } else {
                val gap = GAP.mpx
                val posterW: Dp = (screenW - fx(EDGE_L) - fx(EDGE_R) - gap * (PER_ROW - 1)) / PER_ROW
                val posterH: Dp = posterW * POSTER_RATIO
                Spacer(Modifier.height(14.mpx))
                ListGrid(
                    state = gridState,
                    columns = GridCells.Fixed(PER_ROW),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(30.mpx),
                    contentPadding = PaddingValues(fx(EDGE_L), 14.mpx, fx(EDGE_R), ListFoot),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    itemsIndexed(shown, key = { _, c -> c.id }, contentType = { _, _ -> "cinema" }) { index, card ->
                        StagePoster(
                            title = card.name,
                            width = posterW, height = posterH,
                            onClick = {
                                place.focusId = card.id
                                onPlay(card)
                            },
                            modifier = when {
                                index == backIndex -> Modifier.focusRequester(backFocus)
                                index == 0 -> Modifier.focusRequester(firstFocus)
                                else -> Modifier
                            }.onFocusChanged { if (it.isFocused) place.focusId = card.id },
                        ) { CinemaPosterArt(card, icon, posterW) }
                    }
                }
            }
        }
    }

    if (picking) {
        CinemaGenreMenu(
            title = sectionName,
            allLabel = allLabel,
            total = section.size,
            categories = categories,
            current = genre,
            onPick = { g ->
                genre = g
                place.genre = g
                place.focusId = null
                picking = false
                scope.launch { gridState.scrollToItem(0) }
            },
            onDismiss = { picking = false },
        )
    }
}

/** The poster with its corners: the year at the top left, the channel's logo at the bottom right, each on a shade. */
@Suppress("FunctionNaming")
@Composable
private fun CinemaPosterArt(card: CinemaCard, icon: OwnTVIcon, posterW: Dp) {
    Box(Modifier.fillMaxSize()) {
        VodPosterArt(card.posterUrl, icon)
        card.year?.let { year ->
            Text(
                year.toString(),
                style = stageText(YEAR_TEXT, YEAR_WEIGHT).copy(shadow = yearShadow),
                color = Color.White,
                modifier = Modifier.align(Alignment.TopStart)
                    .drawBehind {
                        drawRect(
                            Brush.radialGradient(
                                listOf(Color.Black.copy(alpha = YEAR_SHADE), Color.Transparent),
                                center = Offset.Zero,
                                radius = size.maxDimension,
                            ),
                        )
                    }
                    .padding(start = 12.mpx, top = 10.mpx, end = 36.mpx, bottom = 22.mpx),
            )
        }
        // Without a logo the corner stays empty: the channel's name would only repeat the title under the poster.
        card.channelLogo?.let { logo ->
            var broken by remember(logo) { mutableStateOf(false) }
            if (!broken) {
                Box(
                    Modifier.align(Alignment.BottomEnd).fillMaxWidth()
                        .background(logoShade)
                        .padding(start = 30.mpx, top = 56.mpx, end = 12.mpx, bottom = 10.mpx),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    AsyncImage(
                        model = logo, contentDescription = card.channelName, contentScale = ContentScale.Fit,
                        onError = { broken = true },
                        modifier = Modifier.heightIn(max = LOGO_H.mpx).widthIn(max = posterW * LOGO_SHARE),
                    )
                }
            }
        }
    }
}

/** The genres of a section with their counts, "All films" first; OK picks one. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun CinemaGenreMenu(
    title: String,
    allLabel: String,
    total: Int,
    categories: List<Pair<CinemaGenre, Int>>,
    current: CinemaGenre?,
    onPick: (CinemaGenre?) -> Unit,
    onDismiss: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler { onDismiss() }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true) {
        Box(
            Modifier.fillMaxSize().overMiniPlayer().background(StageColors.Scrim), contentAlignment = Alignment.Center,
        ) {
            StageMenu(Modifier.width(MENU_W.mpx).trapAllFocusExit().focusGroup()) {
                StageMenuHeader(title = title, subtitle = null)
                StageMenuItem(
                    allLabel, onClick = { onPick(null) }, value = total.toString(), checked = current == null,
                    modifier = if (current == null) Modifier.focusRequester(focus) else Modifier,
                )
                categories.forEach { (g, n) ->
                    StageMenuItem(
                        cinemaGenreName(g), onClick = { onPick(g) }, value = n.toString(), checked = current == g,
                        modifier = if (current == g) Modifier.focusRequester(focus) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun cinemaGenreName(g: CinemaGenre): String = stringResource(GENRE_NAMES.getValue(g))

/** The name of each genre, as the LG and Samsung app's. */
private val GENRE_NAMES = mapOf(
    CinemaGenre.FILMS to R.string.content_cinema_films,
    CinemaGenre.SERIES to R.string.content_cinema_series,
    CinemaGenre.CARTOONS to R.string.content_cinema_cartoons,
    CinemaGenre.CARTOON_SERIES to R.string.content_cinema_cartoon_series,
    CinemaGenre.SOVIET to R.string.content_cinema_soviet,
    CinemaGenre.HORROR to R.string.content_cinema_horror,
    CinemaGenre.ACTION to R.string.content_cinema_action,
    CinemaGenre.COMEDY to R.string.content_cinema_comedy,
    CinemaGenre.SCIFI to R.string.content_cinema_scifi,
    CinemaGenre.CRIME to R.string.content_cinema_crime,
    CinemaGenre.WAR to R.string.content_cinema_war,
    CinemaGenre.ROMANCE to R.string.content_cinema_romance,
    CinemaGenre.ADVENTURE to R.string.content_cinema_adventure,
    CinemaGenre.DRAMA to R.string.content_cinema_drama,
    CinemaGenre.DOCUMENTARY to R.string.content_cinema_documentary,
    CinemaGenre.INDIAN to R.string.content_cinema_indian,
    CinemaGenre.RETRO to R.string.content_cinema_retro,
    CinemaGenre.CHANNELS to R.string.content_cinema_channels,
    CinemaGenre.HALLS to R.string.content_cinema_halls,
)

/** The year's shadow, so it reads over any picture. */
private val yearShadow = Shadow(Color.Black.copy(alpha = LOGO_SHADE_FOOT), Offset(0f, YEAR_SHADOW_DY), YEAR_SHADOW_BLUR)

/** Under the channel's logo: clear at the top, dark at the poster's foot. */
private val logoShade = Brush.verticalGradient(
    listOf(Color.Transparent, Color.Black.copy(alpha = LOGO_SHADE_MID), Color.Black.copy(alpha = LOGO_SHADE_FOOT)),
)
private const val YEAR_SHADE = 0.6f
private const val YEAR_SHADOW_DY = 2f
private const val YEAR_SHADOW_BLUR = 6f
private const val LOGO_SHADE_MID = 0.45f
private const val LOGO_SHADE_FOOT = 0.85f

/** The design is 1920 wide; the grid's edges are those of the films' toolbar. */
private const val DESIGN_W = 1920f
private const val EDGE_L = 84
private const val EDGE_R = 64
private const val TOOLS_L = 68
private const val HEADER_W = 900
private const val TITLE_TEXT = 46
private const val TITLE_WEIGHT = 800
private const val HEADER_TOP = 52
private const val HEADER_TOP_TV_BOX = 28

/** Six tall posters (2:3, as TMDB gives them) to a row, as wide as the toolbar. */
private const val PER_ROW = 6
private const val POSTER_RATIO = 1.5f
private const val GAP = 26
private const val TOOL_TOP = 122
private const val YEAR_TEXT = 24
private const val YEAR_WEIGHT = 800
private const val LOGO_H = 52
private const val LOGO_SHARE = 0.46f
private const val MENU_W = 560
