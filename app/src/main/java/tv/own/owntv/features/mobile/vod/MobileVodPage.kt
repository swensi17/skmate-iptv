@file:Suppress("FunctionNaming", "LongParameterList", "MagicNumber", "MaxLineLength", "TooManyFunctions")

package tv.own.owntv.features.mobile.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.res.stringResource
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
import tv.own.owntv.features.mobile.kit.LocalPagePlace
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileChip
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileIconButton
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
import tv.own.owntv.features.title.before
import tv.own.owntv.features.title.favouriteLabel
import tv.own.owntv.features.title.holdTrailer
import tv.own.owntv.features.title.isScrolled
import tv.own.owntv.features.title.marks
import tv.own.owntv.features.title.playLabel
import tv.own.owntv.features.title.rememberFilmTrailer
import tv.own.owntv.features.title.watchedLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/** How the page stands in a window of this size: a poster beside the words, or all in one column under the picture. */
@Immutable
private class PageShape(val wide: Boolean, val poster: Dp, val top: Dp, val picture: Dp, val least: Dp, val tablet: Boolean = false)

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

/** The trailer behind the page [ui], null when TMDB is off. Not over a film in the player: that one has the decoder. */
@Composable
internal fun phoneTrailer(ui: TitleUi?, meta: MetadataCacheEntity?, watching: Boolean): FilmTrailer? =
    rememberFilmTrailer(
        meta?.trailerKey?.takeIf { !watching && LocalPagePlace.current.top && ui?.backdrop != null }, touch = true,
    )

/** The trailer the button opens; not [isOffered] with TMDB off, and over a film in the player. */
internal fun MetadataCacheEntity?.trailerToWatch(isOffered: Boolean): String? =
    this?.trailerKey?.takeIf { isOffered && it.isNotBlank() }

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
    MobileFullPage(
        "", onBack,
        actions = {
            // What comes later stands first: the ones at the edge keep their places.
            clipKey?.let { key -> trailerButton(key, ui, clip) }
            onFavourite?.let { favouriteButton(favourite, it) }
            actions?.watched?.let {
                MobileIconButton(OwnTVIcon.CHECK, watchedLabel(it), actions.onWatched, tint = if (it) mobileAccent else StageColors.Muted)
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val shape = shapeFor(maxWidth, maxHeight, picture)
            val list = remember { more?.place?.list ?: LazyListState() }
            holdTrailer(clip) { list.isScrolled }
            BackdropBehind(ui.backdrop, LocalStagePalette.current.page, list, shape.picture, if (shape.wide) Shade.Wide else Shade.Tall, clip)
            MobileList(Modifier.fillMaxSize(), list, PaddingValues(bottom = 24.dp)) {
                item(key = "head") { if (shape.wide) WideHead(ui, shown, seasons, shape) else TallHead(ui, shown, seasons, shape) }
                rows()
                details(ui, factsAbove = shape.tablet, more)
            }
        }
    }
}

/** White and whole once the title is a favourite. */
@Composable
private fun favouriteButton(on: Boolean, onToggle: () -> Unit) = MobileIconButton(
    OwnTVIcon.FAVORITE, favouriteLabel(on), onToggle, tint = if (on) StageColors.Text else StageColors.Muted, filled = on,
)

/** The trailer over the page. The clip behind the page stops first: a phone has one decoder to give. */
@Composable
private fun trailerButton(key: String, ui: TitleUi, clip: FilmTrailer?) {
    var isOpen by rememberSaveable(key) { mutableStateOf(false) }
    MobileIconButton(OwnTVIcon.PLAY_CIRCLE, stringResource(R.string.content_play_trailer), {
        clip?.stop()
        isOpen = true
    })
    if (isOpen) TrailerPlayerScreen(key, ui.title, ui.backdrop) { isOpen = false }
}

