package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.ui.components.TvNotices

/** Says that the playlist just added went among the libraries: it is not in the list of playlists it was added to. */
@Composable
internal fun libraryNews(vm: SettingsViewModel) {
    val name by vm.newLibrary.collectAsStateWithLifecycle()
    val title = stringResource(R.string.kino_added)
    LaunchedEffect(name) {
        TvNotices.show(title, name ?: return@LaunchedEffect, done = true)
        vm.libraryTold()
    }
}
