@file:Suppress("FunctionNaming", "LongParameterList", "MagicNumber", "MaxLineLength", "TooManyFunctions")

package tv.own.owntv.features.mobile.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.kino.openTrailer
import tv.own.owntv.features.mobile.kit.LocalPagePlace
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.MobileStrip
import tv.own.owntv.features.mobile.kit.MobileText
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.mobile.kit.felt
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.features.title.BackdropBehind
import tv.own.owntv.features.title.CAST
import tv.own.owntv.features.title.FilmTrailer
import tv.own.owntv.features.title.MoreUi
import tv.own.owntv.features.title.PersonPhoto
import tv.own.owntv.features.title.Shade
import tv.own.owntv.features.title.TitleActions
import tv.own.owntv.features.title.TitleUi
import tv.own.owntv.features.title.WaitBlock
import tv.own.owntv.features.title.WaitBreath
import tv.own.owntv.features.title.WaitingCast
import tv.own.owntv.features.title.WaitingPlot
import tv.own.owntv.features.title.before
import tv.own.owntv.features.title.favouriteLabel
import tv.own.owntv.features.title.holdTrailer
import tv.own.owntv.features.title.isScrolled
import tv.own.owntv.features.title.marks
import tv.own.owntv.features.title.playLabel
import tv.own.owntv.features.title.rememberFilmTrailer
import tv.own.owntv.features.title.waitingMarks
import tv.own.owntv.features.title.watchedLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.theme.DevicePerf
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/** How the page stands in a window of this size: a poster beside the words, or all in one column under the picture. */
@Immutable
private class PageShape(val wide: Boolean, val poster: Dp, val top: Dp, val picture: Dp, val least: Dp, val tablet: Boolean = false)

/** In the light look there is no picture: the poster and the words begin right under the bar. */
private fun plainShape(width: Dp, height: Dp): PageShape {
    val isWide = width >= WideFrom
    return PageShape(isWide, PlainPoster, top = 8.dp, picture = 0.dp, least = 0.dp, tablet = isWide && height >= TabletFrom)
}

private fun shapeFor(width: Dp, height: Dp, picture: Boolean): PageShape {
    if (width < WideFrom) {
        // The picture may come later: its room is kept all the same, so that nothing moves when it does.
        return PageShape(wide = false, (width * 0.29f).coerceIn(92.dp, 132.dp), if (picture) (width * 0.26f).coerceIn(84.dp, 150.dp) else 8.dp, width, 0.dp)
    }
    val across = min(width * 0.73f, height * 0.95f * PICTURE_RATIO)
    return PageShape(
        wide = true, poster = min(260.dp, min(width * 0.21f, height * 0.62f * POSTER_RATIO)),
        top = height * 0.06f, across, least = if (picture) across / PICTURE_RATIO * 0.86f else 0.dp, tablet = height >= TabletFrom,
    )
}

/**
 * The trailer behind the page [ui], null when TMDB is off and in the light look, which has no picture there. Not over a
 * film in the player: that one has the decoder.
 */
@Composable
internal fun phoneTrailer(ui: TitleUi?, meta: MetadataCacheEntity?, watching: Boolean): FilmTrailer? =
    rememberFilmTrailer(
        openTrailer(meta?.trailerKey)?.takeIf { !DevicePerf.lite && !watching && LocalPagePlace.current.top && ui?.backdrop != null }, touch = true,
    )

/** The trailer the button opens; not [isOffered] with TMDB off, and over a film in the player. */
@Composable
internal fun MetadataCacheEntity?.trailerToWatch(isOffered: Boolean): String? =
    openTrailer(this?.trailerKey)?.takeIf { isOffered && it.isNotBlank() }

/**
 * The page of a film or a show: its picture, what it is and what can be done with it, then whatever [rows] adds, then
 * the rest of what is known. [picture]: whether a picture is there or may still come. [seasons] goes before the genres.
 */
