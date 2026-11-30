package tv.own.owntv.features.setup

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.features.settings.LanguageSettingsViewModel
import tv.own.owntv.features.settings.firstRunLanguage
import tv.own.owntv.ui.components.OwnTVIcon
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
 * The phone's first page: the wordmark and the language, a picture, what the app is, and the two ways on
 * at the bottom, where a thumb reaches them. Everything is sized from the screen it is on (dp, not the TV
 * design pixels), so a small phone, a large one and landscape all keep the same proportions.
 */
@Composable
internal fun PhoneWelcomeScreen(onAddPlaylist: () -> Unit, onSettings: () -> Unit) {
    var choosingLanguage by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().background(SetupBackdrop).safeDrawingPadding()) {
        val landscape = maxWidth > maxHeight
        val side = (maxWidth * 0.06f).coerceIn(16.dp, 32.dp)
        // The picture takes a share of the shorter side, so it never crowds the buttons.
        val tvWidth = minOf(maxWidth * 0.6f, maxHeight * if (landscape) 0.45f else 0.32f).coerceIn(140.dp, 320.dp)
        val logo = (maxWidth * 0.075f).coerceIn(24.dp, 36.dp)
        val body = (maxWidth.value * 0.042f).coerceIn(14f, 18f).sp
        Column(
            Modifier.fillMaxSize().padding(horizontal = side, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.skmate_logo), stringResource(R.string.app_name), Modifier.height(logo))
                Spacer(Modifier.weight(1f))
                LanguageButton(onClick = { choosingLanguage = true })
            }
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                TvPicture(tvWidth)
                Text(
                    stringResource(R.string.setup_phone_intro),
                    style = phoneText(body, FontWeight.Normal).copy(lineHeight = body * 1.5f),
                    color = StageColors.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 420.dp).padding(top = tvWidth * 0.12f),
                )
            }
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                PillButton(stringResource(R.string.setup_add_playlist), filled = true, onClick = onAddPlaylist)
                PillButton(
                    stringResource(R.string.common_nav_settings), filled = false, onClick = onSettings,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
    if (choosingLanguage) PhoneLanguageSheet(onDismiss = { choosingLanguage = false })
}

/** The language choice: the globe alone, with a finger-sized tap area around it. */
@Composable
private fun LanguageButton(onClick: () -> Unit) {
    val viewModel: LanguageSettingsViewModel = koinViewModel()
    val currentTag by viewModel.currentTag.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (currentTag == SupportedLocales.SYSTEM_DEFAULT_TAG) viewModel.setLocale(firstRunLanguage())
    }
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        OwnTVIcon(OwnTVIcon.LANGUAGE, StageColors.Text, Modifier.size(26.dp))
    }
}

/**
 * Every language on a full-screen page of its own: the title and a close cross clear of the status bar
 * and the camera, then one row per language with a check on the one in use. Picking closes it.
 */
@Composable
private fun PhoneLanguageSheet(onDismiss: () -> Unit) {
    val viewModel: LanguageSettingsViewModel = koinViewModel()
    val currentTag by viewModel.currentTag.collectAsStateWithLifecycle()
    val rows = viewModel.pickerRows
    val start = remember(rows) { (rows.indexOfFirst { it.languageTag == currentTag } + 1).coerceAtLeast(0) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 3).coerceAtLeast(0))
    fun choose(tag: String) { viewModel.setLocale(tag); onDismiss() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Opaque: the page colour may carry alpha for the glass look, and the welcome page showed through.
        Column(Modifier.fillMaxSize().background(SetupBackdrop.copy(alpha = 1f)).safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(start = 20.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_language), style = phoneText(22.sp, FontWeight.Bold),
                    color = StageColors.Text, modifier = Modifier.weight(1f),
                )
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                    OwnTVIcon(OwnTVIcon.CLOSE, StageColors.Text, Modifier.size(24.dp))
                }
            }
            LazyColumn(state = list, modifier = Modifier.fillMaxWidth().weight(1f)) {
                item(key = SupportedLocales.SYSTEM_DEFAULT_TAG) {
                    LanguageRow(
                        stringResource(R.string.settings_language_system_default),
                        stringResource(R.string.settings_language_system_default_description),
                        selected = currentTag.isEmpty(),
                    ) { choose(SupportedLocales.SYSTEM_DEFAULT_TAG) }
                }
                items(rows, key = { it.languageTag }) { locale ->
                    LanguageRow(locale.endonym, locale.englishName, selected = locale.languageTag == currentTag) {
                        choose(locale.languageTag)
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageRow(name: String, line: String, selected: Boolean, onClick: () -> Unit) {
    val accent = liveAccent
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                name, style = phoneText(17.sp, if (selected) FontWeight.SemiBold else FontWeight.Medium),
                color = if (selected) accent else StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (line.isNotBlank() && line != name) {
                Text(line, style = phoneText(13.sp, FontWeight.Normal), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) OwnTVIcon(OwnTVIcon.CHECK, accent, Modifier.padding(start = 12.dp).size(22.dp))
    }
}

/** A TV outline with a play sign on a stand, drawn in the accent colour and scaled to [width]. */
@Composable
private fun TvPicture(width: Dp) {
    val accent = liveAccent
    val stroke = width * 0.032f
    Box(
        Modifier.size(width = width, height = width * 0.63f).border(stroke, accent, RoundedCornerShape(width * 0.055f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width * 0.27f).background(accent, CircleShape), contentAlignment = Alignment.Center) {
            val mark = SetupBackdrop
            Canvas(Modifier.size(width * 0.12f)) {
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
    Box(Modifier.padding(top = width * 0.055f).size(width = width * 0.56f, height = stroke).background(accent, CircleShape))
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
        Text(label, style = phoneText(16.sp, FontWeight.SemiBold), color = if (filled) SetupBackdrop else accent)
    }
}

@Composable
private fun phoneText(size: TextUnit, weight: FontWeight) =
    TextStyle(fontFamily = LocalMainFontFamily.current, fontSize = size, fontWeight = weight)
