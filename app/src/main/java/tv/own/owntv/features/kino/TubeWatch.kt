package tv.own.owntv.features.kino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.kino.KinoStore
import tv.own.owntv.core.network.ConnectivityObserver

/** Finds out whether YouTube opens here, while the app is on screen: a VPN is switched on outside of it. */
@Composable
internal fun tubeWatch() {
    val store = koinInject<KinoStore>()
    val connectivity = koinInject<ConnectivityObserver>()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(store, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) { store.gate.watch(connectivity.network) }
    }
}

/** The trailer of this [key], which is on YouTube; null where that is closed. */
@Composable
internal fun openTrailer(key: String?): String? {
    val isClosed by koinInject<KinoStore>().gate.isClosed.collectAsStateWithLifecycle()
    return key.takeIf { !isClosed }
}
