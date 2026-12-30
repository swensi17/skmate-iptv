package tv.own.owntv.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.settings.ChNavLimits
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.stage.StagePopup
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** How far a page key goes: a number of rows, or what the list shows at once. */
@Composable
internal fun pageSkipText(skip: Int): String =
    if (skip == ChNavLimits.PAGE) {
        stringResource(R.string.settings_ch_nav_one_screen)
    } else {
        localizedInteger(skip, grouping = false)
    }

/** The step of a page key, by ◀ ▶: one screen first, then the viewer's own number of rows. */
@Composable
internal fun pageSkipDialog(title: String, skip: Int, onSet: (Int) -> Unit, onDismiss: () -> Unit) {
    val warning: @Composable () -> Unit = { largeSkipWarning() }
    val stepper: @Composable () -> Unit = {
        PanelStepper(
            value = pageSkipText(skip),
            onStep = { d -> onSet((skip + d * SKIP_STEP).coerceIn(ChNavLimits.PAGE, ChNavLimits.HARD_MAX)) },
            onReset = { onSet(ChNavLimits.PAGE) },
            onDone = onDismiss,
            preview = warning.takeIf { skip > ChNavLimits.WARN_THRESHOLD },
        )
    }
    if (panelEditor(onDismiss) { stepper() }) return
    StagePopup(onDismiss = onDismiss, title = title) { stepper() }
}

/** Advice only: the number is kept all the same. */
@Composable
private fun largeSkipWarning() = Text(
    stringResource(R.string.settings_large_skips_warning),
    style = stageText(WARN_TEXT, WARN_WEIGHT),
    color = StageColors.Warn,
    modifier = Modifier.fillMaxWidth()
        .background(StageColors.Warn.copy(alpha = WARN_FILL), RoundedCornerShape(WARN_RADIUS.mpx))
        .padding(horizontal = 16.mpx, vertical = 10.mpx),
)

private const val SKIP_STEP = 5
private const val WARN_TEXT = 15
private const val WARN_WEIGHT = 600
private const val WARN_RADIUS = 14
private const val WARN_FILL = 0.12f
