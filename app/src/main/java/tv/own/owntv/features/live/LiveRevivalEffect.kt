package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.network.ConnectivityObserver

/**
 * A full-screen channel that played and was lost for longer than the engines wait comes back by itself. Only while
 * the app is on screen: a set in standby must not start playing when its Wi-Fi wakes.
 */
@Suppress("FunctionNaming")
@Composable
internal fun LiveRevivalEffect(liveVm: LiveViewModel, enabled: Boolean) {
    val connectivity = koinInject<ConnectivityObserver>()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(liveVm, enabled, owner) {
        if (!enabled) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) { liveVm.reviveLostChannel(connectivity.isOnline) }
    }
}
