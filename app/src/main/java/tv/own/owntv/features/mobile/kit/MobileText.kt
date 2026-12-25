@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

/** Text of any length on a page that scrolls: at rest a line at the edge is there whole or not at all. */
@Composable
internal fun MobileText(text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier, align: TextAlign? = null) {
    val area = LocalRowsArea.current
    if (area == null) {
        Text(text, modifier, style = style, color = color, textAlign = align)
        return
    }
    val place = rememberRowPlace(area)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val lines = Modifier.onGloballyPositioned(place::placed).drawWithContent {
        val span = place.spans[area]
        val found = layout
        val whole = span == null || found == null || area.moving || (span.start >= 0f && span.end <= area.window)
        if (whole) {
            drawContent()
        } else {
            val shown = wholeLines(List(found.lineCount) { found.getLineBottom(it) }, span.start, area.window)
            clipRect(left = -size.width, right = size.width * 2, top = shown.start, bottom = shown.endInclusive) { this@drawWithContent.drawContent() }
        }
    }
    Text(text, modifier.then(lines), style = style, color = color, textAlign = align, onTextLayout = { layout = it })
}

@Composable
internal fun MobileText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, align: TextAlign? = null) =
    MobileText(AnnotatedString(text), style, color, modifier, align)

/** One line in a place of a fixed width (a tab, a bar, a hint): smaller type before a cut word. */
@Composable
internal fun MobileFitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, least: TextUnit = 8.sp, align: TextAlign = TextAlign.Unspecified) {
    BasicText(
        text, modifier, style.copy(color = color, textAlign = align, lineHeight = TextUnit.Unspecified), maxLines = 1, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = least, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}
