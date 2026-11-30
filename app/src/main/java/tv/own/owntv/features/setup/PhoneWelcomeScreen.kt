package tv.own.owntv.features.setup

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.ui.theme.LocalMainFontFamily
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.liveAccent

private const val TABLET_WIDTH_DP = 600

/** A hand-held phone: narrow on its shortest side and not a TV. */
@Composable
internal fun isPhoneDevice(): Boolean {
    val config = LocalContext.current.applicationContext.resources.configuration
    val television = config.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
    return !television && config.smallestScreenWidthDp < TABLET_WIDTH_DP
}

/**
 * The phone's first page: the wordmark, a picture, what the app is, and the two ways on at the
 * bottom, where a thumb reaches them. Sizes are plain dp: the TV design pixels are too small here.
 */
@Composable
internal fun PhoneWelcomeScreen(onAddPlaylist: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(SetupBackdrop).safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.skmate_logo), stringResource(R.string.app_name), Modifier.height(28.dp))
            Spacer(Modifier.weight(1f))
            // The first run's language choice lives only on this page.
            tv.own.owntv.features.settings.FirstRunLanguageGlobe()
        }
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TvPicture()
            Text(
                stringResource(R.string.setup_phone_intro),
                style = phoneText(16, FontWeight.Normal).copy(lineHeight = 24.sp),
                color = StageColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 32.dp),
            )
        }
        PillButton(stringResource(R.string.setup_add_playlist), filled = true, onClick = onAddPlaylist)
        PillButton(
            stringResource(R.string.common_nav_settings), filled = false, onClick = onSettings,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** A TV outline with a play sign on a stand, drawn in the accent colour. */
@Composable
private fun TvPicture() {
    val accent = liveAccent
    Box(
        Modifier.size(width = 220.dp, height = 138.dp).border(7.dp, accent, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(60.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) {
            val mark = SetupBackdrop
            Canvas(Modifier.size(26.dp)) {
                val triangle = Path().apply {
                    moveTo(size.width * 0.22f, 0f)
                    lineTo(size.width, size.height / 2)
                    lineTo(size.width * 0.22f, size.height)
                    close()
                }
                drawPath(triangle, mark)
            }
        }
    }
    Box(Modifier.padding(top = 12.dp).size(width = 124.dp, height = 7.dp).background(accent, CircleShape))
}

@Composable
private fun PillButton(label: String, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = liveAccent
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(accent) else Modifier.border(2.dp, accent, CircleShape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = phoneText(16, FontWeight.SemiBold), color = if (filled) SetupBackdrop else accent)
    }
}

@Composable
private fun phoneText(size: Int, weight: FontWeight) =
    TextStyle(fontFamily = LocalMainFontFamily.current, fontSize = size.sp, fontWeight = weight)
