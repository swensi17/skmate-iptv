package tv.own.owntv.features.recovery

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.core.brand.AppIconSwitcher
import tv.own.owntv.core.i18n.ActivityLanguage
import tv.own.owntv.core.i18n.AppLocale
import tv.own.owntv.core.i18n.LocaleStore

/**
 * Shown in place of the app when the box has no room left (see [LowStorage]). An activity of its own: the main one
 * opens the database from half of its callbacks. Coming back from the box's settings with some room opens the app.
 */
class NoSpaceActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrapActivity(newBase, LocaleStore.from(newBase).readBlocking(), language))
    }

    private val language = ActivityLanguage()
    override fun getResources(): Resources = language.resources(super.getResources())
    override fun getTheme(): Resources.Theme = language.theme { super.getTheme() }
    override fun setTheme(resid: Int) = language.theme { super.setTheme(resid) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NoSpaceScreen(
                onRetry = {
                    if (!openIfRoom()) {
                        Toast.makeText(this, getString(R.string.storage_full_still), Toast.LENGTH_LONG).show()
                    }
                },
                onManage = ::openStorage,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        openIfRoom()
    }

    /** The whole start of the app was skipped in this process, so it begins again in a new one. */
    private fun openIfRoom(): Boolean {
        if (LowStorage.check(this)) return false
        AppIconSwitcher.restart(this)
        return true
    }

    private fun openStorage() {
        listOf(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, Settings.ACTION_SETTINGS)
            .any { runCatching { startActivity(Intent(it)) }.isSuccess }
    }
}

private const val GROUND = 0xFF0B0B0D
private const val QUIET = 0xFFCFCFD6

@Suppress("FunctionNaming")
@Composable
private fun NoSpaceScreen(onRetry: () -> Unit, onManage: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(GROUND)), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp).padding(48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.storage_full_title),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(stringResource(R.string.storage_full_text), fontSize = 18.sp, color = Color(QUIET))
            RecoveryButton(stringResource(R.string.storage_full_manage), onManage, Modifier.focusRequester(focus))
            RecoveryButton(stringResource(R.string.recovery_retry), onRetry)
        }
    }
}
