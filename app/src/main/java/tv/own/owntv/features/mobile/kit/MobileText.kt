@file:Suppress("FunctionNaming", "LongParameterList", "MaxLineLength")

package tv.own.owntv.features.mobile.kit

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

/** Text of any length, on a page that scrolls. */
@Composable
internal fun MobileText(text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier, align: TextAlign? = null) =
    Text(text, modifier, style = style, color = color, textAlign = align)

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
