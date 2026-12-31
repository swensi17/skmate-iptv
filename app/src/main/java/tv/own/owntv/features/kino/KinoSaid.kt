@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.kino

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import java.math.BigDecimal
import java.text.NumberFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt
import tv.own.owntv.R
import tv.own.owntv.core.kino.ClipFacts
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.core.kino.KinoLook
import tv.own.owntv.core.kino.siteKey
import tv.own.owntv.features.shell.sideKey
import tv.own.owntv.features.title.MorePlace
import tv.own.owntv.features.title.MoreUi
import tv.own.owntv.features.title.TitleUi
import tv.own.owntv.ui.stage.StepRow
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** What the site of a clip says of it, and the clips of its channel [tube] around it. Of a film nothing. */
@Immutable
internal class KinoSaid(val facts: ClipFacts? = null, val tube: String = "", val near: List<KinoItem> = emptyList())

/** The clips beside it are here at once, the words of the site come. */
@Composable
internal fun rememberKinoSaid(film: KinoItem, vm: KinoViewModel): KinoSaid {
    if (film.siteKey == null) return remember { KinoSaid() }
    return produceState(remember(film, vm) { vm.near(film, null) }, film.key) {
        vm.facts(film)?.let { value = vm.near(film, it) }
    }.value
}

/** The page of a clip in the words of its site; what the site did not say has no line there. */
@Composable
internal fun TitleUi.inWordsOf(film: KinoItem, said: KinoSaid): TitleUi {
    val facts = said.facts
    val day = clipDay(facts?.cameOut.orEmpty())
    val seconds = facts?.seconds?.takeIf { it > 0 } ?: film.seconds
    return copy(
        // The year in the name of a clip is its own: nothing is cut from it.
        title = if (film.isClip) film.name else title,
        isClip = film.isClip,
        isTold = true,
        cameOut = listOfNotNull(facts?.by?.ifEmpty { null }, day).joinToString(", ").ifEmpty { clipDate(film) },
        plot = facts?.plot?.ifEmpty { null } ?: plot,
        runtimeSecs = runtimeSecs ?: seconds.takeIf { it > 0 }?.let(::wholeMinutes),
        genres = emptyList(),
        views = facts?.views?.let { clipViews(it) },
    )
}

/** To the nearest minute, one at least. */
internal fun wholeMinutes(seconds: Int): Int = (seconds / 60f).roundToInt().coerceAtLeast(1) * 60

@Composable
private fun clipDay(cameOut: String): String? {
    val locale = LocalConfiguration.current.locales[0]
    return remember(cameOut, locale) {
        cameOut.ifEmpty { null }?.let { clipDay(it, DateFormat.getBestDateTimePattern(locale, "yMMMMd"), locale) }
    }
}

/** "2026-12-29" by [pattern], without the Russian word for a year at its end. */
internal fun clipDay(cameOut: String, pattern: String, locale: Locale): String? = try {
    SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(cameOut)?.let { SimpleDateFormat(pattern.withoutYearWord(), locale).format(it) }
} catch (_: ParseException) {
    null
}

/** A small number is named after its word, so that no ending has to agree with it. */
@Composable
private fun clipViews(views: Long): String? {
    val locale = LocalConfiguration.current.locales[0]
    return when {
        views >= MILLION -> stringResource(R.string.kino_views_millions, shortCount(views, MILLION, locale))
        views >= THOUSAND -> stringResource(R.string.kino_views_thousands, shortCount(views, THOUSAND, locale))
        views > 0 -> stringResource(R.string.kino_views, views.toInt())
        else -> null
    }
}

/** How many times [unit] is in [count]: "1,2", from ten on without the tenths. Nothing is rounded up. */
internal fun shortCount(count: Long, unit: Long, locale: Locale): String {
    val tenths = count * 10 / unit
    val number = if (tenths < 100) BigDecimal.valueOf(tenths, 1) else BigDecimal.valueOf(tenths / 10)
    return NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }.format(number)
}

/** Where a page keeps its place when there are no rows of films under it. */
@Composable
internal fun rememberPlaceOnly(place: MorePlace): MoreUi = remember(place) { MoreUi(place, hasActors = false) { } }

/** The other clips of the channel under the page of one, wide and with their length. */
@Composable
internal fun NearStrip(said: KinoSaid, place: MorePlace, edge: Dp, onOpen: (KinoItem) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(16.mpx)) {
    Text(
        stringResource(R.string.kino_more_from, said.tube), Modifier.padding(horizontal = edge), style = stageText(28, 700),
        color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    StepRow(
        state = place.strip(NEAR), contentPadding = PaddingValues(horizontal = edge),
        horizontalArrangement = Arrangement.spacedBy(26.mpx),
    ) {
        itemsIndexed(said.near, key = { _, clip -> clip.key }) { i, clip ->
            val key = "$NEAR|${clip.key}"
            val card = if (place.at == key) Modifier.focusRequester(place.card) else Modifier
            KinoCard(
                clip, KinoLook.WIDE, width = 340.mpx,
                at = card.onPreviewKeyEvent { e ->
                    // Past the ends of the row the cursor would go to another one.
                    e.type == KeyEventType.KeyDown && when (e.sideKey) {
                        Key.DirectionLeft -> i == 0
                        Key.DirectionRight -> i == said.near.lastIndex
                        else -> false
                    }
                },
            ) {
                place.at = key
                onOpen(clip)
            }
        }
    }
}

private const val NEAR = "near"
private const val MILLION = 1_000_000L
private const val THOUSAND = 1_000L
