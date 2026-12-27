package tv.own.owntv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tv.material3.lightColorScheme
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.core.theme.AppFontFamily
import tv.own.owntv.core.theme.PopupFontScale
import tv.own.owntv.core.theme.PopupSizeScale
import tv.own.owntv.core.theme.ThemeColours
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.theme.colours

/**
 * Available OwnTV themes. Persisted via DataStore and selectable from Settings → Theme.
 * SYSTEM follows the platform dark/light setting.
 */
enum class ThemeMode { SYSTEM, DARK, LIGHT }

val LocalThemeMode = staticCompositionLocalOf { ThemeMode.DARK }

/**
 * Width of the focus ring the user picks in Settings, to make the selection prominent.
 * A CompositionLocal rather than a [Dimens] constant because every surface that draws it has to
 * follow the same choice.
 */
val LocalFocusBorderWidth = staticCompositionLocalOf { Dimens.FocusBorderWidth }

/** The offered ring widths in dp — thin, normal, thick, extra thick. 2 dp is the shipped default. */
val FocusBorderWidthChoices = listOf(1, 2, 4, 6)

/** The theme's own accent as a hex while the viewer keeps the default one; null leaves the chosen one theirs. */
internal fun ThemeColours.accentFor(chosen: AccentColor): String? =
    if (chosen == AccentColor.INK) "#" + accent.toString(HEX).takeLast(HEX_DIGITS) else null

private const val HEX = 16
private const val HEX_DIGITS = 6

/** The page and panel ground of [mode]; null for the usual grey and for the light theme. */
private fun groundOf(mode: ThemeMode): Color? =
    if (mode == ThemeMode.OLED) Color.Black else mode.colours?.let { Color(it.ground) }

/** Map the resolved OwnTV tokens onto a tv-material3 M3 [ColorScheme]. */
private fun schemeFrom(c: OwnTVColors): ColorScheme =
    if (c.isDark) {
        darkColorScheme(
            primary = c.primary,
            onPrimary = c.onPrimary,
            primaryContainer = c.primaryContainer,
            onPrimaryContainer = c.onPrimaryContainer,
            secondary = c.secondary,
            onSecondary = c.onSecondary,
            secondaryContainer = c.secondaryContainer,
            onSecondaryContainer = c.onSecondaryContainer,
            tertiary = c.tertiary,
            onTertiary = c.onTertiary,
            tertiaryContainer = c.tertiaryContainer,
            onTertiaryContainer = c.onTertiaryContainer,
            background = c.background,
            onBackground = c.onSurface,
            surface = c.surface,
            onSurface = c.onSurface,
            surfaceVariant = c.surfaceContainerHigh,
            onSurfaceVariant = c.onSurfaceVariant,
            border = c.outline,
            error = c.favorite,
        )
    } else {
        lightColorScheme(
            primary = c.primary,
            onPrimary = c.onPrimary,
            primaryContainer = c.primaryContainer,
            onPrimaryContainer = c.onPrimaryContainer,
            secondary = c.secondary,
            onSecondary = c.onSecondary,
            secondaryContainer = c.secondaryContainer,
            onSecondaryContainer = c.onSecondaryContainer,
            tertiary = c.tertiary,
            onTertiary = c.onTertiary,
            tertiaryContainer = c.tertiaryContainer,
            onTertiaryContainer = c.onTertiaryContainer,
            background = c.background,
            onBackground = c.onSurface,
            surface = c.surface,
            onSurface = c.onSurface,
            surfaceVariant = c.surfaceContainerHigh,
            onSurfaceVariant = c.onSurfaceVariant,
            border = c.outline,
            error = c.favorite,
        )
    }

@Composable
fun OwnTVTheme(
    themeMode: ThemeMode,
    accent: AccentColor,
    systemInDarkTheme: Boolean,
    customAccent: String = "",
    focusHighlight: String = "",
    focusBorderWidthDp: Int = 2,
    animationLevel: AnimationLevel = AnimationLevel.FULL,
    mainFontFamily: AppFontFamily = AppFontFamily.PLUS_JAKARTA_SANS,
    popupFontFamily: AppFontFamily = AppFontFamily.PLUS_JAKARTA_SANS,
    popupFontSizePercent: Int = PopupFontScale.DEFAULT,
    popupSizePercent: Int = PopupSizeScale.DEFAULT,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemInDarkTheme
        else -> true
    }

    val own = themeMode.colours
    val colors = ownTvColors(
        isDark = useDark,
        accent = accent,
        customAccent = customAccent.ifBlank { own?.accentFor(accent).orEmpty() },
        focusHighlight = focusHighlight,
    )

    // Set before anything below is composed, so the first frame is already in the chosen colours.
    val ground = groundOf(themeMode)
    if (DarkGround.colour != ground) DarkGround.colour = ground
    val palette = when {
        own != null -> remember(own) { StagePalette.coloured(own) }
        ground != null -> StagePalette.Oled
        useDark -> StagePalette.Dark
        else -> StagePalette.Light
    }
    SystemBarsFollowTheme(palette.page, light = !useDark)

    CompositionLocalProvider(
        LocalOwnTVColors provides (ground?.let { colors.copy(background = it) } ?: colors),
        LocalStagePalette provides palette,
        LocalThemeMode provides themeMode,
        LocalFocusBorderWidth provides focusBorderWidthDp.dp,
        LocalAnimationLevel provides animationLevel,
        LocalMainFontFamily provides mainFontFamily.asComposeFamily(),
        LocalPopupFontFamily provides popupFontFamily.asComposeFamily(),
        LocalPopupFontScaleFactor provides PopupFontScale.factor(popupFontSizePercent),
        LocalPopupSizeScaleFactor provides PopupSizeScale.factor(popupSizePercent),
    ) {
        MaterialTheme(
            colorScheme = schemeFrom(colors),
            typography = ownTVTypography(LocalMainFontFamily.current),
            content = content,
        )
    }
}

/** Convenience accessor: `OwnTVTheme.colors.focusBorder`. */
object OwnTVTheme {
    val colors: OwnTVColors
        @Composable
        @ReadOnlyComposable
        get() = LocalOwnTVColors.current
}