@Composable
private fun TallHead(ui: TitleUi, actions: TitleActions?, seasons: String?, shape: PageShape) {
    Column(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = shape.top)) {
        Row(verticalAlignment = Alignment.Bottom) {
            PosterArt(ui.poster, Modifier.width(shape.poster).aspectRatio(POSTER_RATIO))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Origin(ui)
                Name(ui.title, TALL_NAME)
            }
        }
        actions?.let { PlayButtons(it, Modifier.fillMaxWidth().padding(top = 16.dp), whole = true) }
        Words(ui, seasons, Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun WideHead(ui: TitleUi, actions: TitleActions?, seasons: String?, shape: PageShape) {
    Row(Modifier.fillMaxWidth().heightIn(min = shape.least).padding(start = Edge, end = Edge, top = shape.top, bottom = 8.dp)) {
        PosterArt(ui.poster, Modifier.width(shape.poster).aspectRatio(POSTER_RATIO))
        Column(
            Modifier.weight(1f).padding(start = 24.dp).heightIn(min = shape.poster / POSTER_RATIO).widthIn(max = 720.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Origin(ui)
            Name(ui.title, if (shape.poster < 180.dp) TALL_NAME else WIDE_NAME)
            Words(ui, seasons, Modifier.padding(top = 10.dp))
            if (shape.tablet) Facts(ui.facts)
            actions?.let { PlayButtons(it, Modifier.padding(top = 18.dp), whole = false) }
        }
    }
}

@Composable
private fun Origin(ui: TitleUi) {
    if (ui.origin.isNotEmpty()) Text(ui.origin, Modifier.padding(bottom = 4.dp), style = MobileType.Line, color = StageColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
        if (marks.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                marks.forEach {
                    Text(
                        it, style = MobileType.Line.copy(fontWeight = FontWeight.SemiBold), color = StageColors.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.heightIn(min = 26.dp).border(1.dp, StageColors.Dim, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        val last = listOfNotNull(ui.runtimeSecs?.let { vodRuntime(it) }, seasons, ui.genres.joinToString(", ").ifEmpty { null })
        if (last.isNotEmpty()) Text(last.joinToString(", "), style = MobileType.Line.copy(fontWeight = FontWeight.SemiBold), color = StageColors.Muted)
    }
}

/** Play, or go on from where it was left and start again; as wide as the page when [whole]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayButtons(actions: TitleActions, modifier: Modifier, whole: Boolean) {
    val each = if (whole) Modifier.fillMaxWidth() else Modifier
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val resume = actions.resumeMs
        MobileButton(playLabel(actions), { actions.onPlay(resume ?: 0L) }, each, icon = OwnTVIcon.PLAY)
        if (resume != null) MobileButton(stringResource(R.string.common_start_over), { actions.onPlay(0L) }, each, filled = false)
    }
}

/** [factsAbove]: the dates and the money stand beside the poster already. */
private fun LazyListScope.details(ui: TitleUi, factsAbove: Boolean, more: MoreUi?) {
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
    if (more != null) phoneStrips(more)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(facts: List<Pair<Int, String>>) {
    if (facts.isEmpty()) return
    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        facts.forEach { (name, value) ->
            Column(Modifier.widthIn(max = 360.dp)) {
                Text(stringResource(name), style = MobileType.Line, color = StageColors.Muted)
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
                    modifier = Modifier.background(StageColors.Ink.copy(alpha = 0.08f), RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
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
                val press = if (more == null) Modifier else Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = felt { more.place.press(member) })
                Column(press.width(84.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PersonPhoto(member.name, MetadataImages.profile(member.profilePath), 72.dp, MobileType.Heading)
                    Text(member.name, style = MobileType.Line, color = if (isOn) mobileAccent else StageColors.Body, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val Edge = 16.dp
private val WideFrom = 600.dp
private val TabletFrom = 520.dp
private const val POSTER_RATIO = 2f / 3f
private const val PICTURE_RATIO = 16f / 9f
private const val TALL_NAME = 24
private const val WIDE_NAME = 40
private const val LONG_NAME = 40
private const val SMALLER = 0.75f
