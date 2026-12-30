package tv.own.owntv.features.kino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import tv.own.owntv.core.kino.KinoItem
import tv.own.owntv.features.title.keepPicture

/** Told of the film the cursor comes to. */
internal val LocalKinoLook = staticCompositionLocalOf<(KinoItem) -> Unit> { {} }

/** What a page will show of the film the cursor rests on is on its way before it is opened. */
@Composable
internal fun rememberKinoLook(vm: KinoViewModel): (KinoItem) -> Unit {
    val context = LocalContext.current
    return remember(vm, context) { { film -> vm.lookAt(film) { context.keepPicture(it) } } }
}
