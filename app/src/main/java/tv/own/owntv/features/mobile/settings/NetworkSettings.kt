@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.network.DohPresets
import tv.own.owntv.core.settings.LiveLatency
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.liveLatencyLabelRes
import tv.own.owntv.ui.components.OwnTVIcon

private const val DNS_PORT = 53

/** How far behind the air a channel plays, and who tells the addresses. */
@Composable
internal fun NetworkSettings(vm: SettingsViewModel) = MobileCard(stringResource(R.string.settings_group_network)) {
    val latency by vm.liveLatencyMode.collectAsStateWithLifecycle()
    // Seconds of one's own are set on the TV; where they are the choice already, it stays in the list.
    val modes = LiveLatency.entries.filter { it != LiveLatency.CUSTOM || it == latency }
    PickRow(OwnTVIcon.NETWORK, stringResource(R.string.settings_live_latency), latency, modes, { stringResource(liveLatencyLabelRes(it)) }, onPick = vm::setLiveLatencyMode)
    DnsRow(vm)
}

/** The well-known ones; a server typed in on the TV or brought by a backup is named as it is. */
@Composable
private fun DnsRow(vm: SettingsViewModel) {
    val dns by vm.dnsConfig.collectAsStateWithLifecycle()
    val now = if (dns.enabled) dns.dohUrl.ifBlank { dns.host } else ""
    val known = DohPresets.all.map { it.second }
    val options = listOf("") + known + listOfNotNull(now.takeIf { it.isNotBlank() && it !in known })
    PickRow(OwnTVIcon.DNS, stringResource(R.string.settings_dns), now, options, { url ->
        if (url.isBlank()) stringResource(R.string.common_off) else DohPresets.all.firstOrNull { it.second == url }?.first ?: url
    }) { url ->
        // The typed one is in use already: picking it again changes nothing.
        if (url.isBlank() || url in known) vm.saveDns(url.isNotBlank(), "", DNS_PORT, url)
    }
}
