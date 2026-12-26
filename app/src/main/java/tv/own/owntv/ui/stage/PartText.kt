package tv.own.owntv.ui.stage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text

/** Text inside a scrolling column ([listScroll]): at rest the column ends between its lines, never through one. */
@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun PartText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
) {
    val lines = remember { TextLines() }
    Text(
        text, modifier.wholePart(lines), color, textAlign = textAlign, overflow = overflow, softWrap = softWrap,
        maxLines = maxLines, onTextLayout = lines::take, style = style,
    )
}

@Suppress("FunctionNaming", "LongParameterList")
@Composable
internal fun PartText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
) = PartText(AnnotatedString(text), modifier, style, color, textAlign, maxLines, overflow, softWrap)
