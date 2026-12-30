@file:Suppress("FunctionNaming", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.title

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.ui.stage.chosenFocusRing
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

/** The faces under a page, their photos asked for when they come on screen. */
@Composable
internal fun Cast(cast: List<CastMember>, edge: Dp, more: MoreUi?, modifier: Modifier) {
    Column(modifier.padding(top = 36.mpx, bottom = 56.mpx), verticalArrangement = Arrangement.spacedBy(20.mpx)) {
        Text(
            stringResource(R.string.content_media_cast), Modifier.padding(start = edge),
            style = stageText(28, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.mpx), contentPadding = PaddingValues(horizontal = edge - 12.mpx)) {
            itemsIndexed(cast, key = { i, _ -> i }) { _, member ->
                Person(member, isOn = more?.place?.who == member, onClick = more?.let { { it.place.press(member) } })
            }
        }
    }
}

/** A press shows what the actor plays in, [isOn] while it does; without a library the cursor only brings the far ones in sight. */
@Composable
private fun Person(member: CastMember, isOn: Boolean, onClick: (() -> Unit)?) {
    val touch = remember { MutableInteractionSource() }
    val focused by touch.collectIsFocusedAsState()
    Column(
        Modifier.width(176.mpx).background(if (focused) StageColors.Ink.copy(alpha = HELD) else StageColors.Ink.copy(alpha = 0f), RoundedCornerShape(4.mpx))
            .chosenFocusRing(focused, 4.mpx)
            .then(if (onClick == null) Modifier.focusable(interactionSource = touch) else Modifier.clickable(touch, indication = null, onClick = onClick))
            .padding(12.mpx),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.mpx),
    ) {
        PersonPhoto(member.name, MetadataImages.profile(member.profilePath), 120.mpx, stageText(30, 800))
        Text(
            member.name, style = stageText(18, 600), color = if (focused || isOn) stageAccent.accent else StageColors.Body,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A round photo, or the first letters of the name. */
@Composable
internal fun PersonPhoto(name: String, url: String?, size: Dp, letters: TextStyle) {
    Box(Modifier.size(size).clip(CircleShape).background(StageColors.ControlFill), contentAlignment = Alignment.Center) {
        if (url == null) {
            Text(initials(name), style = letters, color = StageColors.Muted)
        } else {
            AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

internal fun initials(name: String): String = name.split(' ').mapNotNull { it.firstOrNull() }.take(2).joinToString("").uppercase()
