package tv.own.owntv.features.mobile.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import tv.own.owntv.ui.theme.LocalMainFontFamily

/** The touch interface's type: plain sp, so the phone's own font size applies. */
internal object MobileType {
    val Title: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = style(TITLE, FontWeight.Bold)
    val Heading: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = style(HEADING, FontWeight.SemiBold)
    val Row: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = style(ROW, FontWeight.Medium)
    val Body: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = style(BODY, FontWeight.Normal)
    val Line: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = style(LINE, FontWeight.Normal)
    val Button: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = style(BODY, FontWeight.SemiBold)
    val Label: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = style(LABEL, FontWeight.Medium)

    private const val TITLE = 22
    private const val HEADING = 18
    private const val ROW = 16
    private const val BODY = 15
    private const val LINE = 13
    private const val LABEL = 11
    private const val LINE_HEIGHT = 1.35f

    @Composable
    @ReadOnlyComposable
    private fun style(size: Int, weight: FontWeight) = TextStyle(
        fontFamily = LocalMainFontFamily.current,
        fontSize = size.sp,
        lineHeight = (size * LINE_HEIGHT).sp,
        fontWeight = weight,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
}