@Composable
internal fun VodPage(
    ui: TitleUi,
    picture: Boolean,
    actions: TitleActions?,
    favourite: Boolean,
    onFavourite: (() -> Unit)?,
    onBack: () -> Unit,
    seasons: String? = null,
    /** The trailer to run behind the page ([rememberFilmTrailer]); what is played from [rows] stops it first. */
    clip: FilmTrailer? = null,
    /** The trailer to watch, asked for by its button; null: no button. */
    clipKey: String? = null,
    more: MoreUi? = null,
    rows: LazyListScope.() -> Unit = {},
) {
    val shown = actions?.withPlay(clip.before(actions.onPlay))
    val buttons = PageButtons(shown, favourite, onFavourite, clipKey, clip, waits = ui.waits && actions?.goOn == null)
    MobileFullPage("", onBack) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val shape = if (DevicePerf.lite) plainShape(maxWidth, maxHeight) else shapeFor(maxWidth, maxHeight, picture)
            val list = remember { more?.place?.list ?: LazyListState() }
            holdTrailer(clip) { list.isScrolled }
            if (!DevicePerf.lite) {
                BackdropBehind(ui.backdrop, LocalStagePalette.current.page, list, shape.picture, if (shape.wide) PhoneShade.Wide else PhoneShade.Tall, clip)
            }
            MobileList(Modifier.fillMaxSize(), list, PaddingValues(bottom = 24.dp)) {
                item(key = "head") {
                    WaitBreath(ui.waits) { if (shape.wide) WideHead(ui, buttons, seasons, shape) else TallHead(ui, buttons, seasons, shape) }
                }
                rows()
                details(ui, factsAbove = shape.tablet, more)
            }
        }
    }
}

/** What can be done with the title, each a button of the page. */
@Immutable
private class PageButtons(
    /** Null: there is nothing to play yet. */
    val actions: TitleActions?,
    val favourite: Boolean,
    val onFavourite: (() -> Unit)?,
    val clipKey: String?,
    val clip: FilmTrailer?,
    /** The trailer is being asked for: its place is kept. */
    val waits: Boolean,
) {
    /** Where the film goes on from, when it can be started anew instead. */
    val anew: Long? get() = actions?.resumeMs
    val hasMarks: Boolean get() = anew != null || clipKey != null || waits || onFavourite != null || actions?.watched != null
}

/** One of the even ones: an icon alone. */
@Composable
private fun Mark(icon: OwnTVIcon, label: String, modifier: Modifier, ink: Color = StageColors.Text, filled: Boolean = false, onClick: () -> Unit) = Box(
    modifier.height(48.dp).clip(MarkShape).background(StageColors.ControlFill)
        .clickable(role = Role.Button, onClick = felt(action = onClick)).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { OwnTVIcon(icon, ink, Modifier.size(22.dp), filled) }

/** From the start, the trailer, the favourites and the watched mark, all of one size; the place of a trailer to come is kept. */
@Composable
private fun RowScope.Marks(ui: TitleUi, at: PageButtons, each: Modifier) {
    if (at.anew != null) Mark(OwnTVIcon.REFRESH, stringResource(R.string.common_start_over), each) { at.actions?.onPlay?.invoke(0L) }
    if (at.clipKey != null) {
        TrailerMark(at.clipKey, ui, at.clip, each)
    } else if (at.waits) {
        WaitBlock(each.height(48.dp), MarkShape)
    }
    // White and whole once the title is a favourite.
    at.onFavourite?.let { Mark(OwnTVIcon.FAVORITE, favouriteLabel(at.favourite), each, filled = at.favourite, onClick = it) }
    at.actions?.watched?.let {
        Mark(OwnTVIcon.CHECK, watchedLabel(it), each, if (it) mobileAccent else StageColors.Text, onClick = at.actions.onWatched)
    }
}

/** The trailer over the page. The clip behind the page stops first: a phone has one decoder to give. */
@Composable
private fun TrailerMark(key: String, ui: TitleUi, clip: FilmTrailer?, modifier: Modifier) {
    var isOpen by rememberSaveable(key) { mutableStateOf(false) }
    Mark(OwnTVIcon.MOVIES, stringResource(R.string.content_play_trailer), modifier) {
        clip?.stop()
        isOpen = true
    }
    if (isOpen) TrailerPlayerScreen(key, ui.face) { isOpen = false }
}

@Composable
private fun TallHead(ui: TitleUi, buttons: PageButtons, seasons: String?, shape: PageShape) {
    Column(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = shape.top)) {
        Row(verticalAlignment = Alignment.Bottom) {
            if (!ui.isClip) PosterArt(ui.poster, Modifier.width(shape.poster).aspectRatio(POSTER_RATIO))
            // The name keeps its place at the foot of the picture without a poster too.
            Column(Modifier.weight(1f).padding(start = if (ui.isClip) 0.dp else 16.dp).heightIn(min = shape.poster / POSTER_RATIO), Arrangement.Bottom) {
                Origin(ui)
                Name(ui.title, TALL_NAME)
            }
        }
        // A wide button, and under it an even row.
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            buttons.actions?.let { PlayButton(it, Modifier.fillMaxWidth()) }
            if (buttons.hasMarks) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Marks(ui, buttons, Modifier.weight(1f)) }
            }
        }
        Words(ui, seasons, Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun WideHead(ui: TitleUi, buttons: PageButtons, seasons: String?, shape: PageShape) {
    Row(Modifier.fillMaxWidth().heightIn(min = shape.least).padding(start = Edge, end = Edge, top = shape.top, bottom = 8.dp)) {
        if (!ui.isClip) PosterArt(ui.poster, Modifier.width(shape.poster).aspectRatio(POSTER_RATIO))
        Column(
            Modifier.weight(1f).padding(start = if (ui.isClip) 0.dp else 24.dp).heightIn(min = shape.poster / POSTER_RATIO).widthIn(max = 720.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Origin(ui)
            Name(ui.title, if (shape.poster < 180.dp) TALL_NAME else WIDE_NAME)
            Words(ui, seasons, Modifier.padding(top = 10.dp))
            if (shape.tablet) Facts(ui.facts)
            Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp)) {
                buttons.actions?.let { PlayButton(it, Modifier.weight(1f, fill = false)) }
                Marks(ui, buttons, Modifier.width(52.dp))
            }
        }
    }
}

