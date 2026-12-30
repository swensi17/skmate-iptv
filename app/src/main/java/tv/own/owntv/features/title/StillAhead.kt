@file:Suppress("FunctionNaming")

package tv.own.owntv.features.title

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.ui.theme.DevicePerf

/**
 * Brings a picture to the device before the page that shows it is opened. It is kept as a file: the memory is the
 * posters', and nobody may open that page at all.
 */
internal fun Context.keepPicture(url: String) {
    val request = ImageRequest.Builder(this).data(url).size(SMALL).memoryCachePolicy(CachePolicy.DISABLED).build()
    SingletonImageLoader.get(this).enqueue(request)
}

/** The still behind the page of the title the cursor rests on: the playlist's [own], or TMDB's once [meta] is known. */
@Composable
internal fun StillAhead(own: String?, meta: MetadataCacheEntity?) {
    val context = LocalContext.current
    val url = own?.ifBlank { null } ?: MetadataImages.backdrop(meta?.backdropPath, titleBackdropSize)
    LaunchedEffect(url, meta?.key) {
        if (url != null && meta != null && !DevicePerf.weak) context.keepPicture(url)
    }
}

/** It is only read here, not shown. */
private const val SMALL = 16
