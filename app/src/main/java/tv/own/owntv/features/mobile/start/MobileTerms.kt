@file:Suppress("FunctionNaming", "MaxLineLength")

package tv.own.owntv.features.mobile.start

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.features.mobile.kit.MobileButton
import tv.own.owntv.features.mobile.kit.MobileType
import tv.own.owntv.features.settings.LanguageSettingsViewModel
import tv.own.owntv.features.setup.TermsSections
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.StageColors

/** The terms of use, once, before anything else; the buttons stay in sight under the text. */
@Composable
internal fun MobileTerms(onAccept: () -> Unit, onDecline: () -> Unit) {
    val language: LanguageSettingsViewModel = koinViewModel()
    val tag by language.currentTag.collectAsStateWithLifecycle()
    LaunchedEffect(tag) { language.startInFirstRunLanguage() }
    Column(
        Modifier.fillMaxSize().background(LocalStagePalette.current.page).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.terms_title), style = MobileType.Title, color = StageColors.Text, modifier = Modifier.padding(bottom = 12.dp))
            TermsSections.forEach { (heading, body) ->
                if (heading != null) {
                    Text(
                        stringResource(heading), style = MobileType.Heading, color = StageColors.Text, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
                    )
                }
                Text(stringResource(body), style = MobileType.Body, color = StageColors.Muted)
            }
            Text(stringResource(R.string.terms_confirm), style = MobileType.Body, color = StageColors.Muted, modifier = Modifier.padding(vertical = 18.dp))
        }
        Column(Modifier.widthIn(max = 420.dp).padding(top = 12.dp)) {
            MobileButton(stringResource(R.string.terms_accept), onAccept, Modifier.fillMaxWidth())
            MobileButton(stringResource(R.string.terms_decline), onDecline, Modifier.fillMaxWidth().padding(top = 8.dp), filled = false)
        }
    }
}
