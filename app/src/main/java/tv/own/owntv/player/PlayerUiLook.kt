package tv.own.owntv.player

import androidx.compose.ui.graphics.Color

/** `#RRGGBB` (already checked by the spec) as a colour, or null. */
internal fun String?.asColor(): Color? = this?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
