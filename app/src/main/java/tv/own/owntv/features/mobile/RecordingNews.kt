@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile

import android.content.Context
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.model.RecordingFailure
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.recording.GalleryNews
import tv.own.owntv.core.recording.GalleryProblem
import tv.own.owntv.core.recording.RecordingGallery
import tv.own.owntv.core.storage.StorageAccess
import tv.own.owntv.ui.components.TvNotices

/** Says that a recording is ready and where it lies, and how its copy went. */
@Composable
internal fun RecordingNews(playback: MobilePlayback) {
    val gallery = koinInject<RecordingGallery>()
    val context = LocalContext.current
    val open = stringResource(R.string.settings_key_open)
    val folder by playback.models.recordings.folder.collectAsStateWithLifecycle()
    val place = StorageAccess.folderLabel(folder) ?: stringResource(R.string.tel_rec_in_app)
    LaunchedEffect(gallery, context, place) {
        gallery.news.collect { news ->
            val said = news.words(context, place)
            when {
                said == null -> Unit
                said.failed -> showFailure(said.title)
                else -> TvNotices.show(said.title, said.text, NEWS_MS, action = TvNotices.Action(open) { playback.recording(news.recording) }, done = true)
            }
        }
    }
}

private const val NEWS_MS = 8_000L

private class Said(val title: String, val text: String? = null, val failed: Boolean = false)

private fun GalleryNews.words(context: Context, place: String): Said? = when (this) {
    is GalleryNews.Recorded -> recordedWords(context, place)
    is GalleryNews.Saved -> Said(
        context.getString(R.string.tel_rec_saved),
        if (listed) RecordingGallery.folder else context.getString(R.string.tel_rec_not_listed, RecordingGallery.folder),
    )
    is GalleryNews.Already -> Said(context.getString(R.string.tel_rec_already), RecordingGallery.folder)
    is GalleryNews.Failed -> Said(problemText(context), failed = true)
}

private fun GalleryNews.Recorded.recordedWords(context: Context, place: String): Said? = when {
    recording.status == RecordingStatus.COMPLETED ->
        Said(context.getString(R.string.tel_rec_done), if (copying) context.getString(R.string.tel_rec_copying) else place)
    // Ran out of space: what was captured is kept, and the viewer should know why it is short.
    recording.failure == RecordingFailure.NO_SPACE -> Said(context.getString(R.string.recording_failed_no_space), failed = true)
    else -> null
}

private fun GalleryNews.Failed.problemText(context: Context): String = when (problem) {
    GalleryProblem.NO_ROOM -> context.getString(R.string.tel_rec_no_room, Formatter.formatShortFileSize(context, needsBytes))
    GalleryProblem.NO_ACCESS -> context.getString(R.string.tel_rec_no_access)
    GalleryProblem.SOUND_STAYS -> context.getString(R.string.tel_rec_sound_stays)
    GalleryProblem.FAILED -> context.getString(R.string.tel_rec_failed)
}