@Composable
private fun Origin(ui: TitleUi) {
    if (ui.origin.isNotEmpty()) Text(ui.origin, Modifier.padding(bottom = 4.dp), style = MobileType.Line, color = StageColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** A long name is smaller before it takes a third line. */
@Composable
private fun Name(name: String, most: Int) {
    val size = if (name.length > LONG_NAME) most * SMALLER else most.toFloat()
    Text(
        name, style = MobileType.Title.copy(fontSize = size.sp, lineHeight = (size * 1.15f).sp, fontWeight = FontWeight.Bold),
        color = StageColors.Text, maxLines = 4, overflow = TextOverflow.Ellipsis,
    )
}

/** The tagline, the rating, the age and the rest that is said in a word. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Words(ui: TitleUi, seasons: String?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // On a tablet a longer line ran over the picture, where it is not covered any more.
        ui.tagline?.let { Text(it, Modifier.widthIn(max = 480.dp), style = MobileType.Body, color = StageColors.Body, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        val marks = ui.marks()
        if (marks.isNotEmpty() || ui.waits) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                marks.forEach {
                    Text(
                        it, style = MobileType.Line.copy(fontWeight = FontWeight.SemiBold), color = StageColors.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.heightIn(min = 26.dp).border(1.dp, StageColors.Dim, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (ui.waits) waitingMarks(marks.isNotEmpty()).forEach { WaitBlock(Modifier.size((it / 2).dp, 26.dp)) }
            }
        }
        val last = listOfNotNull(ui.runtimeSecs?.let { vodRuntime(it) }, ui.views, seasons, ui.genres.joinToString(", ").ifEmpty { null })
        if (last.isNotEmpty()) {
            Text(last.joinToString(", "), style = MobileType.Line.copy(fontWeight = FontWeight.SemiBold), color = StageColors.Body)
        } else if (ui.waits) {
            WaitBlock(Modifier.size(220.dp, 16.dp))
        }
    }
}

/** Play, or go on from where it was left. */
@Composable
private fun PlayButton(actions: TitleActions, modifier: Modifier) =
    MobileButton(playLabel(actions), { actions.onPlay(actions.resumeMs ?: 0L) }, modifier, icon = OwnTVIcon.PLAY)

/** [factsAbove]: the dates and the money stand beside the poster already. */
private fun LazyListScope.details(ui: TitleUi, factsAbove: Boolean, more: MoreUi?) {
    if (ui.waits) waitingDetails(ui) else known(ui, factsAbove, more)
    if (more != null) phoneStrips(more)
}

private fun LazyListScope.known(ui: TitleUi, factsAbove: Boolean, more: MoreUi?) {
    val facts = if (factsAbove) emptyList() else ui.facts
    val said = !ui.plot.isNullOrBlank() || facts.isNotEmpty() || ui.lists.isNotEmpty()
    if (said) item(key = "about") {
        Column(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.title_details), style = MobileType.Title, color = StageColors.Text)
            ui.plot?.takeIf { it.isNotBlank() }?.let { MobileText(it, MobileType.Body, StageColors.Body, Modifier.fillMaxWidth()) }
            Facts(facts)
            Lists(ui.lists)
        }
    }
    // A row of its own: the photos are asked for when it comes on screen.
    if (ui.cast.isNotEmpty()) item(key = CAST) { Cast(ui.cast, more?.takeIf { it.hasActors }) }
}

