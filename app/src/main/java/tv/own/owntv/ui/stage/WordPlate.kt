package tv.own.owntv.ui.stage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import tv.own.owntv.ui.theme.mpx

/** Words on a video stand on a plate of their own, as large as they are. */
fun Modifier.wordPlate(): Modifier = background(VideoPlate, FocusBarShape).padding(14.mpx, 8.mpx)

/** What stands over the foot of a picture lies on one even strip along it. */
fun Modifier.pictureStrip(): Modifier = fillMaxWidth().background(PictureStrip).padding(16.mpx, 12.mpx)

internal val VideoPlate = Color.Black.copy(alpha = 0.6f)
internal val PictureStrip = Color.Black.copy(alpha = 0.72f)
