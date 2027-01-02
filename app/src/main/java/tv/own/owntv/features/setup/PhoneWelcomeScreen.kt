@file:Suppress("FunctionNaming", "LongMethod", "MagicNumber", "MaxLineLength")

package tv.own.owntv.features.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.features.mobile.kit.MobileList
import tv.own.owntv.features.mobile.kit.mobileAccent
import tv.own.owntv.features.settings.LanguageSettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.LocalMainFontFamily
import tv.own.owntv.ui.theme.MotionPrefs
import tv.own.owntv.ui.theme.StageColors

/**
 * The phone's first page: the wordmark and the language, a picture, what the app is, and the ways on
 * at the bottom, where a thumb reaches them. Everything is sized from the screen it is on (dp, not the TV
 * design pixels), so a small phone, a large one and landscape all keep the same proportions.
 */
@Composable
internal fun PhoneWelcomeScreen(onAddPlaylist: () -> Unit, onSettings: () -> Unit, onRestore: () -> Unit) {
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
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.skmate_logo), stringResource(R.string.app_name), Modifier.height(logo))
                Spacer(Modifier.weight(1f))
                LanguageButton(onClick = { choosingLanguage = true })
            }
            val intro = @Composable { modifier: Modifier, align: TextAlign ->
                // Shrinks before it is cut: with the largest system font there is little room beside the buttons.
                BasicText(
                    stringResource(R.string.setup_phone_intro), modifier.widthIn(max = 420.dp),
                    phoneText(body, FontWeight.Normal).copy(lineHeight = 1.5.em, color = StageColors.Muted, textAlign = align),
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = body, stepSize = 0.5.sp),
                )
            }
            if (landscape) {
                // Too low for one under the other: the words stand beside the picture.
                Row(
                    Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
                ) {
                    TvPicture(tvWidth)
                    intro(Modifier.weight(1f, fill = false), TextAlign.Start)
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally) {
                    TvPicture(tvWidth)
                    intro(Modifier.padding(top = tvWidth * 0.12f), TextAlign.Center)
                }
            }
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
                PillButton(stringResource(R.string.setup_add_playlist), filled = true, onClick = onAddPlaylist)
                val settings = @Composable { modifier: Modifier ->
                    PillButton(stringResource(R.string.common_nav_settings), filled = false, onClick = onSettings, modifier = modifier)
                }
                val restore = @Composable { modifier: Modifier ->
                    PillButton(stringResource(R.string.setup_restore_a_backup), filled = false, onClick = onRestore, modifier = modifier)
                }
                if (landscape) {
                    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
                        restore(Modifier.weight(1f))
                        settings(Modifier.weight(1f))
                    }
                } else {
                    restore(Modifier.padding(top = 12.dp))
                    settings(Modifier.padding(top = 12.dp))
                }
            }
        }
    }
    if (choosingLanguage) PhoneLanguageSheet(onDismiss = { choosingLanguage = false })
}

/** The language choice: the globe alone, with a finger-sized tap area around it. */
@Composable
private fun LanguageButton(onClick: () -> Unit) {
    val viewModel: LanguageSettingsViewModel = koinViewModel()
    LaunchedEffect(Unit) {
        viewModel.startInFirstRunLanguage()
    }
    val label = stringResource(R.string.settings_language)
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(OwnTVIcon.LANGUAGE, StageColors.Text, Modifier.size(26.dp))
    }
}

/**
 * Every language on a sheet that rises from the bottom over a dimmed page: a grab handle and the title,
 * then one row per language with a check on the one in use. Tapping outside, Back or a pull down closes
 * it; picking a language closes it first and then switches, so the switch never stutters the motion.
 * Only translation and alpha move (graphicsLayer): nothing is re-measured while it slides.
 */
