package tv.own.owntv.features.setup

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository.Design
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.StageCornerShape
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** One design to choose: its picture, its name and a line of what it is. */
private class DesignCard(
    val design: Design,
    @param:DrawableRes val picture: Int,
    @param:StringRes val title: Int,
    @param:StringRes val line: Int,
)

private val DesignCards = listOf(
    DesignCard(
        Design.SKMATE, R.drawable.design_full,
        R.string.settings_design_skmate, R.string.settings_design_skmate_description,
    ),
    DesignCard(
        Design.DRM, R.drawable.design_lite,
        R.string.settings_design_drm, R.string.settings_design_drm_description,
    ),
)

/** First run: which of the two designs, side by side with their pictures. OK takes one and goes on. */
@Suppress("FunctionNaming")
@Composable
internal fun DesignStep(onNext: () -> Unit, onBack: () -> Unit) {
    val vm: DisplaySizeViewModel = koinViewModel()
    val design by vm.design.collectAsStateWithLifecycle()
    val chosen = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(FIRST_FOCUS_MS)
        runCatching { chosen.requestFocus() }
    }
    WizardFrame(
        step = WizardStep.DISPLAY,
        title = stringResource(R.string.settings_design_question),
        sub = null,
        back = WizardAction(stringResource(R.string.common_back), onBack),
        next = null,
    ) {
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
            DesignCards.forEach { card ->
                DesignTile(
                    card,
                    Modifier.weight(1f).fillMaxHeight()
                        .then(if (card.design == design) Modifier.focusRequester(chosen) else Modifier),
                ) {
                    vm.setDesign(card.design)
                    onNext()
                }
            }
        }
    }
}

@Suppress("FunctionNaming", "MagicNumber")
@Composable
private fun DesignTile(card: DesignCard, modifier: Modifier, onClick: () -> Unit) {
    StageSurface(
        onClick = onClick,
        radius = StageRadii.Corner,
        focusStyle = StageFocus.FX,
        idle = Modifier.background(StageColors.Ink.copy(alpha = 0.05f), StageCornerShape),
        contentAlignment = Alignment.TopStart,
        modifier = modifier,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.mpx)) {
            Image(
                painterResource(card.picture), null,
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(StageCornerShape),
                contentScale = ContentScale.Crop,
            )
            Text(
                stringResource(card.title), style = stageText(23, 800), color = StageColors.Text,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.mpx),
            )
            Text(
                stringResource(card.line), style = stageText(16, 500), color = StageColors.Muted,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.mpx),
            )
        }
    }
}

/** The step is in place by then. */
private const val FIRST_FOCUS_MS = 60L
