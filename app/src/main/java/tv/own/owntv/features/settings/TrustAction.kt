package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.ui.components.OwnTVIcon

/** An https server may be behind it: its own address, or any of the channels a list names. */
internal val SourceEntity.mayBeSecure: Boolean
    get() = type == SourceType.M3U || url.startsWith("https://", ignoreCase = true)

/** Whether this playlist's servers need a good certificate; null where none of them has one. */
@Composable
internal fun trustAction(source: SourceEntity, vm: SettingsViewModel = koinViewModel()): StageAction? {
    val trusted by vm.trustedSourceIds.collectAsStateWithLifecycle()
    if (!source.mayBeSecure) return null
    val isTrusted = source.id in trusted
    val label = stringResource(if (isTrusted) R.string.settings_sources_untrust else R.string.settings_sources_trust)
    return StageAction(OwnTVIcon.NETWORK, label, { vm.setSourceTrusted(source, !isTrusted) })
}