@Composable
private fun PhoneLanguageSheet(onDismiss: () -> Unit) {
    val viewModel: LanguageSettingsViewModel = koinViewModel()
    val currentTag by viewModel.currentTag.collectAsStateWithLifecycle()
    val rows = viewModel.pickerRows
    val start = remember(rows) { (rows.indexOfFirst { it.languageTag == currentTag } + 1).coerceAtLeast(0) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    var sheetHeight by remember { mutableIntStateOf(0) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(MotionPrefs.dur(SHEET_OUT_MS), easing = FastOutLinearInEasing))
            then()
            onDismiss()
        }
    }
    LaunchedEffect(sheetHeight > 0) {
        if (sheetHeight > 0) shown.animateTo(1f, tween(MotionPrefs.dur(SHEET_IN_MS), easing = LinearOutSlowInEasing))
    }
    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The sheet draws its own dim and motion: the window's dim and fade would play on top of them.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f); window?.setWindowAnimations(0) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = shown.value }
                    .background(Color.Black.copy(alpha = SCRIM_ALPHA))
                    .clickable(remember { MutableInteractionSource() }, indication = null) { close() },
            )
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.75f)
                    .onSizeChanged { sheetHeight = it.height }
                    .graphicsLayer {
                        alpha = if (sheetHeight == 0) 0f else 1f
                        translationY = (1f - shown.value) * sheetHeight + dragPx
                    }
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    .background(SetupBackdrop.copy(alpha = 1f))
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding(),
            ) {
                // The handle and title pull the sheet down; a quarter of its height or a flick closes it.
                Column(
                    Modifier.fillMaxWidth().draggable(
                        rememberDraggableState { d -> dragPx = (dragPx + d).coerceAtLeast(0f) },
                        Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (dragPx > sheetHeight * 0.25f || velocity > FLING_PX) close()
                            else animate(dragPx, 0f, animationSpec = tween(MotionPrefs.dur(SHEET_OUT_MS))) { v, _ -> dragPx = v }
                        },
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.padding(top = 10.dp).size(width = 36.dp, height = 4.dp)
                            .background(StageColors.Muted.copy(alpha = 0.4f), CircleShape),
                    )
                    Text(
                        stringResource(R.string.settings_language), style = phoneText(20.sp, FontWeight.Bold),
                        color = StageColors.Text, modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 14.dp, bottom = 8.dp),
                    )
                }
                MobileList(Modifier.fillMaxWidth().weight(1f, fill = false), list) {
                    item(key = SupportedLocales.SYSTEM_DEFAULT_TAG) {
                        LanguageRow(
                            stringResource(R.string.settings_language_system_default),
                            stringResource(R.string.settings_language_system_default_description),
                            selected = currentTag.isEmpty(),
                        ) { close { viewModel.setLocale(SupportedLocales.SYSTEM_DEFAULT_TAG) } }
                    }
                    items(rows, key = { it.languageTag }) { locale ->
                        LanguageRow(locale.endonym, locale.englishName, selected = locale.languageTag == currentTag) {
                            close { viewModel.setLocale(locale.languageTag) }
                        }
                    }
                }
            }
        }
    }
}

private const val SHEET_IN_MS = 260
private const val SHEET_OUT_MS = 200
private const val SCRIM_ALPHA = 0.45f
private const val FLING_PX = 1500f

@Composable
private fun LanguageRow(name: String, line: String, selected: Boolean, onClick: () -> Unit) {
    val accent = mobileAccent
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
private fun TvPicture(width: Dp) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    val accent = mobileAccent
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
    val accent = mobileAccent
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(4.dp))
            .then(if (filled) Modifier.background(accent) else Modifier.border(2.dp, accent, RoundedCornerShape(4.dp)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), if (filled) SetupBackdrop else accent,
            style = phoneText(16.sp, FontWeight.SemiBold), textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun phoneText(size: TextUnit, weight: FontWeight) =
    TextStyle(fontFamily = LocalMainFontFamily.current, fontSize = size, fontWeight = weight)
