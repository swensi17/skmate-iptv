@file:Suppress("MaxLineLength")

package tv.own.owntv.features.mobile.playlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.setup.SourceImporter
import tv.own.owntv.core.sync.SyncScopeChoice
import tv.own.owntv.core.sync.importProgressDisplay
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.setup.SetupViewModel
import tv.own.owntv.features.setup.displayText
import tv.own.owntv.ui.components.detailText
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.components.notLoadedText
import tv.own.owntv.ui.components.primaryText
import tv.own.owntv.ui.components.summaryText

/** Where an import is, in the words the page shows. */
internal sealed interface ImportView {
    data object Idle : ImportView
    data class Running(val line: String?, val detail: String?) : ImportView

    /** [more]: films and shows go on loading after the channels. [lost]: what did not load and can be asked for again. */
    data class Done(val summary: String?, val more: Boolean, val lost: String? = null) : ImportView

    /** [offersTrust]: only the server's certificate is in the way, and it may be let through. */
    data class Failed(val reason: String, val offersTrust: Boolean) : ImportView
}

/**
 * The import behind the page: the first-run wizard's or the one in Settings. Both are the ones the TV uses;
 * this only gives them one shape.
 */
internal interface PlaylistImport {
    @Composable
    fun view(): ImportView
    fun start(draft: PlaylistDraft)
    fun cancel()
    fun reset()

    /** The same playlist again, whatever its server's certificate. */
    fun trust()

    /** The sections that did not load, once more. */
    fun loadTheRest()
}

private fun choice(on: Boolean) = if (on) SyncScopeChoice.Later else SyncScopeChoice.Off

internal class SettingsImport(private val vm: SettingsViewModel) : PlaylistImport {
    @Composable
    override fun view(): ImportView {
        val state by vm.importState.collectAsStateWithLifecycle()
        val progress by vm.progress.collectAsStateWithLifecycle()
        val display = progress?.importProgressDisplay()
        return when (val s = state) {
            SettingsViewModel.ImportState.Idle -> ImportView.Idle
            SettingsViewModel.ImportState.Running -> ImportView.Running(display?.primaryText(), display?.detailText())
            is SettingsViewModel.ImportState.Success ->
                ImportView.Done(s.counts.summaryText(), s.remainder.hasAny, s.warnings.notLoadedText())
            is SettingsViewModel.ImportState.Failed -> ImportView.Failed(s.failure.displayText(), s.offersTrust)
        }
    }

    override fun start(draft: PlaylistDraft) = with(draft) {
        when (type) {
            SourceType.XTREAM -> vm.addXtream(
                name, address, login, password, userAgent, guide, refresh, movies = choice(movies), series = choice(series),
            )
            SourceType.STALKER -> vm.addStalker(
                name, address, mac, userAgent = userAgent, autoRefresh = refresh, movies = choice(movies), series = choice(series),
                login = login, password = password,
            )
            else -> vm.addM3u(name, address, userAgent, guide, refresh)
        }
    }

    override fun cancel() = vm.cancelImport()
    override fun reset() = vm.resetImport()
    override fun trust() = vm.importTrusting()
    override fun loadTheRest() = vm.loadTheRest()
}

internal class SetupImport(private val vm: SetupViewModel) : PlaylistImport {
    @Composable
    override fun view(): ImportView {
        val state by vm.state.collectAsStateWithLifecycle()
        val progress by vm.progress.collectAsStateWithLifecycle()
        val display = progress?.importProgressDisplay()
        return when (val s = state) {
            SourceImporter.ImportState.Idle -> ImportView.Idle
            SourceImporter.ImportState.Running, is SourceImporter.ImportState.NeedPassword ->
                ImportView.Running(display?.primaryText(), display?.detailText())
            is SourceImporter.ImportState.Success ->
                ImportView.Done(s.counts?.summaryText(), s.remainder.hasAny, s.warnings.notLoadedText())
            is SourceImporter.ImportState.Failed -> ImportView.Failed(s.failure.displayText(), s.offersTrust)
        }
    }

    override fun start(draft: PlaylistDraft) = with(draft) {
        when (type) {
            SourceType.XTREAM -> vm.startXtream(
                name, address, login, password, userAgent, guide, refresh, movies = choice(movies), series = choice(series),
            )
            SourceType.STALKER -> vm.startStalker(
                name, address, mac, userAgent = userAgent, autoRefresh = refresh, movies = choice(movies), series = choice(series),
                login = login, password = password,
            )
            else -> vm.startM3u(name, address, userAgent, guide, refresh)
        }
    }

    override fun cancel() = vm.cancelImport()
    override fun reset() = vm.reset()
    override fun trust() = vm.importTrusting()
    override fun loadTheRest() = vm.loadTheRest()
}