/** The same places while the rest is asked for. */
private fun LazyListScope.waitingDetails(ui: TitleUi) = item(key = "about") {
    WaitBreath(true) {
        Column(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.title_details), style = MobileType.Title, color = StageColors.Text)
            if (ui.plot.isNullOrBlank()) WaitingPlot(14.dp, 10.dp) else MobileText(ui.plot, MobileType.Body, StageColors.Body, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(LISTS) { WaitBlock(Modifier.weight(1f).height(40.dp), RoundedCornerShape(4.dp)) }
            }
            WaitingCast(72.dp, 84.dp, 12.dp, 12.dp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(facts: List<Pair<Int, String>>) {
    if (facts.isEmpty()) return
    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        facts.forEach { (name, value) ->
            Column(Modifier.widthIn(max = 360.dp)) {
                Text(stringResource(name), style = MobileType.Line, color = StageColors.Body)
                Text(value, style = MobileType.Body.copy(fontWeight = FontWeight.SemiBold), color = StageColors.Text)
            }
        }
    }
}

/** A touch unfolds a list under the row, another folds it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Lists(lists: List<Pair<Int, List<String>>>) {
    if (lists.isEmpty()) return
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lists.forEach { (name, all) ->
            MobileChip(stringResource(name) + "  " + all.size, selected = open == name, { open = if (open == name) null else name })
        }
    }
    lists.firstOrNull { it.first == open }?.let { (_, all) ->
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEach {
                Text(
                    it, style = MobileType.Line, color = StageColors.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.background(StageColors.Ink.copy(alpha = 0.08f), RoundedCornerShape(4.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun Cast(cast: List<CastMember>, more: MoreUi?) {
    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.content_media_cast), Modifier.padding(horizontal = Edge), style = MobileType.Heading, color = StageColors.Text)
        MobileStrip(contentPadding = PaddingValues(horizontal = Edge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(cast, key = { i, _ -> i }) { _, member ->
                val isOn = more?.place?.who == member
                val press = if (more == null) Modifier else Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClick = felt { more.place.press(member) })
                Column(press.width(84.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PersonPhoto(member.name, MetadataImages.profile(member.profilePath), 72.dp, MobileType.Heading)
                    Text(member.name, style = MobileType.Line, color = if (isOn) mobileAccent else StageColors.Body, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** One even veil over the whole picture, dense enough for the words that lie on it whatever the picture is. */
internal object PhoneShade {
    /** Beside the poster stand the small words too. */
    val Wide = even(0.8f)

    /** Only the name and what is over it. */
    val Tall = even(0.68f)

    private fun even(dense: Float) = Shade(across = listOf(0f to dense, 1f to dense), down = listOf(0f to 0f, 1f to 0f))
}

private val Edge = 16.dp

/** As wide as two thirds of 180. */
private val PlainPoster = 120.dp
private val MarkShape = RoundedCornerShape(4.dp)
private const val LISTS = 3
private val WideFrom = 600.dp
private val TabletFrom = 520.dp
private const val POSTER_RATIO = 2f / 3f
private const val PICTURE_RATIO = 16f / 9f
private const val TALL_NAME = 24
private const val WIDE_NAME = 40
private const val LONG_NAME = 40
private const val SMALLER = 0.75f
