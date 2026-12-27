@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.features.mobile.kit.MobileCard
import tv.own.owntv.features.mobile.kit.MobileFullPage
import tv.own.owntv.features.mobile.kit.MobileHaptics
import tv.own.owntv.features.mobile.kit.MobileRow
import tv.own.owntv.features.mobile.kit.MobileScroll
import tv.own.owntv.features.mobile.kit.MobileSwitch
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.settings.EpgCatalog
import tv.own.owntv.features.settings.EpgSourcesViewModel
import tv.own.owntv.ui.components.OwnTVSpinner

/** The guides in use, on the same list as the TV's "EPG sources": the playlists' own, the added ones and the ready ones. */
@Composable
internal fun MobileGuides(onBack: () -> Unit) {
    val vm: EpgSourcesViewModel = koinViewModel()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val playlists by vm.playlistGuides.collectAsStateWithLifecycle()
    val deleting by vm.deletingIds.collectAsStateWithLifecycle()
    val others = sources.filter { source ->
        playlists.none { source in it.listed } && EpgCatalog.guides.none { EpgCatalog.same(it, source) }
    }
    MobileFullPage(stringResource(R.string.mobile_guide), onBack) {
        MobileScroll(Modifier.fillMaxSize(), Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (playlists.isNotEmpty()) {
                MobileCard(stringResource(R.string.mobile_guide_playlist)) {
                    playlists.forEach { guide ->
                        GuideRow(guide.playlist.name, guide.urls.first(), guide.listed, deleting, vm) { vm.setPlaylistGuide(guide.playlist, it) }
                    }
                }
            }
            if (others.isNotEmpty()) {
                MobileCard(stringResource(R.string.settings_epg_sources_title)) {
                    others.forEach { MobileRow(it.name, null, line = guideAddress(it.url)) }
                }
            }
            MobileCard(stringResource(R.string.settings_epg_catalog)) {
                EpgCatalog.guides.forEach { guide ->
                    val listed = sources.filter { EpgCatalog.same(guide, it) }
                    GuideRow(guide.name, guide.url, listed, deleting, vm) { vm.setCatalogGuide(guide, it, sources) }
                }
            }
        }
    }
}

/** A guide with its switch; while its programmes are taken out or fetched the row says so. */
@Suppress("LongParameterList")
@Composable
internal fun GuideRow(title: String, address: String, listed: List<EpgSource>, deleting: Set<Long>, vm: EpgSourcesViewModel, onChange: (Boolean) -> Unit) {
    val on = listed.isNotEmpty()
    val leaving = listed.any { it.id in deleting }
    val first = listed.firstOrNull()?.id
    val sync by remember(first) { first?.let(vm::observeSync) ?: kotlinx.coroutines.flow.flowOf(null) }.collectAsStateWithLifecycle(null)
    val line = when {
        leaving -> stringResource(R.string.settings_epg_sources_deleting)
        sync?.isActive == true -> stringResource(R.string.settings_epg_sources_syncing_label)
        else -> guideAddress(address)
    }
    MobileRow(title, if (leaving) null else ({ onChange(!on) }), line = line, touch = if (on) MobileHaptics.OFF else MobileHaptics.ON) {
        if (leaving) OwnTVSpinner(sizeDp = 22, color = mobileAccent) else MobileSwitch(on)
    }
}

/** Never the account's user name and password: a guide's address often carries both. */
@Composable
private fun guideAddress(url: String): String =
    if (EpgRepository.stalkerSourceIdOf(url) != null) stringResource(R.string.settings_epg_sources_portal_guide) else HttpClient.redactUrl(url)
