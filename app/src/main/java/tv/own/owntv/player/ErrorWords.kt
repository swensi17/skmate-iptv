package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.stage.ErrorArt

/** Which words the error screen's one line takes. */
internal enum class ErrorWords { TITLE, REASON, FAILURE }

/**
 * An error is said in one line. "The channel is not responding", "The channel didn't open" and "Can't reach the
 * provider" one under another said the same thing three times.
 *
 * The provider's own words and a busy account come first, then the [reason] found behind the failure, then a failure
 * that names a cause itself. The rest only says that nothing opened: that is the title under the picture.
 */
internal fun errorWordsOf(failure: PlaybackFailure?, reason: PlayerFailureReason?): ErrorWords = when {
    failure == PlaybackFailure.NoInternet -> ErrorWords.TITLE
    failure is PlaybackFailure.Raw || failure == PlaybackFailure.AccountInUse -> ErrorWords.FAILURE
    reason != null -> ErrorWords.REASON
    failure == null -> ErrorWords.TITLE
    failure == PlaybackFailure.Channel || failure == PlaybackFailure.LostConnection -> ErrorWords.TITLE
    failure is PlaybackFailure.StreamUnavailable && !failure.customUserAgentHint -> ErrorWords.TITLE
    else -> ErrorWords.FAILURE
}

/** The error screen's one line, see [errorWordsOf]. A film is not [live]: its title does not speak of a channel. */
@Composable
internal fun errorHeadline(failure: PlaybackFailure, reason: PlayerFailureReason?, live: Boolean): String =
    when (errorWordsOf(failure, reason)) {
        ErrorWords.TITLE -> {
            val art = errorArtOf(failure)
            stringResource(errorTitleOf(if (!live && art == ErrorArt.SIGNAL) ErrorArt.DEVICE else art))
        }
        ErrorWords.REASON -> reason?.displayText().orEmpty()
        ErrorWords.FAILURE -> failure.displayText()
    }
